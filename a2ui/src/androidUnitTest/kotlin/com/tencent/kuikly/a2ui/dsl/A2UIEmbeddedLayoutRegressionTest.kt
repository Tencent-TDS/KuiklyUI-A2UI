package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurfaceDSLView
import com.tencent.kuikly.a2ui.adapter.A2UIPropertyJson
import com.tencent.kuikly.core.base.CrossPlatFeature
import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.manager.KotlinMethod
import com.tencent.kuikly.core.manager.NativeMethod
import com.tencent.kuikly.core.manager.PagerManager
import com.tencent.kuikly.core.nvi.NativeBridge
import com.tencent.kuikly.core.views.DivView
import kotlin.math.ceil
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Suppress("DEPRECATION")
class A2UIEmbeddedLayoutRegressionTest {
    private class Native : NativeBridge.NativeBridgeDelegate {
        val shadowProps = mutableMapOf<Int, MutableMap<String, Any?>>()
        val measuredText = mutableMapOf<Int, String>()
        override fun callNative(methodId: Int, arg0: Any?, arg1: Any?, arg2: Any?, arg3: Any?, arg4: Any?, arg5: Any?): Any? {
            if (methodId == NativeMethod.SET_SHADOW_PROP) {
                shadowProps.getOrPut(arg1 as Int) { mutableMapOf() }[arg2 as String] = arg3
            }
            if (methodId == NativeMethod.CALCULATE_RENDER_VIEW_SIZE) {
                val props = shadowProps[arg1 as Int].orEmpty()
                val text = props["text"]?.toString().orEmpty()
                measuredText[arg1] = text
                val width = (arg2 as Number).toFloat()
                val natural = text.split('\n').maxOf { it.length * 12f }.coerceAtLeast(12f)
                val available = if (width >= 0f) width.coerceAtLeast(1f) else natural
                val lines = text.split('\n').sumOf { ceil(it.length * 12f / available).toInt().coerceAtLeast(1) }
                return "${min(natural, available)}|${lines * 24f}"
            }
            if (methodId == NativeMethod.FIRE_FATAL_EXCEPTION) error("Core fatal: $arg1")
            return null
        }
    }

    private fun withSurface(block: (A2UIPager, A2UISurfaceDSLView, Native) -> Unit) {
        val id = "embedded-layout-regression"
        val oldPage = BridgeManager.currentPageId
        val oldCatch = BridgeManager.catchException
        val oldFlat = CrossPlatFeature.isIgnoreRenderViewForFlatLayer
        val oldContext = NativeBridge.isContextThread
        val native = Native()
        BridgeManager.init(false)
        NativeBridge.isContextThread = true
        CrossPlatFeature.isIgnoreRenderViewForFlatLayer = true
        BridgeManager.registerNativeBridge(id, NativeBridge().apply { delegate = native })
        PagerManager.registerPageRouter(id) { A2UIPager() }
        BridgeManager.currentPageId = id
        try {
            PagerManager.createPager(id, id, """{"rootViewWidth":375.0,"rootViewHeight":10000.0,"nativeBuild":2}""")
            val pager = PagerManager.getPager(id) as A2UIPager
            val outer = DivView()
            pager.addChild(outer, { attr { paddingLeft(16f); paddingRight(16f) } })
            pager.insertDomSubView(outer, 0)
            val surface = A2UISurfaceDSLView()
            outer.addChild(surface, {})
            block(pager, surface, native)
        } finally {
            BridgeManager.callKotlinMethod(KotlinMethod.DESTROY_INSTANCE, id)
            BridgeManager.currentPageId = oldPage
            BridgeManager.init(oldCatch)
            CrossPlatFeature.isIgnoreRenderViewForFlatLayer = oldFlat
            NativeBridge.isContextThread = oldContext
        }
    }

    private fun views(surface: A2UISurfaceDSLView): List<com.tencent.kuikly.core.base.DeclarativeBaseView<*, *>> {
        val result = mutableListOf<com.tencent.kuikly.core.base.DeclarativeBaseView<*, *>>()
        fun visit(view: com.tencent.kuikly.core.base.DeclarativeBaseView<*, *>) {
            if (surface.registry.getTag(view) != null) result.add(view)
            if (view is com.tencent.kuikly.core.base.ViewContainer<*, *>) view.getSubviews().forEach(::visit)
        }
        visit(surface)
        return result
    }

