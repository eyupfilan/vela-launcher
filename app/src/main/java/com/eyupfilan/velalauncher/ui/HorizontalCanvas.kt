package com.eyupfilan.velalauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs

/**
 * Ultra-smooth 1:1 finger-tracked horizontal canvas connecting:
 *   Page 0 = Modules & Real Widgets (swipe right from home)
 *   Page 1 = Breathing Home Canvas (default resting surface)
 *
 * Uses spring physics with velocity hand-off, depth scaling, and parallax callbacks
 * for flagship 120Hz fluidity — zero ViewPager2 overhead.
 */
class HorizontalCanvas(
    context: Context,
    private val onProgressChanged: (pageProgress: Float) -> Unit, // 0 = Modules, 1 = Home
    private val onVerticalGesture: (deltaY: Float, velocityY: Float) -> Unit
) : ViewGroup(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity * 3.5f

    private var currentPage = 1 // Start on Home (page 1)
    private var progress = 1f   // 0f = Modules, 1f = Home

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragMode = DragMode.NONE
    private var velocityTracker: VelocityTracker? = null
    private var settleAnim: SpringAnimation? = null

    private var isInteractionLocked = false

    private enum class DragMode { NONE, HORIZONTAL, VERTICAL }

    fun setLocked(locked: Boolean) {
        isInteractionLocked = locked
    }

    fun getCurrentPage(): Int = currentPage

    fun snapToPage(page: Int, animated: Boolean = true) {
        val target = page.coerceIn(0, 1)
        currentPage = target
        val targetProgress = target.toFloat()
        if (!animated) {
            settleAnim?.cancel()
            setProgress(targetProgress)
            return
        }
        animateTo(targetProgress, 0f)
    }

    private fun setProgress(value: Float) {
        progress = value.coerceIn(-0.18f, 1.18f)
        applyTransforms()
        onProgressChanged(progress.coerceIn(0f, 1f))
    }

    private fun applyTransforms() {
        if (childCount < 2 || width == 0) return
        val modulesView = getChildAt(0)
        val homeView = getChildAt(1)
        val w = width.toFloat()

        // Modules slides in from left with subtle zoom depth
        modulesView.translationX = -progress * w
        val modScale = 0.94f + (1f - progress.coerceIn(0f, 1f)) * 0.06f
        modulesView.scaleX = modScale
        modulesView.scaleY = modScale
        modulesView.alpha = (1f - progress.coerceIn(0f, 1f) * 0.85f).coerceIn(0f, 1f)

        // Home gently recedes and scales down as Modules enters
        homeView.translationX = (1f - progress) * w * 0.45f
        val homeScale = 0.90f + progress.coerceIn(0f, 1f) * 0.10f
        homeView.scaleX = homeScale
        homeView.scaleY = homeScale
        homeView.alpha = (0.18f + progress.coerceIn(0f, 1f) * 0.82f).coerceIn(0f, 1f)

        // Avoid redundant GPU work on hidden page
        modulesView.visibility = if (progress > 0.995f) View.INVISIBLE else View.VISIBLE
        homeView.visibility = if (progress < 0.005f) View.INVISIBLE else View.VISIBLE
    }

    private fun animateTo(target: Float, initialVelocityProgressPerSec: Float) {
        settleAnim?.cancel()
        val anim = SpringAnimation(this, object : androidx.dynamicanimation.animation.FloatPropertyCompat<HorizontalCanvas>("pageProgress") {
            override fun getValue(targetView: HorizontalCanvas): Float = targetView.progress
            override fun setValue(targetView: HorizontalCanvas, value: Float) = targetView.setProgress(value)
        }, target).apply {
            spring = SpringForce(target).apply {
                stiffness = 380f
                dampingRatio = 0.86f
            }
            setMinimumVisibleChange(0.001f)
            setStartVelocity(initialVelocityProgressPerSec)
        }
        settleAnim = anim
        anim.start()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (isInteractionLocked) return false

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                settleAnim?.cancel()
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                dragMode = DragMode.NONE
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.25f) {
                    // Only intercept horizontal drags inside the canvas bounds
                    dragMode = DragMode.HORIZONTAL
                    lastX = ev.x
                    return true
                }
                if (currentPage == 1 && abs(dy) > touchSlop * 2.2f && abs(dy) > abs(dx) * 1.6f) {
                    dragMode = DragMode.VERTICAL
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragMode = DragMode.NONE
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (isInteractionLocked) return false
        velocityTracker?.addMovement(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (dragMode == DragMode.NONE) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                        dragMode = DragMode.HORIZONTAL
                        lastX = ev.x
                    } else if (currentPage == 1 && abs(dy) > touchSlop * 2.2f && abs(dy) > abs(dx) * 1.5f) {
                        dragMode = DragMode.VERTICAL
                    }
                }

                if (dragMode == DragMode.HORIZONTAL && width > 0) {
                    val deltaX = ev.x - lastX
                    lastX = ev.x
                    // Rubber-band resistance at outer bounds
                    val rawNext = progress + (deltaX / width.toFloat())
                    val damped = if (rawNext < 0f) rawNext * 0.35f else if (rawNext > 1f) 1f + (rawNext - 1f) * 0.35f else rawNext
                    setProgress(damped)
                    return true
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val vy = velocityTracker?.yVelocity ?: 0f
                val dy = ev.y - downY

                when (dragMode) {
                    DragMode.HORIZONTAL -> {
                        val target = when {
                            vx > minFlingVelocity -> 1
                            vx < -minFlingVelocity -> 0
                            progress >= 0.5f -> 1
                            else -> 0
                        }
                        currentPage = target
                        val vp = if (width > 0) vx / width.toFloat() else 0f
                        animateTo(target.toFloat(), vp)
                    }
                    DragMode.VERTICAL -> {
                        if (currentPage == 1 && ev.actionMasked == MotionEvent.ACTION_UP) {
                            onVerticalGesture(dy, vy)
                        }
                    }
                    DragMode.NONE -> Unit
                }

                dragMode = DragMode.NONE
                velocityTracker?.recycle()
                velocityTracker = null
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val exactW = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val exactH = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            getChildAt(i).measure(exactW, exactH)
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        for (i in 0 until childCount) {
            getChildAt(i).layout(0, 0, w, h)
        }
        applyTransforms()
    }
}
