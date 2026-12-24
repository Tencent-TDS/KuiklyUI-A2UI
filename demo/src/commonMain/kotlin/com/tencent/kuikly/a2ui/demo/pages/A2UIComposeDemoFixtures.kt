package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID

internal object A2UIComposeDemoFixtures {
    const val customCatalog = "demo:compose:v1"
    fun installMockRpc(runtime: com.tencent.kuikly.a2ui.runtime.A2UISemanticRuntime) {
        runtime.catalogs.registerFunction(com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor(
            "mock", com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType.OBJECT,
            com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode.SYNC, OFFICIAL_BASIC_CATALOG_ID,
            allowedCallers = "rendererOrAgent"))
        runtime.preferHostRpcHandler = true
        runtime.onIncomingAgentCall = { request -> runtime.respondToAgent(request.surfaceId, request.requestId, mapOf("mock" to true)) }
    }
    val routes = linkedMapOf(
        "A2UIComposeComponents" to "基础组件",
        "A2UIComposeCards" to "多卡片",
        "A2UIComposeBinding" to "绑定与输入",
        "A2UIComposeCustom" to "自定义组件与 slot",
        "A2UIComposeList" to "模板列表",
        "A2UIComposeTheme" to "主题与 Local",
        "A2UIComposeProtocol" to "协议与 RPC",
        "A2UIComposeCoexistence" to "多实例生命周期",
    )
    fun envelope(key: String, payload: Map<String, Any?>): Map<String, Any?> = mapOf("version" to "1.0", key to payload)
    private fun node(id: String, type: String, vararg props: Pair<String, Any?>): Map<String, Any?> =
        linkedMapOf<String, Any?>("id" to id, "component" to type).apply { putAll(props) }
    private fun text(id: String, value: Any?) = node(id, "Text", "text" to value)
    private fun path(value: String) = mapOf("@path" to value)

    data class CardStep(val message: Map<String, Any?>, val targetId: String, val text: String)
    fun originalCardStep(index: Int, kind: Int, step: Int): CardStep {
        val original = checkNotNull(com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(sampleCardEnvelopes(index, kind).second))
        val payload = original["updateComponents"] as Map<*, *>
        val components = payload["components"] as List<*>
        val target = components.filterIsInstance<Map<*, *>>().first { it["component"] == "Text" && it["text"] is String }
        val id = target["id"] as String
        val text = "${target["text"]} · 更新 $step"
        val definition = target.entries.associate { (key, value) -> key as String to value } + ("text" to text)
        return CardStep(envelope("updateComponents", mapOf("surfaceId" to payload["surfaceId"], "components" to listOf(definition))), id, text)
    }

    private val chartTypes = listOf("pie", "doughnut", "line", "area", "bar", "scatter", "radar")
    fun chartData(type: String, step: Int): Any = when (type) {
        "pie", "doughnut" -> (0..3).map { mapOf("label" to "分类 $it", "value" to (10 + it * 5 + step % 7)) }
        "radar" -> mapOf("dimensions" to (0..4).map { mapOf("label" to "指标 $it", "maxValue" to 100) },
            "series" to listOf(mapOf("name" to "业务", "values" to (0..4).map { 30 + it * 10 + step % 7 })))
        else -> (0..1).map { series -> mapOf("name" to "业务 $series", "points" to (0..5).map {
            mapOf("label" to "时段 $it", "x" to it, "y" to (10 + series * 10 + it * 3 + step % 7)) }) }
    }

    private fun tableNode() = node("table", "Table", "@catalogId" to com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID,
        "columns" to listOf(mapOf("title" to "商品", "width" to 180), mapOf("title" to "数量", "type" to "number", "width" to 180)),
        "rows" to path("/tableRows"), "options" to mapOf("striped" to true, "fixedHeader" to true),
        "action" to mapOf("event" to mapOf("name" to "tableRowTap", "context" to mapOf("rows" to path("/tableRows")))))

