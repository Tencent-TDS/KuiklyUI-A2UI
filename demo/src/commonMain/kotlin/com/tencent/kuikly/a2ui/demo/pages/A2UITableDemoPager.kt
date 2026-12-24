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
                    event { click { ctx.surface?.writeStream(A2UIComposeReplicaPayloads.tableClear()); ctx.surface?.finishStream() } }
                }
            }
            Scroller {
                attr { flex(1f); marginTop(12f) }
                A2UISurface {
                    attr { protocolConfig(A2UIProtocolVersion.V1_0, strict = true) }
                    event { action { _, _, json -> ctx.lastAction = json } }
                    ctx.surface = this
                    A2UIComposeReplicaPayloads.tableInitial(ctx.revision).forEach { writeStream(it) }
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

    private fun rowsMessage(): String = A2UIComposeReplicaPayloads.tableRows(revision)
}
