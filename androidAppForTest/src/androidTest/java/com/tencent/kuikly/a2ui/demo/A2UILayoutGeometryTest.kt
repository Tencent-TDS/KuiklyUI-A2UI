package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager
import com.tencent.kuikly.a2ui.dsl.A2UIHost
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceViewListener
import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.manager.PagerManager
import com.tencent.kuikly.core.views.RichTextView
import com.tencent.kuikly.core.views.TextConst
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@Suppress("DEPRECATION")
class A2UILayoutGeometryTest {
    private val surfaceErrors = ConcurrentLinkedQueue<String>()

    private data class Frame(
        val x: Float, val y: Float, val width: Float, val height: Float,
        val nativeRef: Int, val text: String? = null,
    )
    private data class NativeFrame(val width: Float, val height: Float, val alpha: Float)
    private data class Snapshot(
        val viewport: Float, val frames: Map<Int, Frame>, val native: Map<Int, NativeFrame>,
    )
    private data class RowTags(val row: Int, val time: Int, val text: Int, val item: Int, val mode: String)

    @Test
    fun ordinaryRowsUseNaturalFixedAndExplicitZeroWeightAtThreeWidths() = assertMatrix(false)

    @Test
    fun templateRowsUseNaturalFixedAndExplicitZeroWeightAtThreeWidths() = assertMatrix(true)

    @Test
    fun shortTextWithZeroMinimumUsesOneToTwoWeights() {
        val envelope = weightedFixture()
        val created = createMessages(envelope)
        val root = created.single { it.parentTag < 0 }.tag
        val left = created.single { it.props?.get("text") == "A" }.parentTag
        val right = created.single { it.props?.get("text") == "B" }.parentTag
        withSurface(envelope) { scenario, surface ->
            val state = awaitSnapshot(scenario, surface, listOf(root, left, right)) {
                close(it.frames.getValue(left).width, 280f / 3f)
            }
            assertEquals(280f, state.frames.getValue(root).width, 0.5f)
            assertEquals(280f / 3f, state.frames.getValue(left).width, 1f)
            assertEquals(560f / 3f, state.frames.getValue(right).width, 1f)
            assertNativeMatches(state)
        }
    }

    @Test
    fun positiveWeightThenZeroThenDeletedWeightRecomputesSameId() {
        val envelope = agendaFixture(280, false, listOf("transition"))
        val definitions = envelope.getJSONObject("createSurface").getJSONArray("components")
        val initial = definition(definitions, "time_transition")
        initial.put("weight", 1).getJSONObject("styles").put("minWidth", 0)
        val tags = agendaTags(createMessages(envelope)).single()
        withSurface(envelope) { scenario, surface ->
            val observed = listOf(tags.row, tags.time, tags.text, tags.item)
            val positive = awaitSnapshot(scenario, surface, observed) {
                close(it.frames.getValue(tags.time).width, 140f)
            }
            assertEquals(140f, positive.frames.getValue(tags.item).width, 1f)
            assertNativeMatches(positive)

            val zero = component("time_transition", "Column", listOf("text_transition"),
                styles = mapOf("width" to 58, "minWidth" to 58, "paddingLeft" to 8, "paddingRight" to 8), weight = 0)
                .put("align", "center")
            write(scenario, surface, updateDefinitions(zero))
            val fixed = awaitSnapshot(scenario, surface, observed) {
                close(it.frames.getValue(tags.time).width, 58f)
            }
            assertEquals(222f, fixed.frames.getValue(tags.item).width, 1f)
            assertEquals(positive.frames.getValue(tags.time).nativeRef, fixed.frames.getValue(tags.time).nativeRef)
            assertNativeMatches(fixed)

            val natural = component("time_transition", "Column", listOf("text_transition"),
                styles = mapOf("paddingLeft" to 8, "paddingRight" to 8)).put("align", "center")
            write(scenario, surface, updateDefinitions(natural))
            val restored = awaitSnapshot(scenario, surface, observed) {
                val cell = it.frames.getValue(tags.time)
                close(cell.width, it.frames.getValue(tags.text).width + 16f)
            }
            assertEquals(restored.frames.getValue(tags.text).width + 16f, restored.frames.getValue(tags.time).width, 1f)
            assertEquals(280f - restored.frames.getValue(tags.time).width, restored.frames.getValue(tags.item).width, 1f)
            assertEquals(fixed.frames.getValue(tags.time).nativeRef, restored.frames.getValue(tags.time).nativeRef)
            assertNativeMatches(restored)
        }
    }

