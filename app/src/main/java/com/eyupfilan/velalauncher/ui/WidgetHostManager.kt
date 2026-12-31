package com.eyupfilan.velalauncher.ui

import android.app.AlertDialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import com.eyupfilan.velalauncher.R
import com.eyupfilan.velalauncher.data.SavedWidget
import com.eyupfilan.velalauncher.data.TurkishIndex
import com.eyupfilan.velalauncher.data.VelaPrefs

/**
 * Real Android AppWidgetHost with:
 *  - Built-in reliable widget picker listing all installed providers (works on One UI / MIUI!)
 *  - Proper bindAppWidgetIdIfAllowed() + ACTION_APPWIDGET_BIND permission grant callback
 *  - Rounded translucent glass framing, height cycling, and clean removal
 */
class WidgetHostManager(
    private val context: Context,
    private val prefs: VelaPrefs
) {
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    val appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context)
    val appWidgetHost: AppWidgetHost = AppWidgetHost(context, HOST_ID)

    fun startListening() {
        try {
            appWidgetHost.startListening()
        } catch (_: Exception) {
        }
    }

    fun stopListening() {
        try {
            appWidgetHost.stopListening()
        } catch (_: Exception) {
        }
    }

    fun allocateId(): Int = appWidgetHost.allocateAppWidgetId()

    fun deleteId(id: Int) {
        try {
            appWidgetHost.deleteAppWidgetId(id)
        } catch (_: Exception) {
        }
    }

    fun bindIfAllowed(appWidgetId: Int, info: AppWidgetProviderInfo): Boolean {
        return try {
            appWidgetManager.bindAppWidgetIdIfAllowed(appWidgetId, info.provider)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Shows a reliable in-app list of ALL installed home-screen widgets grouped by label.
     * Avoids OEMs blocking/hiding ACTION_APPWIDGET_PICK for third-party launchers.
     */
    fun showInAppPicker(onPicked: (AppWidgetProviderInfo) -> Unit) {
        val pm: PackageManager = context.packageManager
        val providers = try {
            appWidgetManager.installedProviders
                .filter { (it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0 }
                .sortedBy {
                    TurkishIndex.fold(it.loadLabel(pm).orEmpty())
                }
        } catch (_: Exception) {
            emptyList()
        }

        if (providers.isEmpty()) {
            AlertDialog.Builder(context)
                .setTitle("Widget")
                .setMessage("Bu cihazda kullanılabilir ana ekran widget'ı bulunamadı.")
                .setPositiveButton("Tamam", null)
                .show()
            return
        }

        val labels = providers.map { info ->
            val appName = try {
                val ai = pm.getApplicationInfo(info.provider.packageName, 0)
                pm.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                ""
            }
            val wLabel = info.loadLabel(pm).orEmpty().ifBlank { "Widget" }
            if (appName.isNotBlank() && !wLabel.equals(appName, ignoreCase = true)) {
                "$appName — $wLabel"
            } else {
                wLabel
            }
        }.toTypedArray()

        AlertDialog.Builder(context)
            .setTitle("Widget Seç (${providers.size})")
            .setItems(labels) { _, which ->
                onPicked(providers[which])
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    fun addWidget(appWidgetId: Int) {
        val info = appWidgetManager.getAppWidgetInfo(appWidgetId)
        val initialHeightDp = if (info != null && info.minHeight > 0) {
            (info.minHeight / density).toInt().coerceIn(110, 280)
        } else {
            160
        }
        val list = prefs.savedWidgets.toMutableList()
        if (list.none { it.appWidgetId == appWidgetId }) {
            list.add(SavedWidget(appWidgetId, initialHeightDp))
            prefs.savedWidgets = list
        }
    }

    fun renderWidgets(
        container: LinearLayout,
        palette: VelaPalette,
        onChanged: () -> Unit
    ) {
        container.removeAllViews()
        val saved = prefs.savedWidgets
        val valid = mutableListOf<SavedWidget>()

        if (saved.isEmpty()) {
            val empty = TextView(context).apply {
                text = context.getString(R.string.widgets_empty)
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(palette.textTertiary)
                setPadding(dp(20), dp(26), dp(20), dp(26))
                background = GlassDrawableFactory.card(
                    context,
                    Color.argb(68, 16, 22, 34),
                    palette.glassStroke,
                    22f
                )
            }
            container.addView(empty, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            return
        }

        for (item in saved) {
            val info = appWidgetManager.getAppWidgetInfo(item.appWidgetId) ?: continue
            valid.add(item)

            val hostView: AppWidgetHostView = try {
                appWidgetHost.createView(context, item.appWidgetId, info)
            } catch (_: Exception) {
                continue
            }
            hostView.setAppWidget(item.appWidgetId, info)
            updateWidgetOptions(hostView, item.heightDp)

            val frame = FrameLayout(context).apply {
                background = GlassDrawableFactory.card(
                    context,
                    palette.glassFill,
                    palette.glassStroke,
                    24f
                )
                clipToOutline = true
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(item.heightDp)
                ).apply { bottomMargin = dp(12) }
            }

            frame.addView(
                hostView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            val manageChip = TextView(context).apply {
                text = "•••"
                textSize = 10f
                setTextColor(palette.textSecondary)
                setPadding(dp(9), dp(3), dp(9), dp(3))
                background = GlassDrawableFactory.card(
                    context,
                    Color.argb(125, 10, 14, 24),
                    palette.glassStroke,
                    12f
                )
                setOnClickListener { anchor ->
                    anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    showWidgetMenu(anchor, item, onChanged)
                }
            }
            frame.addView(
                manageChip,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                ).apply {
                    topMargin = dp(2)
                    rightMargin = dp(2)
                }
            )

            container.addView(frame)
        }

        if (valid.size != saved.size) {
            prefs.savedWidgets = valid
        }
    }

    private fun updateWidgetOptions(hostView: AppWidgetHostView, heightDp: Int) {
        try {
            val opts = Bundle().apply {
                val widthDp = ((context.resources.displayMetrics.widthPixels / density).toInt() - 56)
                    .coerceAtLeast(180)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp)
            }
            hostView.updateAppWidgetOptions(opts)
        } catch (_: Exception) {
        }
    }

    private fun showWidgetMenu(anchor: View, item: SavedWidget, onChanged: () -> Unit) {
        val menu = PopupMenu(context, anchor)
        menu.menu.add(0, 1, 0, R.string.widget_resize)
        menu.menu.add(0, 2, 1, R.string.widget_remove)
        menu.setOnMenuItemClickListener { menuItem ->
            val current = prefs.savedWidgets.toMutableList()
            when (menuItem.itemId) {
                1 -> {
                    val idx = current.indexOfFirst { it.appWidgetId == item.appWidgetId }
                    if (idx >= 0) {
                        val nextH = when {
                            item.heightDp < 150 -> 180
                            item.heightDp < 240 -> 280
                            else -> 120
                        }
                        current[idx] = item.copy(heightDp = nextH)
                        prefs.savedWidgets = current
                        onChanged()
                    }
                }
                2 -> {
                    current.removeAll { it.appWidgetId == item.appWidgetId }
                    prefs.savedWidgets = current
                    deleteId(item.appWidgetId)
                    onChanged()
                }
            }
            true
        }
        menu.show()
    }

    companion object {
        private const val HOST_ID = 0x56454C41
    }
}
