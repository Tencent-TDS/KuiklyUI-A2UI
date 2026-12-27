package com.tencent.kuikly.a2ui.views

import com.tencent.kuikly.core.layout.FlexNode
import com.tencent.kuikly.core.layout.MeasureOutput
import com.tencent.kuikly.core.layout.StyleSpace
import com.tencent.kuikly.core.views.TextAreaView

internal class A2UITextAreaView : TextAreaView() {
    override fun measure(node: FlexNode, width: Float, height: Float, measureOutput: MeasureOutput) {
        val assignedBox = node.layoutWidth.isFinite() && node.layoutHeight.isFinite()
        super.measure(node, width, height, measureOutput)
        if (!assignedBox) return
        fun inset(vararg sides: StyleSpace.Type): Float = sides.sumOf { side ->
            (node.getPadding(side).takeIf { it.isFinite() } ?: 0f).toDouble() +
                (node.getStyleBorderWithFallback(side, StyleSpace.Type.ALL).takeIf { it.isFinite() } ?: 0f).toDouble()
        }.toFloat()
        measureOutput.width = (measureOutput.width - inset(StyleSpace.Type.LEFT, StyleSpace.Type.RIGHT)).coerceAtLeast(0f)
        measureOutput.height = (measureOutput.height - inset(StyleSpace.Type.TOP, StyleSpace.Type.BOTTOM)).coerceAtLeast(0f)
    }
}
