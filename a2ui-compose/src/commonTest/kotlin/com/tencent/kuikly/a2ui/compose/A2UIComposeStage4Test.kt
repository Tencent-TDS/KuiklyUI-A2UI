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
        assertEquals(2f, layoutWeight(mapOf("styles" to mapOf("flexGrow" to 2)), true))
        assertEquals(3f, layoutWeight(mapOf("weight" to 3, "styles" to mapOf("flexGrow" to 2)), true))
        assertEquals(0f, layoutWeight(mapOf("weight" to 3), false))
        assertEquals("stretch", childAlignment(emptyMap(), null))
        assertEquals("end", childAlignment(mapOf("styles" to mapOf("alignSelf" to "flex-end")), "center"))
        assertFalse(canStretch(mapOf("styles" to mapOf("width" to 40)), "Width"))
        assertFalse(canStretch(mapOf("styles" to mapOf("maxWidth" to 80)), "Width"))
        assertTrue(canStretch(emptyMap(), "Width"))
        assertFalse(lazyAxis(false, true, false)); assertTrue(lazyAxis(true, true, false))
        assertFailsWith<IllegalArgumentException> { A2UIComposeContracts.standard("Column", mapOf("styles" to mapOf("minWidth" to 20, "maxWidth" to 10)), A2UIThemeResolver()) }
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
                "styles" to mapOf("positionType" to "absolute", "flexShrink" to 1)))))).nodes.getValue("root")
            assertEquals(2, node.diagnostics.size)
            assertTrue(node.diagnostics.any { it.contains("positionType") })
        } finally { controller.close() }
    }

    @Test fun standardSvgAndMediaRemainExplicitlyUnsupportedButCustomSvgCanOptIn() {
        val controller = controller()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            controller.runtime.onProtocolError = { errors.add(it) }
            val icon = mapOf("id" to "root", "component" to "Icon", "name" to mapOf("svgPath" to "M0 0L1 1"))
            assertNull(controller.applyMessage(create(listOf(icon))))
            assertNull(controller.rootId.value)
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
