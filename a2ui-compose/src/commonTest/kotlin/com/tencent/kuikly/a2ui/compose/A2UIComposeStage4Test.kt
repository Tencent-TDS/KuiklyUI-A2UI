package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.components.chart.A2UIChartGeometry
import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.ui.text.font.FontFamily
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.Density
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class A2UIComposeStage4Test {
    private val errors = mutableListOf<Map<String, Any?>>()
    private fun controller() = A2UIComposeController(A2UIComposeRegistry.Builder().standardComponents().tableComponent().chartComponent().build(), { 0L }, { it() }).apply {
        runtime.onProtocolError = { errors.add(it) }
    }
    private fun create(components: List<Map<String, Any?>>, data: Map<String, Any?> = emptyMap(), catalog: String = OFFICIAL_BASIC_CATALOG_ID) = mapOf("version" to "1.0",
        "createSurface" to mapOf("surfaceId" to "s", "catalogId" to catalog, "components" to components, "dataModel" to data))
    private fun update(components: List<Map<String, Any?>>) = mapOf("version" to "1.0",
        "updateComponents" to mapOf("surfaceId" to "s", "components" to components))
    private fun path(value: String) = mapOf("@path" to value)

    @Test fun unknownStyleKeysRejectBeforeLocalOrRemoteExpressionsExecute() {
        val controller = controller()
        try {
            val text = mapOf("id" to "root", "component" to "Text", "text" to "before")
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(text))))
            val wire = mutableListOf<String>()
            var localCalls = 0
            controller.runtime.emitWireMessage = wire::add
            controller.runtime.customFunctionInvoker = { _, _, _ -> localCalls++; 17 }
            for (name in listOf("touch", "remoteTouch")) controller.runtime.catalogs.registerFunction(
                com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor(name,
                    com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType.NUMBER,
                    com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode.SYNC, OFFICIAL_BASIC_CATALOG_ID,
                    hasLocalImplementation = name == "touch"))
            fun call(name: String) = mapOf("@call" to name, "args" to emptyMap<String, Any?>())
            for (key in listOf("unknownStyle", "flexGrow", "padding", "borderWidth")) {
                for (name in listOf("touch", "remoteTouch")) {
                    val count = errors.size
                    assertSame(snapshot, controller.applyMessage(update(listOf(text + mapOf("text" to call("touch"),
                        "styles" to mapOf(key to call(name)))))))
                    assertEquals(count + 1, errors.size)
                    assertEquals(0, localCalls, "$key:$name")
                    assertEquals(count + 1, wire.size, "$key:$name")
                    for (message in wire) {
                        val envelope = assertNotNull(com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(message))
                        assertFalse("callAgentFunction" in envelope || "callRendererFunction" in envelope, "$key:$name")
                        val error = assertNotNull(envelope["error"] as? Map<*, *>)
                        assertEquals("VALIDATION_FAILED", error["code"], "$key:$name")
                    }
                    assertSame(snapshot, controller.runtime.snapshot())
                }
            }
            val valid = assertNotNull(controller.applyMessage(update(listOf(text + ("styles" to mapOf("width" to call("touch")))))))
            assertEquals(1, localCalls)
            assertEquals(17f, number((valid.nodes.getValue("root").properties["styles"] as Map<*, *>)["width"]))
        } finally { controller.close() }
    }

    @Test fun standardKeysPreflightDoesNotConstrainCustomCatalogsOrExplicitOverrides() {
        val custom = "compose.custom.styles"
        val registries = listOf(custom to A2UIComposeRegistry.Builder().register(custom, "Text") { }.build(),
            OFFICIAL_BASIC_CATALOG_ID to A2UIComposeRegistry.Builder().standardComponents().override(OFFICIAL_BASIC_CATALOG_ID, "Text") { }.build(),
            KUIKLY_BASIC_CATALOG_ID to A2UIComposeRegistry.Builder().standardComponents().override(KUIKLY_BASIC_CATALOG_ID, "Text") { }.build())
        for ((catalog, registry) in registries) {
            val controller = A2UIComposeController(registry, { 0L }, { it() })
            try {
                var calls = 0
                controller.runtime.catalogs.registerFunction(com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor("touch",
                    com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType.NUMBER,
                    com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode.SYNC, catalog))
                controller.runtime.customFunctionInvoker = { _, _, _ -> calls++; 17 }
                val snapshot = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "Text",
                    "text" to "custom", "styles" to mapOf("customStyle" to mapOf("@call" to "touch", "args" to emptyMap<String, Any?>())))), catalog = catalog)))
                assertEquals(1, calls)
                assertEquals(17f, number((snapshot.nodes.getValue("root").properties["styles"] as Map<*, *>)["customStyle"]))
                assertNull(registry.entry(catalog, "Text").validateKeys)
            } finally { controller.close() }
        }
        val standard = A2UIComposeRegistry.Builder().standardComponents().tableComponent().chartComponent().audioComponent { error("not mounted") }.build()
        for ((_, entry) in standard.entries) assertNotNull(entry.validateKeys)
    }

    @Test fun allComponentsFollowCommonContainerAndTextStyleOwnership() {
        val theme = A2UIThemeResolver()
        val components = A2UIComposeStandardComponents.names + setOf("Video", "AudioPlayer", "Table", "Chart")
        val containers = setOf("Row", "Column", "Card", "List", "Tabs", "Modal")
        val common = mapOf<String, Any?>(
            "width" to 120, "height" to 40, "minWidth" to 10, "minHeight" to 10, "maxWidth" to 200, "maxHeight" to 100,
            "margin" to 2, "marginTop" to 3, "marginBottom" to 3, "marginLeft" to 3, "marginRight" to 3,
            "backgroundColor" to "bg_primary", "backgroundLinearGradient" to mapOf("direction" to "to-right",
                "colorStops" to listOf(mapOf("color" to "bg_primary", "stop" to 0), mapOf("color" to "brand_primary", "stop" to 1))),
            "borderRadius" to 4, "border" to "1 solid card_border", "opacity" to 0.5, "visibility" to true,
            "overflow" to "hidden", "zIndex" to 1, "boxShadow" to mapOf("color" to "text_primary"),
            "transform" to mapOf("rotate" to 0), "positionType" to "relative", "top" to 1, "left" to 2, "bottom" to 3, "right" to 4)
        val padding = mapOf("padding" to 2, "paddingTop" to 3, "paddingBottom" to 3, "paddingLeft" to 3, "paddingRight" to 3)
        val text = mapOf<String, Any?>("fontSize" to 14, "color" to "text_primary", "fontWeight" to "600", "fontStyle" to "italic",
            "fontFamily" to "monospace", "textAlign" to "center", "textDecoration" to "underline", "lineHeight" to 20,
            "lineSpacing" to 1, "letterSpacing" to 0.2, "numberOfLines" to 2, "firstLineHeadIndent" to 2,
            "textShadow" to mapOf("offsetX" to 1, "offsetY" to 2, "radius" to 3, "color" to "text_primary"))
        assertEquals(26, common.size)
        assertEquals(13, text.size)
        for (component in components) {
            A2UIComposeContracts.standard(component, mapOf("styles" to common), theme)
            if (component in containers) A2UIComposeContracts.standard(component, mapOf("styles" to padding), theme)
            else for ((key, value) in padding) assertFailsWith<IllegalArgumentException>("$component.$key") {
                A2UIComposeContracts.standard(component, mapOf("styles" to mapOf(key to value)), theme)
            }
            if (component == "Text") A2UIComposeContracts.standard(component, mapOf("styles" to text), theme)
            else for ((key, value) in text) assertFailsWith<IllegalArgumentException>("$component.$key") {
                A2UIComposeContracts.standard(component, mapOf("styles" to mapOf(key to value)), theme)
            }
            for (key in listOf("flex", "flexGrow", "flexShrink", "flexBasis", "alignSelf", "borderWidth", "borderStyle", "borderColor", "unknownStyle")) {
                assertFailsWith<IllegalArgumentException>("$component.$key") {
                    A2UIComposeContracts.standard(component, mapOf("styles" to mapOf(key to 1)), theme)
                }
            }
        }
    }

    @Test fun unifiedBorderFormatsCommitAndProduceTheSameModifiers() {
        val controller = controller()
        try {
            for (style in listOf("solid", "dotted", "dashed")) {
                controller.reset()
                val shorthand = "2 $style card_border"
                val structured = mapOf("width" to 2, "style" to style, "color" to "card_border")
                fun text(border: Any) = mapOf("id" to "root", "component" to "Text", "text" to "Border", "styles" to mapOf("border" to border))
                val before = assertNotNull(controller.applyMessage(create(listOf(text(shorthand)))))
                val first = before.nodes.getValue("root")
                val after = assertNotNull(controller.applyMessage(update(listOf(text(structured)))))
                val second = after.nodes.getValue("root")
                assertSame(first.handle, second.handle)
                assertTrue(first.diagnostics.isEmpty())
                assertTrue(second.diagnostics.isEmpty())
                assertEquals(componentModifier(first, controller.runtime.theme).foldIn(0) { count, _ -> count + 1 },
                    componentModifier(second, controller.runtime.theme).foldIn(0) { count, _ -> count + 1 })
                assertEquals(com.tencent.kuikly.a2ui.components.A2UIBorderStyles.parse(shorthand),
                    com.tencent.kuikly.a2ui.components.A2UIBorderStyles.parse(structured))
            }
            assertTrue(errors.isEmpty(), errors.toString())
        } finally { controller.close() }
    }

    @Test fun malformedBordersUnknownStylesAndOwnershipErrorsRejectWholeTransactions() {
        val controller = controller()
        try {
            val text = mapOf("id" to "root", "component" to "Text", "text" to "before", "weight" to 3)
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(text), mapOf("value" to "before"))))
            val malformed = listOf<Any>("", "1 solid", "1px solid card_border", "-1 solid card_border", "1 double card_border",
                "1 solid #ffffff", "1 solid CardBorder", "1  solid card_border", "1e2 solid card_border", "1 solid card_border extra",
                mapOf("width" to 1, "style" to "solid"), mapOf("width" to "1", "style" to "solid", "color" to "card_border"),
                mapOf("width" to -1, "style" to "solid", "color" to "card_border"),
                mapOf("width" to Double.NaN, "style" to "solid", "color" to "card_border"),
                mapOf("width" to Double.POSITIVE_INFINITY, "style" to "solid", "color" to "card_border"),
                mapOf("width" to 1, "style" to "double", "color" to "card_border"),
                mapOf("width" to 1, "style" to "solid", "color" to "#ffffff"),
                mapOf("width" to 1, "style" to "solid", "color" to "card_border", "extra" to 1), 1, listOf(1, "solid", "card_border"))
            val invalidStyles = malformed.map { mapOf("border" to it) } + listOf(mapOf("unknownStyle" to 1), mapOf("padding" to 4),
                mapOf("alignSelf" to "stretch"), mapOf("flexGrow" to 1), mapOf("borderWidth" to 1), mapOf("border" to null))
            for (styles in invalidStyles) {
                val count = errors.size
                assertSame(snapshot, controller.applyMessage(update(listOf(text + mapOf("text" to "after", "weight" to 9, "styles" to styles)))))
                assertEquals(count + 1, errors.size, styles.toString())
                assertSame(snapshot, controller.runtime.snapshot())
                assertEquals("before", controller.runtime.snapshot()!!.nodes.getValue("root").properties["text"])
                assertEquals(3, controller.runtime.snapshot()!!.nodes.getValue("root").properties["weight"])
                assertEquals(snapshot.dataModel, controller.runtime.snapshot()!!.dataModel)
            }
        } finally { controller.close() }
    }

    @Test fun malformedAllowedStyleValuesRejectBeforePublication() {
        val theme = A2UIThemeResolver()
        val invalid = listOf<Map<String, Any?>>(
            mapOf("width" to "20dp"), mapOf("width" to "100%"), mapOf("height" to "100%"),
            mapOf("minWidth" to -1), mapOf("maxHeight" to Double.POSITIVE_INFINITY),
            mapOf("opacity" to 2), mapOf("opacity" to -0.1), mapOf("zIndex" to 0.5), mapOf("visibility" to "hidden"),
            mapOf("overflow" to "scroll"), mapOf("positionType" to "fixed"), mapOf("backgroundColor" to "#ffffff"),
            mapOf("backgroundColor" to 1), mapOf("fontSize" to 0), mapOf("fontWeight" to 600), mapOf("fontWeight" to "heavy"),
            mapOf("fontStyle" to "oblique"), mapOf("fontFamily" to 1), mapOf("textAlign" to "justify"),
            mapOf("textDecoration" to "overline"), mapOf("numberOfLines" to 0), mapOf("numberOfLines" to 1.5),
            mapOf("textShadow" to mapOf("color" to "text_primary")),
            mapOf("boxShadow" to mapOf("color" to "text_primary", "unknown" to 1)),
            mapOf("backgroundLinearGradient" to mapOf("direction" to "to-right", "colorStops" to emptyList<Any>())),
            mapOf("backgroundLinearGradient" to mapOf("direction" to "unknown", "colorStops" to listOf(
                mapOf("color" to "bg_primary", "stop" to 0), mapOf("color" to "brand_primary", "stop" to 1)))))
        for (styles in invalid) assertFailsWith<IllegalArgumentException>(styles.toString()) {
            A2UIComposeContracts.standard("Text", mapOf("styles" to styles), theme)
        }
        assertFailsWith<IllegalArgumentException> { A2UIComposeContracts.standard("Text", mapOf("styles" to "not an object"), theme) }
        assertFailsWith<IllegalArgumentException> { A2UIComposeContracts.standard("Text", mapOf("styles" to mapOf(1 to 1)), theme) }
    }

    @Test fun markdownPreservesHeadingEmphasisCodeStrikeAndLinkAnnotations() {
        val theme = A2UIThemeResolver()
        val text = markdownText("# Heading\n**Bold** *italic* ~~gone~~ `code` [link](https://example.com)", theme) { null }
        assertEquals("Heading\nBold italic gone code link", text.text)
        assertTrue(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        assertTrue(text.spanStyles.any { it.item.textDecoration == TextDecoration.LineThrough })
        assertTrue(text.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })
        val link = text.getStringAnnotations("URL", 0, text.length).single()
        assertEquals("https://example.com", link.item)
        assertEquals("link", text.text.substring(link.start, link.end))
        theme.patch("""{"typography":{"h1":{"size":42}}}""")
        assertEquals(42f, markdownText("# Heading", theme) { null }.spanStyles.first().item.fontSize.value)
    }

    @Test fun namedWeightsHostFontsAndButtonDefaultsYieldToExplicitStyles() {
        assertEquals(FontWeight.Bold, fontWeight("bold"))
        assertEquals(FontWeight.Medium, fontWeight("medium"))
        assertEquals(FontWeight(650), fontWeight(650))
        assertEquals(FontWeight(600), fontWeight("600"))
        assertSame(FontFamily.Monospace, fontFamily("Business") { if (it == "Business") FontFamily.Monospace else null })
        assertSame(FontFamily.Serif, fontFamily("serif") { null })
        val inherited = mapOf("color" to "button_primary_title", "fontWeight" to 600)
        val theme = A2UIThemeResolver()
        assertEquals("button_primary_title", textStyle(emptyMap(), theme, inherited)["color"])
        assertEquals("function_red", textStyle(mapOf("styles" to mapOf("color" to "function_red")), theme, inherited)["color"])
        assertEquals(theme.typography("h2")["color"], textStyle(mapOf("variant" to "h2"), theme, inherited)["color"])
        assertEquals("button_gray", buttonTokens("default").first)
        assertEquals("button_primary", buttonTokens("primary").first)
        assertEquals("transparent", buttonTokens("borderless").first)
    }

    @Test fun accessibilityAndHiddenInteractionAreNotOnlyVisual() {
        assertEquals("Label. Help", accessibilityDescription(mapOf("label" to "Label", "description" to "Help")))
        assertEquals("Same", accessibilityDescription(mapOf("label" to "Same", "description" to "Same")))
        assertNull(accessibilityDescription(emptyMap()))
        for (value in listOf<Any>(false, 0, "0")) assertFalse(interactionEnabled(mapOf("touchEnable" to value), true))
        assertFalse(interactionEnabled(mapOf("styles" to mapOf("visibility" to "hidden")), true))
        assertFalse(interactionEnabled(emptyMap(), false))
    }

    @Test fun hiddenAncestorBlocksDispatchAndUnhidingRestoresSameInstance() {
        val controller = controller()
        try {
            fun root(hidden: Boolean) = mapOf("id" to "root", "component" to "Column", "children" to listOf("button"),
                "styles" to mapOf("visibility" to !hidden))
            val button = mapOf("id" to "button", "component" to "Button", "child" to "caption",
                "action" to mapOf("event" to mapOf("name" to "tap")))
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(root(true), button,
                mapOf("id" to "caption", "component" to "Text", "text" to "Click")))))
            val handle = snapshot.nodes.getValue("button").handle
            assertNull(controller.dispatchAction(handle))
            controller.applyMessage(update(listOf(root(false))))
            assertSame(handle, controller.runtime.snapshot()!!.nodes.getValue("button").handle)
            assertNotNull(controller.dispatchAction(handle))
        } finally { controller.close() }
    }

    @Test fun fixedSizesRespectRangesAndWeightsOnlyUseFiniteMainAxis() {
        assertEquals(40f, axisSize(mapOf("width" to 10, "minWidth" to 40, "maxWidth" to 80), "Width").fixed)
        assertEquals(80f, axisSize(mapOf("width" to 100, "minWidth" to 40, "maxWidth" to 80), "Width").fixed)
        assertEquals(0f, layoutWeight(mapOf("styles" to mapOf("flexGrow" to 2)), true))
        assertEquals(3f, layoutWeight(mapOf("weight" to 3, "styles" to mapOf("flexGrow" to 2)), true))
        assertEquals(3f, layoutWeight(mapOf("weight" to 3, "styles" to mapOf("flexGrow" to 0)), true))
        assertEquals(3f, layoutWeight(mapOf("weight" to 3, "styles" to mapOf("flex" to 0)), true))
        assertEquals(3f, layoutWeight(mapOf("weight" to 3, "styles" to mapOf("flex" to 2, "flexGrow" to 4)), true))
        assertEquals(0f, layoutWeight(mapOf("weight" to 3), false))
        assertEquals(0f, layoutWeight(mapOf("weight" to Double.NaN), true))
        assertEquals("stretch", childAlignment(emptyMap(), null))
        assertEquals("center", childAlignment(mapOf("styles" to mapOf("alignSelf" to "flex-end")), "center"))
        assertFalse(canStretch(mapOf("styles" to mapOf("width" to 40)), "Width"))
        assertFalse(canStretch(mapOf("styles" to mapOf("maxWidth" to 80)), "Width"))
        assertTrue(canStretch(emptyMap(), "Width"))
        assertFalse(lazyAxis(false, true, false)); assertTrue(lazyAxis(true, true, false))
        assertFailsWith<IllegalArgumentException> { A2UIComposeContracts.standard("Column", mapOf("styles" to mapOf("minWidth" to 20, "maxWidth" to 10)), A2UIThemeResolver()) }
    }

    @Test fun emptyMeasurementModifiersAreSkippedButExplicitStylesRemain() {
        val controller = controller()
        try {
            fun elements(styles: Map<String, Any?>): Int {
                controller.reset()
                val node = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "Column", "children" to emptyList<String>(),
                    "styles" to styles))))).nodes.getValue("root")
                return componentModifier(node, controller.runtime.theme).foldIn(0) { count, _ -> count + 1 }
            }
            assertEquals(1, elements(emptyMap()))
            assertEquals(1, elements(mapOf("margin" to 0, "padding" to 0, "minWidth" to 0)))
            assertEquals(1, elements(mapOf("margin" to 5, "marginLeft" to 0, "marginRight" to 0, "marginTop" to 0, "marginBottom" to 0)))
            assertEquals(2, elements(mapOf("marginLeft" to -5)))
            assertEquals(2, elements(mapOf("maxWidth" to 80)))
            assertEquals(5, elements(mapOf("margin" to 4, "padding" to 8, "minWidth" to 20, "maxWidth" to 80, "width" to 40)))
        } finally { controller.close() }
    }

    @Test fun simpleLinearLayoutsSkipSubcompositionWithoutLosingDynamicConstraints() {
        assertFalse(linearNeedsConstraints(false, null, listOf(emptyMap())))
        assertFalse(linearNeedsConstraints(true, "center", listOf(emptyMap())))
        assertFalse(linearNeedsConstraints(true, "stretch", listOf(mapOf("styles" to mapOf("height" to 40)))))
        assertFalse(linearNeedsConstraints(true, "stretch", listOf(mapOf("styles" to mapOf("maxHeight" to 80)))))
        assertTrue(linearNeedsConstraints(true, null, listOf(emptyMap())))
        assertFalse(linearNeedsConstraints(true, "center", listOf(mapOf("styles" to mapOf("alignSelf" to "stretch")))))
        assertTrue(linearNeedsConstraints(true, "center", listOf(mapOf("weight" to 1))))
        assertFalse(linearNeedsConstraints(false, "center", listOf(mapOf("styles" to mapOf("flexGrow" to 1)))))
        assertTrue(linearNeedsConstraints(false, "center", listOf(mapOf("weight" to 1))))
    }

    @Test fun scrollableTabsWaitForValidWidthAndRecoverAfterZeroWidth() {
        for (scale in listOf(1f, 1.25f, 1.5f, 2f, 3f)) {
            val density = Density(scale)
            val minimum = (5 * scale).roundToInt()
            for (width in 0 until minimum) {
                val bounds = Constraints(maxWidth = width)
                assertFalse(canMeasureScrollableTabs(bounds, density))
            }
            for (width in listOf(minimum, 320, 0, 320)) {
                val bounds = Constraints(minWidth = width, maxWidth = width)
                assertEquals(width >= minimum, canMeasureScrollableTabs(bounds, density))
                if (canMeasureScrollableTabs(bounds, density)) {
                    assertEquals(minimum, bounds.copy(minWidth = minimum).minWidth)
                }
            }
            assertTrue(canMeasureScrollableTabs(Constraints(), density))
        }
    }

    @Test fun repeatedTabsKeepDescriptorIdentityAcrossReorderAndDeletion() {
        val values = A2UIComposeControlValues
        val tabs = values.tabs(listOf(mapOf("title" to "One", "child" to "shared"), mapOf("title" to "Two", "child" to "shared"),
            mapOf("title" to "Two", "child" to "shared")))
        assertEquals(3, tabs.size)
        assertEquals(0, tabs[1].occurrence); assertEquals(1, tabs[2].occurrence)
        assertEquals(0, values.selectedTabIndex(tabs.reversed(), tabs[2].identity))
        assertEquals(0, values.selectedTabIndex(tabs.take(1), tabs[2].identity))
    }

    @Test fun mountOwnershipRejectsDuplicateSlotsButOldDisposalCannotRemoveNewOwner() {
        val controller = controller()
        try {
            val handle = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "Text", "text" to "one"))))).nodes.getValue("root").handle
            val old = Any(); val other = Any()
            controller.mounts.acquire(handle, old); controller.mounts.acquire(handle, old)
            assertFailsWith<IllegalStateException> { controller.mounts.acquire(handle, other) }
            controller.mounts.release(handle, other)
            assertFailsWith<IllegalStateException> { controller.mounts.acquire(handle, other) }
            controller.mounts.clear(); controller.mounts.acquire(handle, other)
            controller.mounts.release(handle, old)
            assertFailsWith<IllegalStateException> { controller.mounts.acquire(handle, old) }
            controller.mounts.release(handle, other); controller.mounts.acquire(handle, old)
        } finally { controller.close() }
    }

    @Test fun unsupportedStylesProduceExplicitDiagnosticsWithoutClaimingFullLayout() {
        val controller = controller()
        try {
            val node = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "Text", "text" to "content",
                "styles" to mapOf("boxShadow" to mapOf("offsetX" to 1, "offsetY" to 2, "radius" to 4, "color" to "text_primary"))))))).nodes.getValue("root")
            assertEquals(1, node.diagnostics.size)
            assertTrue(node.diagnostics.any { it.contains("boxShadow") })
        } finally { controller.close() }
    }

    @Test fun supportedAdvancedContractsCommitAndMalformedTransformRollsBack() {
        val controller = controller()
        try {
            val root = mapOf("id" to "root", "component" to "Row", "children" to listOf("text"), "align" to "stretch", "justify" to "stretch")
            val text = mapOf("id" to "text", "component" to "Text", "text" to "Caption", "styles" to mapOf(
                "width" to 80, "height" to 40, "left" to 3,
                "firstLineHeadIndent" to 4, "lineSpacing" to 2, "border" to "2 dashed card_border",
                "transform" to mapOf("rotate" to 15, "scale" to 1.1, "translate" to listOf(0.1, 0.2))))
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(root, text))))
            assertTrue(snapshot.nodes.values.all { it.diagnostics.isEmpty() })
            val invalid = text + ("styles" to mapOf("transform" to mapOf("translate" to listOf("10dp", 0))))
            assertSame(snapshot, controller.applyMessage(update(listOf(invalid))))
            assertEquals(1, errors.size)
            assertEquals("Caption", controller.runtime.snapshot()!!.nodes.getValue("text").properties["text"])
            val diagnostic = assertNotNull(controller.applyMessage(update(listOf(text + ("styles" to mapOf("transform" to mapOf("skew" to listOf(10, 0)))))))).nodes.getValue("text")
            assertTrue(diagnostic.diagnostics.single().contains("skew"))
        } finally { controller.close() }
    }

    @Test fun standardSvgIsParsedBeforeCommitAndMediaStillRequiresARealBackend() {
        val controller = controller()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            controller.runtime.onProtocolError = { errors.add(it) }
            val icon = mapOf("id" to "root", "component" to "Icon", "name" to mapOf("svgPath" to "M0 0L1 1"))
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(icon))))
            assertEquals("root", controller.rootId.value)
            assertSame(snapshot, controller.applyMessage(update(listOf(icon + ("name" to mapOf("svgPath" to "M0 0L"))))))
            assertTrue(errors.single()["message"].toString().contains("SVG"))
            for (component in listOf("Video", "AudioPlayer")) {
                assertFailsWith<IllegalStateException> { controller.registry.entry(OFFICIAL_BASIC_CATALOG_ID, component) }
            }
            val custom = A2UIComposeRegistry.Builder().standardComponents().override(OFFICIAL_BASIC_CATALOG_ID, "Icon") { }.build()
            val optedIn = A2UIComposeController(custom, { 0L }, { it() })
            try { assertNotNull(optedIn.applyMessage(create(listOf(icon)))) } finally { optedIn.close() }
        } finally { controller.close() }
    }

    @Test fun invalidTableUpdateRollsBackDataStateAndWriterTokensBeforeComposition() {
        val controller = controller()
        try {
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "Column", "children" to listOf("table", "input")),
                mapOf("id" to "table", "component" to "Table", "columns" to listOf(mapOf("title" to "Name")), "rows" to path("/rows"), "options" to path("/options")),
                mapOf("id" to "input", "component" to "TextField", "value" to path("/name"))), mapOf("rows" to listOf(listOf("one")), "options" to emptyMap<String, Any?>(), "name" to "before"), KUIKLY_BASIC_CATALOG_ID)), errors.toString())
            val table = controller.state("table")!!
            val before = table.value
            val input = snapshot.nodes.getValue("input")
            assertSame(snapshot, controller.runtime.updateDataModelValue("/options", mapOf("headerBackgroundColor" to "#ffffff")))
            assertTrue(errors.single()["message"].toString().contains("client theme"))
            assertSame(before, table.value)
            assertEquals(snapshot.dataModel, controller.runtime.snapshot()!!.dataModel)
            assertEquals(input.writableTokens, controller.runtime.snapshot()!!.nodes.getValue("input").writableTokens)
            assertNotNull(controller.runtime.updateProperty(input.handle, "value", "after", input.writableTokens.getValue("value")))
        } finally { controller.close() }
    }

    @Test fun invalidChartDataAndSharedModalSlotsAreRejectedBeforePublication() {
        val controller = controller()
        try {
            val chart = mapOf("id" to "root", "component" to "Chart", "type" to "pie", "chartData" to path("/chart"))
            val before = assertNotNull(controller.applyMessage(create(listOf(chart), mapOf("chart" to listOf(mapOf("label" to "one", "value" to 1))), KUIKLY_BASIC_CATALOG_ID)), errors.toString())
            assertSame(before, controller.runtime.updateDataModelValue("/chart", listOf(mapOf("label" to "bad", "value" to 1, "color" to "#ffffff"))))
            assertTrue(errors.single()["message"].toString().contains("not allowed"))
            assertEquals(before.dataModel, controller.runtime.snapshot()!!.dataModel)
            controller.reset()
            assertNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "Modal", "trigger" to "text", "content" to "text"),
                mapOf("id" to "text", "component" to "Text", "text" to "same")))))
        } finally { controller.close() }
    }

    @Test fun dateIsoModesAndBoundsProtectWireAndWriterCommits() {
        val controller = controller()
        try {
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "DateTimeInput",
                "enableDate" to true, "value" to path("/date"), "min" to "2026-12-01", "max" to "2026-12-31")), mapOf("date" to "2026-12-24"))))
            val node = snapshot.nodes.getValue("root")
            val token = node.writableTokens.getValue("value")
            for (invalid in listOf("2026-02-30", "2027-01-01", "not-iso")) {
                assertSame(snapshot, controller.runtime.updateProperty(node.handle, "value", invalid, token))
                assertSame(snapshot, controller.runtime.updateDataModelValue("/date", invalid))
                assertEquals("2026-12-24", controller.runtime.snapshot()!!.dataModel["date"])
            }
            val accepted = assertNotNull(controller.runtime.updateProperty(node.handle, "value", "2026-12-25", token))
            assertEquals("2026-12-25", accepted.dataModel["date"])
            assertSame(node.handle, accepted.nodes.getValue("root").handle)
            assertEquals(token, accepted.nodes.getValue("root").writableTokens.getValue("value"))
            assertFailsWith<IllegalArgumentException> { A2UIComposeContracts.standard("DateTimeInput",
                mapOf("enableTime" to true, "min" to "invalid"), A2UIThemeResolver()) }
        } finally { controller.close() }
    }

    @Test fun componentWriterDoesNotReportRollbackSnapshotsAsSuccessfulCommits() {
        val controller = controller()
        try {
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "DateTimeInput",
                "enableDate" to true, "value" to path("/date"), "max" to "2026-12-31")), mapOf("date" to "2026-12-24"))))
            val scope = A2UIComposeComponentScope(controller, snapshot.nodes.getValue("root"), com.tencent.kuikly.compose.ui.Modifier, 0L)
            assertNull(scope.writeProperty("value", "2027-01-01"))
            assertSame(snapshot, controller.runtime.snapshot())
            var actions = 0
            assertFalse(A2UIComposeDatePickerValues.commit("2027-01-01", { true },
                { scope.writeProperty("value", it) != null }, { actions++ }))
            assertEquals(0, actions)
            assertTrue(A2UIComposeDatePickerValues.commit("2026-12-25", { true },
                { scope.writeProperty("value", it) != null }, { actions++ }))
            assertEquals(1, actions)
            assertNull(scope.writeProperty("value", "2026-12-25"))
            assertEquals("2026-12-25", controller.runtime.snapshot()!!.dataModel["date"])
        } finally { controller.close() }
    }

    @Test fun lateSvgBindingStartsEmptyAndKeepsItsHandleOnArrival() {
        val controller = controller()
        try {
            val initial = assertNotNull(controller.applyMessage(create(listOf(mapOf("id" to "root", "component" to "Icon",
                "name" to mapOf("svgPath" to path("/svg")))))))
            val node = initial.nodes.getValue("root")
            assertNull((node.properties["name"] as Map<*, *>)["svgPath"])
            val next = assertNotNull(controller.runtime.updateDataModelValue("/svg", "M1 1L23 1L12 23Z"))
            assertSame(node.handle, next.nodes.getValue("root").handle)
            assertTrue(errors.isEmpty())
            assertSame(next, controller.runtime.updateDataModelValue("/svg", 42))
            assertEquals(1, errors.size)
        } finally { controller.close() }
    }

    @Test fun lateGradientAndTextStylesFailInsideTheCandidateTransaction() {
        val controller = controller()
        try {
            val initial = mapOf("id" to "root", "component" to "Text", "text" to "stable")
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(initial))))
            for (style in listOf(mapOf("lineHeight" to -1), mapOf("backgroundLinearGradient" to mapOf("colorStops" to listOf(
                mapOf("position" to 0, "color" to "unknown_color"), mapOf("position" to 1, "color" to "#ffffff")))))) {
                assertSame(snapshot, controller.applyMessage(update(listOf(initial + ("styles" to style)))))
                assertEquals("stable", controller.runtime.snapshot()!!.nodes.getValue("root").properties["text"])
            }
            assertEquals(2, errors.size)
        } finally { controller.close() }
    }

    @Test fun svgBindingRejectsInvalidWriterAndWireValuesWithoutRetiringInstances() {
        val controller = controller()
        try {
            val original = "M2 2L22 2L12 22Z"
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(
                mapOf("id" to "root", "component" to "Column", "children" to listOf("icon", "editor")),
                mapOf("id" to "icon", "component" to "Icon", "name" to mapOf("svgPath" to path("/svg"))),
                mapOf("id" to "editor", "component" to "TextField", "value" to path("/svg"))), mapOf("svg" to original))))
            val editor = snapshot.nodes.getValue("editor")
            val token = editor.writableTokens.getValue("value")
            assertSame(snapshot, controller.runtime.updateProperty(editor.handle, "value", "M0 0A", token))
            assertSame(snapshot, controller.runtime.updateDataModelValue("/svg", "<svg/>"))
            assertEquals(original, controller.runtime.snapshot()!!.dataModel["svg"])
            val updated = assertNotNull(controller.runtime.updateProperty(editor.handle, "value", "M0 0h24v24h-24Z", token))
            snapshot.nodes.forEach { (id, node) -> assertSame(node.handle, updated.nodes.getValue(id).handle) }
            assertEquals(token, updated.nodes.getValue("editor").writableTokens["value"])
            assertEquals(2, errors.size)
        } finally { controller.close() }
    }

    @Test fun malformedAdvancedStylesAreRejectedBeforeAnyComposition() {
        val controller = controller()
        try {
            val initial = mapOf("id" to "root", "component" to "Text", "text" to "stable")
            val snapshot = assertNotNull(controller.applyMessage(create(listOf(initial))))
            val invalid = listOf(mapOf("flexBasis" to -1), mapOf("flexShrink" to "one"), mapOf("left" to "10%"),
                mapOf("lineSpacing" to -1), mapOf("firstLineHeadIndent" to -1), mapOf("borderStyle" to "double"),
                mapOf("textShadow" to mapOf("color" to "text_primary", "radius" to 2)),
                mapOf("boxShadow" to mapOf("color" to "unknown_color", "radius" to 2)))
            for (style in invalid) assertSame(snapshot, controller.applyMessage(update(listOf(initial + ("styles" to style)))))
            assertEquals(invalid.size, errors.size)
            assertEquals("stable", controller.runtime.snapshot()!!.nodes.getValue("root").properties["text"])
        } finally { controller.close() }
    }

    @Test fun tableTypographyUsesExistingThemeRolesAndSupportsSparseOverrides() {
        val theme = A2UIThemeResolver()
        for (role in listOf("table_header", "table_cell")) {
            val text = theme.typography(role)
            assertTrue(number(text["fontSize"])!! > 0)
            assertNotNull(color(text["color"] as String, theme))
            assertEquals((text["fontWeight"] as String).toInt(), fontWeight(text["fontWeight"]).weight)
        }
        theme.patch("""{"typography":{"table_header":{"size":20}}}""")
        assertEquals(20f, theme.typography("table_header")["fontSize"])
    }

    @Test fun chartAnimationResetsOnEmptyEvenWhenDataChangeAnimationsAreDisabled() {
        val animation = A2UIChartRenderOptions.from(mapOf("animation" to mapOf("durationMs" to 100, "animateDataChange" to false)), A2UIThemeResolver()).animation
        val history = ChartAnimationHistory()
        assertTrue(history.advance(true, animation))
        assertFalse(history.advance(true, animation))
        assertFalse(history.advance(false, animation))
        assertTrue(history.advance(true, animation))
    }

    @Test fun chartPixelsMapToSceneCoordinatesAndEmptyAreasNeverHit() {
        val data = A2UIChartModel.series(listOf(mapOf("name" to "Series", "points" to listOf(mapOf("label" to "A", "x" to 0, "y" to 1), mapOf("label" to "B", "x" to 1, "y" to 2)))), A2UIThemeResolver())
        val scene = A2UIChartGeometry.build("bar", 300f, 180f, A2UIChartRenderOptions(), series = data)
        val bar = scene.bars.first()
        val x = (bar.rect.left + bar.rect.right) / 2
        val y = (bar.rect.top + bar.rect.bottom) / 2
        assertEquals(bar.hit, chartHitAtPixels(scene, x * 2, y * 2, 2f))
        assertNull(chartHitAtPixels(scene, -1f, -1f, 2f))
        assertNull(chartHitAtPixels(scene, x, y, 0f))
    }
}
