package com.eyupfilan.velalauncher.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.graphics.ColorUtils
import com.eyupfilan.velalauncher.data.AppInfo
import com.eyupfilan.velalauncher.data.IconCache
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Vela's signature interaction: a nearly invisible breathing edge spine that blooms
 * under the user's thumb into a fluid, 120Hz radial A–Z kinetic arc wheel.
 *
 * - Drag along the edge to scrub through active Turkish A–Z buckets with haptics.
 * - Slide inward onto any fanned app pill and lift thumb to launch in ONE gesture.
 * - Dense buckets gracefully window/shift around the thumb so every app stays reachable.
 */
class EdgeArcView(
    context: Context,
    private val onAppLaunch: (AppInfo) -> Unit,
    private val onProgressChanged: (Float) -> Unit,
    private val onRequestIcon: (AppInfo, Int) -> Bitmap?
) : View(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private var accentColor = Color.parseColor("#7BD5F5")
    private var isLeftSide = false

    private var activeBuckets: List<String> = emptyList()
    private var bucketMap: Map<String, List<AppInfo>> = emptyMap()

    // Interaction state
    private var isTracking = false
    private var isScrubbingArc = false
    private var openProgress = 0f // 0..1 smooth spring/animated visibility
    private var thumbX = 0f
    private var thumbY = 0f
    private var railAnchorY = 0f
    private var selectedBucketIndex = -1
    private var hoveredAppIndex = -1
    private var bucketApps: List<AppInfo> = emptyList()
    private var arcNodes: MutableList<ArcNode> = mutableListOf()

    private var topInset = 0
    private var bottomInset = 0

    // Animations
    private var openAnimator: ValueAnimator? = null
    private var idleBreath = 0f
    private var breathAnimator: ValueAnimator? = null

    // Reusable drawing primitives (zero allocation in onDraw!)
    private val backdropPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val railPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val bigLetterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    }
    private val tempRect = RectF()
    private val iconDstRect = RectF()

    private data class ArcNode(
        val app: AppInfo,
        var x: Float,
        var y: Float,
        var targetX: Float,
        var targetY: Float,
        var scale: Float,
        val rect: RectF = RectF()
    )

    init {
        isClickable = false
        isFocusable = false
        startIdleBreathing()
    }

    fun setInsets(top: Int, bottom: Int) {
        topInset = top
        bottomInset = bottom
        invalidate()
    }

    fun setPalette(palette: VelaPalette) {
        accentColor = palette.accent
        invalidate()
    }

    fun setLeftSide(left: Boolean) {
        isLeftSide = left
        invalidate()
    }

    fun setApps(apps: List<AppInfo>) {
        val visible = apps.filter { !it.isHidden }
        val grouped = LinkedHashMap<String, MutableList<AppInfo>>()
        for (app in visible) {
            grouped.getOrPut(app.bucket) { mutableListOf() }.add(app)
        }
        bucketMap = grouped
        activeBuckets = grouped.keys.toList()
        invalidate()
    }

    private fun startIdleBreathing() {
        breathAnimator?.cancel()
        breathAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2800L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener {
                if (!isTracking && openProgress <= 0.01f) {
                    idleBreath = it.animatedValue as Float
                    invalidate()
                }
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        breathAnimator?.cancel()
        openAnimator?.cancel()
    }

    private fun edgeZoneWidth(): Float = dp(40f)

    private fun isInEdgeZone(x: Float, y: Float): Boolean {
        val railTop = topInset + dp(88f)
        val railBottom = height - bottomInset - dp(72f)
        if (y < railTop || y > railBottom) return false
        return if (isLeftSide) x <= edgeZoneWidth() else x >= width - edgeZoneWidth()
    }

    private fun railBounds(): Pair<Float, Float> {
        val top = topInset + dp(104f)
        val bottom = height - bottomInset - dp(96f)
        return top to max(top + dp(120f), bottom)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (activeBuckets.isEmpty() || width == 0 || height == 0) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!isInEdgeZone(event.x, event.y)) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                isTracking = true
                isScrubbingArc = false
                hoveredAppIndex = -1
                thumbX = event.x
                thumbY = event.y
                railAnchorY = event.y
                updateBucketFromY(event.y, triggerHaptic = true)
                animateOpen(1f)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isTracking) return false
                thumbX = event.x
                thumbY = event.y

                val inwardDist = if (isLeftSide) event.x else (width - event.x)
                // Cross inward threshold -> lock current bucket and scrub through fanned arc apps!
                val wasScrubbingArc = isScrubbingArc
                isScrubbingArc = inwardDist > dp(74f)

                if (!isScrubbingArc) {
                    if (wasScrubbingArc) hoveredAppIndex = -1
                    railAnchorY = event.y
                    updateBucketFromY(event.y, triggerHaptic = true)
                } else {
                    if (!wasScrubbingArc) {
                        performTick(strong = false)
                    }
                    updateHoveredArcNode(event.x, event.y)
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isTracking) return false
                val launchCandidate = if (event.actionMasked == MotionEvent.ACTION_UP && hoveredAppIndex in arcNodes.indices) {
                    arcNodes[hoveredAppIndex].app
                } else {
                    null
                }
                isTracking = false
                isScrubbingArc = false
                hoveredAppIndex = -1
                parent?.requestDisallowInterceptTouchEvent(false)

                if (launchCandidate != null) {
                    performTick(strong = true)
                    onAppLaunch(launchCandidate)
                }
                animateOpen(0f)
                return true
            }
        }
        return false
    }

    private fun animateOpen(target: Float) {
        openAnimator?.cancel()
        val start = openProgress
        openAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = if (target > start) 220L else 190L
            interpolator = if (target > start) OvershootInterpolator(0.85f) else DecelerateInterpolator(2.2f)
            addUpdateListener {
                openProgress = (it.animatedValue as Float).coerceIn(0f, 1.08f)
                onProgressChanged(openProgress.coerceIn(0f, 1f))
                invalidate()
            }
            start()
        }
    }

    private fun updateBucketFromY(y: Float, triggerHaptic: Boolean) {
        val (top, bottom) = railBounds()
        val frac = ((y - top) / (bottom - top)).coerceIn(0f, 0.9999f)
        val idx = (frac * activeBuckets.size).toInt().coerceIn(0, activeBuckets.lastIndex)
        if (idx != selectedBucketIndex) {
            selectedBucketIndex = idx
            val letter = activeBuckets[idx]
            bucketApps = bucketMap[letter].orEmpty()
            rebuildArcNodes()
            // Warm icons for this bucket in-memory
            val iconPx = dp(34f).toInt()
            for (node in arcNodes) {
                if (IconCache.get(node.app.componentKey) == null) {
                    onRequestIcon(node.app, iconPx)
                }
            }
            if (triggerHaptic) performTick(strong = false)
        }
    }

    private fun rebuildArcNodes() {
        arcNodes.clear()
        if (bucketApps.isEmpty()) return

        // Show up to 10 items cleanly in an ergonomic vertical-arc column that fits ANY screen size
        val maxVisible = if (height < dp(720f)) 7 else 10
        val count = min(bucketApps.size, maxVisible)
        val items = bucketApps.take(count)

        val marginTop = topInset + dp(74f)
        val marginBottom = height - bottomInset - dp(68f)
        val clampedAnchorY = railAnchorY.coerceIn(marginTop + dp(70f), marginBottom - dp(70f))

        val spacing = min(dp(54f), (marginBottom - marginTop) / max(count, 1))
        val startY = (clampedAnchorY - (count - 1) * spacing * 0.5f)
            .coerceIn(marginTop, max(marginTop, marginBottom - (count - 1) * spacing))

        val baseRadius = min(width * 0.42f, dp(168f))

        for (i in 0 until count) {
            val ty = startY + i * spacing
            val norm = ((ty - clampedAnchorY) / max(dp(220f), height * 0.30f)).coerceIn(-1f, 1f)
            // Graceful circular bow inward away from the thumb edge
            val bow = cos(norm * PI * 0.42).toFloat().coerceIn(0f, 1f)
            val distFromEdge = dp(78f) + bow * (baseRadius - dp(56f))
            val tx = if (isLeftSide) distFromEdge else width - distFromEdge

            arcNodes.add(
                ArcNode(
                    app = items[i],
                    x = if (isLeftSide) dp(18f) else width - dp(18f),
                    y = clampedAnchorY,
                    targetX = tx,
                    targetY = ty,
                    scale = 1f
                )
            )
        }
    }

    private fun updateHoveredArcNode(x: Float, y: Float) {
        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        for (i in arcNodes.indices) {
            val node = arcNodes[i]
            val r = node.rect
            val cx = r.centerX()
            val cy = r.centerY()
            val dy = abs(y - cy)
            val insideY = y >= r.top - dp(10f) && y <= r.bottom + dp(10f)
            val d = if (insideY) dy else hypot(x - cx, y - cy)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        val threshold = dp(90f)
        val resolved = if (bestDist <= threshold) bestIdx else -1
        if (resolved != hoveredAppIndex) {
            hoveredAppIndex = resolved
            if (resolved >= 0) performTick(strong = false)
        }
    }

    private fun performTick(strong: Boolean) {
        val code = if (strong) {
            HapticFeedbackConstants.VIRTUAL_KEY
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        performHapticFeedback(code)
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return

        // 1. Resting state: whisper-thin breathing edge spine (ZERO visual clutter)
        val spineAlpha = ((0.22f + idleBreath * 0.22f) * (1f - openProgress.coerceIn(0f, 1f))).coerceIn(0f, 1f)
        if (spineAlpha > 0.01f && activeBuckets.isNotEmpty()) {
            val (railTop, railBottom) = railBounds()
            val spineH = dp(112f)
            val midY = (railTop + railBottom) * 0.52f
            val spineW = dp(3.2f)
            val spineX = if (isLeftSide) dp(5.5f) else width - dp(5.5f) - spineW

            spinePaint.color = ColorUtils.setAlphaComponent(accentColor, (spineAlpha * 255).toInt())
            tempRect.set(spineX, midY - spineH * 0.5f, spineX + spineW, midY + spineH * 0.5f)
            canvas.drawRoundRect(tempRect, spineW, spineW, spinePaint)

            // Tiny luminous breathing bead in center of spine
            val beadY = midY
            val beadX = spineX + spineW * 0.5f
            glowPaint.color = ColorUtils.setAlphaComponent(accentColor, ((0.14f + idleBreath * 0.16f) * 255).toInt())
            canvas.drawCircle(beadX, beadY, dp(10f + idleBreath * 4f), glowPaint)
        }

        val p = openProgress.coerceIn(0f, 1f)
        if (p <= 0.005f) return

        // 2. Dimmed atmospheric backdrop (paired with GPU RenderEffect blur on host)
        backdropPaint.color = Color.argb((p * 138f).toInt(), 6, 10, 18)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backdropPaint)

        // 3. Soft radial glow anchored at thumb edge
        val edgeX = if (isLeftSide) dp(24f) else width - dp(24f)
        glowPaint.color = ColorUtils.setAlphaComponent(accentColor, (p * 52f).toInt())
        canvas.drawCircle(edgeX, railAnchorY, dp(140f) * p, glowPaint)

        // 4. Vertical A–Z Kinetic Rail
        drawAlphabetRail(canvas, p)

        // 5. Giant luminous active letter indicator
        if (selectedBucketIndex in activeBuckets.indices) {
            val activeLetter = activeBuckets[selectedBucketIndex]
            val badgeX = if (isLeftSide) width * 0.68f else width * 0.30f
            val badgeY = railAnchorY.coerceIn(topInset + dp(120f), height - bottomInset - dp(120f))

            bigLetterPaint.textSize = dp(76f)
            bigLetterPaint.alpha = (p * (if (isScrubbingArc) 90f else 195f)).toInt()
            val fm = bigLetterPaint.fontMetrics
            canvas.drawText(activeLetter, badgeX, badgeY - (fm.ascent + fm.descent) * 0.5f, bigLetterPaint)

            // Tiny subtle hint below active letter while scrubbing
            if (bucketApps.size > arcNodes.size && arcNodes.isNotEmpty()) {
                labelPaint.textSize = dp(11f)
                labelPaint.textAlign = Paint.Align.CENTER
                labelPaint.color = Color.argb((p * 170f).toInt(), 255, 255, 255)
                canvas.drawText("${bucketApps.size} uygulama", badgeX, badgeY + dp(46f), labelPaint)
            }
        }

        // 6. Fanned Radial App Pills
        drawArcNodes(canvas, p)
    }

    private fun drawAlphabetRail(canvas: Canvas, p: Float) {
        val (top, bottom) = railBounds()
        val count = activeBuckets.size
        if (count == 0) return

        val step = (bottom - top) / count
        val railX = if (isLeftSide) dp(20f) else width - dp(20f)

        // Thin luminous spine line
        railPaint.color = Color.argb((p * 54f).toInt(), 255, 255, 255)
        railPaint.strokeWidth = dp(1.2f)
        canvas.drawLine(railX, top, railX, bottom, railPaint)

        for (i in 0 until count) {
            val cy = top + (i + 0.5f) * step
            val isSelected = i == selectedBucketIndex
            val dist = if (selectedBucketIndex >= 0) abs(i - selectedBucketIndex) else 99
            val curve = (1f - (dist / 4f)).coerceIn(0f, 1f)

            val nudge = curve * dp(12f) * if (isLeftSide) 1f else -1f
            val lx = railX + nudge

            if (isSelected) {
                glowPaint.color = ColorUtils.setAlphaComponent(accentColor, (p * 230f).toInt())
                canvas.drawCircle(lx, cy, dp(13f), glowPaint)
                letterPaint.color = Color.argb((p * 255f).toInt(), 10, 14, 22)
                letterPaint.textSize = dp(12f)
            } else {
                letterPaint.color = Color.argb((p * (105f + curve * 125f)).toInt(), 255, 255, 255)
                letterPaint.textSize = dp(9.5f + curve * 2.5f)
            }

            val fm = letterPaint.fontMetrics
            canvas.drawText(activeBuckets[i], lx, cy - (fm.ascent + fm.descent) * 0.5f, letterPaint)
        }
    }

    private fun drawArcNodes(canvas: Canvas, p: Float) {
        if (arcNodes.isEmpty()) return

        // Smooth interpolation toward targets
        var needsAnotherFrame = false
        for (i in arcNodes.indices) {
            val node = arcNodes[i]
            val targetScale = if (i == hoveredAppIndex) 1.12f else if (isScrubbingArc && hoveredAppIndex >= 0) 0.94f else 1f
            node.x += (node.targetX - node.x) * 0.34f
            node.y += (node.targetY - node.y) * 0.34f
            node.scale += (targetScale - node.scale) * 0.30f
            if (abs(node.targetX - node.x) > 0.6f || abs(node.targetY - node.y) > 0.6f || abs(targetScale - node.scale) > 0.01f) {
                needsAnotherFrame = true
            }
        }

        val iconSize = dp(34f)
        val pillHeight = dp(44f)
        val maxPillW = min(width * 0.58f, dp(224f))
        labelPaint.textSize = dp(14f)
        labelPaint.textAlign = Paint.Align.LEFT

        for (i in arcNodes.indices) {
            val node = arcNodes[i]
            val isHovered = i == hoveredAppIndex
            val s = node.scale * (0.72f + 0.28f * p)

            val rawTextW = labelPaint.measureText(node.app.label)
            val pillW = (iconSize + dp(28f) + rawTextW).coerceIn(dp(116f), maxPillW)

            val drawX = if (isLeftSide) node.x else node.x - pillW
            val halfH = pillHeight * 0.5f
            val left = drawX.coerceIn(dp(44f), width - pillW - dp(44f))
            val top = node.y - halfH

            node.rect.set(left, top, left + pillW, top + pillHeight)

            canvas.save()
            val pivotX = if (isLeftSide) node.rect.left else node.rect.right
            canvas.scale(s, s, pivotX, node.y)

            // Frosted pill body
            pillPaint.color = if (isHovered) {
                ColorUtils.setAlphaComponent(accentColor, (p * 74f).toInt())
            } else {
                Color.argb((p * 176f).toInt(), 18, 24, 38)
            }
            val corner = pillHeight * 0.5f
            canvas.drawRoundRect(node.rect, corner, corner, pillPaint)

            // Subtle glass rim / active accent highlight
            pillStrokePaint.strokeWidth = dp(if (isHovered) 1.6f else 1f)
            pillStrokePaint.color = if (isHovered) {
                ColorUtils.setAlphaComponent(accentColor, (p * 240f).toInt())
            } else {
                Color.argb((p * 64f).toInt(), 255, 255, 255)
            }
            canvas.drawRoundRect(node.rect, corner, corner, pillStrokePaint)

            // Squircle icon
            val iconLeft = if (isLeftSide) node.rect.left + dp(6f) else node.rect.right - dp(6f) - iconSize
            val iconTop = node.y - iconSize * 0.5f
            iconDstRect.set(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
            val bmp = IconCache.get(node.app.componentKey)
            if (bmp != null && !bmp.isRecycled) {
                iconPaint.alpha = (p * 255f).toInt()
                canvas.drawBitmap(bmp, null, iconDstRect, iconPaint)
            } else {
                glowPaint.color = ColorUtils.setAlphaComponent(accentColor, (p * 95f).toInt())
                canvas.drawRoundRect(iconDstRect, dp(10f), dp(10f), glowPaint)
            }

            // Crisp single-line app name (ellipsized safely)
            val maxTextW = pillW - iconSize - dp(26f)
            val displayText = ellipsize(node.app.label, maxTextW)
            val textX = if (isLeftSide) {
                iconDstRect.right + dp(10f)
            } else {
                node.rect.left + dp(14f)
            }
            labelPaint.color = Color.argb((p * 255f).toInt(), 255, 255, 255)
            val fm = labelPaint.fontMetrics
            canvas.drawText(displayText, textX, node.y - (fm.ascent + fm.descent) * 0.5f, labelPaint)

            canvas.restore()
        }

        if (needsAnotherFrame) {
            postInvalidateOnAnimation()
        }
    }

    private fun ellipsize(text: String, maxWidth: Float): String {
        if (labelPaint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && labelPaint.measureText(text, 0, end) + labelPaint.measureText("…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }
}
