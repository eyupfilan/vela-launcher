package com.eyupfilan.velalauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.min

/**
 * Lightweight vector ring gauge drawn directly on Canvas (zero extra child Views).
 */
class RingGaugeView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private val rect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(42, 255, 255, 255)
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#7BD5F5")
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private var displayedProgress = 0f
    private var centerText = ""
    private var strokeWidthPx = 4f * density
    private var animator: ValueAnimator? = null

    fun setAccentColor(color: Int) {
        progressPaint.color = color
        invalidate()
    }

    fun setStrokeDp(dp: Float) {
        strokeWidthPx = dp * density
        trackPaint.strokeWidth = strokeWidthPx
        progressPaint.strokeWidth = strokeWidthPx
        invalidate()
    }

    fun setValue(fraction: Float, label: String, animate: Boolean = true) {
        val target = fraction.coerceIn(0f, 1f)
        centerText = label
        animator?.cancel()
        if (!animate) {
            displayedProgress = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(displayedProgress, target).apply {
            duration = 420L
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                displayedProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator?.cancel()
    }

    override fun onDraw(canvas: Canvas) {
        val size = min(width, height).toFloat()
        if (size <= 0f) return

        trackPaint.strokeWidth = strokeWidthPx
        progressPaint.strokeWidth = strokeWidthPx

        val pad = strokeWidthPx * 0.65f
        val left = (width - size) * 0.5f + pad
        val top = (height - size) * 0.5f + pad
        rect.set(left, top, left + size - pad * 2f, top + size - pad * 2f)

        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        canvas.drawArc(rect, -90f, 360f * displayedProgress, false, progressPaint)

        if (centerText.isNotEmpty()) {
            textPaint.textSize = (size * 0.255f).coerceIn(10f * density, 16f * density)
            val fm = textPaint.fontMetrics
            val baseline = height * 0.5f - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(centerText, width * 0.5f, baseline, textPaint)
        }
    }
}
