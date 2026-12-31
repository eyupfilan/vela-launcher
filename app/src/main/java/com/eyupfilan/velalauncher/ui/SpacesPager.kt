package com.eyupfilan.velalauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs

/**
 * Physically accurate 1:1 finger-tracked 3-Space horizontal workspace pager:
 *   0 = Widget Alanı (swipe RIGHT from home)
 *   1 = Ana Alan / Living Bento (default)
 *   2 = Çalışma Alanı / Uygulama Kümeleri (swipe LEFT from home)
 *
 * Drag right (deltaX > 0) -> content follows finger right -> pagePos decreases toward 0.
 * Drag left  (deltaX < 0) -> content follows finger left  -> pagePos increases toward 2.
 */
class SpacesPager(
    context: Context,
    private val onPositionChanged: (pagePos: Float) -> Unit,
    private val onSwipeDownHome: () -> Unit
) : ViewGroup(context) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity * 3.0f

    private var currentPage = 1
    private var pagePos = 1f

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragMode = DragMode.NONE
    private var velocityTracker: VelocityTracker? = null
    private var settleAnim: SpringAnimation? = null
    private var locked = false

    private enum class DragMode { NONE, HORIZONTAL, VERTICAL_DOWN }

    fun setLocked(isLocked: Boolean) {
        locked = isLocked
    }

    fun getCurrentPage(): Int = currentPage

    fun snapToPage(page: Int, animated: Boolean = true) {
        val maxPage = (childCount - 1).coerceAtLeast(0)
        val target = page.coerceIn(0, maxPage)
        currentPage = target
        if (!animated) {
            settleAnim?.cancel()
            setPosition(target.toFloat())
            return
        }
        animateTo(target.toFloat(), 0f)
    }

    private fun setPosition(value: Float) {
        val maxPage = (childCount - 1).coerceAtLeast(0).toFloat()
        pagePos = value.coerceIn(-0.22f, maxPage + 0.22f)
        applyTransforms()
        onPositionChanged(pagePos.coerceIn(0f, maxPage))
    }

    private fun applyTransforms() {
        val w = width.toFloat()
        if (w <= 0f) return
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val offset = i - pagePos
            val absOff = abs(offset).coerceIn(0f, 1.5f)
            // Exact physical follow: page to the left sits at -w, page to the right sits at +w
            child.translationX = offset * w
            val scale = (1f - absOff * 0.055f).coerceIn(0.92f, 1f)
            child.scaleX = scale
            child.scaleY = scale
            child.alpha = (1f - absOff * 0.55f).coerceIn(0f, 1f)
            child.visibility = if (abs(offset) >= 1.04f) View.INVISIBLE else View.VISIBLE
        }
    }

    private fun animateTo(target: Float, startVelocityPagesPerSec: Float) {
        settleAnim?.cancel()
        val prop = object : FloatPropertyCompat<SpacesPager>("pagePos") {
            override fun getValue(targetView: SpacesPager): Float = targetView.pagePos
            override fun setValue(targetView: SpacesPager, value: Float) = targetView.setPosition(value)
        }
        settleAnim = SpringAnimation(this, prop, target).apply {
            spring = SpringForce(target).apply {
                stiffness = 380f
                dampingRatio = 0.86f
            }
            setMinimumVisibleChange(0.001f)
            setStartVelocity(startVelocityPagesPerSec)
            start()
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (locked) return false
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
                    dragMode = DragMode.HORIZONTAL
                    lastX = ev.x
                    return true
                }
                if (currentPage == 1 && dy > touchSlop * 2.5f && dy > abs(dx) * 1.8f) {
                    dragMode = DragMode.VERTICAL_DOWN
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
        if (locked) return false
        velocityTracker?.addMovement(ev)
        val maxPage = (childCount - 1).coerceAtLeast(0)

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
                    } else if (currentPage == 1 && dy > touchSlop * 2.5f && dy > abs(dx) * 1.8f) {
                        dragMode = DragMode.VERTICAL_DOWN
                    }
                }
                if (dragMode == DragMode.HORIZONTAL && width > 0) {
                    val deltaX = ev.x - lastX
                    lastX = ev.x
                    // SUBTRACT deltaX so pages physically follow the finger!
                    val rawNext = pagePos - (deltaX / width.toFloat())
                    val damped = when {
                        rawNext < 0f -> rawNext * 0.30f
                        rawNext > maxPage -> maxPage + (rawNext - maxPage) * 0.30f
                        else -> rawNext
                    }
                    setPosition(damped)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000)
                val vx = velocityTracker?.xVelocity ?: 0f
                val dy = ev.y - downY

                if (dragMode == DragMode.HORIZONTAL) {
                    val target = when {
                        // Fling RIGHT (vx > 0) -> move to LEFT page (currentPage - 1)
                        vx > minFlingVelocity -> (currentPage - 1).coerceAtLeast(0)
                        // Fling LEFT  (vx < 0) -> move to RIGHT page (currentPage + 1)
                        vx < -minFlingVelocity -> (currentPage + 1).coerceAtMost(maxPage)
                        else -> kotlin.math.round(pagePos).toInt().coerceIn(0, maxPage)
                    }
                    currentPage = target
                    val velPagesPerSec = if (width > 0) -vx / width.toFloat() else 0f
                    animateTo(target.toFloat(), velPagesPerSec)
                } else if (dragMode == DragMode.VERTICAL_DOWN && ev.actionMasked == MotionEvent.ACTION_UP && dy > touchSlop * 3) {
                    onSwipeDownHome()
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