    @Test
    fun columnTextUsesNaturalWidthForAlignmentAndRestoresStretchAfterUpdates() {
        fun column(width: Int, align: String? = null) =
            component("root", "Column", listOf("label", "long"), mapOf(
                "width" to width, "paddingLeft" to 12, "paddingRight" to 20,
            )).apply { align?.let { put("align", it) } }
        val short = "深圳"
        val long = "深圳今日多云转晴，夜间气温下降"
        val input = createEnvelope(listOf(
            column(280, "center"),
            component("label", "Text", styles = mapOf(
                "fontSize" to 16, "margin" to 0, "marginLeft" to 4, "marginRight" to 8,
            )).put("text", short),
            component("long", "Text", styles = mapOf("fontSize" to 16, "margin" to 0)).put("text", long),
        ))
        val created = createMessages(input)
        val root = created.single { it.parentTag < 0 }.tag
        val label = created.single { it.props?.get("text") == short }.tag
        val paragraph = created.single { it.props?.get("text") == long }.tag
        val tags = listOf(root, label, paragraph)

        withSurface(input) { scenario, surface ->
            val centered = awaitSnapshot(scenario, surface, tags) {
                val frame = it.frames.getValue(label)
                frame.width in 1f..100f && close(frame.x, 16f + (236f - frame.width) / 2f)
            }
            assertNativeMatches(centered)

            write(scenario, surface, updateDefinitions(column(120, "end")))
            val narrow = awaitSnapshot(scenario, surface, tags) {
                val frame = it.frames.getValue(label)
                val wrapped = it.frames.getValue(paragraph)
                close(frame.x + frame.width, 92f) && wrapped.width <= 88.5f &&
                    wrapped.height > centered.frames.getValue(paragraph).height
            }
            assertNativeMatches(narrow)

            // Omitting align in the replacement definition restores the default stretch.
            write(scenario, surface, updateDefinitions(column(280)))
            val stretched = awaitSnapshot(scenario, surface, tags) {
                val frame = it.frames.getValue(label)
                close(frame.x, 16f) && close(frame.width, 236f) &&
                    close(it.frames.getValue(paragraph).height, centered.frames.getValue(paragraph).height)
            }
            assertEquals(centered.frames.getValue(label).nativeRef, stretched.frames.getValue(label).nativeRef)
            assertNativeMatches(stretched)
        }
    }

