package com.eyupfilan.velalauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.PopupMenu
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.eyupfilan.velalauncher.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var launcherApps: LauncherApps
    private lateinit var streamAdapter: AppAdapter

    private var allApps: List<AppInfo> = emptyList()
    private var isSearchVisible = false

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val trLocale = Locale("tr", "TR")

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
            binding.batteryPill.text = getString(R.string.battery_format, pct)
        }
    }

    private val appsCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = loadApps()
        override fun onPackageAdded(packageName: String, user: UserHandle) = loadApps()
        override fun onPackageChanged(packageName: String, user: UserHandle) = loadApps()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = loadApps()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = loadApps()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        launcherApps.registerCallback(appsCallback)

        setupInsets()
        setupStream()
        setupSearch()
        setupBackHandling()

        loadApps()
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        binding.streamRecyclerView.post { applyWaveTransform() }
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        launcherApps.unregisterCallback(appsCallback)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isSearchVisible) toggleSearch(false)
        binding.streamRecyclerView.smoothScrollToPosition(0)
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.headerLayer.setPadding(
                dp(24),
                bars.top + dp(16),
                dp(24),
                dp(8)
            )
            binding.streamRecyclerView.setPadding(
                dp(24),
                bars.top + dp(160),
                dp(24),
                maxOf(bars.bottom, ime.bottom) + dp(160)
            )
            insets
        }
    }

    private fun setupStream() {
        streamAdapter = AppAdapter(
            onAppClick = ::launchApp,
            onAppLongClick = ::showAppMenu
        )
        binding.streamRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.streamRecyclerView.setHasFixedSize(true)
        binding.streamRecyclerView.adapter = streamAdapter

        binding.streamRecyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                applyWaveTransform()
            }
        })
    }

    /**
     * Real-time kinetic wave (fisheye) physics + subtle header parallax.
     * Items near the vertical focal zone scale up, glow bright white, and gently nudge inward.
     */
    private fun applyWaveTransform() {
        val rv = binding.streamRecyclerView
        val rvHeight = rv.height.toFloat()
        if (rvHeight <= 0f) return

        val focusY = rvHeight * 0.48f
        val maxDist = rvHeight * 0.48f

        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i) ?: continue
            val centerY = (child.top + child.bottom) * 0.5f
            val dist = abs(centerY - focusY)
            val norm = (dist / maxDist).coerceIn(0f, 1f)
            val curve = 1f - norm * norm

            child.pivotX = 0f
            child.pivotY = child.height * 0.5f
            val scale = 0.78f + curve * 0.34f
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = 0.28f + curve * 0.72f
            child.translationX = curve * dp(18)
        }

        // Subtle parallax shift on the typographic clock header
        val scrollOffset = rv.computeVerticalScrollOffset().toFloat()
        val headerShift = (-scrollOffset * 0.14f).coerceIn(-dp(36).toFloat(), 0f)
        binding.headerLayer.translationY = headerShift
        binding.headerLayer.alpha = (1f - scrollOffset / dp(420).toFloat()).coerceIn(0.45f, 1f)
    }

    private fun setupSearch() {
        binding.searchToggle.setOnClickListener {
            toggleSearch(!isSearchVisible)
        }

        binding.inlineSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterApps(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun toggleSearch(show: Boolean) {
        isSearchVisible = show
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (show) {
            binding.inlineSearchInput.visibility = View.VISIBLE
            binding.inlineSearchInput.alpha = 0f
            binding.inlineSearchInput.translationY = -dp(8).toFloat()
            binding.inlineSearchInput.animate().alpha(1f).translationY(0f).setDuration(180).start()
            binding.inlineSearchInput.requestFocus()
            imm.showSoftInput(binding.inlineSearchInput, InputMethodManager.SHOW_IMPLICIT)
            binding.searchToggle.text = "KAPAT"
        } else {
            binding.inlineSearchInput.text?.clear()
            imm.hideSoftInputFromWindow(binding.inlineSearchInput.windowToken, 0)
            binding.inlineSearchInput.animate().alpha(0f).setDuration(140).withEndAction {
                binding.inlineSearchInput.visibility = View.GONE
            }.start()
            binding.searchToggle.text = "ARA"
        }
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isSearchVisible) {
                    toggleSearch(false)
                }
            }
        })
    }

    private fun loadApps() {
        lifecycleScope.launch {
            val favs = getFavoriteKeys()
            val loaded = withContext(Dispatchers.Default) {
                val user = Process.myUserHandle()
                launcherApps.getActivityList(null, user)
                    .filter { it.applicationInfo.packageName != packageName }
                    .map {
                        val key = "${it.applicationInfo.packageName}/${it.componentName.className}"
                        AppInfo(
                            packageName = it.applicationInfo.packageName,
                            activityName = it.componentName.className,
                            label = it.label.toString(),
                            isFavorite = favs.contains(key)
                        )
                    }
                    .sortedWith(
                        compareByDescending<AppInfo> { it.isFavorite }
                            .thenBy { it.label.lowercase(trLocale) }
                    )
            }
            allApps = loaded
            filterApps(binding.inlineSearchInput.text?.toString().orEmpty())
            binding.streamRecyclerView.post { applyWaveTransform() }
        }
    }

    private fun filterApps(query: String) {
        val trimmed = query.trim().lowercase(trLocale)
        val filtered = if (trimmed.isEmpty()) {
            allApps
        } else {
            allApps.filter { it.label.lowercase(trLocale).contains(trimmed) }
        }
        streamAdapter.submitList(filtered) {
            binding.streamRecyclerView.post { applyWaveTransform() }
        }
        binding.emptyStateText.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun getFavoriteKeys(): MutableSet<String> {
        val raw = prefs.getString(KEY_FAVORITES, "").orEmpty()
        return if (raw.isBlank()) mutableSetOf() else raw.split(",").toMutableSet()
    }

    private fun toggleFavorite(app: AppInfo) {
        val favs = getFavoriteKeys()
        if (favs.contains(app.componentKey)) {
            favs.remove(app.componentKey)
        } else {
            favs.add(app.componentKey)
        }
        prefs.edit().putString(KEY_FAVORITES, favs.joinToString(",")).apply()
        loadApps()
    }

    private fun launchApp(app: AppInfo) {
        try {
            launcherApps.startMainActivity(app.toComponentName(), Process.myUserHandle(), null, null)
            if (isSearchVisible) toggleSearch(false)
        } catch (_: Exception) {
        }
    }

    private fun showAppMenu(anchor: View, app: AppInfo) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, if (app.isFavorite) "Favoriden çıkar" else "Favoriye ekle")
        menu.menu.add(0, 2, 1, R.string.app_info)
        menu.menu.add(0, 3, 2, R.string.uninstall)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> toggleFavorite(app)
                2 -> {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", app.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                }
                3 -> {
                    val intent = Intent(Intent.ACTION_DELETE).apply {
                        data = Uri.fromParts("package", app.packageName, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(intent)
                }
            }
            true
        }
        menu.show()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS_NAME = "vela_launcher_prefs"
        private const val KEY_FAVORITES = "favorite_apps"
    }
}
