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
    private var lastAction by observable("横向查看更多列，纵向浏览数据；点击行多选")
    private var surface: A2UISurfaceDSLView? = null
    private var revision = 0
    private var multiple = true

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
                        height(40f); flex(1f); marginRight(8f); backgroundColor(Color(0xFF5470C6L)); borderRadius(6f)
                        titleAttr { text("单选 / 多选"); color(Color.WHITE); fontSize(14f) }
                    }
                    event { click { ctx.multiple = !ctx.multiple; ctx.surface?.writeStream(ctx.components()); ctx.surface?.finishStream() } }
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
                    writeStream("""{"version":"1.0","updateDataModel":{"surfaceId":"tables","path":"/selected","value":[]}}""")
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
        lastAction = "已更新第 $revision 轮数据；稳定行 key 不变"
    }

    private fun rowsMessage(): String {
        val rows = (1..24).joinToString(",") { index ->
            """{"id":"order-$index","name":"产品 $index","quantity":${index + revision},"active":${index % 3 != 0},"remark":"第 $revision 轮数据 · 固定列宽，不根据内容自动测量"}"""
        }
        return """{"version":"1.0","updateDataModel":{"surfaceId":"tables","path":"/rows","value":[$rows]}}"""
    }

    private fun components(): String = """{"version":"1.0","updateComponents":{"surfaceId":"tables","components":[{"id":"root","component":"Column","align":"stretch","children":["hint","orders"]},{"id":"hint","component":"Text","text":{"@call":"formatString","args":{"value":"选中行：${'$'}{/selected}"}},"styles":{"fontSize":14,"marginBottom":8}},{"id":"orders","component":"Table","columns":[{"key":"name","title":"名称","width":160},{"key":"quantity","title":"数量","type":"number","align":"end","width":100},{"key":"active","title":"启用","type":"boolean","align":"center","width":100},{"key":"remark","title":"备注","width":280}],"rows":{"@path":"/rows"},"rowKey":"id","selectedRowKeys":{"@path":"/selected"},"options":{"selectionMode":"${if (multiple) "multiple" else "single"}","fixedHeader":true,"striped":true},"styles":{"height":320},"action":{"event":{"name":"rowSelected","context":{"selectionAfterWrite":{"@path":"/selected"}}}}}]}}"""
}
