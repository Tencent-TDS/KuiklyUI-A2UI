/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.layout.FlexDirection
import com.tencent.kuikly.core.layout.FlexPositionType
import com.tencent.kuikly.core.layout.FlexWrap
import com.tencent.kuikly.core.layout.StyleSpace

internal class A2UILayoutEffects(private val host: A2UIHost) {
    private data class GapMargin(val base: Float, val added: Float)
    private val gapMargins = mutableMapOf<DeclarativeBaseView<*, *>, MutableMap<StyleSpace.Type, GapMargin>>()

    fun restoreGap(view: DeclarativeBaseView<*, *>) {
        gapMargins.remove(view)?.forEach { (side, margin) ->
            if (view.flexNode.getMargin(side) == margin.base + margin.added) view.flexNode.setMargin(side, margin.base)
        }
    }

    fun clearGaps() { gapMargins.keys.toList().forEach(::restoreGap) }

    private fun addGap(view: DeclarativeBaseView<*, *>, side: StyleSpace.Type, gap: Float) {
        if (gap <= 0f) return
        val base = view.flexNode.getMargin(side).takeIf { it.isFinite() } ?: 0f
        gapMargins.getOrPut(view) { mutableMapOf() }[side] = GapMargin(base, gap)
        view.flexNode.setMargin(side, base + gap)
    }

    fun performLayout(componentProps: Map<Int, Map<String, Any?>>, layout: () -> Unit) {
        val hadGaps = gapMargins.isNotEmpty()
        clearGaps()
        val containers = componentProps.filterValues { props -> listOf("gap", "rowGap", "columnGap").any { A2UIRenderValues.toFloat(props[it]) > 0f } }
        layout()
        if (containers.isEmpty() && !hadGaps) return
        containers.forEach { (tag, props) ->
            val container = host.registry.getContainer(tag) ?: return@forEach
            val node = container.flexNode
            val row = node.flexDirection == FlexDirection.ROW || node.flexDirection == FlexDirection.ROW_REVERSE
            val reverse = node.flexDirection == FlexDirection.ROW_REVERSE || node.flexDirection == FlexDirection.COLUMN_REVERSE
            val mainSide = if (row) { if (reverse) StyleSpace.Type.RIGHT else StyleSpace.Type.LEFT } else { if (reverse) StyleSpace.Type.BOTTOM else StyleSpace.Type.TOP }
            val crossSide = if (row) StyleSpace.Type.TOP else StyleSpace.Type.LEFT
            val gap = A2UIRenderValues.toFloat(props["gap"]).coerceAtLeast(0f)
            val mainGap = A2UIRenderValues.toFloat(props[if (row) "columnGap" else "rowGap"] ?: gap).coerceAtLeast(0f)
            val crossGap = A2UIRenderValues.toFloat(props[if (row) "rowGap" else "columnGap"] ?: gap).coerceAtLeast(0f)
            val children = container.getSubviews().filter { it.flexNode.positionType != FlexPositionType.ABSOLUTE }
            val sides = if (row) listOf(StyleSpace.Type.LEFT, StyleSpace.Type.RIGHT) else listOf(StyleSpace.Type.TOP, StyleSpace.Type.BOTTOM)
            val available = (if (row) node.layoutFrame.width else node.layoutFrame.height) -
                sides.sumOf { node.getPadding(it).takeIf { value -> value.isFinite() }?.toDouble() ?: 0.0 }.toFloat()
            val sizes = children.map { child ->
                val frame = child.flexNode.layoutFrame
                (if (row) frame.width else frame.height) + sides.sumOf { child.flexNode.getMargin(it).takeIf { value -> value.isFinite() }?.toDouble() ?: 0.0 }.toFloat()
            }
            val lines = A2UIRenderValues.gapLines(sizes, available, mainGap, node.flexWrap != FlexWrap.NOWRAP)
            children.forEachIndexed { index, child ->
                if (index > 0 && lines[index] == lines[index - 1]) addGap(child, mainSide, mainGap)
                if (lines[index] > 0) addGap(child, crossSide, crossGap)
            }
        }
        if (gapMargins.isNotEmpty()) layout()
    }

    fun addTaskWhenLayoutFinish(task: () -> Unit) = host.addTaskWhenLayoutFinish(task)
    fun performLayout() = host.performLayoutAndReportHeight()
}