    private fun load(surface: A2UISurfaceDSLView, components: List<Map<String, Any?>>) {
        surface.writeStream(A2UIPropertyJson.stringify(mapOf("version" to "1.0", "createSurface" to mapOf(
            "surfaceId" to "s", "catalogId" to KUIKLY_BASIC_CATALOG_ID,
            "components" to components,
        ))))
        surface.finishStream()
        surface.parent!!.insertDomSubView(surface, 0)
    }

    @Test fun nestedSurfaceUsesContentWidthBeforeAndAfterTheFirstHostFrame() = withSurface { pager, surface, _ ->
        load(surface, listOf(
            mapOf("id" to "root", "component" to "Card", "child" to "body"),
            mapOf("id" to "body", "component" to "Column", "children" to listOf("long", "input", "slider", "date")),
            mapOf("id" to "long", "component" to "Text", "text" to "Long text that needs several lines inside this padded card and must never exceed the right edge."),
            mapOf("id" to "input", "component" to "TextField", "label" to "Name", "value" to "World"),
            mapOf("id" to "slider", "component" to "Slider", "label" to "Progress", "min" to 0, "max" to 100, "value" to 45),
            mapOf("id" to "date", "component" to "DateTimeInput", "label" to "Departure", "value" to "2026-12-24T08:00:00"),
        ))
        pager.performLayoutAndReportHeight()
        assertEquals(343f, surface.flexNode.layoutFrame.width, 0.1f)
        assertFits(surface)
        assertTrue(surface.flexNode.styleWidth.isNaN(), "Core-managed surface must not freeze its layout frame into an explicit width")
        surface.parent!!.attr { paddingLeft(40f); paddingRight(40f) }
        pager.performLayoutAndReportHeight()
        assertEquals(295f, surface.flexNode.layoutFrame.width, 0.1f)
        assertFits(surface)
        pager.performLayoutAndReportHeight()
        assertFits(surface)
    }

    private fun assertFits(surface: A2UISurfaceDSLView) {
        assertTrue(views(surface).size > 2)
        for (view in views(surface)) {
            val tag = surface.registry.getTag(view)
            if (tag == 0) continue
            val parent = view.flexNode.parent ?: continue
            assertTrue(view.flexNode.layoutFrame.x + view.flexNode.layoutFrame.width <= parent.layoutFrame.width + 0.5f,
                "tag=$tag frame=${view.flexNode.layoutFrame} parent=${parent.layoutFrame}")
        }
    }

    private fun assertAssetFits(path: String) = withSurface { pager, surface, _ ->
        val file = java.io.File("../androidAppForKuiklyPage/src/main/assets/a2ui_components/$path")
        assertTrue(file.isFile, file.absolutePath)
        val fixture = com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(file.readText()) as Map<*, *>
        val messages = fixture["messages"] as List<*>
        messages.forEach { surface.writeStream(A2UIPropertyJson.stringify(it)) }
        surface.finishStream()
        surface.parent!!.insertDomSubView(surface, 0)
        pager.performLayoutAndReportHeight()
        assertFits(surface)
    }

    @Test fun longTextAssetFitsOnFirstLayout() = assertAssetFits("text/4_text_body.json")
    @Test fun basicModalTriggerFitsOnFirstLayout() = assertAssetFits("modal/1_modal_basic.json")
    @Test fun formModalTriggerFitsOnFirstLayout() = assertAssetFits("modal/2_modal_with_form.json")
    @Test fun boundTextFieldFitsWithoutUserInput() = assertAssetFits("textfield/5_textfield_value_binding.json")
    @Test fun multilineTextFieldDirectlyInsideCardFitsOnFirstLayout() = assertAssetFits("textfield/2_textfield_variant_longText.json")
    @Test fun boundSliderFitsWithoutUserInput() = assertAssetFits("slider/4_slider_value_binding.json")
    @Test fun boundDateTimeInputFitsWithoutUserInput() = assertAssetFits("datetimeinput/6_datetimeinput_value_binding.json")

