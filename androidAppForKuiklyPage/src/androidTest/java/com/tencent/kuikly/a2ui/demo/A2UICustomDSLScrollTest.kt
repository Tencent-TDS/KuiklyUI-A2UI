package com.tencent.kuikly.a2ui.demo

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.core.render.android.expand.component.list.KRRecyclerView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UICustomDSLScrollTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val observations = mutableListOf<String>()

    private fun scrollers(view: View): List<KRRecyclerView> {
        val result = mutableListOf<KRRecyclerView>()
        if (view is KRRecyclerView) result.add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) result.addAll(scrollers(view.getChildAt(index)))
        return result
    }

    private fun snapshot(activity: Activity, label: String): List<Int> {
        var offsets = emptyList<Int>()
        instrumentation.runOnMainSync {
            val views = scrollers(activity.window.decorView)
            offsets = views.map { it.computeVerticalScrollOffset() }
            observations.add(label + views.mapIndexed { index, view ->
                val rect = Rect()
                view.getGlobalVisibleRect(rect)
                val content = view.getChildAt(0)
                "\n$index rect=$rect height=${view.height} range=${view.computeVerticalScrollRange()} " +
                    "extent=${view.computeVerticalScrollExtent()} offset=${view.computeVerticalScrollOffset()} " +
                    "reported=${view.contentOffsetY} axes=${view.nestedScrollAxes} " +
                    "up=${view.canScrollVertically(-1)} down=${view.canScrollVertically(1)} " +
                    "contentTop=${content?.top} translation=${content?.translationY}"
            }.joinToString(""))
            android.util.Log.i("A2UIScrollTest", observations.last())
        }
        return offsets
    }

    private fun drag(x: Float, fromY: Float, toY: Float, pauseBeforeRelease: Boolean = true) {
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int, y: Float) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            instrumentation.sendPointerSync(event)
            event.recycle()
        }
        send(MotionEvent.ACTION_DOWN, fromY)
        for (step in 1..30) {
            SystemClock.sleep(20)
            send(MotionEvent.ACTION_MOVE, fromY + (toY - fromY) * step / 30f)
        }
        if (pauseBeforeRelease) SystemClock.sleep(180)
        send(MotionEvent.ACTION_UP, toY)
        SystemClock.sleep(350)
        instrumentation.waitForIdleSync()
    }

    @Test
    fun listCanReturnToTheTopAfterReachingTheBottom() = checkReturnToTop(true)

    @Test
    fun listCanReverseDirectionAfterFlingingToTheBottom() = checkReturnToTop(false)

    private fun checkReturnToTop(pauseBeforeRelease: Boolean) {
        val intent = Intent(instrumentation.targetContext, A2UISurfaceDSLDemoActivity::class.java)
            .putExtra("a2uiPageName", "A2UICustomDSL")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent)
        try {
            SystemClock.sleep(1500)
            instrumentation.waitForIdleSync()
            var viewport = Rect()
            instrumentation.runOnMainSync {
                val views = scrollers(activity.window.decorView)
                assertTrue("Expected outer Scroller and protocol List, found ${views.size}", views.size >= 2)
                views.first().getGlobalVisibleRect(viewport)
            }
            snapshot(activity, "initial")
            val x = viewport.centerX().toFloat()
            val top = viewport.top + viewport.height() * 0.25f
            val bottom = viewport.bottom - viewport.height() * 0.1f
            repeat(8) { drag(x, bottom, top, pauseBeforeRelease); snapshot(activity, "toward-bottom-$it") }
            val before = snapshot(activity, "at-bottom")
            repeat(2) { drag(x, top, bottom, pauseBeforeRelease); snapshot(activity, "reverse-$it") }
            val reversed = snapshot(activity, "after-two-reverse-drags")
            assertTrue(observations.joinToString("\n"), reversed.sum() < before.sum())
            repeat(12) { drag(x, top, bottom, pauseBeforeRelease); snapshot(activity, "toward-top-$it") }
            val after = snapshot(activity, "after-return")
            assertTrue(observations.joinToString("\n"), before.first() > 0 && after.first() < before.first())
            assertTrue(observations.joinToString("\n"), after.all { it <= 2 })
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
