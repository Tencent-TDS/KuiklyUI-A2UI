package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.unit.dp

private val horizontalListKey = A2UIComposeStateKey<A2UIComposeScrollPosition>()
private val verticalListKey = A2UIComposeStateKey<A2UIComposeScrollPosition>()

@Composable
internal fun ComposeList(scope: A2UIComposeComponentScope) {
    BoxWithConstraints(scope.modifier, propagateMinConstraints = true) {
        val horizontal = scope.properties["direction"] == "horizontal"
        val lazy = lazyAxis(horizontal, constraints.hasBoundedWidth, constraints.hasBoundedHeight)
        val boundedWidth = constraints.hasBoundedWidth
        val gap = (number(scope.properties["gap"]) ?: 0f).coerceAtLeast(0f).dp
        val align = scope.properties["align"]
        androidx.compose.runtime.key(horizontal, lazy) {
            if (!lazy && needsFlexLayout(scope, horizontal)) {
                ComposeFlex(scope, horizontal, Modifier, (number(scope.properties["gap"]) ?: 0f).coerceAtLeast(0f))
            } else {
                val absolute = scope.node.children.indices.filter { absoluteChild(scope.childProperties(it)) }
                val flow = scope.node.children.indices.filter { it !in absolute }
                val flowIds = flow.map { scope.node.children[it] }
                val content: @Composable () -> Unit = {
                    if (horizontal && lazy) com.tencent.kuikly.compose.foundation.lazy.LazyRow(
                        state = scope.rememberScrollState(horizontalListKey, flowIds),
                        userScrollEnabled = scope.interactionEnabled(), horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalAlignment = when (align) { "center" -> Alignment.CenterVertically; "end" -> Alignment.Bottom; else -> Alignment.Top }) {
                        items(flow.size, key = { flowIds[it] }) { slot ->
                            val index = flow[slot]
                            scope.ChildAt(index, relativeChildModifier(scope.childProperties(index), true))
                        }
                    } else if (lazy) com.tencent.kuikly.compose.foundation.lazy.LazyColumn(
                        state = scope.rememberScrollState(verticalListKey, flowIds),
                        userScrollEnabled = scope.interactionEnabled(), verticalArrangement = Arrangement.spacedBy(gap),
                        horizontalAlignment = when (align) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }) {
                        items(flow.size, key = { flowIds[it] }) { slot ->
                            val index = flow[slot]
                            val child = scope.childProperties(index)
                            val modifier = relativeChildModifier(child, false)
                            scope.ChildAt(index, if (boundedWidth && canStretch(child, "Width") && childAlignment(child, align) == "stretch") modifier.fillMaxWidth() else modifier)
                        }
                    } else if (horizontal) Row(horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalAlignment = when (align) { "center" -> Alignment.CenterVertically; "end" -> Alignment.Bottom; else -> Alignment.Top }) {
                        flow.forEach { index -> scope.ChildAt(index) }
                    } else Column(verticalArrangement = Arrangement.spacedBy(gap),
                        horizontalAlignment = when (align) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }) {
                        flow.forEach { index -> scope.ChildAt(index, if (boundedWidth && canStretch(scope.childProperties(index), "Width") && childAlignment(scope.childProperties(index), align) == "stretch") Modifier.fillMaxWidth() else Modifier) }
                    }
                }
                if (absolute.isEmpty()) content() else ComposeListOverlay(scope, absolute, content)
            }
        }
    }
}

internal data class A2UIComposeAxisSize(val fixed: Float?, val min: Float, val max: Float)
internal fun axisSize(styles: Map<String, Any?>, axis: String): A2UIComposeAxisSize {
    val min = (number(styles["min$axis"]) ?: 0f).coerceAtLeast(0f)
    val max = (number(styles["max$axis"]) ?: Float.POSITIVE_INFINITY).coerceAtLeast(min)
    return A2UIComposeAxisSize(number(styles[axis.lowercase()])?.coerceIn(min, max), min, max)
}
internal fun layoutWeight(properties: Map<String, Any?>, bounded: Boolean): Float {
    if (!bounded) return 0f
    val styles = A2UIComponentSpecs.styles("Column", properties)
    return (number(com.tencent.kuikly.a2ui.components.A2UIStyleNormalization.growth(styles, properties["weight"])) ?: 0f).coerceAtLeast(0f)
}
internal fun childAlignment(properties: Map<String, Any?>, parent: Any?): String =
    when (val value = (A2UIComponentSpecs.styles("Column", properties)["alignSelf"] as? String)?.takeIf { it != "auto" } ?: parent as? String ?: "stretch") {
        "flex-start" -> "start"; "flex-end" -> "end"; else -> value
    }
internal fun canStretch(properties: Map<String, Any?>, axis: String): Boolean {
    val styles = A2UIComponentSpecs.styles("Column", properties)
    return styles[axis.lowercase()] == null && styles["max$axis"] == null
}
internal fun lazyAxis(horizontal: Boolean, boundedWidth: Boolean, boundedHeight: Boolean): Boolean = if (horizontal) boundedWidth else boundedHeight
internal fun linearNeedsConstraints(horizontal: Boolean, align: Any?, children: List<Map<String, Any?>>): Boolean =
    children.any { layoutWeight(it, true) > 0f ||
        (horizontal && childAlignment(it, align) == "stretch" && canStretch(it, "Height")) }