    @Test
    fun textConstraintsOpacityAndVisibilitySurviveModelUpdateAndResetOnFullReplacement() {
        val text = component("label", "Text", styles = mapOf(
            "width" to 120, "maxWidth" to 90, "opacity" to 0.4, "visibility" to false,
            "fontSize" to 14, "margin" to 0,
        )).put("text", JSONObject().put("@path", "/label"))
        val envelope = createEnvelope(listOf(
            component("root", "Column", listOf("label"), mapOf("width" to 280)).put("align", "start"), text,
        ), JSONObject().put("label", "A"))
        val tag = createMessages(envelope).single { it.props?.get("text") == "A" }.tag
        withSurface(envelope) { scenario, surface ->
            val initial = awaitSnapshot(scenario, surface, listOf(tag)) {
                close(it.frames.getValue(tag).width, 90f) && it.frames.getValue(tag).text == "A" && close(it.native.getValue(tag).alpha, 0f, 0.01f)
            }
            assertNativeMatches(initial)
            write(scenario, surface, envelope("updateDataModel", JSONObject()
                .put("surfaceId", SURFACE_ID).put("path", "/label").put("value", "B")))
            val updated = awaitSnapshot(scenario, surface, listOf(tag)) {
                it.frames.getValue(tag).text == "B" && close(it.native.getValue(tag).alpha, 0f, 0.01f)
            }
            assertEquals(90f, updated.frames.getValue(tag).width, 0.5f)
            assertEquals(initial.frames.getValue(tag).nativeRef, updated.frames.getValue(tag).nativeRef)
            assertNativeMatches(updated)

            val visible = component("label", "Text", styles = mapOf(
                "width" to 76, "maxWidth" to 80, "opacity" to 0.4, "visibility" to true,
                "fontSize" to 14, "margin" to 0,
            )).put("text", JSONObject().put("@path", "/label"))
            write(scenario, surface, updateDefinitions(visible))
            val shown = awaitSnapshot(scenario, surface, listOf(tag)) {
                close(it.frames.getValue(tag).width, 76f) && close(it.native.getValue(tag).alpha, 0.4f, 0.01f)
            }
            assertEquals("B", shown.frames.getValue(tag).text)
            assertNativeMatches(shown)

            write(scenario, surface, updateDefinitions(component("label", "Text")
                .put("text", JSONObject().put("@path", "/label"))))
            val reset = awaitSnapshot(scenario, surface, listOf(tag)) {
                it.frames.getValue(tag).text == "B" && it.frames.getValue(tag).width in 1f..75f && close(it.native.getValue(tag).alpha, 1f, 0.01f)
            }
            assertEquals(shown.frames.getValue(tag).nativeRef, reset.frames.getValue(tag).nativeRef)
            assertNativeMatches(reset)
        }
    }

    @Test
    fun borderAndPaddingAreExcludedFromWeightedContentWidth() {
        val envelope = weightedFixture(border = 3)
        val created = createMessages(envelope)
        val root = created.single { it.parentTag < 0 }.tag
        val left = created.single { it.props?.get("text") == "A" }.parentTag
        val right = created.single { it.props?.get("text") == "B" }.parentTag
        withSurface(envelope) { scenario, surface ->
            val state = awaitSnapshot(scenario, surface, listOf(root, left, right)) {
                close(it.frames.getValue(left).width, 258f / 3f)
            }
            assertEquals(280f, state.frames.getValue(root).width, 0.5f)
            assertEquals(11f, state.frames.getValue(left).x, 1f)
            assertEquals(258f / 3f, state.frames.getValue(left).width, 1f)
            assertEquals(516f / 3f, state.frames.getValue(right).width, 1f)
            assertEquals(258f, state.frames.getValue(left).width + state.frames.getValue(right).width, 1f)
            assertNativeMatches(state)
        }
    }

    private fun assertMatrix(templated: Boolean) {
        for (width in listOf(180, 280, 340)) {
            val envelope = agendaFixture(width, templated)
            val created = createMessages(envelope)
            val root = created.single { it.parentTag < 0 }.tag
            val rows = agendaTags(created)
            assertEquals(if (templated) 6 else 3, rows.size)
            val tags = (listOf(root) + rows.flatMap { listOf(it.row, it.time, it.text, it.item) }).distinct()
            withSurface(envelope) { scenario, surface ->
                val state = awaitSnapshot(scenario, surface, tags) {
                    close(it.frames.getValue(root).width, width.toFloat()) && rows.all { row ->
                        it.frames.getValue(row.time).width > 0 && it.frames.getValue(row.item).width > 0
                    }
                }
                assertTrue("Requested root=$width exceeds actual viewport=${state.viewport}", state.viewport + 1f >= width)
                assertEquals(width.toFloat(), state.frames.getValue(root).width, 0.5f)
                rows.forEach { tagsForRow ->
                    val row = state.frames.getValue(tagsForRow.row)
                    val cell = state.frames.getValue(tagsForRow.time)
                    val text = state.frames.getValue(tagsForRow.text)
                    val item = state.frames.getValue(tagsForRow.item)
                    assertEquals("Row must fill legal root width; $state", width.toFloat(), row.width, 1f)
                    if (tagsForRow.mode == "natural") {
                        assertEquals("Natural time must include explicit 8+8 padding; $state", text.width + 16f, cell.width, 1f)
                        assertEquals("Text starts after left padding", 8f, text.x, 1f)
                        assertTrue("Natural time must not split the row equally; $state", cell.width < row.width / 2f)
                    } else {
                        assertEquals("Fixed and constrained zero-weight boxes stay 58; $state", 58f, cell.width, 1f)
                    }
                    assertEquals("Weight-one content gets the remainder; $state", row.width - cell.width, item.width, 1f)
                    assertEquals("Sibling starts at time's trailing edge", cell.x + cell.width, item.x, 1f)
                }
                assertNativeMatches(state)
                Log.i(LOG_TAG, "matrix templated=$templated rootWidth=$width actualViewport=${state.viewport} snapshot=$state")
            }
        }
    }

