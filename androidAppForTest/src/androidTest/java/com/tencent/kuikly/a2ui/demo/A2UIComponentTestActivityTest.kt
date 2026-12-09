package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.core.global.GlobalFunctions
import com.tencent.kuikly.core.manager.BridgeManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UIComponentTestActivityTest {
    @Test
    fun directLegacyDirectoryRendersNativeContent() {
        assertDirectoryRenders("v0_9/a2ui_components/text")
    }

    @Test
    fun directV10DirectoryRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_components/text")
    }

    @Test
    fun existingRootAndSubdirectoryEntryStillRendersNativeContent() {
        assertDirectoryRenders("v0_9/a2ui_components", "text")
    }

    @Test
    fun migratedWeatherRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_examples")
    }

    @Test
    fun migratedChildListRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_databinding_tests/03_child_list_template")
    }

    @Test
    fun originalPieReproRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_chart_repro/original")
    }

    @Test
    fun staticPieControlRendersNativeContent() {
        assertDirectoryRenders("v1_0/a2ui_chart_repro/no_animation")
    }

    @Test
    fun animatedPieDrawsAllFourSectors() {
        assertPieSectorsRender("v1_0/a2ui_chart_repro/original")
    }

    @Test
    fun staticPieDrawsAllFourSectors() {
        assertPieSectorsRender("v1_0/a2ui_chart_repro/no_animation")
    }

    @Test
    fun pieWithoutAnimationOptionsDrawsAllFourSectors() {
        assertPieSectorsRender("v1_0/a2ui_chart_repro/original", omitAnimation = true)
    }

    @Test
    @Suppress("DEPRECATION")
    fun standaloneTimersUsePagerContextAndRespectCancellationAndDestroy() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val intent = Intent(context, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_chart_repro/no_animation")
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
        }
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            lateinit var surface: A2UISurfaceView
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                surface = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().single()
            }
            val fired = CountDownLatch(1)
            val correctContext = AtomicBoolean(false)
            val calls = AtomicInteger(0)
            surface.runOnContextThread {
                val ref = GlobalFunctions.createFunction(surface.instanceId) {
                    correctContext.set(Looper.myLooper() != Looper.getMainLooper() && BridgeManager.currentPageId == surface.instanceId)
                    calls.incrementAndGet()
                    fired.countDown()
                    false
                }
                BridgeManager.setTimeout(surface.instanceId, 16f, ref)
            }
            assertTrue("Native timer must dispatch its real Core callback", fired.await(3, TimeUnit.SECONDS))
            assertTrue("Callback must run in the owning pager Context", correctContext.get())
            val cancelled = CountDownLatch(1)
            surface.runOnContextThread {
                val ref = GlobalFunctions.createFunction(surface.instanceId) { calls.incrementAndGet(); false }
                BridgeManager.setTimeout(surface.instanceId, 16f, ref)
                GlobalFunctions.destroyGlobalFunction(surface.instanceId, ref)
                val barrier = GlobalFunctions.createFunction(surface.instanceId) { cancelled.countDown(); false }
                BridgeManager.setTimeout(surface.instanceId, 100f, barrier)
            }
            assertTrue(cancelled.await(3, TimeUnit.SECONDS))
            assertEquals("Cancelled callback must not fire", 1, calls.get())
            val scheduled = CountDownLatch(1)
            surface.runOnContextThread {
                val ref = GlobalFunctions.createFunction(surface.instanceId) { calls.incrementAndGet(); false }
                BridgeManager.setTimeout(surface.instanceId, 300f, ref)
                scheduled.countDown()
            }
            assertTrue(scheduled.await(3, TimeUnit.SECONDS))
            scenario.onActivity { surface.destroy() }
            Thread.sleep(500)
            assertEquals("Destroyed surface must not receive pending callbacks", 1, calls.get())
        }
    }

    private fun assertPieSectorsRender(directory: String, omitAnimation: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val colors = listOf("#3A6DF0", "#7A3FD8", "#F2994A", "#27AE60").map(Color::parseColor)
        val minimumPixels = (400 * context.resources.displayMetrics.density.let { it * it }).toInt()
        val intent = Intent(context, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, directory)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, "饼图像素回归")
        }
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            if (omitAnimation) {
                val wire = JSONObject(context.assets.open("$directory/1_pie_original.json").bufferedReader().use { it.readText() })
                    .getJSONArray("messages").getJSONObject(0)
                wire.getJSONObject("createSurface").getJSONArray("components").getJSONObject(0)
                    .getJSONObject("options").remove("animation")
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val previous = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().single()
                    val parent = previous.parent as ViewGroup
                    val index = parent.indexOfChild(previous)
                    val replacement = A2UISurfaceView(activity).apply { layoutParams = previous.layoutParams }
                    parent.removeView(previous)
                    parent.addView(replacement, index)
                    replacement.init()
                    replacement.writeStream(wire.toString())
                    replacement.finishStream()
                }
            }
            var counts = List(colors.size) { 0 }
            var dimensions = "not laid out"
            repeat(60) {
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val surface = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().singleOrNull()
                    if (surface != null && surface.width > 0 && surface.height > 0) {
                        dimensions = "${surface.width}x${surface.height}"
                        val bitmap = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
                        try {
                            surface.draw(Canvas(bitmap))
                            val pixels = IntArray(bitmap.width * bitmap.height)
                            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                            counts = colors.map { color -> pixels.count { it == color } }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
                if (counts.all { it > minimumPixels }) return
                Thread.sleep(100)
            }
            assertTrue("$directory: surface=$dimensions, sectorPixels=$counts, minimum=$minimumPixels; legend dots alone must not pass", counts.all { it > minimumPixels })
        }
    }

    @Test
    fun pieControlOnlyChangesAnimationEnabled() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        fun readMessages(path: String) = JSONObject(assets.open(path).bufferedReader().use { it.readText() }).getJSONArray("messages")
        val original = readMessages("v1_0/a2ui_chart_repro/original/1_pie_original.json")
        val control = readMessages("v1_0/a2ui_chart_repro/no_animation/1_pie_no_animation.json")
        assertEquals(1, original.length())
        val envelope = original.getJSONObject(0)
        assertEquals("1.0", envelope.getString("version"))
        val surface = envelope.getJSONObject("createSurface")
        assertEquals("kuikly_a2ui_catalog_v1_0.json", surface.getString("catalogId"))
        val components = surface.getJSONArray("components")
        assertEquals(6, components.length())
        val chart = components.getJSONObject(0)
        assertEquals("chart", chart.getString("id"))
        assertEquals("pie", chart.getString("type"))
        assertEquals(240, chart.getJSONObject("styles").getInt("height"))
        val data = chart.getJSONArray("chartData")
        assertEquals(4, data.length())
        assertEquals(listOf(42, 26, 18, 14), (0 until data.length()).map { data.getJSONObject(it).getInt("value") })
        assertEquals(listOf("#3A6DF0", "#7A3FD8", "#F2994A", "#27AE60"), (0 until data.length()).map { data.getJSONObject(it).getString("color") })
        val options = chart.getJSONObject("options")
        assertEquals("100%", options.getString("centerText"))
        val animation = options.getJSONObject("animation")
        assertTrue(animation.getBoolean("enabled"))
        assertEquals("auto", animation.getString("mode"))
        assertEquals(800, animation.getInt("durationMs"))
        assertEquals("easeOut", animation.getString("easing"))
        animation.put("enabled", false)
        assertJsonEqual(original, control)
    }

    private fun assertJsonEqual(expected: Any?, actual: Any?) {
        when (expected) {
            is JSONObject -> {
                assertTrue(actual is JSONObject)
                actual as JSONObject
                val keys = expected.keys().asSequence().toSet()
                assertEquals(keys, actual.keys().asSequence().toSet())
                keys.forEach { assertJsonEqual(expected.get(it), actual.get(it)) }
            }
            is org.json.JSONArray -> {
                assertTrue(actual is org.json.JSONArray)
                actual as org.json.JSONArray
                assertEquals(expected.length(), actual.length())
                for (index in 0 until expected.length()) assertJsonEqual(expected.get(index), actual.get(index))
            }
            else -> assertEquals(expected, actual)
        }
    }

    @Test
    fun everyVersionedAssetCanBeListedReadAndValidatedOnDevice() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        fun visit(directory: String): Int {
            var count = 0
            for (name in assets.list(directory).orEmpty()) {
                val path = "$directory/$name"
                if (name.endsWith(".json")) {
                    val document = JSONObject(assets.open(path).bufferedReader().use { it.readText() })
                    val messages = document.getJSONArray("messages")
                    A2UIDemoAssetVersion.validate((0 until messages.length()).map {
                        messages.optJSONObject(it)?.optString("version")
                    }, directory)
                    count++
                } else if (assets.list(path).orEmpty().isNotEmpty()) {
                    count += visit(path)
                }
            }
            return count
        }
        assertTrue(visit("v0_9") > 0)
        assertTrue(visit("v1_0") > 0)
    }

    private fun assertDirectoryRenders(root: String, child: String = "") {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val directory = if (child.isEmpty()) root else "$root/$child"
        val expectedCount = context.assets.list(directory).orEmpty().count { it.endsWith(".json") }
        assertTrue("Missing test assets: $directory", expectedCount > 0)
        val intent = Intent(context, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, root)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, child)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, directory.substringAfterLast('/'))
        }
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            var state = ""
            repeat(100) {
                instrumentation.waitForIdleSync()
                var ready = false
                scenario.onActivity { activity ->
                    val surfaces = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().toList()
                    state = "surfaces=${surfaces.size}, expected=$expectedCount, content=${surfaces.map { "${it.width}x${it.height}/${it.childCount}" }}"
                    ready = surfaces.size == expectedCount && surfaces.all { it.width > 0 && it.height > 0 && it.childCount > 0 }
                }
                if (ready) return
                Thread.sleep(100)
            }
            scenario.onActivity { activity ->
                val surfaces = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().toList()
                assertEquals("$directory: $state", expectedCount, surfaces.size)
                assertTrue("$directory: $state", surfaces.all { it.width > 0 && it.height > 0 && it.childCount > 0 })
            }
        }
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
        }
    }
}