@Composable
internal fun ComposeLinear(scope: A2UIComposeComponentScope, horizontal: Boolean) {
    if (needsFlexLayout(scope, horizontal)) {
        ComposeFlex(scope, horizontal)
        return
    }
    val props = scope.properties
    val gap = (number(props["gap"]) ?: scope.theme.shape(if (horizontal) "row_gap" else "column_gap")).coerceAtLeast(0f).dp
    val needsConstraints = linearNeedsConstraints(horizontal, props["align"], scope.node.children.indices.map { scope.childProperties(it) })
    if (horizontal && !needsConstraints) {
        Row(modifier = scope.modifier, horizontalArrangement = when (props["justify"]) {
            "center" -> Arrangement.Center; "end" -> Arrangement.End; "spaceBetween" -> Arrangement.SpaceBetween
            "spaceAround" -> Arrangement.SpaceAround; "spaceEvenly" -> Arrangement.SpaceEvenly; else -> Arrangement.spacedBy(gap)
        }, verticalAlignment = when (props["align"]) { "center" -> Alignment.CenterVertically; "end" -> Alignment.Bottom; else -> Alignment.Top }) {
            scope.node.children.indices.forEach { index ->
                val child = scope.childProperties(index)
                val modifier = when (childAlignment(child, props["align"])) {
                    "center" -> Modifier.align(Alignment.CenterVertically)
                    "end" -> Modifier.align(Alignment.Bottom)
                    else -> Modifier.align(Alignment.Top)
                }
                scope.ChildAt(index, modifier)
            }
        }
        return
    }
    if (!horizontal && !needsConstraints) {
        Column(modifier = scope.modifier, verticalArrangement = when (props["justify"]) {
            "center" -> Arrangement.Center; "end" -> Arrangement.Bottom; "spaceBetween" -> Arrangement.SpaceBetween
            "spaceAround" -> Arrangement.SpaceAround; "spaceEvenly" -> Arrangement.SpaceEvenly; else -> Arrangement.spacedBy(gap)
        }, horizontalAlignment = when (props["align"]) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }) {
            scope.node.children.indices.forEach { index ->
                val child = scope.childProperties(index)
                val modifier = when (childAlignment(child, props["align"])) {
                    "center" -> Modifier.align(Alignment.CenterHorizontally)
                    "end" -> Modifier.align(Alignment.End)
                    "stretch" -> if (canStretch(child, "Width")) Modifier.fillMaxWidth() else Modifier
                    else -> Modifier.align(Alignment.Start)
                }
                scope.ChildAt(index, modifier)
            }
        }
        return
    }
    BoxWithConstraints(scope.modifier, propagateMinConstraints = true) {
        val bounds = constraints
        if (horizontal) Row(horizontalArrangement = when (props["justify"]) {
            "center" -> Arrangement.Center; "end" -> Arrangement.End; "spaceBetween" -> Arrangement.SpaceBetween
            "spaceAround" -> Arrangement.SpaceAround; "spaceEvenly" -> Arrangement.SpaceEvenly; else -> Arrangement.spacedBy(gap)
        }, verticalAlignment = when (props["align"]) { "center" -> Alignment.CenterVertically; "end" -> Alignment.Bottom; else -> Alignment.Top }) {
            scope.node.children.indices.forEach { index ->
                val child = scope.childProperties(index)
                val weight = layoutWeight(child, bounds.hasBoundedWidth)
                var modifier: Modifier = if (weight > 0) Modifier.weight(weight) else Modifier
                modifier = when (childAlignment(child, props["align"])) {
                    "center" -> modifier.align(Alignment.CenterVertically)
                    "end" -> modifier.align(Alignment.Bottom)
                    "stretch" -> if (canStretch(child, "Height") && bounds.hasBoundedHeight && bounds.minHeight == bounds.maxHeight) modifier.fillMaxHeight() else modifier
                    else -> modifier.align(Alignment.Top)
                }
                scope.ChildAt(index, modifier)
            }
        } else Column(verticalArrangement = when (props["justify"]) {
            "center" -> Arrangement.Center; "end" -> Arrangement.Bottom; "spaceBetween" -> Arrangement.SpaceBetween
            "spaceAround" -> Arrangement.SpaceAround; "spaceEvenly" -> Arrangement.SpaceEvenly; else -> Arrangement.spacedBy(gap)
        }, horizontalAlignment = when (props["align"]) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }) {
            scope.node.children.indices.forEach { index ->
                val child = scope.childProperties(index)
                val weight = layoutWeight(child, bounds.hasBoundedHeight)
                var modifier: Modifier = if (weight > 0) Modifier.weight(weight) else Modifier
                modifier = when (childAlignment(child, props["align"])) {
                    "center" -> modifier.align(Alignment.CenterHorizontally)
                    "end" -> modifier.align(Alignment.End)
                    "stretch" -> if (bounds.hasBoundedWidth && canStretch(child, "Width")) modifier.fillMaxWidth() else modifier
                    else -> modifier.align(Alignment.Start)
                }
                scope.ChildAt(index, modifier)
            }
        }
    }
}