    private fun agendaFixture(width: Int, templated: Boolean, modes: List<String> = listOf("natural", "fixed", "zero")): JSONObject {
        val definitions = mutableListOf<JSONObject>()
        val rootChildren = modes.map { if (templated) "group_$it" else "row_$it" }
        definitions += component("root", "Column", rootChildren, mapOf("width" to width))
        for (mode in modes) {
            if (templated) definitions += component("group_$mode", "Column")
                .put("children", JSONObject().put("componentId", "row_$mode").put("path", "/times"))
            definitions += component("row_$mode", "Row", listOf("time_$mode", "item_$mode")).put("align", "center")
            val styles = mutableMapOf<String, Any?>("paddingLeft" to 8, "paddingRight" to 8)
            if (mode in listOf("fixed", "zero")) {
                styles["width"] = 58
                styles["minWidth"] = 58
            }
            definitions += component("time_$mode", "Column", listOf("text_$mode"), styles,
                if (mode == "zero") 0 else null).put("align", "center")
            definitions += component("text_$mode", "Text", styles = mapOf("fontSize" to 14, "margin" to 0))
                .put("text", if (templated) JSONObject().put("@path", "time") else "09:30")
            definitions += component("item_$mode", "Column", listOf("content_$mode"), mapOf("minWidth" to 0), 1)
            definitions += component("content_$mode", "Text", styles = mapOf("fontSize" to 14, "margin" to 0))
                .put("text", "content:$mode")
        }
        return createEnvelope(definitions, JSONObject().put("times", JSONArray()
            .put(JSONObject().put("time", "09:30")).put(JSONObject().put("time", "11:00"))))
    }

    private fun weightedFixture(border: Int? = null): JSONObject {
        val styles = mutableMapOf<String, Any?>("width" to 280)
        if (border != null) {
            styles["paddingLeft"] = 8
            styles["paddingRight"] = 8
            styles["border"] = mapOf("width" to border, "style" to "solid", "color" to "brand_primary")
        }
        return createEnvelope(listOf(
            component("root", "Row", listOf("left", "right"), styles),
            component("left", "Column", listOf("a"), mapOf("minWidth" to 0), 1),
            component("right", "Column", listOf("b"), mapOf("minWidth" to 0), 2),
            component("a", "Text", styles = mapOf("fontSize" to 14, "margin" to 0)).put("text", "A"),
            component("b", "Text", styles = mapOf("fontSize" to 14, "margin" to 0)).put("text", "B"),
        ))
    }

    private fun agendaTags(created: List<A2UIMessage>): List<RowTags> = created.filter {
        it.props?.get("text") in listOf("09:30", "11:00")
    }.map { text ->
        val cell = created.single { it.tag == text.parentTag }
        val row = created.single { it.tag == cell.parentTag }
        val item = created.single { it.parentTag == row.tag && it.tag != cell.tag }
        val label = created.single { it.parentTag == item.tag }.props?.get("text").toString()
        RowTags(row.tag, cell.tag, text.tag, item.tag, label.substringAfter("content:"))
    }

    private fun component(id: String, type: String, children: List<String>? = null,
        styles: Map<String, Any?>? = null, weight: Int? = null): JSONObject = JSONObject().apply {
        put("id", id); put("component", type)
        children?.let { put("children", JSONArray(it)) }
        styles?.let { put("styles", JSONObject(it)) }
        weight?.let { put("weight", it) }
    }

