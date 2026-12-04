package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.dsl.embed.A2UISurface
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.core.annotations.Page
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.pager.Pager
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.views.RichText
import com.tencent.kuikly.core.views.Scroller

@Page("A2UIChartDemo")
class A2UIChartDemoPager : Pager() {
    private var lastAction by observable("点击数据点或扇区触发标准 A2UI action")

    override fun body(): ViewBuilder {
        val ctx = this
        return {
            attr { backgroundColor(Color.WHITE); padding(12f) }
            RichText { attr { text(ctx.lastAction); fontSize(14f); marginBottom(8f) } }
            Scroller {
                attr { flex(1f) }
                A2UISurface {
                    attr { protocolConfig(A2UIProtocolVersion.V1_0, strict = true) }
                    event { action { _, tag, json -> ctx.lastAction = "tag=$tag $json" } }
                    writeStream("""{"version":"1.0","createSurface":{"surfaceId":"charts","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""")
                    writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/","value":{"slices":[{"label":"产品 A","value":30},{"label":"产品 B","value":20},{"label":"产品 C","value":15}],"series":[{"name":"销量","points":[{"x":0,"y":10},{"x":1,"y":25},{"x":2,"y":18},{"x":3,"y":32}]}]}}}""")
                    writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"charts","path":"/radar","value":{"dimensions":[{"label":"性能","maxValue":100},{"label":"易用性","maxValue":100},{"label":"稳定性","maxValue":100},{"label":"扩展性","maxValue":100},{"label":"兼容性","maxValue":100}],"series":[{"name":"方案 A","values":[85,70,90,80,75]},{"name":"方案 B","values":[75,90,80,70,85]}]}}}""")
                    writeStream(ctx.components())
                    finishStream()
                }
            }
        }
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
            """{"id":"$type","component":"Chart","type":"$type","title":"$type","chartData":{"@path":"$path"},"styles":{"height":260,"marginBottom":16},"action":{"event":{"name":"chartSelected","context":{"chartType":"$type"}}}}"""
        }
        return """{"version":"1.0","updateComponents":{"surfaceId":"charts","components":[{"id":"root","component":"Column","align":"stretch","children":[$children]},$charts]}}"""
    }
}
