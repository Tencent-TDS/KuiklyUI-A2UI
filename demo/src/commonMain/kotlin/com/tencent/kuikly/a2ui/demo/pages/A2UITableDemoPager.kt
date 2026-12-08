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
import com.tencent.kuikly.core.views.Scroller
import com.tencent.kuikly.core.views.compose.Button
import com.tencent.kuikly.core.views.layout.Row

@Page("A2UITableDemo")
class A2UITableDemoPager : Pager() {
    private var lastAction by observable("横向查看更多列，纵向浏览数据；点击触发通用 action")
    private var surface: A2UISurfaceDSLView? = null
    private var revision = 0

    override fun body(): ViewBuilder {
        val ctx = this
        return {
            attr { backgroundColor(Color.WHITE); padding(12f) }
            RichText { attr { text("内置 Table · 轻量文本表格"); fontSize(20f); fontWeightSemiBold(); marginBottom(8f) } }
            RichText { attr { text(ctx.lastAction); fontSize(13f); marginBottom(12f) } }
            Row {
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
                        titleAttr { text("清空"); color(Color.WHITE); fontSize(14f) }
                    }
                    event { click { ctx.surface?.writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"tables","path":"/rows","value":[]}}"""); ctx.surface?.finishStream() } }
                }
            }
            Scroller {
                attr { flex(1f); marginTop(12f) }
                A2UISurface {
                    attr { protocolConfig(A2UIProtocolVersion.V1_0, strict = true) }
                    event { action { _, _, json -> ctx.lastAction = json } }
                    ctx.surface = this
                    writeStream("""{"version":"1.0","createSurface":{"surfaceId":"tables","catalogId":"kuikly_a2ui_catalog_v1_0.json"}}""")
                    writeStream(ctx.rowsMessage())
                    writeStream(ctx.components())
                    finishStream()
                }
            }
        }
    }

    private fun updateData() {
        revision++
        surface?.writeStream(rowsMessage())
        surface?.finishStream()
        lastAction = "已更新第 $revision 轮数据；全部单元格按字符串展示"
    }

    private fun rowsMessage(): String {
        val rows = (1..24).joinToString(",") { index ->
            """["产品 $index","${index + revision}","${index % 3 != 0}","第 $revision 轮数据 · 列宽按父宽自适应"]"""
        }
        return """{"version":"1.0","updateDataModel":{"surfaceId":"tables","path":"/rows","value":[$rows]}}"""
    }

    private fun components(): String = """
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
}
