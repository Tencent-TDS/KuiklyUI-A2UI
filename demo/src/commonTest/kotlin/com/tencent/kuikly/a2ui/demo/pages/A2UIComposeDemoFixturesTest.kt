package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIComposeDemoFixturesTest {
    private fun controller(): A2UIComposeController {
        val registry = A2UIComposeRegistry.Builder().standardComponents().tableComponent().chartComponent()
            .register(A2UIComposeDemoFixtures.customCatalog, "Panel") {}.build()
        return A2UIComposeController(registry, { 0L }, { it() })
    }

    @Test fun allEightRoutesCreateUpdateAndRecreateWithoutProtocolErrors() {
        assertEquals(8, A2UIComposeDemoFixtures.routes.size)
        for (route in A2UIComposeDemoFixtures.routes.keys) {
            val controller = controller()
            try {
                val errors = mutableListOf<Map<String, Any?>>()
                controller.runtime.onProtocolError = { errors.add(it) }
                val initial = controller.applyMessage(A2UIComposeDemoFixtures.create(route))
                assertNotNull(initial, "$route: $errors")
                assertTrue(initial.nodes.isNotEmpty(), route)
                repeat(3) { step -> assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.update(route, step)), route) }
                controller.reset()
                assertNull(controller.runtime.snapshot(), route)
                assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create(route)), route)
                assertTrue(errors.isEmpty(), "$route: $errors")
            } finally { controller.close() }
        }
    }

    @Test fun componentsFixtureDeclaresOfficialSvgLayoutTextAndMarkdownContracts() {
        val controller = controller()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            controller.runtime.onProtocolError = { errors.add(it) }
            val snapshot = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeComponents")))
            fun properties(id: String) = snapshot.nodes.getValue(id).properties
            fun styles(id: String) = properties(id)["styles"] as Map<*, *>
            assertEquals("column", snapshot.definitions.getValue("root")["child"])
            assertTrue("children" !in snapshot.definitions.getValue("root"))
            assertEquals(listOf("column"), snapshot.nodes.getValue("root").children)
            assertEquals("text_primary", styles("title")["color"])
            assertEquals("brand_primary", styles("svgCaption")["color"])
            val svg = properties("svgIcon")["name"] as Map<*, *>
            assertEquals(setOf("svgPath"), svg.keys)
            assertEquals(setOf("M", "L", "C", "A", "Z"), Regex("[MLCAZ]").findAll(svg["svgPath"] as String).map { it.value }.toSet())
            assertEquals(24, styles("svgIcon")["width"])
            assertEquals(24, styles("svgIcon")["height"])
            assertEquals(listOf("flexFirstContainer", "flexSecondContainer"), snapshot.nodes.getValue("flexRow").children)
            assertEquals(280, styles("flexRow")["width"])
            for ((id, weight) in mapOf("flexFirstContainer" to 1, "flexSecondContainer" to 2)) {
                assertEquals(weight, properties(id)["weight"])
                assertEquals(72, styles(id)["minWidth"])
                assertEquals(8, styles(id)["padding"])
                assertEquals(listOf(id.removeSuffix("Container")), snapshot.nodes.getValue(id).children)
            }
            assertEquals(com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID, snapshot.nodes.getValue("root").catalogId)
            assertEquals("relative", styles("relativeBody")["positionType"])
            assertEquals(6, styles("relativeBody")["left"])
            assertEquals(18, styles("relativeBody")["top"])
            assertEquals("absolute", styles("absoluteBadge")["positionType"])
            assertEquals(0, styles("absoluteBadge")["top"])
            assertEquals(0, styles("absoluteBadge")["right"])
            assertEquals(2, styles("absoluteBadge")["zIndex"])
            assertEquals("end", properties("baselineRow")["align"])
            for (id in listOf("baselineLarge", "baselineSmall")) assertTrue("alignSelf" !in styles(id))
            assertEquals("stretch", properties("stretchRow")["align"])
            assertEquals(64, styles("stretchRow")["height"])
            for (id in listOf("stretchFirstContainer", "stretchSecondContainer")) {
                assertTrue("height" !in styles(id))
                assertEquals(8, styles(id)["padding"])
                assertEquals(1, properties(id)["weight"])
            }
            assertEquals("-6|0.95 0.95|0.1 0|0.5 0.5", styles("transformString")["transform"])
            assertEquals(mapOf("rotate" to 6, "scale" to 0.95, "translate" to mapOf("x" to -0.1, "y" to 0), "anchor" to listOf(0.5, 0.5)),
                styles("transformObject")["transform"])
            assertEquals(mapOf("width" to 2, "style" to "dotted", "color" to "brand_primary"), styles("dottedBorderContainer")["border"])
            assertEquals("2 dashed brand_primary", styles("dashedBorderContainer")["border"])
            for (id in listOf("dottedBorderContainer", "dashedBorderContainer")) {
                assertEquals(12, styles(id)["borderRadius"])
                assertEquals(10, styles(id)["padding"])
                assertEquals(listOf(id.removeSuffix("Container")), snapshot.nodes.getValue(id).children)
            }
            assertEquals(24, styles("paragraph")["firstLineHeadIndent"])
            assertEquals(6, styles("paragraph")["lineSpacing"])
            assertEquals(mapOf("offsetX" to 1, "offsetY" to 1, "radius" to 2, "color" to "text_tertiary"), styles("paragraph")["textShadow"])
            val markdown = properties("markdown")["text"] as String
            assertTrue(markdown.contains("![山间湖景](https://upload.wikimedia.org/"))
            assertTrue(markdown.contains("| :--- | ---: |"))
            assertTrue(markdown.contains("**图片**") && markdown.contains("~~纯文本表格~~"))
            assertTrue(markdown.contains("[访问 Kuikly 项目](https://github.com/Tencent-TDS/KuiklyUI)"))
            assertTrue(markdown.contains("[邮件链接示例](mailto:demo@example.com)"))
            assertTrue(snapshot.nodes.values.none { it.component in setOf("Video", "AudioPlayer") })
            snapshot.nodes.forEach { (id, node) ->
                val styles = (node.properties["styles"] as? Map<*, *>).orEmpty()
                assertTrue("boxShadow" !in styles, id)
                assertTrue(styles.keys.none { it in setOf("flex", "flexGrow", "flexShrink", "flexBasis", "alignSelf",
                    "borderWidth", "borderColor", "borderStyle") }, id)
                val padding = setOf("padding", "paddingTop", "paddingBottom", "paddingLeft", "paddingRight")
                if (node.component !in setOf("Row", "Column", "Card", "List", "Tabs", "Modal")) {
                    assertTrue(styles.keys.none { it in padding }, id)
                }
                val textStyles = setOf("fontSize", "color", "fontWeight", "fontStyle", "fontFamily", "textAlign", "textDecoration",
                    "lineHeight", "lineSpacing", "letterSpacing", "numberOfLines", "firstLineHeadIndent", "textShadow")
                if (node.component != "Text") assertTrue(styles.keys.none { it in textStyles }, id)
                assertTrue("native" !in node.properties, id)
            }
            assertTrue(errors.isEmpty(), errors.toString())
        } finally { controller.close() }
    }

    @Test fun componentsFixtureDataUpdatesKeepEveryHandleAndStaticCapabilityProperty() {
        val controller = controller()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            controller.runtime.onProtocolError = { errors.add(it) }
            val initial = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeComponents")))
            repeat(3) { step ->
                val message = A2UIComposeDemoFixtures.update("A2UIComposeComponents", step)
                assertEquals(mapOf("surfaceId" to "compose-demo", "path" to "/name", "value" to "流式业务更新 $step"), message["updateDataModel"])
                val updated = assertNotNull(controller.applyMessage(message))
                assertEquals(initial.nodes.keys, updated.nodes.keys)
                assertEquals(initial.definitions, updated.definitions)
                assertEquals("流式业务更新 $step", updated.nodes.getValue("title").properties["text"])
                assertTrue("title" in updated.changedNodeIds)
                initial.nodes.forEach { (id, before) ->
                    val after = updated.nodes.getValue(id)
                    assertEquals(before.handle, after.handle, id)
                    assertEquals(before.children, after.children, id)
                    assertEquals(before.diagnostics, after.diagnostics, id)
                    if (id != "title") assertEquals(before.properties, after.properties, id)
                }
            }
            assertTrue(errors.isEmpty(), errors.toString())
        } finally { controller.close() }
    }

    @Test fun unsupportedCapabilityDiagnosticsRemainExplicitWithoutProtocolErrorsOrNewHandles() {
        val controller = controller()
        try {
            val errors = mutableListOf<Map<String, Any?>>()
            controller.runtime.onProtocolError = { errors.add(it) }
            val initial = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeComponents")))
            val caption = initial.nodes.getValue("svgCaption")
            val definition = initial.definitions.getValue("svgCaption")
            assertTrue(caption.diagnostics.isEmpty(), caption.diagnostics.toString())
            val styles = (definition["styles"] as Map<*, *>).entries.associate { it.key as String to it.value }
            val unsupported = definition + ("styles" to (styles + ("boxShadow" to mapOf("offsetX" to 0, "offsetY" to 2,
                "radius" to 4, "color" to "text_primary"))))
            val diagnosed = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents",
                mapOf("surfaceId" to "compose-demo", "components" to listOf(unsupported)))))
            val updated = diagnosed.nodes.getValue("svgCaption")
            assertEquals(caption.handle, updated.handle)
            assertEquals(1, updated.diagnostics.size, updated.diagnostics.toString())
            assertTrue(updated.diagnostics.single().contains("boxShadow"), updated.diagnostics.toString())
            assertTrue(updated.diagnostics.single().contains("not implemented"), updated.diagnostics.toString())
            val restored = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents",
                mapOf("surfaceId" to "compose-demo", "components" to listOf(definition))))).nodes.getValue("svgCaption")
            assertEquals(caption.handle, restored.handle)
            assertTrue(restored.diagnostics.isEmpty(), restored.diagnostics.toString())
            assertTrue(errors.isEmpty(), errors.toString())
        } finally { controller.close() }
    }

    @Test fun chartFixturesBindAllSevenTypesAndUpdateWithoutReplacingHandles() {
        val controller = controller()
        try {
            val snapshot = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeCards")))
            val charts = snapshot.nodes.values.filter { it.component == "Chart" }
            assertEquals(com.tencent.kuikly.a2ui.components.chart.A2UIChartModel.types, charts.map { it.properties["type"] }.toSet())
            charts.forEach { assertEquals(A2UIComposeDemoFixtures.chartData(it.properties["type"] as String, 0), it.properties["chartData"]) }
            controller.applyMessage(A2UIComposeDemoFixtures.update("A2UIComposeCards", 3))
            charts.forEach { before ->
                val after = controller.runtime.snapshot()!!.nodes.getValue(before.handle.id)
                assertEquals(before.handle, after.handle)
                assertEquals(A2UIComposeDemoFixtures.chartData(after.properties["type"] as String, 3), after.properties["chartData"])
            }
        } finally { controller.close() }
    }

    @Test fun allTwentyOriginalCardsUseTheSamePayloadsWithoutProtocolErrors() {
        for (kind in 0 until SAMPLE_CARD_KIND_COUNT) {
            val controller = controller()
            try {
                val errors = mutableListOf<String>()
                controller.runtime.onProtocolError = { errors.add(it.toString()) }
                controller.onStreamError = { errors.add(it.message) }
                val (create, update) = sampleCardEnvelopes(kind, kind)
                (create + "\n" + update).chunked(19).forEach(controller::writeStream)
                controller.finishStream()
                val snapshot = assertNotNull(controller.runtime.snapshot(), "kind=$kind errors=$errors")
                assertTrue(snapshot.nodes.containsKey("root"), "kind=$kind")
                assertTrue(snapshot.nodes.size > 1, "kind=$kind")
                assertTrue(errors.isEmpty(), "kind=$kind errors=$errors")
                repeat(3) { step ->
                    val edit = A2UIComposeDemoFixtures.originalCardStep(kind, kind, step)
                    val changed = assertNotNull(controller.applyMessage(edit.message))
                    assertEquals(edit.text, changed.nodes.getValue(edit.targetId).properties["text"], "kind=$kind")
                    assertTrue(edit.targetId in changed.changedNodeIds, "kind=$kind")
                    snapshot.nodes.forEach { (id, node) -> assertEquals(node.handle, changed.nodes.getValue(id).handle, "kind=$kind id=$id") }
                    assertEquals(snapshot.nodes.keys, changed.nodes.keys)
                }
                controller.reset()
                controller.writeStream(create + "\n" + update); controller.finishStream()
                assertEquals(snapshot.nodes.getValue("root").properties, controller.runtime.snapshot()!!.nodes.getValue("root").properties)
                assertTrue(errors.isEmpty(), "kind=$kind errors=$errors")
            } finally { controller.close() }
        }
    }

    @Test fun chartVariantsBuildRealGeometryAndDispatchUpdatedContextsAcrossEmptyRefill() {
        val controller = controller()
        try {
            val snapshot = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeCards")))
            val theme = com.tencent.kuikly.a2ui.theme.A2UIThemeResolver()
            val charts = snapshot.nodes.values.filter { it.component == "Chart" }
            charts.forEach { node ->
                val type = node.properties["type"] as String
                val data = node.properties["chartData"]
                val options = com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions.from(node.properties["options"], theme)
                val scene = com.tencent.kuikly.a2ui.components.chart.A2UIChartGeometry.build(type, 300f, 200f, options,
                    series = if (type in setOf("pie", "doughnut", "radar")) emptyList() else com.tencent.kuikly.a2ui.components.chart.A2UIChartModel.series(data, theme),
                    slices = if (type in setOf("pie", "doughnut")) com.tencent.kuikly.a2ui.components.chart.A2UIChartModel.slices(data, theme) else emptyList(),
                    radar = if (type == "radar") com.tencent.kuikly.a2ui.components.chart.A2UIChartModel.radar(data, theme) else com.tencent.kuikly.a2ui.components.chart.A2UIChartRadarData())
                assertTrue(scene.hasData, type)
                val action = assertNotNull(SimpleJsonParser.parse(assertNotNull(controller.runtime.dispatchAction(node.handle))))["action"] as Map<*, *>
                assertEquals("chartTap", action["name"])
                assertEquals(type, (action["context"] as Map<*, *>)["type"])
            }
            controller.runtime.updateDataModelValue("/charts", emptyMap<String, Any?>())
            charts.forEach { assertEquals(null, controller.runtime.snapshot()!!.nodes.getValue(it.handle.id).properties["chartData"]) }
            controller.applyMessage(A2UIComposeDemoFixtures.update("A2UIComposeCards", 4))
            charts.forEach { old ->
                val node = controller.runtime.snapshot()!!.nodes.getValue(old.handle.id)
                assertEquals(old.handle, node.handle)
                assertEquals(A2UIComposeDemoFixtures.chartData(node.properties["type"] as String, 4), node.properties["chartData"])
            }
        } finally { controller.close() }
    }

    @Test fun tableVariantsKeepHeaderSizingAndActionContextOnUpdatedData() {
        val controller = controller()
        try {
            var snapshot = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeCards")))
            val handle = snapshot.nodes.getValue("table").handle
            for (header in listOf(false, true)) for (fixed in listOf(false, true)) {
                val definition = snapshot.definitions.getValue("table") + ("options" to mapOf("showHeader" to header, "fixedHeader" to fixed,
                    "striped" to true, "bordered" to false, "rowHeight" to 36, "emptyText" to "No rows"))
                snapshot = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.envelope("updateComponents", mapOf("surfaceId" to "compose-demo", "components" to listOf(definition)))))
                val props = snapshot.nodes.getValue("table").properties
                val options = com.tencent.kuikly.a2ui.extensions.table.A2UITableOptions.from(props["options"])
                val columns = com.tencent.kuikly.a2ui.extensions.table.A2UITableData.columns(props["columns"])
                val rows = com.tencent.kuikly.a2ui.extensions.table.A2UITableData.rows(props["rows"], columns.size, options.emptyCellText)
                assertEquals(header, options.showHeader); assertEquals(fixed, options.fixedHeader)
                assertEquals(10, rows.size)
                assertEquals(if (header) options.headerHeight + 360 else 360f,
                    com.tencent.kuikly.a2ui.extensions.table.A2UITableData.contentHeight(rows.size, true, options))
                assertTrue(com.tencent.kuikly.a2ui.extensions.table.A2UITableData.widths(columns, 120f, 96f).sum() >= 120f)
                assertEquals(handle, snapshot.nodes.getValue("table").handle)
            }
            controller.applyMessage(A2UIComposeDemoFixtures.update("A2UIComposeCards", 3))
            val action = assertNotNull(SimpleJsonParser.parse(assertNotNull(controller.runtime.dispatchAction(handle))))["action"] as Map<*, *>
            assertEquals("tableRowTap", action["name"])
            assertEquals(controller.runtime.snapshot()!!.dataModel["tableRows"], (action["context"] as Map<*, *>)["rows"])
            controller.runtime.updateDataModelValue("/tableRows", emptyList<Any?>())
            assertEquals(emptyList<Any?>(), controller.runtime.snapshot()!!.nodes.getValue("table").properties["rows"])
        } finally { controller.close() }
    }

    @Test fun bindingFixtureIncludesAllDateModesAndTypedWriters() {
        val controller = controller()
        try {
            val snapshot = assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeBinding")))
            for ((id, expected) in mapOf("dateOnly" to "2026-12-24", "timeOnly" to "09:30", "dateTime" to "2026-12-24T09:30")) {
                val node = snapshot.nodes.getValue(id)
                assertEquals(expected, node.properties["value"])
                assertTrue("value" in node.writableTokens)
            }
            assertEquals(10, snapshot.nodes.getValue("slider").properties["steps"])
        } finally { controller.close() }
    }

    @Test fun listAndCustomFixturesProduceRealScopedChildren() {
        val controller = controller()
        try {
            val list = controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeList"))!!
            assertEquals(8, list.nodes.getValue("root").children.size)
            assertEquals("模板行 3", list.nodes.getValue("name__3_0").properties["text"])
            assertEquals("/items/3", list.nodes.getValue("name__3_0").scopePath)
            controller.reset()
            val custom = controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeCustom"))!!
            assertEquals(A2UIComposeDemoFixtures.customCatalog, custom.nodes.getValue("panel").catalogId)
            assertEquals(listOf("content"), custom.nodes.getValue("panel").children)
        } finally { controller.close() }
    }

    @Test fun rpcControlUsesHostMockAndErrorsAreObservable() {
        val controller = controller()
        try {
            controller.applyMessage(A2UIComposeDemoFixtures.create("A2UIComposeProtocol"))
            val wire = mutableListOf<String>()
            controller.runtime.emitWireMessage = { wire.add(it) }
            A2UIComposeDemoFixtures.installMockRpc(controller.runtime)
            controller.applyMessage(A2UIComposeDemoFixtures.envelope("callRendererFunction", mapOf(
                "surfaceId" to "compose-demo", "functionCallId" to "mock-one", "callFunction" to mapOf("@call" to "mock", "catalogId" to com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID, "args" to emptyMap<String, Any?>()))))
            val response = SimpleJsonParser.parse(wire.single())!!["rendererFunctionResponse"] as Map<*, *>
            assertEquals("mock-one", response["functionCallId"])
            assertNull(response["error"], response.toString())
            assertEquals(mapOf("mock" to true), response["value"])
            controller.applyMessage(A2UIComposeDemoFixtures.envelope("updateDataModel", mapOf("surfaceId" to "wrong", "value" to 7)))
            assertNotNull(SimpleJsonParser.parse(wire.last())!!["error"])
        } finally { controller.close() }
    }
}
