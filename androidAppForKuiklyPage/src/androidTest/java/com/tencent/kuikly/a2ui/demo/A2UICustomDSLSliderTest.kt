package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.core.render.android.expand.component.list.KRRecyclerView
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class A2UICustomDSLSliderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun descendants(view: View): List<View> = buildList {
        add(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) addAll(descendants(view.getChildAt(index)))
        }
    }

    @Test
    fun sliderFollowsDragAndCommitsTheFinalModelValue() {
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext,
            A2UISurfaceDSLDemoActivity::class.java)
            .putExtra("a2uiPageName", "A2UICustomDSL")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            SystemClock.sleep(1500)
            instrumentation.waitForIdleSync()
            lateinit var slider: ViewGroup
            lateinit var outer: KRRecyclerView
            instrumentation.runOnMainSync {
                val views = descendants(activity.window.decorView)
                outer = views.filterIsInstance<KRRecyclerView>().first()
                val candidates = views.filterIsInstance<ViewGroup>().filter { group ->
                    group.childCount == 3 && group.width > 100 * activity.resources.displayMetrics.density &&
                        abs(group.height / activity.resources.displayMetrics.density - 40f) < 2f &&
                        (0..2).all { (group.getChildAt(it) as? ViewGroup)?.childCount == 1 }
                }
                assertEquals("Expected the protocol Slider, candidates=${candidates.map { it.javaClass.name }}", 1, candidates.size)
                slider = candidates.single()
                val sliderPosition = IntArray(2)
                val outerPosition = IntArray(2)
                slider.getLocationOnScreen(sliderPosition)
                outer.getLocationOnScreen(outerPosition)
                outer.scrollBy(0, sliderPosition[1] - outerPosition[1] - outer.height / 2)
            }
            SystemClock.sleep(300)
            val downTime = SystemClock.uptimeMillis()
            val errors = mutableListOf<Float>()
            val injectionTimes = mutableListOf<Long>()
            var initialOuterOffset = 0
            instrumentation.runOnMainSync { initialOuterOffset = outer.computeVerticalScrollOffset() }
            fun send(action: Int, fraction: Float) {
                val rect = Rect()
                instrumentation.runOnMainSync { assertTrue(slider.getGlobalVisibleRect(rect)) }
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                    rect.left + slider.width * fraction, rect.exactCenterY(), 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                val start = SystemClock.uptimeMillis()
                instrumentation.sendPointerSync(event)
                injectionTimes.add(SystemClock.uptimeMillis() - start)
                event.recycle()
            }
            send(MotionEvent.ACTION_DOWN, 0.2f)
            for (fraction in (1..30).map { 0.2f + 0.6f * it / 30f } + (1..30).map { 0.8f - 0.6f * it / 30f }) {
                send(MotionEvent.ACTION_MOVE, fraction)
                SystemClock.sleep(32)
                instrumentation.runOnMainSync {
                    val thumb = slider.getChildAt(2)
                    val thumbPosition = IntArray(2)
                    val sliderPosition = IntArray(2)
                    thumb.getLocationOnScreen(thumbPosition)
                    slider.getLocationOnScreen(sliderPosition)
                    errors.add(abs((thumbPosition[0] + thumb.width / 2f - sliderPosition[0]) / slider.width - fraction))
                }
            }
            send(MotionEvent.ACTION_UP, 0.2f)
            SystemClock.sleep(500)
            instrumentation.waitForIdleSync()
            val sorted = errors.sorted()
            val p95 = sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.lastIndex)]
            android.util.Log.i("A2UISliderTest", "samples=${errors.size} errorP95=$p95 errorMax=${errors.maxOrNull()} injectionMaxMs=${injectionTimes.maxOrNull()}")
            instrumentation.runOnMainSync {
                val texts = descendants(activity.window.decorView).mapNotNull { view ->
                    if (view is TextView) view.text.toString()
                    else view.javaClass.methods.firstOrNull { (it.name == "getText" || it.name.startsWith("getText$")) && it.parameterCount == 0 }
                        ?.invoke(view)?.toString()
                }
                val preview = texts.firstOrNull { it.startsWith("sendDataModel 回调：") && it.contains("→") }
                assertTrue("Missing model callback: texts=$texts", preview != null)
                val model = JSONObject(preview!!.substringAfter("→").trim())
                assertEquals(4.0, model.getJSONObject("form").getDouble("count"), 0.6)
                assertEquals("Horizontal Slider drag must not scroll the host", initialOuterOffset, outer.computeVerticalScrollOffset())
            }
            assertTrue("Slider lags behind the finger: p95=$p95 errors=$errors", p95 < 0.12f)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
