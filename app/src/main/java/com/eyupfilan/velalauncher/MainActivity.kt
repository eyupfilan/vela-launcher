package com.eyupfilan.velalauncher

import android.annotation.SuppressLint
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
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.PopupMenu
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.eyupfilan.velalauncher.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var launcherApps: LauncherApps
    private lateinit var drawerAdapter: AppAdapter
    private lateinit var dockAdapter: AppAdapter
    private lateinit var gestureDetector: GestureDetector

    private var allApps: List<AppInfo> = emptyList()
    private var isDrawerOpen = false

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val trLocale = Locale("tr", "TR")

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
            binding.batteryPill.text = getString(R.string.battery_format, pct)
            binding.smartSubtitle.text = if (isCharging) {
                getString(R.string.charging)
            } else {
                "${allApps.size} uygulama hazır"
            }
        }
    }

    private val appsCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            IconCache.removePackage(packageName)
            loadApps()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            loadApps()
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            IconCache.removePackage(packageName)
            loadApps()
        }

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            loadApps()
        }

        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
            loadApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        launcherApps.registerCallback(appsCallback)

        setupInsets()
        setupAdapters()
        setupGestures()
        setupSearch()
        setupBackHandling()

        binding.homeSearchBar.setOnClickListener { openDrawer(focusSearch = true) }
        binding.drawerHandle.setOnClickListener { closeDrawer() }

        loadApps()
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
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
        if (isDrawerOpen) closeDrawer()
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.homeLayer.setPadding(
                dp(20),
                bars.top + dp(12),
                dp(20),
                bars.bottom + dp(16)
            )
            binding.drawerLayer.setPadding(
                dp(16),
                bars.top + dp(8),
                dp(16),
                maxOf(bars.bottom, ime.bottom)
            )
            insets
        }
    }

    private fun setupAdapters() {
        drawerAdapter = AppAdapter(
            launcherApps = launcherApps,
            isDock = false,
            onAppClick = ::launchApp,
            onAppLongClick = ::showAppMenu
        )
        binding.appsRecyclerView.layoutManager = GridLayoutManager(this, DRAWER_COLUMNS)
        binding.appsRecyclerView.setHasFixedSize(true)
        binding.appsRecyclerView.adapter = drawerAdapter

        dockAdapter = AppAdapter(
            launcherApps = launcherApps,
            isDock = true,
            onAppClick = ::launchApp,
            onAppLongClick = ::showAppMenu
        )
        binding.dockRecyclerView.layoutManager = GridLayoutManager(this, DOCK_COLUMNS)
        binding.dockRecyclerView.setHasFixedSize(true)
        binding.dockRecyclerView.adapter = dockAdapter
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val dy = e2.y - e1.y
                if (!isDrawerOpen && dy < -dp(60) && velocityY < -600) {
                    openDrawer(focusSearch = false)
                    return true
                }
                if (!isDrawerOpen && dy > dp(80) && velocityY > 600) {
                    expandNotificationShade()
                    return true
                }
                if (isDrawerOpen && dy > dp(80) && velocityY > 700 &&
                    !binding.appsRecyclerView.canScrollVertically(-1)
                ) {
                    closeDrawer()
                    return true
                }
                return false
            }
        })

        binding.homeLayer.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun setupSearch() {
        binding.drawerSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterApps(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isDrawerOpen) {
                    closeDrawer()
                }
                // Home launcher ignores back press when already on home screen
            }
        })
    }

    private fun loadApps() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.Default) {
                val user = Process.myUserHandle()
                launcherApps.getActivityList(null, user)
                    .filter { it.applicationInfo.packageName != packageName }
                    .map {
                        AppInfo(
                            packageName = it.applicationInfo.packageName,
                            activityName = it.componentName.className,
                            label = it.label.toString()
                        )
                    }
                    .sortedBy { it.label.lowercase(trLocale) }
            }
            allApps = loaded
            binding.appCountBadge.text = "${loaded.size}"
            binding.smartSubtitle.text = "${loaded.size} uygulama hazır"
            filterApps(binding.drawerSearchInput.text?.toString().orEmpty())
            updateDock()
        }
    }

    private fun filterApps(query: String) {
        val trimmed = query.trim().lowercase(trLocale)
        val filtered = if (trimmed.isEmpty()) {
            allApps
        } else {
            allApps.filter { it.label.lowercase(trLocale).contains(trimmed) }
        }
        drawerAdapter.submitList(filtered)
        binding.emptyStateText.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun updateDock() {
        val pinnedKeys = getPinnedKeys()
        val dockApps = if (pinnedKeys.isEmpty()) {
            allApps.take(DOCK_COLUMNS)
        } else {
            pinnedKeys.mapNotNull { key -> allApps.firstOrNull { it.componentKey == key } }
                .take(DOCK_COLUMNS)
        }
        dockAdapter.submitList(dockApps)
    }

    private fun getPinnedKeys(): MutableList<String> {
        val raw = prefs.getString(KEY_DOCK_APPS, "").orEmpty()
        return if (raw.isBlank()) mutableListOf() else raw.split(",").toMutableList()
    }

    private fun togglePinToDock(app: AppInfo) {
        val keys = getPinnedKeys()
        if (keys.contains(app.componentKey)) {
            keys.remove(app.componentKey)
        } else {
            if (keys.size >= DOCK_COLUMNS) keys.removeAt(0)
            keys.add(app.componentKey)
        }
        prefs.edit().putString(KEY_DOCK_APPS, keys.joinToString(",")).apply()
        updateDock()
    }

    private fun launchApp(app: AppInfo) {
        try {
            launcherApps.startMainActivity(app.toComponentName(), Process.myUserHandle(), null, null)
            if (isDrawerOpen) closeDrawer()
        } catch (_: Exception) {
        }
    }

    private fun showAppMenu(anchor: View, app: AppInfo) {
        val menu = PopupMenu(this, anchor)
        val isPinned = getPinnedKeys().contains(app.componentKey)
        menu.menu.add(0, 1, 0, if (isPinned) R.string.unpin_from_dock else R.string.pin_to_dock)
        menu.menu.add(0, 2, 1, R.string.app_info)
        menu.menu.add(0, 3, 2, R.string.uninstall)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> togglePinToDock(app)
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

    private fun openDrawer(focusSearch: Boolean) {
        if (isDrawerOpen) {
            if (focusSearch) showKeyboard()
            return
        }
        isDrawerOpen = true
        val height = binding.rootContainer.height.toFloat().takeIf { it > 0 } ?: 2000f
        binding.drawerLayer.visibility = View.VISIBLE
        binding.drawerLayer.translationY = height * 0.35f
        binding.drawerLayer.alpha = 0f

        binding.drawerLayer.animate().alpha(1f).setDuration(180).start()
        binding.homeLayer.animate().alpha(0.35f).scaleX(0.95f).scaleY(0.95f).setDuration(220).start()

        SpringAnimation(binding.drawerLayer, DynamicAnimation.TRANSLATION_Y, 0f).apply {
            spring = SpringForce(0f).apply {
                stiffness = SpringForce.STIFFNESS_MEDIUM_LOW
                dampingRatio = 0.86f
            }
            start()
        }

        if (focusSearch) {
            binding.drawerLayer.postDelayed({ showKeyboard() }, 140)
        }
    }

    private fun closeDrawer() {
        if (!isDrawerOpen) return
        isDrawerOpen = false
        hideKeyboard()
        binding.drawerSearchInput.text?.clear()

        val height = binding.rootContainer.height.toFloat().takeIf { it > 0 } ?: 2000f
        binding.homeLayer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start()
        binding.drawerLayer.animate()
            .alpha(0f)
            .translationY(height * 0.35f)
            .setDuration(200)
            .withEndAction {
                binding.drawerLayer.visibility = View.INVISIBLE
                binding.appsRecyclerView.scrollToPosition(0)
            }
            .start()
    }

    private fun showKeyboard() {
        binding.drawerSearchInput.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.drawerSearchInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.drawerSearchInput.windowToken, 0)
        binding.drawerSearchInput.clearFocus()
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expandNotificationShade() {
        try {
            val statusBarService = getSystemService("statusbar") ?: return
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            statusBarManager.getMethod("expandNotificationsPanel").invoke(statusBarService)
        } catch (_: Exception) {
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFS_NAME = "vela_launcher_prefs"
        private const val KEY_DOCK_APPS = "pinned_dock_apps"
        private const val DRAWER_COLUMNS = 4
        private const val DOCK_COLUMNS = 5
    }
}