    @Test fun dateTimeDisplayFillsItsOwnSizeWithTheLabelOutside() = withSurface { pager, surface, _ ->
        val sizes = listOf("height" to 72, "minHeight" to 88, "maxHeight" to 32)
        load(surface, listOf(mapOf("id" to "root", "component" to "Column",
            "children" to sizes.map { it.first })) + sizes.map { (key, value) ->
            mapOf("id" to key, "component" to "DateTimeInput", "label" to "Date $key",
                "value" to "2026-12-24", "enableDate" to true, "styles" to mapOf("width" to 140, key to value))
        })
        pager.performLayoutAndReportHeight()

        val labels = views(surface).filterIsInstance<com.tencent.kuikly.core.views.RichTextView>()
        for ((key, height) in sizes) {
            val label = labels.single { it.getViewAttr().getProp("text") == "Date $key" }
            val wrapper = label.flexNode.parent!!
            val field = wrapper.getChildAt(1)!!
            val display = field.getChildAt(0)!!.layoutFrame
            assertEquals(140f, field.layoutFrame.width, 0.1f, key)
            assertEquals(height.toFloat(), field.layoutFrame.height, 0.1f, key)
            assertEquals(field.layoutFrame.width, display.width, 0.1f, key)
            assertEquals(field.layoutFrame.height, display.height, 0.1f, key)
            assertTrue(wrapper.layoutFrame.height > field.layoutFrame.height, key)
        }
    }

    @Test fun labeledSliderMeasuresAndRendersAtItsOwnSize() = withSurface { pager, surface, _ ->
        val sizes = listOf("height" to 72, "minHeight" to 88, "maxHeight" to 32)
        load(surface, listOf(mapOf("id" to "root", "component" to "Column",
            "children" to sizes.map { it.first })) + sizes.map { (key, value) ->
            mapOf("id" to key, "component" to "Slider", "label" to "Volume $key",
                "value" to 40, "min" to 0, "max" to 100, "styles" to mapOf("width" to 140, key to value))
        })
        pager.performLayoutAndReportHeight()

        val sliders = views(surface).filterIsInstance<com.tencent.kuikly.a2ui.views.A2UISliderView>()
        assertEquals(sizes.size, sliders.size)
        for ((slider, size) in sliders.zip(sizes)) {
            assertEquals(140f, slider.measuredWidth, 0.1f, size.first)
            assertEquals(size.second.toFloat(), slider.measuredHeight, 0.1f, size.first)
            assertTrue(slider.flexNode.parent!!.layoutFrame.height > slider.measuredHeight, size.first)
        }
    }

    @Test fun audioPlayerKeepsItsOwnSizeBelowTheDescription() = withSurface { pager, surface, _ ->
        val sizes = listOf("height" to 72, "minHeight" to 88, "maxHeight" to 48)
        load(surface, listOf(mapOf("id" to "root", "component" to "Column",
            "children" to sizes.map { it.first })) + sizes.map { (key, value) ->
            mapOf("id" to key, "component" to "AudioPlayer", "description" to "Clip $key",
                "url" to "https://example.test/clip.wav", "styles" to mapOf("width" to 240, key to value))
        })
        pager.performLayoutAndReportHeight()

        val players = views(surface).filterIsInstance<com.tencent.kuikly.core.views.AudioView>()
        assertEquals(sizes.size, players.size)
        for ((player, size) in players.zip(sizes)) {
            val frame = player.flexNode.layoutFrame
            assertEquals(240f, frame.width, 0.1f, size.first)
            assertEquals(size.second.toFloat(), frame.height, 0.1f, size.first)
            assertTrue(player.flexNode.parent!!.layoutFrame.height > frame.height, size.first)
        }
    }

