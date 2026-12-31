package com.eyupfilan.velalauncher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.eyupfilan.velalauncher.R
import com.eyupfilan.velalauncher.data.AccentMode
import com.eyupfilan.velalauncher.data.FocalStyle
import com.eyupfilan.velalauncher.data.VelaPrefs

/**
 * Floating frosted control sheet ("Vela Studio") for instant live customization
 * without leaving the home canvas.
 */
class StudioSheet(
    context: Context,
    private val prefs: VelaPrefs,
    private val onSettingsChanged: () -> Unit,
    private val onPickWallpaper: () -> Unit,
    private val onAddWidget: () -> Unit,
    private val onOpenHidden: () -> Unit,
    private val onDefaultHome: () -> Unit,
    private val onOpenSystemSettings: () -> Unit,
    private val onVisibilityChanged: (Boolean) -> Unit
) : FrameLayout(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()

    private val sheetCard: LinearLayout
    private val contentHost: LinearLayout
    private val ramFooter: TextView

    private var palette: VelaPalette? = null
    private var isOpen = false
    private var topInset = 0
    private var bottomInset = 0
    private var lastVelaRamMb = 0L

    init {
        visibility = View.GONE
        isClickable = true
        isFocusable = true
        setOnClickListener { close() }

        sheetCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setPadding(dp(18f), dp(16f), dp(18f), dp(14f))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(10f))
        }
        val title = TextView(context).apply {
            text = context.getString(R.string.studio_title)
            textSize = 18f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = ImageView(context).apply {
            setImageResource(R.drawable.ic_close)
            setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
            alpha = 0.85f
            setOnClickListener { close() }
        }
        header.addView(title)
        header.addView(closeBtn, LinearLayout.LayoutParams(dp(34f), dp(34f)))
        sheetCard.addView(header)

        contentHost = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(context).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            addView(contentHost)
        }
        sheetCard.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))

        ramFooter = TextView(context).apply {
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.argb(135, 255, 255, 255))
            setPadding(0, dp(10f), 0, dp(2f))
        }
        sheetCard.addView(ramFooter)

        addView(
            sheetCard,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )
    }

    fun setInsets(top: Int, bottom: Int) {
        topInset = top
        bottomInset = bottom
        setPadding(dp(14f), topInset + dp(36f), dp(14f), bottomInset + dp(14f))
    }

    fun setPalette(newPalette: VelaPalette) {
        palette = newPalette
        setBackgroundColor(newPalette.overlayBackdrop)
        sheetCard.background = GlassDrawableFactory.card(
            context,
            newPalette.glassFillStrong,
            newPalette.glassStroke,
            28f
        )
        if (isOpen) rebuildContent()
    }

    fun isShowing(): Boolean = isOpen

    fun open(velaRamMb: Long) {
        lastVelaRamMb = velaRamMb
        if (isOpen) return
        isOpen = true
        rebuildContent()

        visibility = View.VISIBLE
        alpha = 0f
        sheetCard.translationY = dp(60f).toFloat()

        animate().alpha(1f).setDuration(190L).start()
        SpringAnimation(sheetCard, DynamicAnimation.TRANSLATION_Y, 0f).apply {
            spring = SpringForce(0f).apply {
                stiffness = 440f
                dampingRatio = 0.84f
            }
            start()
        }
        onVisibilityChanged(true)
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        onVisibilityChanged(false)
        animate().alpha(0f).setDuration(160L).withEndAction {
            visibility = View.GONE
        }.start()
        sheetCard.animate().translationY(dp(54f).toFloat()).setDuration(160L).start()
    }

    private fun rebuildContent() {
        val p = palette ?: return
        contentHost.removeAllViews()
        ramFooter.text = "Vela v1.0  ·  Bellek kullanımı: ~$lastVelaRamMb MB  ·  Çevrimdışı"

        // Quick action grid (2 rows x 2 buttons)
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        row1.addView(buildActionPill(context.getString(R.string.action_wallpaper), p) {
            close(); onPickWallpaper()
        }, actionLp(endMargin = true))
        row1.addView(buildActionPill(context.getString(R.string.action_widget), p) {
            close(); onAddWidget()
        }, actionLp(endMargin = false))
        contentHost.addView(row1)

        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14f) }
        }
        row2.addView(buildActionPill(context.getString(R.string.action_hidden_manage), p) {
            close(); onOpenHidden()
        }, actionLp(endMargin = true))
        row2.addView(buildActionPill(context.getString(R.string.action_default_home), p) {
            close(); onDefaultHome()
        }, actionLp(endMargin = false))
        contentHost.addView(row2)

        // Focal style selector
        addSectionLabel(context.getString(R.string.studio_focal_style), p)
        addOptionRow(
            options = listOf(
                context.getString(R.string.style_icons) to (prefs.focalStyle == FocalStyle.ICONS),
                context.getString(R.string.style_icon_label) to (prefs.focalStyle == FocalStyle.ICON_LABEL),
                context.getString(R.string.style_text) to (prefs.focalStyle == FocalStyle.TEXT)
            ),
            palette = p
        ) { idx ->
            prefs.focalStyle = FocalStyle.entries[idx]
            onSettingsChanged()
            rebuildContent()
        }

        // Edge arc side selector
        addSectionLabel(context.getString(R.string.studio_edge_side), p)
        addOptionRow(
            options = listOf(
                context.getString(R.string.side_right) to !prefs.isEdgeLeft,
                context.getString(R.string.side_left) to prefs.isEdgeLeft
            ),
            palette = p
        ) { idx ->
            prefs.isEdgeLeft = idx == 1
            onSettingsChanged()
            rebuildContent()
        }

        // Accent color selector
        addSectionLabel(context.getString(R.string.studio_accent), p)
        addOptionRow(
            options = listOf(
                context.getString(R.string.accent_auto) to (prefs.accentMode == AccentMode.AUTO),
                context.getString(R.string.accent_ice) to (prefs.accentMode == AccentMode.ICE),
                context.getString(R.string.accent_amber) to (prefs.accentMode == AccentMode.AMBER),
                context.getString(R.string.accent_emerald) to (prefs.accentMode == AccentMode.EMERALD),
                context.getString(R.string.accent_lavender) to (prefs.accentMode == AccentMode.LAVENDER)
            ),
            palette = p
        ) { idx ->
            prefs.accentMode = AccentMode.entries[idx]
            onSettingsChanged()
        }

        // Toggle rows
        addToggleRow(
            label = context.getString(R.string.studio_smart_strip),
            checked = prefs.showSmartStrip,
            palette = p
        ) { next ->
            prefs.showSmartStrip = next
            onSettingsChanged()
            rebuildContent()
        }

        addToggleRow(
            label = context.getString(R.string.studio_blur),
            checked = prefs.enableBlur,
            palette = p
        ) { next ->
            prefs.enableBlur = next
            onSettingsChanged()
            rebuildContent()
        }

        // Subtle system settings link
        val sysBtn = buildActionPill(context.getString(R.string.action_settings), p) {
            close(); onOpenSystemSettings()
        }
        contentHost.addView(sysBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8f) })
    }

    private fun actionLp(endMargin: Boolean) = LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
    ).apply { if (endMargin) marginEnd = dp(8f) }

    private fun buildActionPill(label: String, p: VelaPalette, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            textSize = 12.5f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
            setPadding(dp(12f), dp(11f), dp(12f), dp(11f))
            background = GlassDrawableFactory.rippleCard(
                context = context,
                fill = Color.argb(38, 255, 255, 255),
                stroke = p.glassStroke,
                rippleColor = p.accent,
                cornerDp = 16f
            )
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onClick()
            }
        }

    private fun addSectionLabel(text: String, p: VelaPalette) {
        val label = TextView(context).apply {
            this.text = text.uppercase()
            textSize = 10.5f
            letterSpacing = 0.09f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(p.textTertiary)
            setPadding(dp(2f), dp(6f), 0, dp(6f))
        }
        contentHost.addView(label)
    }

    private fun addOptionRow(
        options: List<Pair<String, Boolean>>,
        palette: VelaPalette,
        onSelect: (Int) -> Unit
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8f) }
        }
        options.forEachIndexed { idx, (label, selected) ->
            val chip = TextView(context).apply {
                text = label
                textSize = 11.5f
                gravity = Gravity.CENTER
                maxLines = 1
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (selected) Color.rgb(10, 14, 22) else palette.textSecondary)
                setPadding(dp(6f), dp(8f), dp(6f), dp(8f))
                background = GlassDrawableFactory.card(
                    context = context,
                    fill = if (selected) palette.accent else Color.argb(28, 255, 255, 255),
                    stroke = if (selected) Color.TRANSPARENT else palette.glassStroke,
                    cornerDp = 14f
                )
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onSelect(idx)
                }
            }
            val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (idx < options.lastIndex) marginEnd = dp(6f)
            }
            row.addView(chip, lp)
        }
        contentHost.addView(row)
    }

    private fun addToggleRow(
        label: String,
        checked: Boolean,
        palette: VelaPalette,
        onToggle: (Boolean) -> Unit
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(10f), dp(10f), dp(10f))
            background = GlassDrawableFactory.rippleCard(
                context = context,
                fill = Color.argb(22, 255, 255, 255),
                stroke = palette.glassStroke,
                rippleColor = palette.accent,
                cornerDp = 14f
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6f) }
            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onToggle(!checked)
            }
        }
        val tv = TextView(context).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val pill = TextView(context).apply {
            text = context.getString(if (checked) R.string.studio_on else R.string.studio_off)
            textSize = 11f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (checked) Color.rgb(10, 14, 22) else palette.textSecondary)
            setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
            background = GlassDrawableFactory.card(
                context = context,
                fill = if (checked) palette.accent else Color.argb(38, 255, 255, 255),
                stroke = Color.TRANSPARENT,
                cornerDp = 12f
            )
        }
        row.addView(tv)
        row.addView(pill)
        contentHost.addView(row)
    }
}
