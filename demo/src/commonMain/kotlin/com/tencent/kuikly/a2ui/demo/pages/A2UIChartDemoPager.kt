package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.dsl.embed.A2UISurface
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurfaceDSLView
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.views.RichText
import com.tencent.kuikly.core.views.layout.Row
import com.tencent.kuikly.core.views.Scroller
import com.tencent.kuikly.core.views.compose.Button

@Page("A2UIChartDemo")
class A2UIChartDemoPager : Pager() {
    private var lastAction by observable("动画已启用；更新数据重播入场，点击图表触发标准 action")
    private var surface: A2UISurfaceDSLView? = null
    private var animationEnabled = true
    private var revision = 0

    override fun body(): ViewBuilder {
        val ctx = this
        return {
            attr { backgroundColor(Color.WHITE); padding(12f) }
            RichText { attr { text(ctx.lastAction); fontSize(14f); marginBottom(8f) } }
            Row {
                Button {
                    attr {
                        height(40f); flex(1f); marginRight(8f); backgroundColor(Color(0xFF5470C6L)); borderRadius(6f)
                        titleAttr { text("动画开关"); color(Color.WHITE); fontSize(14f) }
                    }
                    event { click { ctx.toggleAnimation() } }
                }
                Button {
                    attr {
                        height(40f); flex(1f); marginRight(8f); backgroundColor(Color(0xFF5470C6L)); borderRadius(6f)
                        titleAttr { text("更新数据"); color(Color.WHITE); fontSize(14f) }
                    }
                    event { click { ctx.updateData() } }
                }
                Button {
                    attr {
                        height(40f); flex(1f); backgroundColor(Color(0xFF5470C6L)); borderRadius(6f)
                        titleAttr { text("清空数据"); color(Color.WHITE); fontSize(14f) }
                    }
                    event { click { ctx.clearData() } }
                }
            }
            Scroller {
                attr { flex(1f) }
                A2UISurface {
                    attr { protocolConfig(A2UIProtocolVersion.V1_0, strict = true) }
                    event { action { _, tag, json -> ctx.lastAction = "tag=$tag $json" } }
                    ctx.surface = this
                    writeStream("""{"version":"1.0","createSurface":{"surfaceId":"charts","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""")
                    writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/","value":{"slices":[{"label":"产品 A","value":30},{"label":"产品 B","value":20},{"label":"产品 C","value":15}],"series":[{"name":"销量","points":[{"x":0,"y":10},{"x":1,"y":25},{"x":2,"y":18},{"x":3,"y":32}]}]}}}""")
                    writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar","value":{"dimensions":[{"label":"性能","maxValue":100},{"label":"易用性","maxValue":100},{"label":"稳定性","maxValue":100},{"label":"扩展性","maxValue":100},{"label":"兼容性","maxValue":100}],"series":[{"name":"方案 A","values":[85,70,90,80,75]},{"name":"方案 B","values":[75,90,80,70,85]}]}}}""")
                    writeStream(ctx.components())
                    finishStream()
                }
            }
        }
    }

    private fun toggleAnimation() {
        animationEnabled = !animationEnabled
        surface?.writeStream(components())
        surface?.finishStream()
        lastAction = if (animationEnabled) "动画已启用；开关会重建内部图表" else "动画已关闭"
    }

    private fun updateData() {
        revision++
        val value = 10 + revision % 5 * 5
        surface?.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/slices","value":[{"label":"产品 A","value":$value},{"label":"产品 B","value":30},{"label":"产品 C","value":20}]}}""")
        surface?.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/series","value":[{"name":"销量","points":[{"x":0,"y":$value},{"x":1,"y":25},{"x":2,"y":18},{"x":3,"y":32}]}]}}""")
        surface?.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar/series","value":[{"name":"方案 A","values":[$value,70,90,80,75]},{"name":"方案 B","values":[75,90,80,70,85]}]}}""")
        surface?.finishStream()
        lastAction = "数据已更新；更新动画是重播入场，不是旧值插值"
    }

    private fun clearData() {
        for (path in listOf("/slices", "/series")) {
            surface?.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"$path","value":null}}""")
        }
        surface?.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar/series","value":[]}}""")
        surface?.finishStream()
        lastAction = "数据已清空；点更新数据重新填充"
    }

    private fun components(): String {
        val types = listOf("pie", "doughnut", "line", "area", "bar", "scatter", "radar")
        val children = types.joinToString(",") { "\"$it\"" }
        val charts = types.joinToString(",") { type ->
            val path = when (type) {
                "pie", "doughnut" -> "/slices"
                "radar" -> "/radar"
                else -> "/series"
            }
            """{"id":"$type","component":"Chart","type":"$type","title":"$type","chartData":{"@path":"$path"},"styles":{"height":260,"marginBottom":16},"options":{"animation":{"enabled":$animationEnabled,"mode":"auto","durationMs":800,"easing":"easeOut","animateDataChange":true}},"action":{"event":{"name":"chartSelected","context":{"chartType":"$type"}}}}"""
        }
        return """{"version":"1.0","updateComponents":{"surfaceId":"charts","components":[{"id":"root","component":"Column","align":"stretch","children":[$children]},$charts]}}"""
    }
}