    fun create(route: String): Map<String, Any?> {
        val nodes = when (route) {
            "A2UIComposeCards" -> listOf(node("root", "Column", "children" to ((0..3).map { "card$it" } + "table" + chartTypes.map { "chart-$it" }), "gap" to 8)) +
                chartTypes.map { type -> node("chart-$type", "Chart", "@catalogId" to com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID,
                    "type" to type, "title" to "纯 Compose $type", "chartData" to path("/charts/$type"), "styles" to mapOf("height" to 280),
                    "action" to mapOf("event" to mapOf("name" to "chartTap", "context" to mapOf("type" to type)))) } +
                (0..3).flatMap { listOf(node("card$it", "Card", "child" to "body$it"), text("body$it", "业务卡片 $it：共享主题规格 / 纯 Compose")) } +
                tableNode()
            "A2UIComposeBinding" -> listOf(node("root", "Column", "children" to listOf("title", "input", "value", "check", "slider", "dateOnly", "timeOnly", "dateTime", "button")),
                text("title", "输入与回写"), node("input", "TextField", "label" to "名称", "value" to path("/name"), "placeholder" to "请输入"),
                text("value", path("/name")), node("check", "CheckBox", "label" to "同意", "value" to path("/checked")),
                node("slider", "Slider", "value" to path("/amount"), "min" to 0, "max" to 100, "steps" to 10),
                node("dateOnly", "DateTimeInput", "label" to "日期", "enableDate" to true, "value" to path("/dateOnly"), "min" to "2026-12-01", "max" to "2026-12-31"),
                node("timeOnly", "DateTimeInput", "label" to "时间", "enableTime" to true, "value" to path("/timeOnly")),
                node("dateTime", "DateTimeInput", "label" to "日期时间", "enableDate" to true, "enableTime" to true, "value" to path("/dateTime")),
                node("button", "Button", "child" to "caption", "action" to mapOf("name" to "submit", "context" to mapOf("name" to path("/name")))), text("caption", "提交当前值"))
            "A2UIComposeCustom" -> listOf(node("root", "Column", "children" to listOf("panel", "button")),
                node("panel", "Panel", "@catalogId" to customCatalog, "title" to "业务折叠容器", "children" to listOf("content")),
                text("content", path("/name")), node("button", "Button", "child" to "caption", "action" to mapOf("name" to "customTap")), text("caption", "标准按钮 override"))
            "A2UIComposeList" -> listOf(node("root", "List", "children" to mapOf("componentId" to "row", "path" to "/items")),
                node("row", "Card", "child" to "name"), text("name", path("name")))
            "A2UIComposeTheme" -> listOf(node("root", "Card", "child" to "title"), node("title", "Text", "text" to path("/name"), "variant" to "h1"))
            "A2UIComposeProtocol" -> listOf(node("root", "Column", "children" to listOf("title", "button")), text("title", "协议错误 / RPC 见下方日志"),
                node("button", "Button", "child" to "caption", "action" to mapOf("name" to "protocolTap")), text("caption", "动作输出"))
            else -> listOf(node("root", "Card", "child" to "column"), node("column", "Column", "children" to listOf("title", "subtitle", "divider", "button"), "gap" to 8),
                node("title", "Text", "text" to path("/name"), "variant" to "h2"), text("subtitle", "使用宿主 Composition，未嵌入 DSL Surface"),
                node("divider", "Divider"), node("button", "Button", "child" to "caption", "action" to mapOf("name" to "tap")), text("caption", "点击并查看日志"))
        }
        return envelope("createSurface", mapOf("surfaceId" to "compose-demo", "catalogId" to OFFICIAL_BASIC_CATALOG_ID,
            "components" to nodes, "dataModel" to mapOf("name" to "Kuikly Compose A2UI", "checked" to false, "amount" to 30,
                "dateOnly" to "2026-12-24", "timeOnly" to "09:30", "dateTime" to "2026-12-24T09:30",
                "items" to (0..7).map { mapOf("name" to "模板行 $it") },
                "charts" to chartTypes.associateWith { chartData(it, 0) },
                "tableRows" to (0..9).map { listOf("商品 $it", "${it + 1}") })))
    }

    fun update(route: String, step: Int): Map<String, Any?> {
        val path = when (route) { "A2UIComposeList" -> "/items"; "A2UIComposeCards" -> "/"; else -> "/name" }
        val value = when (route) {
            "A2UIComposeList" -> (0..(7 + step % 6)).map { mapOf("name" to "更新 $step / 行 $it") }
            "A2UIComposeCards" -> mapOf("tableRows" to (0..(9 + step % 6)).map { listOf("更新 $step / 商品 $it", "${it + 1}") },
                "charts" to chartTypes.associateWith { chartData(it, step) })
            else -> "流式业务更新 $step"
        }
        return envelope("updateDataModel", mapOf("surfaceId" to "compose-demo", "path" to path, "value" to value))
    }
}