    private fun createEnvelope(definitions: List<JSONObject>, model: JSONObject = JSONObject()): JSONObject =
        envelope("createSurface", JSONObject().put("surfaceId", SURFACE_ID).put("catalogId", "kuikly_a2ui_catalog_v1_0.json")
            .put("components", JSONArray(definitions)).put("dataModel", model))

    private fun envelope(operation: String, payload: JSONObject): JSONObject = JSONObject().put("version", "1.0").put(operation, payload)

    private fun updateDefinitions(vararg definitions: JSONObject): JSONObject = envelope("updateComponents", JSONObject()
        .put("surfaceId", SURFACE_ID).put("components", JSONArray(definitions.toList())))

    private fun definition(definitions: JSONArray, id: String): JSONObject = (0 until definitions.length())
        .map { definitions.getJSONObject(it) }.single { it.getString("id") == id }

    private fun createMessages(envelope: JSONObject): List<A2UIMessage> = A2UIProtocolAdapter().apply {
        strictV10 = true
        onProtocolError = { error("Unexpected geometry fixture error: $it") }
    }.convertMessage(requireNotNull(SimpleJsonParser.parse(envelope.toString())))
        .filter { it.type == A2UIMessageType.CREATE_COMPONENT }

    private fun withSurface(envelope: JSONObject, block: (ActivityScenario<A2UIComponentTestActivity>, A2UISurfaceView) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, A2UIComponentTestActivity::class.java)
            .putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "v1_0/a2ui_pages")
            .putExtra(A2UIComponentTestActivity.EXTRA_SAMPLE_FILE, "layout-geometry-inline.json")
        surfaceErrors.clear()
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            lateinit var surface: A2UISurfaceView
            lateinit var layoutListener: ViewTreeObserver.OnGlobalLayoutListener
            val measured = CountDownLatch(1)
            scenario.onActivity { activity ->
                surface = A2UISurfaceView(activity).apply {
                    destroyOnDetach = false
                    setListener(object : A2UISurfaceViewListener {
                        override fun onError(message: String) {
                            surfaceErrors.add(message)
                            Log.e(LOG_TAG, "surfaceError instanceId=$instanceId message=$message")
                        }
                    })
                }
                layoutListener = ViewTreeObserver.OnGlobalLayoutListener {
                    if (surface.isAttachedToWindow && surface.width > 0 && surface.height > 0) measured.countDown()
                }
                surface.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
                val host = FrameLayout(activity)
                host.addView(surface, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                activity.setContentView(host)
            }
            try {
                val laidOut = measured.await(5, TimeUnit.SECONDS)
                scenario.onActivity {
                    assertTrue("Surface layout timed out before init: ${surfaceState(surface)}", laidOut)
                    surface.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
                    assertTrue("Surface must be attached and measured before init: ${surfaceState(surface)}",
                        surface.isAttachedToWindow && surface.width > 0 && surface.height > 0)
                    Log.i(LOG_TAG, "init ${surfaceState(surface)}")
                    surface.init(A2UIDemoAssetVersion.config("v1_0/a2ui_pages"))
                    surface.writeStream(envelope.toString())
                    surface.finishStream()
                }
                block(scenario, surface)
            } finally {
                Log.i(LOG_TAG, "cleanup begin instanceId=${surface.instanceId}")
                scenario.onActivity {
                    if (surface.viewTreeObserver.isAlive) surface.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
                    surface.destroy()
                }
                Log.i(LOG_TAG, "cleanup dispatched instanceId=${surface.instanceId}")
            }
        }
    }

    private fun write(scenario: ActivityScenario<A2UIComponentTestActivity>, surface: A2UISurfaceView, message: JSONObject) {
        scenario.onActivity { surface.writeStream(message.toString()); surface.finishStream() }
    }

    private fun awaitSnapshot(scenario: ActivityScenario<A2UIComponentTestActivity>, surface: A2UISurfaceView,
        tags: List<Int>, ready: (Snapshot) -> Boolean): Snapshot {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var latest = Snapshot(0f, emptyMap(), emptyMap())
        var previous: Snapshot? = null
        for (attempt in 0 until 100) {
            instrumentation.waitForIdleSync()
            var platformState = ""
            scenario.onActivity { platformState = surfaceState(surface) }
            assertTrue("Surface reported errors: $surfaceErrors; $platformState", surfaceErrors.isEmpty())
            val latch = CountDownLatch(1)
            val core = AtomicReference<Pair<Float, Map<Int, Frame>>?>(null)
            val failure = AtomicReference<Throwable?>(null)
            surface.runOnContextThread {
                try {
                    val hostPagerId = A2UIBridgeManager.getHostPagerIdForDsl(surface.instanceId) ?: surface.instanceId
                    val rawPager = PagerManager.getPager(hostPagerId)
                    val pager = rawPager as? A2UIHost
                    val lookup = "hostPagerId=$hostPagerId, rawPager=${rawPager?.javaClass?.name}, rawLoader=${rawPager?.javaClass?.classLoader}, " +
                        "hostLoader=${A2UIHost::class.java.classLoader}, managerLoader=${PagerManager::class.java.classLoader}, " +
                        "contextPageId=${BridgeManager.currentPageId}, thread=${Thread.currentThread().name}; $platformState"
                    if (attempt == 0) Log.i(LOG_TAG, "lookup $lookup")
                    check(pager != null) { "A2UIHost lookup failed after measured surface init: $lookup; errors=$surfaceErrors" }
                    core.set(pager.surfaceWidth to tags.mapNotNull { tag ->
                        val view = pager.registry.getView(tag) ?: return@mapNotNull null
                        val frame = view.flexNode.layoutFrame
                        val text = (view as? RichTextView)?.getViewAttr()?.getSpans()?.joinToString("") {
                            it.spanPropsMap()[TextConst.VALUE]?.toString().orEmpty()
                        }
                        tag to Frame(frame.x, frame.y, frame.width, frame.height, view.nativeRef, text)
                    }.toMap())
                } catch (error: Throwable) { failure.set(error) } finally { latch.countDown() }
            }
            assertTrue("Context geometry snapshot timed out", latch.await(3, TimeUnit.SECONDS))
            failure.get()?.let { throw AssertionError("Cannot inspect actual Core geometry", it) }
            core.get()?.let { (viewport, frames) ->
                var native = emptyMap<Int, NativeFrame>()
                scenario.onActivity {
                    val density = surface.resources.displayMetrics.density
                    native = frames.mapNotNull { (tag, frame) -> surface.getViewByTag(frame.nativeRef)?.let {
                        tag to NativeFrame(it.width / density, it.height / density, it.alpha)
                    } }.toMap()
                }
                latest = Snapshot(viewport, frames, native)
                if (frames.size == tags.size && native.size == tags.size && viewport > 0 && ready(latest)) {
                    if (latest == previous) return latest
                    previous = latest
                } else previous = null
            }
            Thread.sleep(100)
        }
        throw AssertionError("Actual geometry did not settle for tags=$tags; $latest")
    }

    private fun assertNativeMatches(snapshot: Snapshot) {
        snapshot.frames.forEach { (tag, frame) ->
            val native = snapshot.native.getValue(tag)
            assertEquals("Native width must match Core tag=$tag; $snapshot", frame.width, native.width, 1f)
            assertEquals("Native height must match Core tag=$tag; $snapshot", frame.height, native.height, 1f)
        }
    }

    private fun surfaceState(surface: A2UISurfaceView): String = "instanceId=${surface.instanceId}, " +
        "attached=${surface.isAttachedToWindow}, size=${surface.width}x${surface.height}, children=${surface.childCount}"

    private fun close(actual: Float, expected: Float, tolerance: Float = 0.5f): Boolean = abs(actual - expected) <= tolerance

    companion object {
        private const val SURFACE_ID = "android-layout-geometry"
        private const val LOG_TAG = "A2UILayoutGeometryTest"
    }
}
