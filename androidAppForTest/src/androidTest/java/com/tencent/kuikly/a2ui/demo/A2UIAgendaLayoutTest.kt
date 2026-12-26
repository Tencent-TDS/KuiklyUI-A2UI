package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager
import com.tencent.kuikly.a2ui.dsl.A2UIHost
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.core.manager.PagerManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@Suppress("DEPRECATION")
class A2UIAgendaLayoutTest {
    private data class Tags(val row: Int, val time: Int, val text: Int, val item: Int)
    private data class Geometry(val row: Float, val time: Float, val text: Float, val item: Float, val nativeRef: Int)

    @Test
    fun timeColumnUsesNaturalTextWidthAndContentTakesRemainingSpace() = assertAgenda(null, false)

    @Test
    fun explicitTimeWidthDoesNotGrow() = assertAgenda(58, false)

    @Test
    fun explicitZeroWeightKeepsTimeColumnFixedInRealLayout() = assertAgenda(58, true)

    private fun assertAgenda(width: Int?, explicitZeroWeight: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val envelope = JSONObject(context.assets.open("v1_0/a2ui_pages/agenda.json").bufferedReader().use { it.readText() })
            .getJSONArray("messages").getJSONObject(0)
        val definitions = envelope.getJSONObject("createSurface").getJSONArray("components")
        for (index in 0 until definitions.length()) {
            val component = definitions.getJSONObject(index)
            if (component.getString("id") == "time_cell") {
                val styles = component.getJSONObject("styles")
                styles.remove("width")
                styles.put("paddingLeft", 8)
                styles.put("paddingRight", 8)
                width?.let { styles.put("width", it) }
                if (explicitZeroWeight) {
                    styles.put("minWidth", requireNotNull(width))
                    component.put("weight", 0)
                }
            }
        }
        val adapter = A2UIProtocolAdapter().apply {
            strictV10 = true
            onProtocolError = { error("Unexpected agenda error: $it") }
        }
        val created = adapter.convertMessage(requireNotNull(SimpleJsonParser.parse(envelope.toString())))
            .filter { it.type == A2UIMessageType.CREATE_COMPONENT }
        val list = created.single { it.viewName == "KRScrollView" }
        val tags = created.filter { it.parentTag == list.tag }.map { row ->
            val cells = created.filter { it.parentTag == row.tag }
            val time = cells[0]
            val text = created.single { it.parentTag == time.tag && it.props?.get("text") != null }
            Tags(row.tag, time.tag, text.tag, cells[1].tag)
        }
        assertEquals(3, tags.size)
        val intent = Intent(context, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_pages")
            putExtra(A2UIComponentTestActivity.EXTRA_SAMPLE_FILE, "agenda.json")
        }
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            lateinit var surface: A2UISurfaceView
            scenario.onActivity { activity ->
                val old = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().single()
                val parent = old.parent as ViewGroup
                val position = parent.indexOfChild(old)
                val params = old.layoutParams
                parent.removeView(old)
                surface = A2UISurfaceView(activity).apply { layoutParams = params }
                parent.addView(surface, position)
                surface.init(A2UIDemoAssetVersion.config("v1_0/a2ui_pages"))
                surface.writeStream(envelope.toString())
                surface.finishStream()
            }
            var geometry = emptyList<Geometry>()
            for (attempt in 0 until 100) {
                instrumentation.waitForIdleSync()
                val latch = CountDownLatch(1)
                val snapshot = AtomicReference<List<Geometry>>(emptyList())
                val failure = AtomicReference<Throwable?>()
                surface.runOnContextThread {
                    try {
                        val hostPagerId = A2UIBridgeManager.getHostPagerIdForDsl(surface.instanceId) ?: surface.instanceId
                        val pager = PagerManager.getPager(hostPagerId) as? A2UIHost
                        if (pager != null) snapshot.set(tags.mapNotNull { tag ->
                            val row = pager.registry.getView(tag.row) ?: return@mapNotNull null
                            val time = pager.registry.getView(tag.time) ?: return@mapNotNull null
                            val text = pager.registry.getView(tag.text) ?: return@mapNotNull null
                            val item = pager.registry.getView(tag.item) ?: return@mapNotNull null
                            Geometry(row.flexNode.layoutFrame.width, time.flexNode.layoutFrame.width,
                                text.flexNode.layoutFrame.width, item.flexNode.layoutFrame.width, time.nativeRef)
                        })
                    } catch (error: Throwable) {
                        failure.set(error)
                    } finally {
                        latch.countDown()
                    }
                }
                assertTrue("Context layout snapshot timed out", latch.await(3, TimeUnit.SECONDS))
                failure.get()?.let { throw AssertionError("Cannot inspect agenda layout", it) }
                geometry = snapshot.get()
                if (geometry.size == 3 && geometry.all { it.row > 0 && it.time > 0 && it.item > 0 }) break
                Thread.sleep(100)
            }
            assertEquals("Missing laid out agenda rows: $geometry", 3, geometry.size)
            geometry.forEach { frame ->
                assertTrue("Agenda row must have available width: $frame", frame.row > 0)
                if (width == null) {
                    assertEquals("Time column must include text width and horizontal padding", frame.text + 16f, frame.time, 1f)
                    assertTrue("Time must not split the row equally: $frame", frame.time < frame.row / 3f)
                } else {
                    assertEquals("Explicit time width must survive flex allocation", width.toFloat(), frame.time, 0.5f)
                }
                assertEquals("Content must take the remaining row width", frame.row - frame.time, frame.item, 1f)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                val density = surface.resources.displayMetrics.density
                geometry.forEach { frame ->
                    val native = requireNotNull(surface.getViewByTag(frame.nativeRef))
                    assertEquals("Native time box must match Core layout", frame.time, native.width / density, 1f)
                }
            }
        }
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
    }
}
