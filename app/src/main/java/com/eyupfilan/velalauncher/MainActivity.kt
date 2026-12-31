package com.eyupfilan.velalauncher

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.AlarmClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.eyupfilan.velalauncher.data.AppInfo
import com.eyupfilan.velalauncher.data.AppRepository
import com.eyupfilan.velalauncher.data.IconCache
import com.eyupfilan.velalauncher.data.SystemSnapshot
import com.eyupfilan.velalauncher.data.TelemetryReader
import com.eyupfilan.velalauncher.data.VelaPrefs
import com.eyupfilan.velalauncher.ui.EdgeArcView
import com.eyupfilan.velalauncher.ui.FocalArcLayout
import com.eyupfilan.velalauncher.ui.GlassDrawableFactory
import com.eyupfilan.velalauncher.ui.HorizontalCanvas
import com.eyupfilan.velalauncher.ui.RingGaugeView
import com.eyupfilan.velalauncher.ui.SpotlightOverlay
import com.eyupfilan.velalauncher.ui.StudioSheet
import com.eyupfilan.velalauncher.ui.ThemeEngine
import com.eyupfilan.velalauncher.ui.VelaBlurHelper
import com.eyupfilan.velalauncher.ui.VelaPalette
import com.eyupfilan.velalauncher.ui.WidgetHostManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: VelaPrefs
    private lateinit var launcherApps: LauncherApps
    private lateinit var repository: AppRepository
    private lateinit var widgetHostManager: WidgetHostManager
    private lateinit var palette: VelaPalette

    // Root surfaces
    private lateinit var rootFrame: FrameLayout
    private lateinit var canvasHost: HorizontalCanvas
    private lateinit var edgeArcView: EdgeArcView
    private lateinit var spotlightOverlay: SpotlightOverlay
    private lateinit var studioSheet: StudioSheet

    // Home views
    private lateinit var homePage: LinearLayout
    private lateinit var clockText: TextClock
    private lateinit var dateText: TextClock
    private lateinit var contextLine: TextView
    private lateinit var alarmIcon: ImageView
    private lateinit var searchOrb: ImageView
    private lateinit var studioOrb: ImageView
    private lateinit var smartStrip: LinearLayout
    private lateinit var smartTitle: TextView
    private lateinit var smartSubtitle: TextView
    private lateinit var smartBatteryRing: RingGaugeView
    private lateinit var focalArc: FocalArcLayout
    private lateinit var dotModules: View
    private lateinit var dotHome: View

    // Modules views
    private lateinit var modulesPage: LinearLayout
    private lateinit var modulesTitle: TextView
    private lateinit var addWidgetBtn: TextView
    private lateinit var telemetryCard: LinearLayout
    private lateinit var ramRing: RingGaugeView
    private lateinit var ramCaption: TextView
    private lateinit var storageRing: RingGaugeView
    private lateinit var storageCaption: TextView
    private lateinit var batteryRing: RingGaugeView
    private lateinit var batteryCaption: TextView
    private lateinit var velaFootprintText: TextView
    private lateinit var quickControlsRow: LinearLayout
    private lateinit var widgetStack: LinearLayout

    // State
    private var allApps: List<AppInfo> = emptyList()
    private var topInset = 0
    private var bottomInset = 0
    private var pendingWidgetId = -1
    private var lastSnapshot: SystemSnapshot? = null
    private var activeEdgeBlur = 0f
    private var overlayBlurActive = false

    private val density get() = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()

    private val mainHandler = Handler(Looper.getMainLooper())

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshTelemetry()
        }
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
            if ((which and android.app.WallpaperManager.FLAG_SYSTEM) != 0) {
                applyTheme()
            }
        }
    } else null

    private val pickWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && id >= 0) {
            val info: AppWidgetProviderInfo? = widgetHostManager.appWidgetManager.getAppWidgetInfo(id)
            if (info?.configure != null) {
                val cfgIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                    component = info.configure
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                }
                try {
                    configureWidgetLauncher.launch(cfgIntent)
                    return@registerForActivityResult
                } catch (_: Exception) {
                }
            }
            finalizeAddedWidget(id)
        } else if (id >= 0) {
            widgetHostManager.deleteId(id)
            pendingWidgetId = -1
        }
    }

    private val configureWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && id >= 0) {
            finalizeAddedWidget(id)
        } else if (id >= 0) {
            widgetHostManager.deleteId(id)
            pendingWidgetId = -1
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
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
        }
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
            } catch (_: Exception) {
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (spotlightOverlay.isShowing()) spotlightOverlay.close(hideImmediately = true)
        if (studioSheet.isShowing()) studioSheet.close()
        if (canvasHost.getCurrentPage() != 1) canvasHost.snapToPage(1, animated = true)
    }

    private fun buildHierarchy() {
        rootFrame = FrameLayout(this).apply {
            clipChildren = false
        }

        // 1. Horizontal Living Canvas (Page 0: Modules & Widgets, Page 1: Breathing Home)
        modulesPage = buildModulesPage()
        homePage = buildHomePage()

        canvasHost = HorizontalCanvas(
            context = this,
            onProgressChanged = { progress ->
                updatePageIndicators(progress)
                if (progress < 0.15f) refreshTelemetry()
            },
            onVerticalGesture = { deltaY, velocityY ->
                if (deltaY < -dp(56f) && velocityY < -480f) {
                    spotlightOverlay.open(SpotlightOverlay.FilterMode.ALL)
                } else if (deltaY > dp(64f) && velocityY > 480f) {
                    expandNotificationShade()
                }
            }
        )
        canvasHost.addView(modulesPage)
        canvasHost.addView(homePage)
        rootFrame.addView(canvasHost, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // 2. Signature Edge Arc Kinetic Wheel overlay
        edgeArcView = EdgeArcView(
            context = this,
            onAppLaunch = ::launchApp,
            onProgressChanged = { p ->
                activeEdgeBlur = p
                updateBlur()
            },
            onRequestIcon = { app, iconPx ->
                val cached = IconCache.get(app.componentKey)
                if (cached == null) {
                    lifecycleScope.launch(Dispatchers.Default) {
                        IconCache.loadSync(launcherApps, app, resources.displayMetrics.densityDpi, iconPx)
                        withContext(Dispatchers.Main) { edgeArcView.invalidate() }
                    }
                }
                cached
            }
        )
        edgeArcView.setLeftSide(prefs.isEdgeLeft)
        rootFrame.addView(edgeArcView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // 3. Spotlight Command Palette
        spotlightOverlay = SpotlightOverlay(
            context = this,
            onAppClick = ::launchApp,
            onAppLongClick = ::showAppMenu,
            onLoadIcon = ::loadIconAsync,
            onVisibilityChanged = { visible ->
                overlayBlurActive = visible || studioSheet.isShowing()
                canvasHost.setLocked(overlayBlurActive)
                edgeArcView.visibility = if (overlayBlurActive) View.INVISIBLE else View.VISIBLE
                updateBlur()
            }
        )
        rootFrame.addView(spotlightOverlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        // 4. Floating Vela Studio Sheet
        studioSheet = StudioSheet(
            context = this,
            prefs = prefs,
            onSettingsChanged = {
                applyTheme()
                renderFocalApps()
                edgeArcView.setLeftSide(prefs.isEdgeLeft)
                smartStrip.visibility = if (prefs.showSmartStrip) View.VISIBLE else View.GONE
            },
            onPickWallpaper = ::openWallpaperPicker,
            onAddWidget = ::startAddWidgetFlow,
            onOpenHidden = { spotlightOverlay.open(SpotlightOverlay.FilterMode.HIDDEN) },
            onDefaultHome = ::openDefaultHomeSettings,
            onOpenSystemSettings = { startSafeIntent(Intent(Settings.ACTION_SETTINGS)) },
            onVisibilityChanged = { visible ->
                overlayBlurActive = visible || spotlightOverlay.isShowing()
                canvasHost.setLocked(overlayBlurActive)
                edgeArcView.visibility = if (overlayBlurActive) View.INVISIBLE else View.VISIBLE
                updateBlur()
            }
        )
        rootFrame.addView(studioSheet, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
    }

    private fun buildHomePage(): LinearLayout {
        val screenH = resources.displayMetrics.heightPixels
        val compact = screenH < dp(740f)

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false

            // Long-press empty wallpaper to summon Vela Studio
            setOnLongClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                studioSheet.open(lastSnapshot?.velaRamMb ?: 12L)
                true
            }

            // Top Zone: WP8.1 sculpted clock + subtle utility orbs
            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }

            val clockColumn = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { openClockApp() }
            }

            clockText = TextClock(context).apply {
                format12Hour = "h:mm"
                format24Hour = "HH:mm"
                typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 48f else 60f)
                letterSpacing = -0.04f
                includeFontPadding = false
                setTextColor(Color.WHITE)
                setShadowLayer(dp(10f).toFloat(), 0f, dp(2f).toFloat(), Color.argb(90, 0, 0, 0))
            }
            dateText = TextClock(context).apply {
                format12Hour = "EEEE, d MMMM"
                format24Hour = "EEEE, d MMMM"
                isAllCaps = true
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 10.5f else 11.5f)
                letterSpacing = 0.09f
                setTextColor(Color.argb(215, 255, 255, 255))
                setShadowLayer(dp(6f).toFloat(), 0f, dp(1f).toFloat(), Color.argb(110, 0, 0, 0))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2f) }
            }

            val contextRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6f) }
            }
            alarmIcon = ImageView(context).apply {
                setImageResource(R.drawable.ic_alarm)
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(dp(13f), dp(13f)).apply {
                    marginEnd = dp(5f)
                }
            }
            contextLine = TextView(context).apply {
                textSize = 11.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.argb(210, 255, 255, 255))
                setShadowLayer(dp(6f).toFloat(), 0f, dp(1f).toFloat(), Color.argb(110, 0, 0, 0))
            }
            contextRow.addView(alarmIcon)
            contextRow.addView(contextLine)

            clockColumn.addView(clockText)
            clockColumn.addView(dateText)
            clockColumn.addView(contextRow)

            // Subtle corner glass orbs
            val orbColumn = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8f), 0, 0)
            }
            searchOrb = ImageView(context).apply {
                setImageResource(R.drawable.ic_search)
                setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    spotlightOverlay.open(SpotlightOverlay.FilterMode.ALL)
                }
            }
            studioOrb = ImageView(context).apply {
                setImageResource(R.drawable.ic_studio)
                setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    studioSheet.open(lastSnapshot?.velaRamMb ?: 12L)
                }
            }
            orbColumn.addView(searchOrb, LinearLayout.LayoutParams(dp(38f), dp(38f)).apply {
                marginEnd = dp(8f)
            })
            orbColumn.addView(studioOrb, LinearLayout.LayoutParams(dp(38f), dp(38f)))

            topRow.addView(clockColumn)
            topRow.addView(orbColumn)
            addView(topRow)

            // Compact Fuchsia-inspired Smart Living Strip (single calm card, toggleable off)
            smartStrip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16f), dp(12f), dp(14f), dp(12f))
                visibility = if (prefs.showSmartStrip) View.VISIBLE else View.GONE
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(if (compact) 14f else 20f) }
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    canvasHost.snapToPage(0, animated = true)
                }
            }
            val smartTextCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            smartTitle = TextView(context).apply {
                textSize = 14.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(Color.WHITE)
            }
            smartSubtitle = TextView(context).apply {
                textSize = 11.5f
                setTextColor(Color.argb(190, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(2f) }
            }
            smartTextCol.addView(smartTitle)
            smartTextCol.addView(smartSubtitle)

            smartBatteryRing = RingGaugeView(context).apply {
                setStrokeDp(3.2f)
            }
            smartStrip.addView(smartTextCol)
            smartStrip.addView(smartBatteryRing, LinearLayout.LayoutParams(dp(42f), dp(42f)))
            addView(smartStrip)

            // Pure breathing wallpaper canvas (Android One minimalism!)
            addView(View(context), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))

            // Bottom Ergonomic Floating Focal Arc (NO dock box, NO wall of text!)
            focalArc = FocalArcLayout(
                context = context,
                onAppClick = ::launchApp,
                onAppLongClick = ::showAppMenu
            )
            addView(focalArc, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8f)
            })

            // Whisper-quiet page indicator (Modules <- -> Home)
            val indicatorRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(4f), 0, dp(2f))
                setOnClickListener {
                    val next = if (canvasHost.getCurrentPage() == 1) 0 else 1
                    canvasHost.snapToPage(next, animated = true)
                }
            }
            dotModules = View(context)
            dotHome = View(context)
            indicatorRow.addView(dotModules, LinearLayout.LayoutParams(dp(6f), dp(4f)).apply {
                marginEnd = dp(5f)
            })
            indicatorRow.addView(dotHome, LinearLayout.LayoutParams(dp(18f), dp(4f)))
            addView(indicatorRow)
        }
    }

    private fun buildModulesPage(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL

            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8f), 0, dp(14f))
            }
            modulesTitle = TextView(context).apply {
                text = getString(R.string.modules_title)
                textSize = 26f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                letterSpacing = -0.02f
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
                    startAddWidgetFlow()
                }
            }
            header.addView(modulesTitle)
            header.addView(addWidgetBtn)
            addView(header)

            val scroll = ScrollView(context).apply {
                overScrollMode = View.OVER_SCROLL_NEVER
                isVerticalScrollBarEnabled = false
            }
            val inner = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 0, 0, dp(24f))
            }

            // Live System Telemetry Card (RAM + Depolama + Pil + Vela footprint)
            telemetryCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16f), dp(16f), dp(16f), dp(14f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12f) }
            }

            val ringsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val ramCol = buildGaugeColumn(getString(R.string.ram_label)) { ring, cap ->
                ramRing = ring; ramCaption = cap
            }
            val storCol = buildGaugeColumn(getString(R.string.storage_label)) { ring, cap ->
                storageRing = ring; storageCaption = cap
            }
            val batCol = buildGaugeColumn(getString(R.string.battery_label)) { ring, cap ->
                batteryRing = ring; batteryCaption = cap
            }
            ringsRow.addView(ramCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            ringsRow.addView(storCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            ringsRow.addView(batCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            telemetryCard.addView(ringsRow)

            velaFootprintText = TextView(context).apply {
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.argb(165, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12f) }
            }
            telemetryCard.addView(velaFootprintText)
            inner.addView(telemetryCard)

            // Quick System Controls Row (4 crisp frosted buttons)
            quickControlsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14f) }
            }
            quickControlsRow.addView(buildQuickTile(R.drawable.ic_wifi, getString(R.string.quick_wifi)) {
                startSafeIntent(Intent(Settings.ACTION_WIFI_SETTINGS))
            }, quickTileLp(true))
            quickControlsRow.addView(buildQuickTile(R.drawable.ic_bluetooth, getString(R.string.quick_bt)) {
                startSafeIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }, quickTileLp(true))
            quickControlsRow.addView(buildQuickTile(R.drawable.ic_sound, getString(R.string.quick_sound)) {
                startSafeIntent(Intent(Settings.ACTION_SOUND_SETTINGS))
            }, quickTileLp(true))
            quickControlsRow.addView(buildQuickTile(R.drawable.ic_display, getString(R.string.quick_display)) {
                startSafeIntent(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            }, quickTileLp(false))
            inner.addView(quickControlsRow)

            // Real Android Widgets Stack
            widgetStack = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(widgetStack)

            scroll.addView(inner)
            addView(scroll, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ))
        }
    }

    private fun buildGaugeColumn(
        title: String,
        bind: (RingGaugeView, TextView) -> Unit
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL

        val ring = RingGaugeView(context).apply { setStrokeDp(4.2f) }
        addView(ring, LinearLayout.LayoutParams(dp(64f), dp(64f)))

        val t = TextView(context).apply {
            text = title
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6f) }
        }
        val cap = TextView(context).apply {
            textSize = 10f
            setTextColor(Color.argb(170, 255, 255, 255))
        }
        addView(t)
        addView(cap)
        bind(ring, cap)
    }

    private fun quickTileLp(endGap: Boolean) = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { if (endGap) marginEnd = dp(8f) }

    private fun buildQuickTile(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(6f), dp(12f), dp(6f), dp(11f))
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
            val iv = ImageView(context).apply {
                setImageResource(iconRes)
            }
            val tv = TextView(context).apply {
                text = label
                textSize = 10.5f
                maxLines = 1
                setTextColor(Color.argb(225, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5f) }
            }
            addView(iv, LinearLayout.LayoutParams(dp(20f), dp(20f)))
            addView(tv)
        }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            topInset = bars.top
            bottomInset = bars.bottom

            homePage.setPadding(dp(22f), topInset + dp(18f), dp(22f), bottomInset + dp(12f))
            modulesPage.setPadding(dp(20f), topInset + dp(14f), dp(20f), bottomInset + dp(8f))
            edgeArcView.setInsets(topInset, bottomInset)
            spotlightOverlay.setInsets(topInset, maxOf(bottomInset, ime.bottom))
            studioSheet.setInsets(topInset, bottomInset)
            insets
        }
    }

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    spotlightOverlay.isShowing() -> spotlightOverlay.close()
                    studioSheet.isShowing() -> studioSheet.close()
                    canvasHost.getCurrentPage() != 1 -> canvasHost.snapToPage(1, animated = true)
                }
            }
        })
    }

    private fun applyTheme() {
        palette = ThemeEngine.resolve(this, prefs.accentMode)
        rootFrame.background = GlassDrawableFactory.scrim(palette.scrimTop, palette.scrimBottom)

        searchOrb.background = GlassDrawableFactory.rippleCard(
            this, palette.glassFill, palette.glassStroke, palette.accent, 19f
        )
        studioOrb.background = GlassDrawableFactory.rippleCard(
            this, palette.glassFill, palette.glassStroke, palette.accent, 19f
        )
        smartStrip.background = GlassDrawableFactory.rippleCard(
            this, palette.glassFill, palette.glassStroke, palette.accent, 22f
        )
        smartBatteryRing.setAccentColor(palette.accent)
        contextLine.setTextColor(palette.accent)
        alarmIcon.setColorFilter(palette.accent)

        addWidgetBtn.background = GlassDrawableFactory.rippleCard(
            this, palette.accentSoft, palette.accent, palette.accent, 18f, 1.1f
        )
        telemetryCard.background = GlassDrawableFactory.card(
            this, palette.glassFill, palette.glassStroke, 24f
        )
        ramRing.setAccentColor(palette.accent)
        storageRing.setAccentColor(Color.parseColor("#B79CFF"))
        batteryRing.setAccentColor(Color.parseColor("#6CE0B3"))

        for (i in 0 until quickControlsRow.childCount) {
            quickControlsRow.getChildAt(i).background = GlassDrawableFactory.rippleCard(
                this, palette.glassFill, palette.glassStroke, palette.accent, 18f
            )
        }

        edgeArcView.setPalette(palette)
        spotlightOverlay.setPalette(palette)
        studioSheet.setPalette(palette)
        updatePageIndicators(canvasHost.getCurrentPage().toFloat())
        renderWidgetsReload()
    }

    private fun updatePageIndicators(progress: Float) {
        val homeAlpha = (0.35f + progress * 0.65f)
        val modAlpha = (0.35f + (1f - progress) * 0.65f)

        val modW = dp(6f + (1f - progress) * 14f)
        val homeW = dp(6f + progress * 14f)

        dotModules.layoutParams = (dotModules.layoutParams as LinearLayout.LayoutParams).apply { width = modW }
        dotHome.layoutParams = (dotHome.layoutParams as LinearLayout.LayoutParams).apply { width = homeW }

        dotModules.background = GradientDrawable().apply {
            cornerRadius = dp(3f).toFloat()
            setColor(if (progress < 0.5f) palette.accent else Color.argb((modAlpha * 165).toInt(), 255, 255, 255))
        }
        dotHome.background = GradientDrawable().apply {
            cornerRadius = dp(3f).toFloat()
            setColor(if (progress >= 0.5f) palette.accent else Color.argb((homeAlpha * 165).toInt(), 255, 255, 255))
        }
    }

    private fun updateBlur() {
        val radius = when {
            overlayBlurActive -> dp(20f).toFloat()
            activeEdgeBlur > 0.01f -> activeEdgeBlur * dp(18f).toFloat()
            else -> 0f
        }
        VelaBlurHelper.setBlur(canvasHost, radius, prefs.enableBlur)
    }

    private fun refreshApps() {
        lifecycleScope.launch {
            val iconPx = dp(52f)
            val loaded = repository.loadAllApps(iconPx, resources.displayMetrics.densityDpi)
            allApps = loaded
            edgeArcView.setApps(loaded)
            spotlightOverlay.setApps(loaded)
            renderFocalApps()
            refreshTelemetry()
        }
    }

    private fun renderFocalApps() {
        val focalKeys = prefs.focalKeys
        val focalApps = if (focalKeys.isEmpty()) {
            allApps.filter { !it.isHidden }.take(5)
        } else {
            focalKeys.mapNotNull { key -> allApps.firstOrNull { it.componentKey == key && !it.isHidden } }
                .take(6)
        }
        focalArc.render(focalApps, prefs.focalStyle, palette)
    }

    private fun refreshTelemetry() {
        lifecycleScope.launch(Dispatchers.Default) {
            val snap = TelemetryReader.read(this@MainActivity)
            withContext(Dispatchers.Main) {
                lastSnapshot = snap
                val tempStr = String.format(Locale("tr", "TR"), "%.0f°C", snap.batteryTempC)
                val statusText = if (snap.isCharging) {
                    "${getString(R.string.charging_label)} · %${snap.batteryPct}"
                } else {
                    "Pil %${snap.batteryPct} · $tempStr"
                }

                if (snap.nextAlarmLabel != null) {
                    alarmIcon.visibility = View.VISIBLE
                    contextLine.text = snap.nextAlarmLabel
                } else {
                    alarmIcon.visibility = View.GONE
                    contextLine.text = statusText
                }

                smartTitle.text = snap.greeting
                val visibleCount = allApps.count { !it.isHidden }
                smartSubtitle.text = buildString {
                    append(statusText)
                    if (visibleCount > 0) append("  ·  $visibleCount uygulama")
                }
                smartBatteryRing.setValue(snap.batteryFraction, "${snap.batteryPct}", animate = true)

                // Modules live rings
                val usedGb = snap.usedRamMb / 1024f
                val totalGb = snap.totalRamMb / 1024f
                ramRing.setValue(snap.ramFraction, "${(snap.ramFraction * 100).toInt()}%", animate = true)
                ramCaption.text = String.format(Locale("tr", "TR"), "%.1f / %.0f GB", usedGb, totalGb)

                storageRing.setValue(snap.storageFraction, "${(snap.storageFraction * 100).toInt()}%", animate = true)
                storageCaption.text = String.format(Locale("tr", "TR"), "%.0f / %.0f GB", snap.usedStorageGb, snap.totalStorageGb)

                batteryRing.setValue(snap.batteryFraction, "${snap.batteryPct}%", animate = true)
                batteryCaption.text = if (snap.isCharging) "${getString(R.string.charging_label)} · $tempStr" else tempStr

                velaFootprintText.text = "Vela bellek ayak izi: ~${snap.velaRamMb} MB  ·  %100 çevrimdışı"
            }
        }
    }

    private fun loadIconAsync(app: AppInfo, iconPx: Int, onReady: (Bitmap?) -> Unit) {
        lifecycleScope.launch(Dispatchers.Default) {
            val bmp = IconCache.loadSync(launcherApps, app, resources.displayMetrics.densityDpi, iconPx)
            withContext(Dispatchers.Main) { onReady(bmp) }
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
                1 -> toggleFocal(app)
                2 -> toggleHidden(app)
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

    private fun toggleFocal(app: AppInfo) {
        val list = prefs.focalKeys.toMutableList()
        if (list.contains(app.componentKey)) {
            list.remove(app.componentKey)
        } else {
            if (list.size >= 6) list.removeAt(0)
            list.add(app.componentKey)
        }
        prefs.focalKeys = list
        refreshApps()
    }

    private fun toggleHidden(app: AppInfo) {
        val hidden = prefs.hiddenKeys.toMutableSet()
        if (hidden.contains(app.componentKey)) {
            hidden.remove(app.componentKey)
        } else {
            hidden.add(app.componentKey)
        }
        prefs.hiddenKeys = hidden
        refreshApps()
    }

    private fun startAddWidgetFlow() {
        val id = widgetHostManager.allocateId()
        pendingWidgetId = id
        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        }
        try {
            pickWidgetLauncher.launch(pickIntent)
        } catch (_: Exception) {
            widgetHostManager.deleteId(id)
            pendingWidgetId = -1
        }
    }

    private fun finalizeAddedWidget(id: Int) {
        widgetHostManager.addWidget(id)
        pendingWidgetId = -1
        canvasHost.snapToPage(0, animated = true)
        renderWidgetsReload()
    }

    private fun renderWidgetsReload() {
        widgetHostManager.renderWidgets(widgetStack, palette) { renderWidgetsReload() }
    }

    private fun openWallpaperPicker() {
        val intent = Intent(Intent.ACTION_SET_WALLPAPER)
        startSafeIntent(Intent.createChooser(intent, getString(R.string.action_wallpaper)))
    }

    private fun openDefaultHomeSettings() {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS)
        startSafeIntent(intent)
    }

    private fun openClockApp() {
        startSafeIntent(Intent(AlarmClock.ACTION_SHOW_ALARMS))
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
            val statusBarService = getSystemService("statusbar") ?: return
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            statusBarManager.getMethod("expandNotificationsPanel").invoke(statusBarService)
        } catch (_: Exception) {
        }
    }
}
