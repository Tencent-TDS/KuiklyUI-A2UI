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
                assertNotNull(initial, route)
                assertTrue(initial.nodes.isNotEmpty(), route)
                repeat(3) { step -> assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.update(route, step)), route) }
                controller.reset()
                assertNull(controller.runtime.snapshot(), route)
                assertNotNull(controller.applyMessage(A2UIComposeDemoFixtures.create(route)), route)
                assertTrue(errors.isEmpty(), "$route: $errors")
            } finally { controller.close() }
        }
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
