package com.eyupfilan.velalauncher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import androidx.core.graphics.ColorUtils

/**
 * Generates lightweight GPU-friendly rounded frosted-glass drawables synced with ThemeEngine.
 */
object GlassDrawableFactory {

    fun card(context: Context, fill: Int, stroke: Int, cornerDp: Float, strokeDp: Float = 1f): GradientDrawable {
        val d = context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * d
            setColor(fill)
            setStroke((strokeDp * d).toInt().coerceAtLeast(1), stroke)
        }
    }

    fun rippleCard(
        context: Context,
        fill: Int,
        stroke: Int,
        rippleColor: Int,
        cornerDp: Float,
        strokeDp: Float = 1f
    ): RippleDrawable {
        val content = card(context, fill, stroke, cornerDp, strokeDp)
        val mask = card(context, Color.WHITE, Color.TRANSPARENT, cornerDp, 0f)
        val rColor = ColorUtils.setAlphaComponent(rippleColor, 76)
        return RippleDrawable(ColorStateList.valueOf(rColor), content, mask)
    }

    fun scrim(topColor: Int, bottomColor: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(topColor, Color.argb(18, 0, 0, 0), bottomColor)
        )
    }
}