    private fun assertCheckboxCentered(surface: A2UISurfaceDSLView) {
        val rendered = views(surface)
        val checkbox = rendered.filterIsInstance<com.tencent.kuikly.core.views.CheckBoxView>().single()
        val parent = checkbox.flexNode.parent!!
        val label = rendered.filterIsInstance<com.tencent.kuikly.core.views.RichTextView>().single {
            it.flexNode.parent === parent
        }
        val boxFrame = checkbox.flexNode.layoutFrame
        val labelFrame = label.flexNode.layoutFrame
        assertEquals(16f, boxFrame.width, 0.1f)
        assertEquals(16f, boxFrame.height, 0.1f)
        assertEquals(parent.layoutFrame.height / 2f, boxFrame.y + boxFrame.height / 2f, 0.1f)
        assertEquals(labelFrame.y + labelFrame.height / 2f, boxFrame.y + boxFrame.height / 2f, 0.1f)
    }

    @Test fun todoTaskCheckboxCentersWithItsOriginalStyles() = withSurface { pager, surface, _ ->
        val file = java.io.File("../androidAppForTest/src/main/assets/v1_0/a2ui_pages/todo-task.json")
        assertTrue(file.isFile, file.absolutePath)
        val fixture = com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(file.readText()) as Map<*, *>
        (fixture["messages"] as List<*>).forEach { surface.writeStream(A2UIPropertyJson.stringify(it)) }
        surface.finishStream()
        surface.parent!!.insertDomSubView(surface, 0)
        pager.performLayoutAndReportHeight()
        assertCheckboxCentered(surface)
    }

    @Test fun nestedCheckboxStaysCenteredAfterStyleAndLabelUpdates() = withSurface { pager, surface, _ ->
        fun control(styled: Boolean, label: String, checked: Boolean) = buildMap<String, Any?> {
            put("id", "check")
            put("component", "CheckBox")
            put("label", label)
            put("value", checked)
            put("weight", 1)
            if (styled) put("styles", mapOf("margin" to 0, "minHeight" to 44))
        }
        load(surface, listOf(
            mapOf("id" to "root", "component" to "Row", "children" to listOf("column")),
            mapOf("id" to "column", "component" to "Column", "weight" to 1, "children" to listOf("row")),
            mapOf("id" to "row", "component" to "Row", "children" to listOf("check")),
            control(true, "标记为已完成", false),
        ))
        pager.performLayoutAndReportHeight()
        assertCheckboxCentered(surface)
        for (align in listOf("start", "center", "end", "stretch")) {
            for ((styled, label, checked) in listOf(
                Triple(false, "标记为已完成", true),
                Triple(true, "第一行\n第二行", false),
                Triple(true, "", true),
            )) {
                surface.writeStream(A2UIPropertyJson.stringify(mapOf("version" to "1.0", "updateComponents" to mapOf(
                    "surfaceId" to "s", "components" to listOf(
                        mapOf("id" to "row", "component" to "Row", "align" to align, "children" to listOf("check")),
                        control(styled, label, checked),
                    ),
                ))))
                surface.finishStream()
                pager.performLayoutAndReportHeight()
                assertCheckboxCentered(surface)
                assertFits(surface)
            }
        }
    }

