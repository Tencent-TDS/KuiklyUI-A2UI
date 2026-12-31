package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.compose.A2UIComposeController
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class A2UIComposeReplicaPayloadsTest {
    private fun controller(): A2UIComposeController = A2UIComposeController(
        A2UIComposeRegistry.Builder().standardComponents().tableComponent().chartComponent().build(), { 0L }, { it() },
    ).also {
        it.runtime.strictV10 = true
        it.runtime.setExpectedProtocolVersion(A2UIProtocolVersion.V1_0)
    }

    private fun feed(controller: A2UIComposeController, messages: List<String>, finish: Boolean = true) {
        messages.forEach(controller::writeStream)
        if (finish) controller.finishStream()
    }

    private fun message(json: String): Map<*, *> = SimpleJsonParser.parse(json) as Map<*, *>
    private fun payload(json: String, operation: String): Map<*, *> = message(json)[operation] as Map<*, *>

    @Test fun surfaceSeedsThreeAndAppendCyclesAllTwentyOriginalKindsWithUniqueIds() {
        assertEquals(3, A2UIComposeReplicaPayloads.initialCardCount)
        assertEquals(20, A2UIComposeReplicaPayloads.cardKindCount)
        val ids = mutableSetOf<String>()
        val cards = (0 until A2UIComposeReplicaPayloads.initialCardCount).toMutableList()
        repeat(40) { cards.add(cards.size) }
        assertEquals(listOf(0, 1, 2), cards.take(3))
        assertEquals(3, A2UIComposeReplicaPayloads.cardKind(cards[3]))
        assertEquals(0, A2UIComposeReplicaPayloads.cardKind(cards[20]))
        for (index in cards) {
            val messages = A2UIComposeReplicaPayloads.card(index)
            val original = sampleCardEnvelopes(index, index % SAMPLE_CARD_KIND_COUNT)
            assertEquals(listOf(original.first, original.second), messages)
            val createId = payload(messages[0], "createSurface")["surfaceId"] as String
            assertTrue(ids.add(createId), "surfaceId reused at $index")
            assertEquals(createId, payload(messages[1], "updateComponents")["surfaceId"])
        }
        repeat(3) { index ->
            val controller = controller()
            try {
                val errors = mutableListOf<String>()
                controller.runtime.onProtocolError = { errors.add(it.toString()) }
                feed(controller, A2UIComposeReplicaPayloads.card(index))
                assertNotNull(controller.runtime.snapshot())
                assertTrue(errors.isEmpty(), errors.joinToString())
            } finally { controller.close() }
        }
    }

    @Test fun sharedChartAndTablePayloadsMatchOriginalJsonBaselines() {
        val originalChartInitial = listOf(
            """{"version":"1.0","createSurface":{"surfaceId":"charts","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""",
            """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/","value":{"slices":[{"label":"产品 A","value":30},{"label":"产品 B","value":20},{"label":"产品 C","value":15}],"series":[{"name":"销量","points":[{"x":0,"y":10},{"x":1,"y":25},{"x":2,"y":18},{"x":3,"y":32}]}]}}}""",
            """{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar","value":{"dimensions":[{"label":"性能","maxValue":100},{"label":"易用性","maxValue":100},{"label":"稳定性","maxValue":100},{"label":"扩展性","maxValue":100},{"label":"兼容性","maxValue":100}],"series":[{"name":"方案 A","values":[85,70,90,80,75]},{"name":"方案 B","values":[75,90,80,70,85]}]}}}""",
        )
        assertEquals(originalChartInitial.map(::message), A2UIComposeReplicaPayloads.chartInitial().take(3).map(::message))
        assertEquals(message(A2UIComposeReplicaPayloads.chartComponents(false)), message(A2UIComposeReplicaPayloads.chartInitial(false).last()))
        val originalTableComponents = """
            {"version":"1.0","updateComponents":{"surfaceId":"tables","components":[
              {"id":"root","component":"Column","align":"stretch","children":["shortHint","short","narrowHint","narrow","remainderHint","remainder","longHint","orders"]},
              {"id":"shortHint","component":"Text","text":"短表：省略宽度、对齐和行高，2行内容总高132","styles":{"fontSize":14,"marginBottom":8}},
              {"id":"short","component":"Table","columns":[{"title":"名称"},{"title":"数量","type":"number"},{"title":"启用","type":"boolean"}],"rows":[["苹果","12","true"],["香蕉","0","false"]],"styles":{"marginBottom":16}},
              {"id":"narrowHint","component":"Text","text":"窄表：容器宽180，3列各至少80，横向滚动；仅1行总高88","styles":{"fontSize":14,"marginBottom":8}},
              {"id":"narrow","component":"Table","columns":[{"title":"名称"},{"title":"数量","type":"number"},{"title":"启用","type":"boolean"}],"rows":[["苹果","12","true"]],"styles":{"width":180,"marginBottom":16}},
              {"id":"remainderHint","component":"Text","text":"余量均分：容器宽240，指定60/100后实际列宽100/140","styles":{"fontSize":14,"marginBottom":8}},
              {"id":"remainder","component":"Table","columns":[{"title":"项目","width":60},{"title":"数量","width":100,"type":"number"}],"rows":[["苹果","12"]],"styles":{"width":240,"marginBottom":16}},
              {"id":"longHint","component":"Text","text":"长表：24行内容，默认限高320，表体滚动；清空后自动收缩","styles":{"fontSize":14,"marginBottom":8}},
              {"id":"orders","component":"Table","columns":[{"title":"名称"},{"title":"数量","type":"number"},{"title":"启用","type":"boolean"},{"title":"备注"}],"rows":{"@path":"/rows"},"options":{"striped":true},"action":{"event":{"name":"tableClicked","context":{"demo":"adaptiveTable"}}}}
            ]}}
        """.trimIndent()
        assertEquals(message(originalTableComponents), message(A2UIComposeReplicaPayloads.tableInitial().last()))
        assertEquals(message(A2UIComposeReplicaPayloads.tableRows(3)), message(A2UIComposeReplicaPayloads.tableInitial(3)[1]))
    }

    @Test fun chartCardContainsAllSevenChartsWithOriginalAnimationDimensionsAndActions() {
        val components = (payload(A2UIComposeReplicaPayloads.chartComponents(true), "updateComponents")["components"] as List<*>)
            .map { it as Map<*, *> }.associateBy { it["id"] }
        val root = components.getValue("root")
        assertEquals("Card", root["component"])
        val column = components.getValue(root["child"])
        assertEquals("Column", column["component"])
        assertEquals("stretch", column["align"])
        val chartIds = listOf("pie", "doughnut", "line", "area", "bar", "scatter", "radar")
        assertEquals(chartIds, column["children"])
        for (type in chartIds) {
            val component = components.getValue(type)
            assertEquals("Chart", component["component"])
            assertEquals(type, component["type"])
            val styles = component["styles"] as Map<*, *>
            assertEquals(260, (styles["height"] as Number).toInt())
            assertEquals(16, (styles["marginBottom"] as Number).toInt())
            val animation = (component["options"] as Map<*, *>)["animation"] as Map<*, *>
            assertEquals(true, animation["enabled"])
            assertEquals("auto", animation["mode"])
            assertEquals(800, (animation["durationMs"] as Number).toInt())
            assertEquals("easeOut", animation["easing"])
            assertEquals(true, animation["animateDataChange"])
            val event = (component["action"] as Map<*, *>)["event"] as Map<*, *>
            assertEquals("chartSelected", event["name"])
            assertEquals(type, (event["context"] as Map<*, *>)["chartType"])
        }
    }

    @Test fun chartOriginalToggleUpdateClearAndRefillSequenceRetainsHandlesAndWireActions() {
        val controller = controller()
        val errors = mutableListOf<String>()
        val wire = mutableListOf<String>()
        controller.runtime.onProtocolError = { errors.add(it.toString()) }
        controller.runtime.emitWireMessage = { wire.add(it) }
        try {
            feed(controller, A2UIComposeReplicaPayloads.chartInitial())
            val initial = assertNotNull(controller.runtime.snapshot())
            assertEquals(9, initial.nodes.size)
            val columnId = initial.nodes.getValue("root").children.single()
            assertEquals(A2UIComposeReplicaPayloads.chartTypes, initial.nodes.getValue(columnId).children)
            assertEquals(5, ((initial.dataModel["radar"] as Map<*, *>)["dimensions"] as List<*>).size)
            feed(controller, listOf(A2UIComposeReplicaPayloads.chartComponents(false)))
            val disabled = assertNotNull(controller.runtime.snapshot())
            assertEquals(initial.nodes.mapValues { it.value.handle }, disabled.nodes.mapValues { it.value.handle })
            assertEquals(initial.nodes.mapValues { it.value.children }, disabled.nodes.mapValues { it.value.children })
            val options = disabled.nodes.getValue("pie").properties["options"] as Map<*, *>
            assertEquals(false, (options["animation"] as Map<*, *>)["enabled"])
            for (revision in 1..6) {
                feed(controller, A2UIComposeReplicaPayloads.chartUpdate(revision))
                val slices = controller.runtime.snapshot()!!.dataModel["slices"] as List<*>
                assertEquals(10 + revision % 5 * 5, ((slices[0] as Map<*, *>)["value"] as Number).toInt())
            }
            feed(controller, A2UIComposeReplicaPayloads.chartClear())
            val cleared = controller.runtime.snapshot()!!.dataModel
            assertFalse(cleared.containsKey("slices"))
            assertFalse(cleared.containsKey("series"))
            assertEquals(emptyList<Any?>(), (cleared["radar"] as Map<*, *>)["series"])
            feed(controller, A2UIComposeReplicaPayloads.chartUpdate(7))
            val snapshot = controller.runtime.snapshot()!!
            assertEquals(3, (snapshot.dataModel["slices"] as List<*>).size)
            for (type in A2UIComposeReplicaPayloads.chartTypes) {
                val action = assertNotNull(controller.runtime.dispatchAction(snapshot.nodes.getValue(type).handle))
                val event = message(action)["action"] as Map<*, *>
                assertEquals("chartSelected", event["name"])
                assertEquals(type, (event["context"] as Map<*, *>)["chartType"])
            }
            assertEquals(7, wire.size)
            assertTrue(errors.isEmpty(), errors.joinToString())
        } finally { controller.close() }
    }

    @Test fun tableOriginalFourTablesTwentyFourStringRowsUpdateClearRefillAndAction() {
        val controller = controller()
        val errors = mutableListOf<String>()
        controller.runtime.onProtocolError = { errors.add(it.toString()) }
        try {
            feed(controller, A2UIComposeReplicaPayloads.tableInitial())
            val initial = controller.runtime.snapshot()!!
            assertEquals(listOf("shortHint", "short", "narrowHint", "narrow", "remainderHint", "remainder", "longHint", "orders"), initial.nodes.getValue("root").children)
            assertEquals(2, (initial.nodes.getValue("short").properties["rows"] as List<*>).size)
            assertEquals(1, (initial.nodes.getValue("narrow").properties["rows"] as List<*>).size)
            assertEquals(180, ((initial.nodes.getValue("narrow").properties["styles"] as Map<*, *>)["width"] as Number).toInt())
            assertEquals(240, ((initial.nodes.getValue("remainder").properties["styles"] as Map<*, *>)["width"] as Number).toInt())
            val columns = initial.nodes.getValue("remainder").properties["columns"] as List<*>
            assertEquals(listOf(60, 100), columns.map { ((it as Map<*, *>)["width"] as Number).toInt() })
            for (revision in 1..3) {
                feed(controller, listOf(A2UIComposeReplicaPayloads.tableRows(revision)))
                val rows = controller.runtime.snapshot()!!.dataModel["rows"] as List<*>
                assertEquals(24, rows.size)
                assertTrue(rows.all { row -> (row as List<*>).all { it is String } })
                assertEquals(listOf("产品 1", "${1 + revision}", "true", "第 $revision 轮数据 · 列宽按父宽自适应"), rows.first())
                assertEquals("false", (rows[2] as List<*>)[2])
            }
            feed(controller, listOf(A2UIComposeReplicaPayloads.tableClear()))
            assertEquals(emptyList<Any?>(), controller.runtime.snapshot()!!.dataModel["rows"])
            assertEquals(2, (controller.runtime.snapshot()!!.nodes.getValue("short").properties["rows"] as List<*>).size)
            feed(controller, listOf(A2UIComposeReplicaPayloads.tableRows(4)))
            val action = assertNotNull(controller.runtime.dispatchAction(controller.runtime.snapshot()!!.nodes.getValue("orders").handle))
            val event = message(action)["action"] as Map<*, *>
            assertEquals("tableClicked", event["name"])
            assertEquals("adaptiveTable", (event["context"] as Map<*, *>)["demo"])
            assertTrue(errors.isEmpty(), errors.joinToString())
        } finally { controller.close() }
    }

    @Test fun casesKeepNamesDescriptionsAndObjectOrArrayMessagesAndSkipInvalidVersions() {
        val cases = parseComposeReplicaCases("""[
            {"name":"Array","description":"说明","messages":[{"version":"1.0","createSurface":{"surfaceId":"a"}}]},
            {"name":"Object","messages":{"version":"1.0","createSurface":{"surfaceId":"b"}}},
            {"name":"Missing"},{"name":"Empty","messages":[]},
            {"name":"Old","messages":[{"version":"0.8"}]},
            {"name":"Mixed","messages":[{"version":"1.0"},{"createSurface":{}}]}
        ]""")
        assertEquals(listOf("Array", "Object"), cases.map { it.name })
        assertEquals("说明", cases.first().description)
        assertEquals("", cases.last().description)
        assertEquals("1.0", message(cases.first().messages.single())["version"])
        assertTrue(parseComposeReplicaCases("not JSON").isEmpty())
        assertTrue(parseComposeReplicaCases("").isEmpty())
        assertEquals("card #2 toast: 成功 — 已保存", formatComposeReplicaAction(1, 3, """{"version":"1.0","action":{"name":"toast","context":{"title":"成功","message":"已保存"}}}"""))
        assertEquals("card #1 tag=2 action={}", formatComposeReplicaAction(0, 2, "{}"))
    }

    @Test fun weatherPreservesOriginalTenNodesAndAllTextWithoutDslBridge() {
        val controller = controller()
        try {
            feed(controller, A2UIComposeReplicaPayloads.weather())
            val snapshot = assertNotNull(controller.runtime.snapshot())
            assertEquals("compose_weather_surface", snapshot.surfaceId)
            assertEquals(10, snapshot.nodes.size)
            assertEquals("outer", snapshot.definitions.getValue("root")["child"])
            assertEquals(listOf("title", "hero", "detail"), snapshot.definitions.getValue("outer")["children"])
            val texts = listOf("title", "temp", "cond", "hum", "wind", "aqi").map { snapshot.definitions.getValue(it)["text"] }
            assertEquals(listOf("#### 深圳 · 今日天气", "#### 27°C", "多云转晴", "湿度 68%", "东南风 3 级", "空气 良 (58)"), texts)
        } finally { controller.close() }
    }

    @Test fun rpcSessionPerformsOriginalInboundAndOutboundRoundTripsWithoutBridgeManager() {
        val controller = controller()
        val statuses = mutableListOf<String>()
        val logs = mutableListOf<String>()
        val wire = mutableListOf<String>()
        val errors = mutableListOf<String>()
        controller.runtime.emitWireMessage = { wire.add(it) }
        controller.runtime.onProtocolError = { errors.add(it.toString()) }
        controller.runtime.catalogs.registerFunction(A2UICustomFunctionDescriptor("getGreeting", A2UIFunctionReturnType.STRING,
            A2UIFunctionInvokeMode.SYNC, A2UIComposeReplicaPayloads.rpcCatalogId, allowedCallers = "renderer"))
        val session = A2UIComposeReplicaRpcSession(controller, { statuses.add(it) }, { logs.add(it) })
        val greeting = controller.runtime.catalogs.resolveFunction("getGreeting", A2UIComposeReplicaPayloads.rpcCatalogId, A2UIProtocolVersion.V1_0)
        val fetchUser = controller.runtime.catalogs.resolveFunction("fetchUser", A2UIComposeReplicaPayloads.rpcCatalogId, A2UIProtocolVersion.V1_0)
        assertEquals("rendererOrAgent", greeting.allowedCallers)
        assertEquals(A2UIFunctionReturnType.OBJECT, fetchUser.returnType)
        assertFalse(fetchUser.hasLocalImplementation)
        try {
            feed(controller, A2UIComposeReplicaPayloads.rpcInitial(), finish = false)
            session.simulateAgentCall()
            assertEquals("Inbound getGreeting(name=\"Ada\") → ok", statuses.last())
            val inboundResponse = payload(wire.single(), "rendererFunctionResponse")
            assertEquals("req-1", inboundResponse["functionCallId"])
            assertEquals("Hello, Ada!", inboundResponse["value"])
            session.fetchUser()
            assertTrue(statuses.last().startsWith("fetchUser result:"), statuses.joinToString())
            assertTrue(statuses.last().contains("Alice"))
            assertTrue(logs.any { it.startsWith("← onComplete:") })
            assertTrue(logs.any { it.startsWith("mock-agent →") })
            val outbound = payload(wire.last(), "callAgentFunction")
            val call = outbound["callFunction"] as Map<*, *>
            assertEquals("fetchUser", call["@call"])
            assertEquals(A2UIComposeReplicaPayloads.rpcCatalogId, call["catalogId"])
            assertEquals(42, ((call["args"] as Map<*, *>)["id"] as Number).toInt())
            session.simulateAgentCall()
            assertEquals("req-2", payload(wire.last(), "rendererFunctionResponse")["functionCallId"])
            assertTrue(errors.isEmpty(), errors.joinToString())
        } finally { controller.close() }
    }
}
