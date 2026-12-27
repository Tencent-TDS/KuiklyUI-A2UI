package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager
import com.tencent.kuikly.a2ui.dsl.A2UIHost
import com.tencent.kuikly.a2ui.bridge.A2UIKotlinMethod
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.a2ui.views.DateTimeInputView
import com.tencent.kuikly.core.layout.FlexJustifyContent
import com.tencent.kuikly.core.manager.PagerManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class A2UILiveInvitationDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private data class Frame(val x: Float, val width: Float, val height: Float, val ref: Int)
    private data class Snapshot(val main: Frame, val preview: Frame, val card: Frame, val date: String, val displayDate: String, val startAligned: Boolean, val previewTexts: List<String>)
    private fun descendants(view: View): List<View> = buildList {
        add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(descendants(view.getChildAt(index)))
    }
    private fun onContext(surface: A2UISurfaceView, action: (A2UIHost) -> Unit) {
        val latch = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        surface.runOnContextThread {
            try {
                val id = A2UIBridgeManager.getHostPagerIdForDsl(surface.instanceId) ?: surface.instanceId
                action(requireNotNull(PagerManager.getPager(id) as? A2UIHost))
            } catch (error: Throwable) { failure.set(error) } finally { latch.countDown() }
        }
        assertTrue("Context callback timed out", latch.await(3, TimeUnit.SECONDS))
        failure.get()?.let { throw AssertionError("Live Invitation context failed", it) }
    }
    private fun snapshot(surface: A2UISurfaceView, tags: Map<String, Int>): Snapshot {
        var result: Snapshot? = null
        onContext(surface) { host ->
            fun frame(key: String): Frame {
                val view = requireNotNull(host.registry.getView(tags.getValue(key)))
                val f = view.flexNode.layoutFrame
                return Frame(f.x, f.width, f.height, view.nativeRef)
            }
            val date = host.registry.getView(tags.getValue("date")) as DateTimeInputView
            val display = date.realContainerView().getSubviews().first() as com.tencent.kuikly.core.base.ViewContainer<*, *>
            val label = display.getSubviews().last().getViewAttr().getProp("text").toString()
            val previewTexts = mutableListOf<String>()
            fun collect(container: com.tencent.kuikly.core.base.ViewContainer<*, *>) {
                container.getSubviews().forEach { child ->
                    child.getViewAttr().getProp("text")?.toString()?.let(previewTexts::add)
                    if (child is com.tencent.kuikly.core.base.ViewContainer<*, *>) collect(child)
                }
            }
            collect(host.registry.getView(tags.getValue("card")) as com.tencent.kuikly.core.base.ViewContainer<*, *>)
            result = Snapshot(frame("main"), frame("preview"), frame("card"), date.getISOString(), label,
                display.flexNode.justifyContent == FlexJustifyContent.FLEX_START, previewTexts)
        }
        return requireNotNull(result)
    }
    private fun awaitSnapshot(surface: A2UISurfaceView, tags: Map<String, Int>): Snapshot {
        val deadline = SystemClock.uptimeMillis() + 8000
        var last: Snapshot? = null
        var stable = 0
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.waitForIdleSync()
            var ready = false
            instrumentation.runOnMainSync { ready = surface.width > 0 && surface.height > 0 && surface.childCount > 0 }
            if (!ready) { SystemClock.sleep(50); continue }
            val current = snapshot(surface, tags)
            stable = if (current == last && current.card.width > 0) stable + 1 else 0
            if (stable >= 2) return current
            last = current
            SystemClock.sleep(50)
        }
        error("Live Invitation did not settle: $last")
    }
    private fun assertFits(s: Snapshot, surface: A2UISurfaceView) {
        assertTrue("Preview exceeds row: $s", s.preview.x + s.preview.width <= s.main.width + 0.5f)
        assertTrue("Card exceeds preview: $s", s.card.x >= -0.5f && s.card.x + s.card.width <= s.preview.width + 0.5f)
        instrumentation.runOnMainSync {
            val card = requireNotNull(surface.getViewByTag(s.card.ref))
            assertEquals(s.card.width, card.width / surface.resources.displayMetrics.density, 1f)
        }
    }
    @Test fun boundEditsKeepPreviewAndDateStable() {
        val context = instrumentation.targetContext
        @Suppress("UNCHECKED_CAST")
        val fixture = SimpleJsonParser.parse(context.assets.open("v1_0/a2ui_examples/live-invitation-builder.json").bufferedReader().use { it.readText() }) as Map<String, Any?>
        val adapter = A2UIProtocolAdapter().apply { strictV10 = true; onProtocolError = { error(it.toString()) } }
        @Suppress("UNCHECKED_CAST")
        val created = (fixture["messages"] as List<Map<String, Any?>>).flatMap(adapter::convertMessage)
            .filter { it.type == A2UIMessageType.CREATE_COMPONENT }
        val preview = created.single { it.tag == created.single { it.props?.get("text") == "Live Preview" }.parentTag }
        val card = created.single { it.parentTag == preview.tag && it.viewName == "KRView" }
        val date = created.single { it.viewName == "KRDateTimeInputView" }
        val input = created.single { it.viewName == "KRTextFieldView" && it.props?.get("__textFieldBindingPath") == "event/name" }
        val tags = mapOf("main" to preview.parentTag, "preview" to preview.tag, "card" to card.tag, "date" to date.tag)
        val intent = Intent(context, A2UIComponentTestActivity::class.java)
            .putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_examples")
            .putExtra(A2UIComponentTestActivity.EXTRA_SAMPLE_FILE, "live-invitation-builder.json")
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            lateinit var surface: A2UISurfaceView
            scenario.onActivity { surface = descendants(it.window.decorView).filterIsInstance<A2UISurfaceView>().single() }
            val initial = awaitSnapshot(surface, tags)
            assertFits(initial, surface)
            assertTrue(initial.startAligned)
            assertEquals("Jul 15, 2025 19:00", initial.displayDate)
            instrumentation.runOnMainSync {
                val labels = descendants(surface).mapNotNull { view ->
                    if (view is TextView) view.text.toString() else view.javaClass.methods.firstOrNull {
                        (it.name == "getText" || it.name.startsWith("getText$")) && it.parameterCount == 0
                    }?.invoke(view)?.toString()
                }
                assertTrue("Missing readable date label: $labels", labels.any { it.startsWith("Jul 15,") })
                assertFalse(labels.any { it.contains("19:00:00Z") })
            }
            lateinit var nativeCard: View
            val widths = mutableListOf<Int>()
            scenario.onActivity {
                nativeCard = requireNotNull(surface.getViewByTag(initial.card.ref))
                nativeCard.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ -> widths.add(right - left) }
            }
            onContext(surface) { host ->
                host.registry.getView(input.tag)!!.onFireEvent("textDidChange",
                    com.tencent.kuikly.core.nvi.serialization.json.JSONObject().put("text", "Autumn Gala"))
            }
            val edited = awaitSnapshot(surface, tags)
            assertFits(edited, surface)
            assertTrue(edited.previewTexts.contains("Autumn Gala"))
            onContext(surface) { host ->
                val dateView = host.registry.getView(date.tag) as DateTimeInputView
                dateView.realContainerView().getSubviews().first().onFireEvent("click", com.tencent.kuikly.core.nvi.serialization.json.JSONObject())
            }
            instrumentation.waitForIdleSync()
            onContext(surface) { A2UIBridgeManager.callKotlinMethod(A2UIKotlinMethod.PICKER_RESULT, surface.instanceId, "${date.tag}|2025-08-15T18:30:00Z", null) }
            instrumentation.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            assertEquals("2025-08-15T18:30:00Z", awaitSnapshot(surface, tags).date)
            onContext(surface) { host ->
                fun locate(container: com.tencent.kuikly.core.base.ViewContainer<*, *>): com.tencent.kuikly.core.base.DeclarativeBaseView<*, *>? {
                    for (child in container.getSubviews()) {
                        if (child.getViewAttr().getProp("text") == "Garden Pavillion" &&
                            container.flexNode.alignItems == com.tencent.kuikly.core.layout.FlexAlign.CENTER) return container
                        if (child is com.tencent.kuikly.core.base.ViewContainer<*, *>) locate(child)?.let { return it }
                    }
                    return null
                }
                requireNotNull(locate(host.rootContainer)).onFireEvent("click", com.tencent.kuikly.core.nvi.serialization.json.JSONObject())
            }
            val final = awaitSnapshot(surface, tags)
            assertFits(final, surface)
            assertTrue("Location edit did not update preview: ${final.previewTexts}", final.previewTexts.contains("Location: garden"))
            scenario.onActivity {
                assertSame(nativeCard, surface.getViewByTag(final.card.ref))
                val expected = final.card.width * surface.resources.displayMetrics.density
                assertTrue("Intermediate card widths: $widths; final=$expected", widths.all { kotlin.math.abs(it - expected) <= surface.resources.displayMetrics.density * 2 })
            }
        }
    }
}