    @Test fun labeledShortTextKeepsExplicitMinHeightOnTheInput() = withSurface { pager, surface, _ ->
        load(surface, listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("name")),
            mapOf("id" to "name", "component" to "TextField", "label" to "姓名", "placeholder" to "请输入姓名",
                "value" to "", "variant" to "shortText", "styles" to mapOf("margin" to 0, "minHeight" to 44)),
        ))
        pager.performLayoutAndReportHeight()
        val input = views(surface).filterIsInstance<com.tencent.kuikly.core.views.InputView>().single()
        assertEquals(44f, input.flexNode.layoutFrame.height, 0.1f)
        assertTrue(input.flexNode.parent!!.layoutFrame.height > 44f)
    }

    @Test fun labeledEditorsOwnTheirFixedAndMaximumSizes() = withSurface { pager, surface, _ ->
        load(surface, listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("name", "notes")),
            mapOf("id" to "name", "component" to "TextField", "label" to "姓名", "value" to "",
                "styles" to mapOf("width" to 140, "height" to 50)),
            mapOf("id" to "notes", "component" to "TextField", "label" to "备注", "value" to "",
                "variant" to "longText", "styles" to mapOf("maxWidth" to 160, "maxHeight" to 90)),
        ))
        pager.performLayoutAndReportHeight()
        val editors = views(surface)
        val single = editors.filterIsInstance<com.tencent.kuikly.core.views.InputView>().single().flexNode
        val multiline = editors.filterIsInstance<com.tencent.kuikly.a2ui.views.A2UITextAreaView>().single().flexNode
        assertEquals(140f, single.layoutFrame.width, 0.1f)
        assertEquals(50f, single.layoutFrame.height, 0.1f)
        assertTrue(single.parent!!.layoutFrame.height > single.layoutFrame.height)
        assertEquals(160f, multiline.layoutFrame.width, 0.1f)
        assertEquals(90f, multiline.layoutFrame.height, 0.1f)
        assertTrue(multiline.parent!!.layoutFrame.height > multiline.layoutFrame.height)
    }

    @Test fun checkedButtonKeepsItsFixedSizeAndLaysOutTheErrorBelowIt() = withSurface { pager, surface, _ ->
        load(surface, listOf(
            mapOf("id" to "root", "component" to "Column", "children" to listOf("submit")),
            mapOf("id" to "submit", "component" to "Button", "child" to "title",
                "styles" to mapOf("width" to 140, "height" to 48),
                "@checks" to listOf(mapOf("condition" to false, "message" to "Required")),
                "action" to mapOf("event" to mapOf("name" to "submit"))),
            mapOf("id" to "title", "component" to "Text", "text" to "Submit"),
        ))
        pager.performLayoutAndReportHeight()
        val labels = views(surface).filterIsInstance<com.tencent.kuikly.core.views.RichTextView>()
        val button = labels.single { it.getViewAttr().getProp("text") == "Submit" }.flexNode.parent!!
        val error = labels.single { it.getViewAttr().getProp("text") == "Required" }.flexNode
        val wrapper = button.parent!!
        assertTrue(error.parent === wrapper)
        assertEquals(140f, button.layoutFrame.width, 0.1f)
        assertEquals(48f, button.layoutFrame.height, 0.1f)
        assertTrue(error.layoutFrame.y >= button.layoutFrame.y + button.layoutFrame.height - 0.1f)
        assertTrue(error.layoutFrame.height > 0f)
        assertTrue(wrapper.layoutFrame.height >= error.layoutFrame.y + error.layoutFrame.height - 0.1f)
    }

    @Test fun rowKeepsNaturalChineseLabelsAndFinalNativeTextAfterMinimumProbe() = withSurface { pager, surface, native ->
        load(surface, listOf(
            mapOf("id" to "root", "component" to "Card", "child" to "body"),
            mapOf("id" to "body", "component" to "Column", "children" to listOf("route", "price")),
            mapOf("id" to "route", "component" to "Row", "justify" to "spaceBetween", "children" to listOf("from", "arrow", "to")),
            mapOf("id" to "from", "component" to "Text", "text" to "深圳"),
            mapOf("id" to "arrow", "component" to "Text", "text" to "→"),
            mapOf("id" to "to", "component" to "Text", "text" to "北京"),
            mapOf("id" to "price", "component" to "Row", "children" to listOf("label", "amount")),
            mapOf("id" to "label", "component" to "Text", "text" to "折后价: ¥"),
            mapOf("id" to "amount", "component" to "Text", "text" to "139.3"),
        ))
        pager.performLayoutAndReportHeight()
        val labels = views(surface).filterIsInstance<com.tencent.kuikly.core.views.RichTextView>()
        assertEquals(5, labels.size)
        for (label in labels) {
            val text = label.getViewAttr().getProp("text")?.toString().orEmpty()
            assertEquals(text, native.measuredText[label.nativeRef], "Last native measurement must be the original text, not its min-content probe")
            assertEquals(24f, label.flexNode.layoutFrame.height, 0.1f, text)
            assertTrue(label.flexNode.layoutFrame.width >= text.length * 12f - 0.1f, text)
        }
    }
}
