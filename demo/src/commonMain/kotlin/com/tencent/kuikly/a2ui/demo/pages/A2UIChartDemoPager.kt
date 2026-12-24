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
                    A2UIComposeReplicaPayloads.chartInitial(ctx.animationEnabled).forEach { writeStream(it) }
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
        A2UIComposeReplicaPayloads.chartUpdate(revision).forEach { surface?.writeStream(it) }
        surface?.finishStream()
        lastAction = "数据已更新；更新动画是重播入场，不是旧值插值"
    }

    private fun clearData() {
        A2UIComposeReplicaPayloads.chartClear().forEach { surface?.writeStream(it) }
        surface?.finishStream()
        lastAction = "数据已清空；点更新数据重新填充"
    }

    private fun components(): String = A2UIComposeReplicaPayloads.chartComponents(animationEnabled)
}
