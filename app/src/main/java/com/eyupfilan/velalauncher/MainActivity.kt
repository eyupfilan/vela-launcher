package com.eyupfilan.velalauncher

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.eyupfilan.velalauncher.data.AppClusters
import com.eyupfilan.velalauncher.data.AppInfo
import com.eyupfilan.velalauncher.data.AppRepository
import com.eyupfilan.velalauncher.data.IconCache
import com.eyupfilan.velalauncher.data.SystemSnapshot
import com.eyupfilan.velalauncher.data.TelemetryReader
import com.eyupfilan.velalauncher.data.TurkishIndex
import com.eyupfilan.velalauncher.data.VelaPrefs
import com.eyupfilan.velalauncher.ui.GlassDrawableFactory
import com.eyupfilan.velalauncher.ui.RingGaugeView
import com.eyupfilan.velalauncher.ui.SpacesPager
import com.eyupfilan.velalauncher.ui.StudioSheet
import com.eyupfilan.velalauncher.ui.ThemeEngine
import com.eyupfilan.velalauncher.ui.VelaBlurHelper
import com.eyupfilan.velalauncher.ui.VelaPalette
import com.eyupfilan.velalauncher.ui.WidgetHostManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Vela Launcher v2.0 — 3-Space Living Bento Workspace.
 *
 * NO dock. NO pop-up app drawer. NO edge rail drawer.
 *   Space 0 (swipe RIGHT): Widget Alanı + live RAM/Storage/Battery rings
 *   Space 1 (center):      Clean breathing wallpaper, sculpted clock, real in-place quick toggles,
 *                          and balanced frosted App Bento tiles
 *   Space 2 (swipe LEFT):  Çalışma Alanı — auto-grouped Bento clusters + inline search & calculator
 */
class MainActivity : AppCompatActivity() {

    private lateinit var prefs: VelaPrefs
    private lateinit var launcherApps: LauncherApps
    private lateinit var repository: AppRepository
    private lateinit var widgetHostManager: WidgetHostManager
    private lateinit var palette: VelaPalette

    private lateinit var rootFrame: FrameLayout
    private lateinit var pager: SpacesPager
    private lateinit var studioSheet: StudioSheet
    private lateinit var indicatorRow: LinearLayout
    private val dots = arrayOfNulls<View>(3)

    // Space 0: Widgets & System
    private lateinit var widgetsPage: LinearLayout
    private lateinit var addWidgetBtn: TextView
    private lateinit var telemetryCard: LinearLayout
    private lateinit var ramRing: RingGaugeView
    private lateinit var ramCaption: TextView
    private lateinit var storageRing: RingGaugeView
    private lateinit var storageCaption: TextView
    private lateinit var batteryRing: RingGaugeView
    private lateinit var batteryCaption: TextView
    private lateinit var velaFootprintText: TextView
    private lateinit var widgetStack: LinearLayout

    // Space 1: Living Bento Home
    private lateinit var homePage: LinearLayout
    private lateinit var clockText: TextClock
    private lateinit var dateText: TextClock
    private lateinit var contextLine: TextView
    private lateinit var alarmIcon: ImageView
    private lateinit var studioOrb: ImageView
    private lateinit var smartCard: LinearLayout
    private lateinit var smartTitle: TextView
    private lateinit var smartSubtitle: TextView
    private lateinit var smartBatteryRing: RingGaugeView
    private lateinit var quickRow: LinearLayout
    private lateinit var torchTile: LinearLayout
    private lateinit var torchIcon: ImageView
    private lateinit var torchLabel: TextView
    private lateinit var wifiTile: LinearLayout
    private lateinit var soundTile: LinearLayout
    private lateinit var btTile: LinearLayout
    private lateinit var bentoGrid: LinearLayout

    // Space 2: Clustered Workspace & Inline Search
    private lateinit var clustersPage: LinearLayout
    private lateinit var clustersTitle: TextView
    private lateinit var hiddenToggleChip: TextView
    private lateinit var clusterSearchInput: EditText
    private lateinit var calcCard: LinearLayout
    private lateinit var calcValueText: TextView
    private lateinit var clustersContainer: LinearLayout

