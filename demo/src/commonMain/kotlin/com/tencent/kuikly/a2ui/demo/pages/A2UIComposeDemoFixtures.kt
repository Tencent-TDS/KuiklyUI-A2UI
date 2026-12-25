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
            "A2UIComposeComponents" -> listOf(
                node("root", "Card", "child" to "column", "styles" to mapOf("padding" to 12)),
                node("column", "List", "children" to listOf("title", "subtitle", "divider", "svgRow", "flexLabel", "flexRow",
                    "positionLabel", "positionLayer", "baselineLabel", "baselineRow", "stretchLabel", "stretchRow", "transformLabel",
                    "transformRow", "borderRow", "paragraph", "markdown", "button"), "gap" to 12),
                node("title", "Text", "text" to path("/name"), "variant" to "h2", "styles" to mapOf("color" to "text_primary")),
                text("subtitle", "纯 Compose：布局、SVG、文本与 Markdown；下方可查看能力诊断"),
                node("divider", "Divider"),
                node("svgRow", "Row", "children" to listOf("svgIcon", "svgCaption"), "align" to "center", "gap" to 8),
                node("svgIcon", "Icon", "name" to mapOf("svgPath" to "M12 2 A10 10 0 0 1 22 12 C22 17 17 22 12 22 L2 12 C2 6 6 2 12 2 Z"),
                    "styles" to mapOf("width" to 24, "height" to 24)),
                node("svgCaption", "Text", "text" to "24 × 24 SVG · M / L / C / A / Z", "styles" to mapOf("color" to "brand_primary", "fontSize" to 14)),
                text("flexLabel", "Weight：有限宽度内按 1 : 2 分配剩余主轴空间"),
                node("flexRow", "Row", "children" to listOf("flexFirstContainer", "flexSecondContainer"), "align" to "center", "gap" to 8,
                    "styles" to mapOf("width" to 280)),
                node("flexFirstContainer", "Row", "children" to listOf("flexFirst"), "weight" to 1,
                    "styles" to mapOf("minWidth" to 72, "padding" to 8, "backgroundColor" to "input_bg")),
                node("flexFirst", "Text", "text" to "weight 1", "styles" to mapOf("fontSize" to 14, "color" to "text_primary")),
                node("flexSecondContainer", "Row", "children" to listOf("flexSecond"), "weight" to 2,
                    "styles" to mapOf("minWidth" to 72, "padding" to 8, "backgroundColor" to "input_bg")),
                node("flexSecond", "Text", "text" to "weight 2", "styles" to mapOf("fontSize" to 14, "color" to "brand_primary")),
                text("positionLabel", "定位：absolute 角标叠层，relative 正文偏移"),
                node("positionLayer", "Column", "children" to listOf("relativeBody", "absoluteBadge"), "styles" to mapOf("width" to 280,
                    "height" to 88, "padding" to 8, "border" to "1 solid brand_primary", "borderRadius" to 12)),
                node("relativeBody", "Text", "text" to "仍保留原布局位置\n向右 6、向下 18", "styles" to mapOf("positionType" to "relative", "left" to 6,
                    "top" to 18, "fontSize" to 14, "color" to "text_primary")),
                node("absoluteBadge", "Text", "text" to "叠层角标", "styles" to mapOf("positionType" to "absolute", "top" to 0, "right" to 0,
                    "width" to 80, "height" to 28, "zIndex" to 2, "backgroundColor" to "brand_primary", "color" to "button_primary_title",
                    "borderRadius" to 8, "fontSize" to 12, "textAlign" to "center")),
                text("baselineLabel", "交叉轴端对齐：不同字号按父 Row 的 align=end 排列（非基线对齐）"),
                node("baselineRow", "Row", "children" to listOf("baselineLarge", "baselineSmall"), "align" to "end", "gap" to 8),
                node("baselineLarge", "Text", "text" to "Compose", "styles" to mapOf("fontSize" to 28,
                    "lineHeight" to 36, "color" to "brand_primary")),
                node("baselineSmall", "Text", "text" to "端对齐", "styles" to mapOf("fontSize" to 14,
                    "lineHeight" to 22, "color" to "text_primary")),
                text("stretchLabel", "Row stretch：容器子项填满 64 高度"),
                node("stretchRow", "Row", "children" to listOf("stretchFirstContainer", "stretchSecondContainer"), "align" to "stretch", "gap" to 8,
                    "styles" to mapOf("width" to 280, "height" to 64)),
                node("stretchFirstContainer", "Row", "children" to listOf("stretchFirst"), "weight" to 1,
                    "styles" to mapOf("padding" to 8, "backgroundColor" to "input_bg", "borderRadius" to 8)),
                node("stretchFirst", "Text", "text" to "短文本", "styles" to mapOf("fontSize" to 14)),
                node("stretchSecondContainer", "Row", "children" to listOf("stretchSecond"), "weight" to 1,
                    "styles" to mapOf("padding" to 8, "backgroundColor" to "input_bg", "borderRadius" to 8)),
                node("stretchSecond", "Text", "text" to "双行文本\n同高填充", "styles" to mapOf("fontSize" to 14)),
                text("transformLabel", "Transform：平移按自身尺寸比例，叠加缩放与旋转"),
                node("transformRow", "Row", "children" to listOf("transformString", "transformObject"), "gap" to 20,
                    "styles" to mapOf("paddingTop" to 12, "paddingBottom" to 12)),
                node("transformString", "Text", "text" to "字符串变换", "styles" to mapOf("width" to 112, "height" to 40,
                    "transform" to "-6|0.95 0.95|0.1 0|0.5 0.5", "fontSize" to 14, "color" to "text_primary", "backgroundColor" to "input_bg")),
                node("transformObject", "Text", "text" to "对象变换", "styles" to mapOf("width" to 112, "height" to 40,
                    "transform" to mapOf("rotate" to 6, "scale" to 0.95, "translate" to mapOf("x" to -0.1, "y" to 0), "anchor" to listOf(0.5, 0.5)),
                    "fontSize" to 14, "color" to "brand_primary", "backgroundColor" to "input_bg")),
                node("borderRow", "Row", "children" to listOf("dottedBorderContainer", "dashedBorderContainer"), "gap" to 12),
                node("dottedBorderContainer", "Row", "children" to listOf("dottedBorder"), "styles" to mapOf("padding" to 10,
                    "border" to mapOf("width" to 2, "style" to "dotted", "color" to "brand_primary"), "borderRadius" to 12)),
                node("dottedBorder", "Text", "text" to "圆角点线", "styles" to mapOf("fontSize" to 14)),
                node("dashedBorderContainer", "Row", "children" to listOf("dashedBorder"), "styles" to mapOf("padding" to 10,
                    "border" to "2 dashed brand_primary", "borderRadius" to 12)),
                node("dashedBorder", "Text", "text" to "圆角虚线", "styles" to mapOf("fontSize" to 14)),
                node("paragraph", "Text", "text" to "首行缩进 24，额外行距 6。文字阴影使用结构化配置；换行后不重复首行缩进。\n第二行保留自然起点，便于比较段落排版。",
                    "styles" to mapOf("color" to "text_primary", "fontSize" to 14, "lineHeight" to 22, "firstLineHeadIndent" to 24,
                        "lineSpacing" to 6, "textShadow" to mapOf("offsetX" to 1, "offsetY" to 1, "radius" to 2, "color" to "text_tertiary"))),
                node("markdown", "Text", "text" to """
                    ### Markdown 图片与 GFM 表格
                    ![山间湖景](https://upload.wikimedia.org/wikipedia/commons/thumb/3/3f/Fronalpstock_big.jpg/320px-Fronalpstock_big.jpg)

                    | 能力 | 状态 |
                    | :--- | ---: |
                    | **图片** | 实际网络加载 |
                    | ~~纯文本表格~~ | GFM 单元格 |

                    [访问 Kuikly 项目](https://github.com/Tencent-TDS/KuiklyUI) · [邮件链接示例](mailto:demo@example.com)
                    """.trimIndent(), "styles" to mapOf("color" to "text_primary", "fontSize" to 14, "lineHeight" to 22)),
                node("button", "Button", "child" to "caption", "action" to mapOf("name" to "tap")), text("caption", "点击并查看日志"))
            "A2UIComposeCards" -> listOf(node("root", "Column", "children" to ((0..3).map { "card$it" } + "table" + chartTypes.map { "chart-$it" }), "gap" to 8)) +
                chartTypes.map { type -> node("chart-$type", "Chart", "@catalogId" to com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID,
                    "type" to type, "title" to "纯 Compose $type", "chartData" to path("/charts/$type"), "styles" to mapOf("height" to 280),
                    "action" to mapOf("event" to mapOf("name" to "chartTap", "context" to mapOf("type" to type)))) } +
                (0..3).flatMap { listOf(node("card$it", "Card", "child" to "body$it"), text("body$it", "业务卡片 $it：共享主题规格 / 纯 Compose")) } +
                tableNode()
            "A2UIComposeBinding" -> listOf(node("root", "List", "children" to listOf("title", "input", "value", "check", "slider", "dateOnly", "timeOnly", "dateTime", "button"), "gap" to 8),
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
            "A2UIComposeTheme" -> listOf(node("root", "Card", "child" to "themeBody"),
                node("themeBody", "Column", "children" to listOf("title", "tabs", "modal"), "gap" to 8),
                node("title", "Text", "text" to path("/name"), "variant" to "h1", "@accessibility" to mapOf("label" to "主题标题", "live" to "polite")),
                node("tabs", "Tabs", "tabs" to listOf(mapOf("title" to "主题一", "child" to "tabOne"), mapOf("title" to "主题二", "child" to "tabTwo")),
                    "styles" to mapOf("height" to 180)),
                text("tabOne", "主题面板一"),
                node("tabTwo", "Text", "text" to "主题面板二\n\n**粗体** / *斜体* / `代码`\n\n> 嵌套引用\n> - Markdown 列表", "styles" to mapOf("fontFamily" to "demo-monospace")),
                node("modal", "Modal", "trigger" to "modalTrigger", "content" to "modalContent"),
                node("modalTrigger", "Button", "child" to "modalCaption", "action" to mapOf("name" to "openModal")),
                text("modalCaption", "打开主题弹层"), text("modalContent", "主题弹层内容"))
            "A2UIComposeProtocol" -> listOf(node("root", "Column", "children" to listOf("title", "button")), text("title", "协议错误 / RPC 见下方日志"),
                node("button", "Button", "child" to "caption", "action" to mapOf("name" to "protocolTap")), text("caption", "动作输出"))
            else -> listOf(node("root", "Card", "child" to "column"), node("column", "Column", "children" to listOf("title", "subtitle", "divider", "button"), "gap" to 8),
                node("title", "Text", "text" to path("/name"), "variant" to "h2"), text("subtitle", "使用宿主 Composition，未嵌入 DSL Surface"),
                node("divider", "Divider"), node("button", "Button", "child" to "caption", "action" to mapOf("name" to "tap")), text("caption", "点击并查看日志"))
        }
        return envelope("createSurface", mapOf("surfaceId" to "compose-demo", "catalogId" to com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID,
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
