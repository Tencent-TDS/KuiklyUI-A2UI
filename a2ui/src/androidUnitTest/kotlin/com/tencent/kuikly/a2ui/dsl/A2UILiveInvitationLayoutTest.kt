package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.core.base.CrossPlatFeature
import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.manager.KotlinMethod
import com.tencent.kuikly.core.manager.NativeMethod
import com.tencent.kuikly.core.manager.PagerManager
import com.tencent.kuikly.core.nvi.NativeBridge
import java.io.File
import kotlin.math.ceil
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Suppress("DEPRECATION")
class A2UILiveInvitationLayoutTest {
    private class Native : NativeBridge.NativeBridgeDelegate {
        val props = mutableMapOf<Int, MutableMap<String, Any?>>()
        val calls = mutableListOf<Pair<Int, List<Any?>>>()
        override fun callNative(methodId: Int, arg0: Any?, arg1: Any?, arg2: Any?, arg3: Any?, arg4: Any?, arg5: Any?): Any? {
            calls.add(methodId to listOf(arg0, arg1, arg2, arg3, arg4, arg5))
            if (methodId == NativeMethod.SET_SHADOW_PROP) props.getOrPut(arg1 as Int) { mutableMapOf() }[arg2 as String] = arg3
            if (methodId == NativeMethod.CALCULATE_RENDER_VIEW_SIZE) {
                val p = props[arg1 as Int].orEmpty()
                val text = p["text"]?.toString().orEmpty()
                val spans = (p["values"] as? String)?.let { SimpleJsonParser.parse(it) as? List<*> }.orEmpty()
                val actual = if (spans.isEmpty()) text else spans.joinToString("") { (it as? Map<*, *>)?.get("text")?.toString().orEmpty() }
                val natural = actual.split('\n').maxOf { it.length * 7f }.coerceAtLeast(12f)
                val width = (arg2 as Number).toFloat()
                val budget = if (width >= 0) width.coerceAtLeast(1f) else natural
                val lines = actual.split('\n').sumOf { ceil(it.length * 7f / budget).toInt().coerceAtLeast(1) }
                return "${min(natural, budget)}|${lines * 20f}"
            }
            if (methodId == NativeMethod.FIRE_FATAL_EXCEPTION) error("Core fatal: $arg1")
            return null
        }
    }

    private fun withFixture(block: (A2UIPager, A2UIApplier, A2UIProtocolAdapter, Map<String, Int>, Native) -> Unit) {
        val id = "live-invitation-layout"
        val oldPage = BridgeManager.currentPageId
        val oldCatch = BridgeManager.catchException
        val oldContext = NativeBridge.isContextThread
        val oldFlat = CrossPlatFeature.isIgnoreRenderViewForFlatLayer
        BridgeManager.init(false)
        NativeBridge.isContextThread = true
        CrossPlatFeature.isIgnoreRenderViewForFlatLayer = true
        val native = Native()
        BridgeManager.registerNativeBridge(id, NativeBridge().apply { delegate = native })
        PagerManager.registerPageRouter(id) { A2UIPager() }
        BridgeManager.currentPageId = id
        try {
            PagerManager.createPager(id, id, """{"rootViewWidth":375,"rootViewHeight":10000,"nativeBuild":2}""")
            val pager = PagerManager.getPager(id) as A2UIPager
            pager.setSurfaceSize(375f, 10000f)
            val applier = A2UIApplier(pager)
            val adapter = A2UIProtocolAdapter().apply { strictV10 = true; onProtocolError = { error(it.toString()) } }
            val fixture = SimpleJsonParser.parse(File("../androidAppForTest/src/main/assets/v1_0/a2ui_examples/live-invitation-builder.json").readText()) as Map<*, *>
            @Suppress("UNCHECKED_CAST")
            val messages = (fixture["messages"] as List<*>).flatMap { adapter.convertMessage(it as Map<String, Any?>) }
            consume(applier, messages)
            val created = messages.filter { it.type == A2UIMessageType.CREATE_COMPONENT }
            val previewTitle = created.single { it.props?.get("text") == "Live Preview" }
            val preview = created.single { it.tag == previewTitle.parentTag }
            val card = created.single { it.parentTag == preview.tag && it.viewName == "KRView" }
            val date = created.single { it.viewName == "KRDateTimeInputView" }
            val tags = mapOf("main_content" to preview.parentTag, "preview_col" to preview.tag, "invitation_card" to card.tag, "date_input" to date.tag)
            block(pager, applier, adapter, tags, native)
        } finally {
            BridgeManager.callKotlinMethod(KotlinMethod.DESTROY_INSTANCE, id)
            BridgeManager.currentPageId = oldPage
            BridgeManager.init(oldCatch)
            NativeBridge.isContextThread = oldContext
            CrossPlatFeature.isIgnoreRenderViewForFlatLayer = oldFlat
        }
    }