    // State
    private var allApps: List<AppInfo> = emptyList()
    private var lastSnapshot: SystemSnapshot? = null
    private var torchEnabled = false
    private var torchCameraId: String? = null
    private var showHiddenMode = false
    private var lastCalcResult: String? = null
    private var pendingWidgetId = -1
    private var pendingWidgetInfo: AppWidgetProviderInfo? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val density get() = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = refreshTelemetry()
    }

    private val appsCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            IconCache.removePackage(packageName)
            refreshApps()
        }
        override fun onPackageAdded(packageName: String, user: UserHandle) = refreshApps()
        override fun onPackageChanged(packageName: String, user: UserHandle) {
            IconCache.removePackage(packageName)
            refreshApps()
        }
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refreshApps()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = refreshApps()
    }

    private val wallpaperColorsListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        android.app.WallpaperManager.OnColorsChangedListener { _, which ->
            if ((which and android.app.WallpaperManager.FLAG_SYSTEM) != 0) applyTheme()
        }
    } else null

    private val bindWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingWidgetId
        val info = pendingWidgetInfo
        if (result.resultCode == Activity.RESULT_OK && id >= 0 && info != null) {
            continueWidgetConfigOrFinish(id, info)
        } else if (id >= 0) {
            widgetHostManager.deleteId(id)
            clearPendingWidget()
        }
    }

    private val configureWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && id >= 0) {
            finalizeWidget(id)
        } else if (id >= 0) {
            widgetHostManager.deleteId(id)
            clearPendingWidget()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        prefs = VelaPrefs(this)
        launcherApps = getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        repository = AppRepository(this, launcherApps, prefs)
        widgetHostManager = WidgetHostManager(this, prefs)
        palette = ThemeEngine.resolve(this, prefs.accentMode)
        resolveTorchCamera()

        buildHierarchy()
        setContentView(rootFrame)

        setupInsets()
        setupBackHandling()
        applyTheme()
        refreshApps()
        refreshTelemetry()

        launcherApps.registerCallback(appsCallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && wallpaperColorsListener != null) {
            try {
                android.app.WallpaperManager.getInstance(this)
                    .addOnColorsChangedListener(wallpaperColorsListener, mainHandler)
            } catch (_: Exception) {
            }
        }
    }

    override fun onStart() {
        super.onStart()
        widgetHostManager.startListening()
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        refreshTelemetry()
    }

    override fun onPause() {
        super.onPause()
        try { unregisterReceiver(batteryReceiver) } catch (_: IllegalArgumentException) {}
    }

    override fun onStop() {
        super.onStop()
        widgetHostManager.stopListening()
    }

    override fun onDestroy() {
        super.onDestroy()
        launcherApps.unregisterCallback(appsCallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && wallpaperColorsListener != null) {
            try {
                android.app.WallpaperManager.getInstance(this)
                    .removeOnColorsChangedListener(wallpaperColorsListener)
            } catch (_: Exception) {}
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (studioSheet.isShowing()) studioSheet.close()
        hideKeyboard()
        if (pager.getCurrentPage() != 1) pager.snapToPage(1, animated = true)
    }

    private fun buildHierarchy() {
        rootFrame = FrameLayout(this)

        widgetsPage = buildWidgetsPage()
        homePage = buildHomePage()
        clustersPage = buildClustersPage()

        pager = SpacesPager(
            context = this,
            onPositionChanged = { pos ->
                updateIndicators(pos)
                if (pos < 0.2f) refreshTelemetry()
                if (pos < 1.6f) hideKeyboard()
            },
            onSwipeDownHome = ::expandNotificationShade
        )
        pager.addView(widgetsPage)   // index 0 (left)
        pager.addView(homePage)      // index 1 (center default)
        pager.addView(clustersPage)  // index 2 (right)

        rootFrame.addView(pager, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // Subtle 3-dot spatial desk indicator anchored cleanly at the bottom
        indicatorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
        }
        for (i in 0..2) {
            val dot = View(this).apply {
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    pager.snapToPage(i, animated = true)
                }
            }
            dots[i] = dot
            indicatorRow.addView(dot, LinearLayout.LayoutParams(dp(8f), dp(4f)).apply {
                if (i < 2) marginEnd = dp(6f)
            })
        }
        rootFrame.addView(indicatorRow, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ))

        // Floating Vela Studio Sheet
        studioSheet = StudioSheet(
            context = this,
            prefs = prefs,
            onSettingsChanged = {
                applyTheme()
                smartCard.visibility = if (prefs.showSmartStrip) View.VISIBLE else View.GONE
            },
            onPickWallpaper = {
                startSafeIntent(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), getString(R.string.action_wallpaper)))
            },
            onAddWidget = ::startWidgetPickerFlow,
            onOpenHidden = {
                showHiddenMode = true
                styleHiddenChip()
                renderClusters()
                pager.snapToPage(2, animated = true)
            },
            onDefaultHome = { startSafeIntent(Intent(Settings.ACTION_HOME_SETTINGS)) },
            onOpenSystemSettings = { startSafeIntent(Intent(Settings.ACTION_SETTINGS)) },
            onVisibilityChanged = { visible ->
                pager.setLocked(visible)
                VelaBlurHelper.setBlur(pager, if (visible) dp(18f).toFloat() else 0f, prefs.enableBlur)
            }
        )
        rootFrame.addView(studioSheet, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    // ─── SPACE 1: LIVING BENTO HOME (NO DOCK, NO DRAWER) ─────────────────────────
    private fun buildHomePage(): LinearLayout {
        val compact = resources.displayMetrics.heightPixels < dp(760f)

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnLongClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                studioSheet.open(lastSnapshot?.velaRamMb ?: 14L)
                true
            }

            // Header: Sculpted WP8.1 Clock + tiny Studio orb
            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            val clockCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { startSafeIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
            }
            clockText = TextClock(context).apply {
                format12Hour = "h:mm"
                format24Hour = "HH:mm"
                typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 48f else 58f)
                letterSpacing = -0.04f
                includeFontPadding = false
                setTextColor(Color.WHITE)
                setShadowLayer(dp(10f).toFloat(), 0f, dp(2f).toFloat(), Color.argb(95, 0, 0, 0))
            }
            dateText = TextClock(context).apply {
                format12Hour = "EEEE, d MMMM"
                format24Hour = "EEEE, d MMMM"
                isAllCaps = true
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                letterSpacing = 0.09f
                setTextColor(Color.argb(215, 255, 255, 255))
                setShadowLayer(dp(6f).toFloat(), 0f, dp(1f).toFloat(), Color.argb(115, 0, 0, 0))
            }
            val ctxRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5f) }
            }
            alarmIcon = ImageView(context).apply {
                setImageResource(R.drawable.ic_alarm)
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(dp(13f), dp(13f)).apply { marginEnd = dp(5f) }
            }
            contextLine = TextView(context).apply {
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            ctxRow.addView(alarmIcon)
            ctxRow.addView(contextLine)
            clockCol.addView(clockText)
            clockCol.addView(dateText)
            clockCol.addView(ctxRow)

            studioOrb = ImageView(context).apply {
                setImageResource(R.drawable.ic_studio)
                setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    studioSheet.open(lastSnapshot?.velaRamMb ?: 14L)
                }
            }
            topRow.addView(clockCol)
            topRow.addView(studioOrb, LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { topMargin = dp(6f) })
            addView(topRow)

            // Breathing wallpaper space ABOVE the bento cards
            addView(View(context), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

            // Bento 1: Calm Live Status Card (tap -> Widget Alanı)
            smartCard = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16f), dp(12f), dp(14f), dp(12f))
                visibility = if (prefs.showSmartStrip) View.VISIBLE else View.GONE
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10f) }
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    pager.snapToPage(0, animated = true)
                }
            }
            val smartTextCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            smartTitle = TextView(context).apply {
                textSize = 15f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.WHITE)
            }
            smartSubtitle = TextView(context).apply {
                textSize = 11.5f
                setTextColor(Color.argb(195, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2f) }
            }
            smartTextCol.addView(smartTitle)
            smartTextCol.addView(smartSubtitle)
            smartBatteryRing = RingGaugeView(context).apply { setStrokeDp(3.2f) }
            smartCard.addView(smartTextCol)
            smartCard.addView(smartBatteryRing, LinearLayout.LayoutParams(dp(42f), dp(42f)))
            addView(smartCard)

            // Bento 2: Real In-Place Quick Controls (Fener, Wi-Fi floating panel, Volume floating panel, BT)
            quickRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10f) }
            }
            val (tTile, tIv, tTv) = buildQuickTile(R.drawable.ic_torch, getString(R.string.quick_torch)) { toggleTorch() }
            torchTile = tTile; torchIcon = tIv; torchLabel = tTv
            val (wTile, _, _) = buildQuickTile(R.drawable.ic_wifi, getString(R.string.quick_wifi)) { openWifiPanel() }
            wifiTile = wTile
            val (sTile, _, _) = buildQuickTile(R.drawable.ic_sound, getString(R.string.quick_sound)) { openVolumePanel() }
            soundTile = sTile
            val (bTile, _, _) = buildQuickTile(R.drawable.ic_bluetooth, getString(R.string.quick_bt)) {
                startSafeIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
            btTile = bTile

            quickRow.addView(torchTile, tileLp(true))
            quickRow.addView(wifiTile, tileLp(true))
            quickRow.addView(soundTile, tileLp(true))
            quickRow.addView(btTile, tileLp(false))
            addView(quickRow)

            // Bento 3: Crisp 2x3 Frosted App Cards (NO dock bar, zero icon distortion!)
            bentoGrid = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            addView(bentoGrid)
        }
    }

    private fun tileLp(endGap: Boolean) = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { if (endGap) marginEnd = dp(8f) }

    private fun buildQuickTile(iconRes: Int, label: String, onClick: () -> Unit): Triple<LinearLayout, ImageView, TextView> {
        val iv = ImageView(this).apply { setImageResource(iconRes) }
        val tv = TextView(this).apply {
            text = label
            textSize = 10.5f
            maxLines = 1
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.argb(230, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4f) }
        }
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6f), dp(11f), dp(6f), dp(10f))
            addView(iv, LinearLayout.LayoutParams(dp(20f), dp(20f)))
            addView(tv)
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
        }
        return Triple(tile, iv, tv)
    }

    // ─── SPACE 0: WIDGET ALANI (SWIPE RIGHT) ─────────────────────────────────────
    private fun buildWidgetsPage(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4f), 0, dp(12f))
        }
        val title = TextView(context).apply {
            text = getString(R.string.widgets_title)
            textSize = 24f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        addWidgetBtn = TextView(context).apply {
            text = getString(R.string.add_widget)
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                startWidgetPickerFlow()
            }
        }
        header.addView(title)
        header.addView(addWidgetBtn)
        addView(header)

        val scroll = ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(28f))
        }

        telemetryCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(16f), dp(16f), dp(12f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12f) }
        }
        val ringsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        ringsRow.addView(buildGaugeCol(getString(R.string.ram_label)) { r, c -> ramRing = r; ramCaption = c },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        ringsRow.addView(buildGaugeCol(getString(R.string.storage_label)) { r, c -> storageRing = r; storageCaption = c },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        ringsRow.addView(buildGaugeCol(getString(R.string.battery_label)) { r, c -> batteryRing = r; batteryCaption = c },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        telemetryCard.addView(ringsRow)

        velaFootprintText = TextView(context).apply {
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.argb(170, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10f) }
        }
        telemetryCard.addView(velaFootprintText)
        inner.addView(telemetryCard)

        widgetStack = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(widgetStack)

        scroll.addView(inner)
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun buildGaugeCol(title: String, bind: (RingGaugeView, TextView) -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val ring = RingGaugeView(context).apply { setStrokeDp(4.2f) }
            addView(ring, LinearLayout.LayoutParams(dp(62f), dp(62f)))
            addView(TextView(context).apply {
                text = title
                textSize = 11f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5f) }
            })
            val cap = TextView(context).apply {
                textSize = 10f
                setTextColor(Color.argb(175, 255, 255, 255))
            }
            addView(cap)
            bind(ring, cap)
        }

    // ─── SPACE 2: ÇALIŞMA ALANI / KÜMELER (SWIPE LEFT, NOT A DRAWER) ────────────
    private fun buildClustersPage(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4f), 0, dp(10f))
        }
        clustersTitle = TextView(context).apply {
            text = getString(R.string.clusters_title)
            textSize = 24f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        hiddenToggleChip = TextView(context).apply {
            text = "Gizli"
            textSize = 11.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                showHiddenMode = !showHiddenMode
                styleHiddenChip()
                renderClusters()
            }
        }
        header.addView(clustersTitle)
        header.addView(hiddenToggleChip)
        addView(header)

        clusterSearchInput = EditText(context).apply {
            hint = getString(R.string.search_hint)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.argb(150, 255, 255, 255))
            textSize = 14f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44f)
            ).apply { bottomMargin = dp(10f) }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = renderClusters()
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        addView(clusterSearchInput)

        calcCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
            setOnClickListener {
                val res = lastCalcResult ?: return@setOnClickListener
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Vela", res))
                Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
            }
        }
        calcValueText = TextView(context).apply {
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        calcCard.addView(calcValueText)
        calcCard.addView(TextView(context).apply {
            text = "KOPYALA"
            textSize = 10f
            setTextColor(Color.argb(190, 255, 255, 255))
        })
        addView(calcCard)

        val scroll = ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        clustersContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(32f))
        }
        scroll.addView(clustersContainer)
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottom = maxOf(bars.bottom, ime.bottom)

            widgetsPage.setPadding(dp(18f), bars.top + dp(12f), dp(18f), bars.bottom + dp(28f))
            homePage.setPadding(dp(20f), bars.top + dp(16f), dp(20f), bars.bottom + dp(40f))
            clustersPage.setPadding(dp(18f), bars.top + dp(12f), dp(18f), bottom + dp(28f))

            (indicatorRow.layoutParams as FrameLayout.LayoutParams).bottomMargin = bars.bottom + dp(8f)
            indicatorRow.requestLayout()

            studioSheet.setInsets(bars.top, bars.bottom)
            insets
        }
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    studioSheet.isShowing() -> studioSheet.close()
                    pager.getCurrentPage() != 1 -> pager.snapToPage(1, animated = true)
                }
            }
        })
    }

    private fun applyTheme() {
        palette = ThemeEngine.resolve(this, prefs.accentMode)
        rootFrame.background = GlassDrawableFactory.scrim(palette.scrimTop, palette.scrimBottom)

        studioOrb.background = GlassDrawableFactory.rippleCard(this, palette.glassFill, palette.glassStroke, palette.accent, 19f)
        smartCard.background = GlassDrawableFactory.rippleCard(this, palette.glassFill, palette.glassStroke, palette.accent, 22f)
        smartBatteryRing.setAccentColor(palette.accent)
        contextLine.setTextColor(palette.accent)
        alarmIcon.setColorFilter(palette.accent)

        styleTorchTile()
        wifiTile.background = GlassDrawableFactory.rippleCard(this, palette.glassFill, palette.glassStroke, palette.accent, 18f)
        soundTile.background = GlassDrawableFactory.rippleCard(this, palette.glassFill, palette.glassStroke, palette.accent, 18f)
        btTile.background = GlassDrawableFactory.rippleCard(this, palette.glassFill, palette.glassStroke, palette.accent, 18f)

        addWidgetBtn.background = GlassDrawableFactory.rippleCard(this, palette.accentSoft, palette.accent, palette.accent, 18f, 1.1f)
        telemetryCard.background = GlassDrawableFactory.card(this, palette.glassFill, palette.glassStroke, 22f)
        ramRing.setAccentColor(palette.accent)
        storageRing.setAccentColor(Color.parseColor("#B79CFF"))
        batteryRing.setAccentColor(Color.parseColor("#6CE0B3"))

        clusterSearchInput.background = GlassDrawableFactory.card(this, palette.glassFill, palette.glassStroke, 22f)
        calcCard.background = GlassDrawableFactory.card(this, palette.accentSoft, palette.accent, 16f, 1.1f)
        styleHiddenChip()

        studioSheet.setPalette(palette)
        updateIndicators(pager.getCurrentPage().toFloat())
        renderBentoGrid()
        renderClusters()
        renderWidgetsReload()
    }

    private fun styleHiddenChip() {
        hiddenToggleChip.setTextColor(if (showHiddenMode) Color.rgb(10, 14, 22) else palette.textSecondary)
        hiddenToggleChip.background = GlassDrawableFactory.card(
            this,
            if (showHiddenMode) palette.accent else palette.glassFill,
            if (showHiddenMode) Color.TRANSPARENT else palette.glassStroke,
            14f
        )
    }

    private fun styleTorchTile() {
        torchTile.background = GlassDrawableFactory.rippleCard(
            this,
            if (torchEnabled) palette.accent else palette.glassFill,
            if (torchEnabled) Color.TRANSPARENT else palette.glassStroke,
            palette.accent,
            18f
        )
        val tint = if (torchEnabled) Color.rgb(10, 14, 22) else Color.WHITE
        torchIcon.setColorFilter(tint)
        torchLabel.setTextColor(tint)
    }

    private fun updateIndicators(pos: Float) {
        for (i in 0..2) {
            val dot = dots[i] ?: continue
            val closeness = (1f - kotlin.math.abs(pos - i)).coerceIn(0f, 1f)
            val w = dp(6f + closeness * 14f)
            dot.layoutParams = (dot.layoutParams as LinearLayout.LayoutParams).apply { width = w }
            dot.background = GradientDrawable().apply {
                cornerRadius = dp(3f).toFloat()
                setColor(
                    if (closeness > 0.55f) palette.accent
                    else Color.argb((80 + closeness * 120).toInt(), 255, 255, 255)
                )
            }
        }
    }

    private fun refreshApps() {
        lifecycleScope.launch {
            val iconPx = dp(48f)
            val loaded = repository.loadAllApps(iconPx, resources.displayMetrics.densityDpi)
            allApps = loaded
            renderBentoGrid()
            renderClusters()
            refreshTelemetry()
        }
    }

    private fun renderBentoGrid() {
        bentoGrid.removeAllViews()
        val chosen = if (prefs.focalKeys.isEmpty()) {
            allApps.filter { !it.isHidden }.take(6)
        } else {
            prefs.focalKeys.mapNotNull { key -> allApps.firstOrNull { it.componentKey == key && !it.isHidden } }.take(6)
        }
        if (chosen.isEmpty()) return

        // Balanced 2 rows x 3 glass Bento tiles (clean squircle icon + whisper label)
        val rows = chosen.chunked(3)
        rows.forEachIndexed { rowIdx, rowApps ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (rowIdx < rows.lastIndex) bottomMargin = dp(8f) }
            }
            for (c in 0 until 3) {
                val app = rowApps.getOrNull(c)
                if (app == null) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply {
                        if (c < 2) marginEnd = dp(8f)
                    })
                    continue
                }
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(8f), dp(12f), dp(8f), dp(10f))
                    background = GlassDrawableFactory.rippleCard(
                        context, palette.glassFill, palette.glassStroke, palette.accent, 20f
                    )
                    setOnClickListener { v ->
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        launchApp(app)
                    }
                    setOnLongClickListener { v ->
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        showAppMenu(v, app)
                        true
                    }
                }
                val iconView = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    bindIcon(this, app, dp(42f))
                }
                val labelView = TextView(this).apply {
                    text = app.label
                    textSize = 11f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    setTextColor(Color.argb(235, 255, 255, 255))
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(6f) }
                }
                tile.addView(iconView, LinearLayout.LayoutParams(dp(42f), dp(42f)))
                tile.addView(labelView)
                row.addView(tile, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (c < 2) marginEnd = dp(8f)
                })
            }
            bentoGrid.addView(row)
        }
    }

    private fun renderClusters() {
        clustersContainer.removeAllViews()
        val rawQuery = clusterSearchInput.text?.toString().orEmpty()
        val calc = TurkishIndex.evaluateMath(rawQuery)
        lastCalcResult = calc
        if (calc != null) {
            calcCard.visibility = View.VISIBLE
            calcValueText.text = "= $calc"
        } else {
            calcCard.visibility = View.GONE
        }

        val query = TurkishIndex.fold(rawQuery.trim())

        if (showHiddenMode) {
            val hidden = allApps.filter { it.isHidden && (query.isEmpty() || TurkishIndex.matchScore(query, it.foldedLabel) > 0) }
            addClusterCard("Gizli Uygulamalar (${hidden.size})", hidden)
            return
        }

        if (query.isNotEmpty()) {
            val matches = allApps.filter { !it.isHidden }
                .mapNotNull { app ->
                    val score = TurkishIndex.matchScore(query, app.foldedLabel)
                    if (score > 0) app to score else null
                }
                .sortedWith(compareByDescending<Pair<AppInfo, Int>> { it.second }.thenBy { it.first.foldedLabel })
                .map { it.first }
            addClusterCard("Arama Sonuçları (${matches.size})", matches)
            return
        }

        val groups = AppClusters.group(allApps)
        for ((cluster, items) in groups) {
            addClusterCard(cluster.title, items)
        }
    }

    private fun addClusterCard(title: String, apps: List<AppInfo>) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = GlassDrawableFactory.card(context, palette.glassFill, palette.glassStroke, 22f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10f) }
        }
        card.addView(TextView(this).apply {
            text = title.uppercase()
            textSize = 10.5f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.accent)
            setPadding(dp(4f), 0, 0, dp(8f))
        })

        if (apps.isEmpty()) {
            card.addView(TextView(this).apply {
                text = getString(R.string.no_results)
                textSize = 12.5f
                setTextColor(palette.textTertiary)
                setPadding(dp(4f), dp(4f), 0, dp(4f))
            })
            clustersContainer.addView(card)
            return
        }

        val rows = apps.chunked(4)
        rows.forEachIndexed { rIdx, rowItems ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (rIdx < rows.lastIndex) bottomMargin = dp(8f) }
            }
            for (c in 0 until 4) {
                val app = rowItems.getOrNull(c)
                if (app == null) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
                    continue
                }
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4f), dp(6f), dp(4f), dp(4f))
                    setOnClickListener { v ->
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        launchApp(app)
                    }
                    setOnLongClickListener { v ->
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        showAppMenu(v, app)
                        true
                    }
                }
                val iv = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    bindIcon(this, app, dp(42f))
                }
                val tv = TextView(this).apply {
                    text = app.label
                    textSize = 10f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.CENTER
                    setTextColor(Color.argb(230, 255, 255, 255))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(4f) }
                }
                cell.addView(iv, LinearLayout.LayoutParams(dp(42f), dp(42f)))
                cell.addView(tv)
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            card.addView(row)
        }
        clustersContainer.addView(card)
    }

    private fun bindIcon(imageView: ImageView, app: AppInfo, sizePx: Int) {
        imageView.tag = app.componentKey
        val cached = IconCache.get(app.componentKey)
        if (cached != null && !cached.isRecycled) {
            imageView.setImageBitmap(cached)
        } else {
            imageView.setImageDrawable(null)
            lifecycleScope.launch(Dispatchers.Default) {
                val bmp = IconCache.loadSync(launcherApps, app, resources.displayMetrics.densityDpi, sizePx)
                withContext(Dispatchers.Main) {
                    if (bmp != null && imageView.tag == app.componentKey) {
                        imageView.setImageBitmap(bmp)
                    }
                }
            }
        }
    }

    // ─── REAL IN-PLACE HARDWARE CONTROLS ─────────────────────────────────────────
    private fun resolveTorchCamera() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            torchCameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
        }
    }

    private fun toggleTorch() {
        val camId = torchCameraId ?: run {
            Toast.makeText(this, "Fener bulunamadı", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val next = !torchEnabled
            cm.setTorchMode(camId, next)
            torchEnabled = next
            styleTorchTile()
        } catch (_: Exception) {
            Toast.makeText(this, "Fener açılamadı", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openWifiPanel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startSafeIntent(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
        } else {
            startSafeIntent(Intent(Settings.ACTION_WIFI_SETTINGS))
        }
    }

    private fun openVolumePanel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startSafeIntent(Intent(Settings.Panel.ACTION_VOLUME))
        } else {
            startSafeIntent(Intent(Settings.ACTION_SOUND_SETTINGS))
        }
    }

    // ─── WIDGET BINDING FLOW (FIXED FOR ONE UI / MIUI) ──────────────────────────
    private fun startWidgetPickerFlow() {
        widgetHostManager.showInAppPicker { info ->
            val id = widgetHostManager.allocateId()
            pendingWidgetId = id
            pendingWidgetInfo = info
            if (widgetHostManager.bindIfAllowed(id, info)) {
                continueWidgetConfigOrFinish(id, info)
            } else {
                val bindIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                }
                try {
                    bindWidgetLauncher.launch(bindIntent)
                } catch (_: Exception) {
                    widgetHostManager.deleteId(id)
                    clearPendingWidget()
                    Toast.makeText(this, "Widget izni verilemedi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun continueWidgetConfigOrFinish(id: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            val cfg = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                component = info.configure
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            }
            try {
                configureWidgetLauncher.launch(cfg)
                return
            } catch (_: Exception) {
            }
        }
        finalizeWidget(id)
    }

    private fun finalizeWidget(id: Int) {
        widgetHostManager.addWidget(id)
        clearPendingWidget()
        pager.snapToPage(0, animated = true)
        renderWidgetsReload()
    }

    private fun clearPendingWidget() {
        pendingWidgetId = -1
        pendingWidgetInfo = null
    }

    private fun renderWidgetsReload() {
        widgetHostManager.renderWidgets(widgetStack, palette) { renderWidgetsReload() }
    }

    // ─── TELEMETRY & APP ACTIONS ─────────────────────────────────────────────────
    private fun refreshTelemetry() {
        lifecycleScope.launch(Dispatchers.Default) {
            val snap = TelemetryReader.read(this@MainActivity)
            withContext(Dispatchers.Main) {
                lastSnapshot = snap
                val temp = String.format(Locale("tr", "TR"), "%.0f°C", snap.batteryTempC)
                val status = if (snap.isCharging) "${getString(R.string.charging_label)} · %${snap.batteryPct}" else "Pil %${snap.batteryPct} · $temp"

                if (snap.nextAlarmLabel != null) {
                    alarmIcon.visibility = View.VISIBLE
                    contextLine.text = snap.nextAlarmLabel
                } else {
                    alarmIcon.visibility = View.GONE
                    contextLine.text = status
                }

                smartTitle.text = snap.greeting
                val count = allApps.count { !it.isHidden }
                smartSubtitle.text = if (count > 0) "$status  ·  $count uygulama" else status
                smartBatteryRing.setValue(snap.batteryFraction, "${snap.batteryPct}", true)

                ramRing.setValue(snap.ramFraction, "${(snap.ramFraction * 100).toInt()}%", true)
                ramCaption.text = String.format(Locale("tr", "TR"), "%.1f / %.0f GB", snap.usedRamMb / 1024f, snap.totalRamMb / 1024f)
                storageRing.setValue(snap.storageFraction, "${(snap.storageFraction * 100).toInt()}%", true)
                storageCaption.text = String.format(Locale("tr", "TR"), "%.0f / %.0f GB", snap.usedStorageGb, snap.totalStorageGb)
                batteryRing.setValue(snap.batteryFraction, "${snap.batteryPct}%", true)
                batteryCaption.text = if (snap.isCharging) "${getString(R.string.charging_label)} · $temp" else temp
                velaFootprintText.text = "Vela bellek: ~${snap.velaRamMb} MB  ·  %100 çevrimdışı"
            }
        }
    }

    private fun launchApp(app: AppInfo) {
        try {
            launcherApps.startMainActivity(app.toComponentName(), Process.myUserHandle(), null, null)
        } catch (_: Exception) {
        }
    }

    private fun showAppMenu(anchor: View, app: AppInfo) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, if (app.isFocal) R.string.unpin_focal else R.string.pin_focal)
        menu.menu.add(0, 2, 1, if (app.isHidden) R.string.unhide_app else R.string.hide_app)
        menu.menu.add(0, 3, 2, R.string.app_info)
        menu.menu.add(0, 4, 3, R.string.uninstall)
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    val list = prefs.focalKeys.toMutableList()
                    if (list.contains(app.componentKey)) list.remove(app.componentKey)
                    else { if (list.size >= 6) list.removeAt(0); list.add(app.componentKey) }
                    prefs.focalKeys = list
                    refreshApps()
                }
                2 -> {
                    val hidden = prefs.hiddenKeys.toMutableSet()
                    if (hidden.contains(app.componentKey)) hidden.remove(app.componentKey) else hidden.add(app.componentKey)
                    prefs.hiddenKeys = hidden
                    refreshApps()
                }
                3 -> startSafeIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", app.packageName, null)
                })
                4 -> startSafeIntent(Intent(Intent.ACTION_DELETE).apply {
                    data = Uri.fromParts("package", app.packageName, null)
                })
            }
            true
        }
        menu.show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(clusterSearchInput.windowToken, 0)
        clusterSearchInput.clearFocus()
    }

    private fun startSafeIntent(intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun expandNotificationShade() {
        try {
            val svc = getSystemService("statusbar") ?: return
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(svc)
        } catch (_: Exception) {
        }
    }
}
