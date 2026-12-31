package com.eyupfilan.velalauncher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.eyupfilan.velalauncher.data.AppInfo
import com.eyupfilan.velalauncher.data.FocalStyle
import com.eyupfilan.velalauncher.data.IconCache
import kotlin.math.abs

/**
 * Ergonomic floating focal constellation positioned right in the thumb zone.
 * NO dock box, NO crowded wall of text — only 4–6 curated apps floating over the open wallpaper
 * in a gentle concave arc that scales gracefully even on compact screens.
 */
class FocalArcLayout(
    context: Context,
    private val onAppClick: (AppInfo) -> Unit,
    private val onAppLongClick: (View, AppInfo) -> Unit
) : ViewGroup(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()

    private var apps: List<AppInfo> = emptyList()
    private var style: FocalStyle = FocalStyle.ICONS
    private var palette: VelaPalette? = null

    init {
        clipChildren = false
        clipToPadding = false
    }

    fun render(newApps: List<AppInfo>, focalStyle: FocalStyle, newPalette: VelaPalette) {
        apps = newApps.take(6)
        style = focalStyle
        palette = newPalette
        removeAllViews()

        for (app in apps) {
            val itemView = buildItemView(app, focalStyle, newPalette)
            addView(itemView)
        }
        requestLayout()
    }

    private fun buildItemView(app: AppInfo, style: FocalStyle, p: VelaPalette): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))

            setOnClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                SpringAnimation(v, DynamicAnimation.SCALE_X, 1f).apply {
                    setStartValue(0.86f)
                    spring = SpringForce(1f).apply {
                        stiffness = 620f
                        dampingRatio = 0.56f
                    }
                    start()
                }
                SpringAnimation(v, DynamicAnimation.SCALE_Y, 1f).apply {
                    setStartValue(0.86f)
                    spring = SpringForce(1f).apply {
                        stiffness = 620f
                        dampingRatio = 0.56f
                    }
                    start()
                }
                onAppClick(app)
            }
            setOnLongClickListener { v ->
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onAppLongClick(v, app)
                true
            }
        }

        if (style == FocalStyle.TEXT) {
            val pill = TextView(context).apply {
                text = app.label
                textSize = 13f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(Color.WHITE)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
                background = GlassDrawableFactory.rippleCard(
                    context = context,
                    fill = p.glassFill,
                    stroke = p.glassStroke,
                    rippleColor = p.accent,
                    cornerDp = 18f
                )
            }
            container.addView(pill)
            return container
        }

        val iconSize = if (apps.size >= 6) dp(48f) else dp(52f)
        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            val bmp = IconCache.get(app.componentKey)
            if (bmp != null && !bmp.isRecycled) {
                setImageBitmap(bmp)
            } else {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(p.accentSoft)
                }
            }
            elevation = dp(4f).toFloat()
        }
        container.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize))

        if (style == FocalStyle.ICON_LABEL) {
            val label = TextView(context).apply {
                text = app.label
                textSize = 10.5f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(p.textSecondary)
                setShadowLayer(dp(4f).toFloat(), 0f, dp(1f).toFloat(), Color.argb(150, 0, 0, 0))
                val lp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(5f) }
                layoutParams = lp
            }
            container.addView(label)
        }

        return container
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val totalW = MeasureSpec.getSize(widthMeasureSpec)
        val count = childCount
        if (count == 0) {
            setMeasuredDimension(totalW, dp(16f))
            return
        }

        val slotW = if (style == FocalStyle.TEXT) {
            MeasureSpec.AT_MOST
        } else {
            MeasureSpec.EXACTLY
        }

        var maxChildH = 0
        val innerAvailableW = (totalW - paddingLeft - paddingRight).coerceAtLeast(dp(120f))
        val availablePerChild = if (style == FocalStyle.TEXT && count > 3) {
            (innerAvailableW / 3 - dp(8f)).coerceAtLeast(dp(64f))
        } else {
            (innerAvailableW / count).coerceAtLeast(dp(48f))
        }
        for (i in 0 until count) {
            val child = getChildAt(i)
            val cwSpec = if (style == FocalStyle.TEXT) {
                MeasureSpec.makeMeasureSpec(availablePerChild, slotW)
            } else {
                MeasureSpec.makeMeasureSpec(availablePerChild, slotW)
            }
            val chSpec = MeasureSpec.makeMeasureSpec(dp(96f), MeasureSpec.AT_MOST)
            child.measure(cwSpec, chSpec)
            if (child.measuredHeight > maxChildH) maxChildH = child.measuredHeight
        }

        val arcExtra = if (style == FocalStyle.TEXT) dp(10f) else dp(18f)
        setMeasuredDimension(totalW, maxChildH + arcExtra + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val count = childCount
        if (count == 0) return

        val innerW = r - l - paddingLeft - paddingRight
        val baseHeight = b - t - paddingTop - paddingBottom

        if (style == FocalStyle.TEXT && count > 3) {
            // Wrap gracefully into 2 balanced breathing rows for typography mode
            val topCount = (count + 1) / 2
            val bottomCount = count - topCount
            layoutRow(0, topCount, innerW, paddingTop)
            layoutRow(topCount, bottomCount, innerW, paddingTop + baseHeight / 2)
            return
        }

        val step = innerW.toFloat() / count
        val mid = (count - 1) * 0.5f
        val maxArcLift = if (style == FocalStyle.TEXT) dp(6f).toFloat() else dp(14f).toFloat()

        for (i in 0 until count) {
            val child = getChildAt(i)
            val cx = paddingLeft + (i + 0.5f) * step
            val norm = if (mid > 0f) abs(i - mid) / mid else 0f
            // Graceful concave thumb arc: center raised slightly, edges nestled lower
            val yOffset = (norm * norm * maxArcLift).toInt()
            val cl = (cx - child.measuredWidth * 0.5f).toInt()
            val ct = paddingTop + yOffset
            child.layout(cl, ct, cl + child.measuredWidth, ct + child.measuredHeight)
        }
    }

    private fun layoutRow(start: Int, rowCount: Int, innerW: Int, rowTop: Int) {
        var rowW = 0
        val gap = dp(8f)
        for (i in start until start + rowCount) {
            rowW += getChildAt(i).measuredWidth
        }
        rowW += gap * (rowCount - 1).coerceAtLeast(0)
        var x = paddingLeft + ((innerW - rowW) / 2).coerceAtLeast(0)
        for (i in start until start + rowCount) {
            val child = getChildAt(i)
            child.layout(x, rowTop, x + child.measuredWidth, rowTop + child.measuredHeight)
            x += child.measuredWidth + gap
        }
    }
}