    private fun consume(applier: A2UIApplier, messages: List<A2UIMessage>) {
        messages.forEach { message -> when (message.type) {
            A2UIMessageType.CREATE_COMPONENT -> applier.createComponent(message.tag, message.viewName ?: "KRView", message.parentTag, message.index, message.props)
            A2UIMessageType.UPDATE_COMPONENT -> applier.updateComponent(message.tag, message.viewName ?: "KRView", message.props.orEmpty())
            A2UIMessageType.REMOVE_COMPONENT -> applier.removeComponent(message.tag, message.parentTag)
            A2UIMessageType.BATCH_UPDATE -> consume(applier, message.messages.orEmpty())
            else -> Unit
        } }
        applier.performLayout()
    }

    private fun assertPreviewFits(pager: A2UIPager, tags: Map<String, Int>) {
        val row = pager.registry.getView(tags.getValue("main_content"))!!.flexNode.layoutFrame
        val column = pager.registry.getView(tags.getValue("preview_col"))!!.flexNode.layoutFrame
        val card = pager.registry.getView(tags.getValue("invitation_card"))!!.flexNode.layoutFrame
        assertTrue(column.x + column.width <= row.width + 0.5f, "preview=$column main=$row")
        assertTrue(card.x >= -0.5f && card.x + card.width <= column.width + 0.5f, "card=$card preview=$column")
        assertTrue(card.width > 0 && column.width > 0)
    }

    @Test fun firstAndUpdatedPreviewStayInsideTheirAllocatedColumn() = withFixture { pager, applier, adapter, tags, _ ->
        assertPreviewFits(pager, tags)
        for ((path, value) in listOf("/event/name" to "Autumn Gala", "/event/date" to "2025-08-15T18:30:00Z", "/event/location" to listOf("garden"))) {
            consume(applier, adapter.updateDataModelValue(path, value))
            assertPreviewFits(pager, tags)
        }
    }

    @Test fun loadedPreviewImageAndNarrowerViewportRemainWithinTheCard() = withFixture { pager, applier, _, tags, _ ->
        val card = pager.registry.getView(tags.getValue("invitation_card")) as com.tencent.kuikly.core.base.ViewContainer<*, *>
        val content = card.getSubviews().single() as com.tencent.kuikly.core.base.ViewContainer<*, *>
        val image = content.getSubviews().filterIsInstance<com.tencent.kuikly.core.views.ImageView>().single()
        image.onFireEvent(com.tencent.kuikly.core.views.ImageEvent.LOAD_RESOLUTION,
            com.tencent.kuikly.core.nvi.serialization.json.JSONObject().put("imageWidth", 400).put("imageHeight", 200))
        for (width in listOf(375f, 320f, 480f)) {
            pager.setSurfaceSize(width, 10000f)
            applier.performLayout()
            assertPreviewFits(pager, tags)
            assertTrue(image.flexNode.layoutFrame.x + image.flexNode.layoutFrame.width <= content.flexNode.layoutFrame.width + 0.5f)
        }
    }

    @Test fun dateDisplayUsesWallClockMinutesButKeepsThePreciseWireValueAndStartAlignment() = withFixture { pager, applier, _, tags, _ ->
        val date = pager.registry.getView(tags.getValue("date_input")) as com.tencent.kuikly.a2ui.views.DateTimeInputView
        for (value in listOf("2025-07-15T19:00:00Z", "2025-07-15T19:00:45.123+08:00", "2025-07-15T19:00:01-05:30")) {
            date.setDateTime(value)
            assertEquals(value, date.getISOString())
            assertEquals("Jul 15, 2025 19:00", date.formatDisplay())
        }
        applier.performLayout()
        val display = date.realContainerView().getSubviews().first().flexNode
        assertEquals(com.tencent.kuikly.core.layout.FlexJustifyContent.FLEX_START, display.justifyContent)
        assertEquals(com.tencent.kuikly.core.layout.FlexAlign.CENTER, display.alignItems)
    }

    @Test fun unchangedLayoutDoesNotReportNaturalAndCorrectedHeightsToNative() = withFixture { pager, applier, _, tags, _ ->
        val heights = mutableListOf<Float>()
        pager.onContentHeightChanged = { heights.add(it) }
        val before = pager.registry.getView(tags.getValue("invitation_card"))!!.flexNode.layoutFrame.toString()
        repeat(3) { applier.performLayout() }
        assertEquals(before, pager.registry.getView(tags.getValue("invitation_card"))!!.flexNode.layoutFrame.toString())
        assertTrue(heights.size <= 1, "Repeated layout published intermediate heights: $heights")
    }
}
