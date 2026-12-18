package com.tencent.kuikly.a2ui.render.android

import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.NestedScrollingParentHelper
import androidx.core.view.ViewCompat
import com.tencent.kuikly.core.render.android.expand.component.KRView
import com.tencent.kuikly.core.render.android.expand.component.list.KRRecyclerView
import kotlin.math.abs
import kotlin.math.roundToInt

internal class A2UINestedScrollHostView(context: Context) : KRView(context), NestedScrollingParent3 {
    private val nestedHelper = NestedScrollingParentHelper(this)
    private val configuration = ViewConfiguration.get(context)
    private var touchList: KRRecyclerView? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var handoff = false
    private var velocity: VelocityTracker? = null
    private var lastConsumer: KRRecyclerView? = null

    private fun scrollParents(target: KRRecyclerView): List<KRRecyclerView> {
        val result = mutableListOf<KRRecyclerView>()
        var ancestor = target.parent
        while (ancestor is View) {
            if (ancestor is KRRecyclerView && ancestor.directionRow == target.directionRow && ancestor.isScrollEnabled()) {
                result.add(ancestor)
                if (!ancestor.isScrollWithParent()) break
            }
            ancestor = ancestor.parent
        }
        return result
    }

    private fun findList(view: View, x: Int, y: Int): KRRecyclerView? {
        val rect = Rect()
        if (!view.isShown || !view.getGlobalVisibleRect(rect) || !rect.contains(x, y)) return null
        if (view is ViewGroup) {
            for (index in view.childCount - 1 downTo 0) {
                findList(view.getChildAt(index), x, y)?.let { return it }
            }
        }
        return (view as? KRRecyclerView)?.takeIf { it.isScrollEnabled() && it.isScrollWithParent() }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touchList = findList(this, event.rawX.toInt(), event.rawY.toInt())
            downX = event.rawX
            downY = event.rawY
            lastX = downX
            lastY = downY
            handoff = false
            lastConsumer = null
            velocity?.recycle()
            velocity = VelocityTracker.obtain()
        }
        velocity?.addMovement(event)
        val handled = super.dispatchTouchEvent(event)
        lastX = event.rawX
        lastY = event.rawY
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            finishTouch()
        }
        return handled
    }

    private fun finishTouch() {
        velocity?.recycle()
        velocity = null
        touchList = null
        lastConsumer = null
        handoff = false
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun onDetachedFromWindow() {
        finishTouch()
        super.onDetachedFromWindow()
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (handoff) return true
        val list = touchList ?: return super.onInterceptTouchEvent(event)
        if (event.actionMasked != MotionEvent.ACTION_MOVE || event.pointerCount != 1) {
            return super.onInterceptTouchEvent(event)
        }
        val delta = (if (list.directionRow) lastX - event.rawX else lastY - event.rawY).roundToInt()
        val distance = if (list.directionRow) abs(event.rawX - downX) else abs(event.rawY - downY)
        val cross = if (list.directionRow) abs(event.rawY - downY) else abs(event.rawX - downX)
        val mode = A2UIScrollRenderView.mode(list, delta)
        if (delta != 0 && distance > configuration.scaledTouchSlop && distance > cross && mode != "SELF_ONLY" &&
            (mode == "PARENT_FIRST" || !canScroll(list, delta)) && scrollParents(list).any { canScroll(it, delta) }) {
            handoff = true
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (touchList != null) {
            super.requestDisallowInterceptTouchEvent(false)
            parent?.requestDisallowInterceptTouchEvent(disallowIntercept)
        } else {
            super.requestDisallowInterceptTouchEvent(disallowIntercept)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val list = touchList
        if (!handoff || list == null) return super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_MOVE && event.pointerCount == 1) {
            val delta = (if (list.directionRow) lastX - event.rawX else lastY - event.rawY).roundToInt()
            val mode = A2UIScrollRenderView.mode(list, delta)
            val targets = when (mode) {
                "SELF_ONLY" -> listOf(list)
                "PARENT_FIRST" -> scrollParents(list) + list
                else -> listOf(list) + scrollParents(list)
            }
            consume(targets, list.directionRow, delta)
        } else if (event.actionMasked == MotionEvent.ACTION_UP) {
            velocity?.computeCurrentVelocity(1000, configuration.scaledMaximumFlingVelocity.toFloat())
            val speed = -((if (list.directionRow) velocity?.xVelocity else velocity?.yVelocity) ?: 0f).roundToInt()
            if (abs(speed) >= configuration.scaledMinimumFlingVelocity) {
                lastConsumer?.fling(if (list.directionRow) speed else 0, if (list.directionRow) 0 else speed)
            }
        }
        return true
    }

    private fun canScroll(list: KRRecyclerView, delta: Int): Boolean =
        if (list.directionRow) list.canScrollHorizontally(delta) else list.canScrollVertically(delta)

    private fun consume(targets: List<KRRecyclerView>, horizontal: Boolean, delta: Int): Int {
        var remaining = delta
        for (list in targets) {
            if (remaining == 0) break
            val before = if (horizontal) list.computeHorizontalScrollOffset() else list.computeVerticalScrollOffset()
            if (horizontal) list.scrollBy(remaining, 0) else list.scrollBy(0, remaining)
            val after = if (horizontal) list.computeHorizontalScrollOffset() else list.computeVerticalScrollOffset()
            val consumed = after - before
            if (consumed != 0) lastConsumer = list
            remaining -= consumed
        }
        return delta - remaining
    }

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean {
        val list = target as? KRRecyclerView ?: return false
        val axis = if (list.directionRow) ViewCompat.SCROLL_AXIS_HORIZONTAL else ViewCompat.SCROLL_AXIS_VERTICAL
        return list.isScrollWithParent() && axes and axis != 0 && scrollParents(list).isNotEmpty()
    }

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) {
        nestedHelper.onNestedScrollAccepted(child, target, axes, type)
        parent?.requestDisallowInterceptTouchEvent(true)
    }

    override fun onStopNestedScroll(target: View, type: Int) {
        nestedHelper.onStopNestedScroll(target, type)
        if (!handoff && nestedHelper.nestedScrollAxes == 0) parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
        val list = target as? KRRecyclerView ?: return
        val delta = if (list.directionRow) dx else dy
        if (delta == 0) return
        val mode = A2UIScrollRenderView.mode(list, delta)
        if (mode == "PARENT_FIRST" || mode == "SELF_FIRST" && !canScroll(list, delta)) {
            consumed[if (list.directionRow) 0 else 1] += consume(scrollParents(list), list.directionRow, delta)
        }
    }

    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int,
        dyUnconsumed: Int, type: Int, consumed: IntArray) {
        val list = target as? KRRecyclerView ?: return
        val delta = if (list.directionRow) dxUnconsumed else dyUnconsumed
        if (delta != 0 && A2UIScrollRenderView.mode(list, delta) != "SELF_ONLY") {
            consumed[if (list.directionRow) 0 else 1] += consume(scrollParents(list), list.directionRow, delta)
        }
    }

    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int,
        dyUnconsumed: Int, type: Int) = onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed,
        dyUnconsumed, type, IntArray(2))
    override fun onStartNestedScroll(child: View, target: View, axes: Int): Boolean =
        onStartNestedScroll(child, target, axes, ViewCompat.TYPE_TOUCH)
    override fun onNestedScrollAccepted(child: View, target: View, axes: Int) =
        onNestedScrollAccepted(child, target, axes, ViewCompat.TYPE_TOUCH)
    override fun onStopNestedScroll(target: View) = onStopNestedScroll(target, ViewCompat.TYPE_TOUCH)
    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) =
        onNestedPreScroll(target, dx, dy, consumed, ViewCompat.TYPE_TOUCH)
    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int,
        dyUnconsumed: Int) = onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed,
        ViewCompat.TYPE_TOUCH)
    override fun getNestedScrollAxes(): Int = nestedHelper.nestedScrollAxes
    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean = false
    override fun onNestedFling(target: View, velocityX: Float, velocityY: Float, consumed: Boolean): Boolean = false

    companion object {
        const val VIEW_NAME = "A2UINestedScrollHost"
    }
}
