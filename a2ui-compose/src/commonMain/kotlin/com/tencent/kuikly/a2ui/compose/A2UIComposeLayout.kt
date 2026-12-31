package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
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
            if (!lazy) {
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
                            val child = scope.childLayoutProperties(index)
                            val modifier = relativeChildModifier(child, false)
                            scope.ChildAt(index, if (boundedWidth && canStretch(child, "Width") && childAlignment(child, align) == "stretch") modifier.fillMaxWidth() else modifier)
                        }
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
    return (number(properties["weight"]) ?: 0f).coerceAtLeast(0f)
}
internal fun childAlignment(@Suppress("UNUSED_PARAMETER") properties: Map<String, Any?>, parent: Any?): String =
    when (val value = parent as? String ?: "stretch") {
        "flex-start" -> "start"; "flex-end" -> "end"; else -> value
    }
internal fun canStretch(properties: Map<String, Any?>, axis: String): Boolean {
    val styles = A2UIComponentSpecs.styles("Column", properties)
    return styles[axis.lowercase()] == null && styles["max$axis"] == null
}
internal fun lazyAxis(horizontal: Boolean, boundedWidth: Boolean, boundedHeight: Boolean): Boolean = if (horizontal) boundedWidth else boundedHeight

@Composable
internal fun ComposeLinear(scope: A2UIComposeComponentScope, horizontal: Boolean) {
    ComposeFlex(scope, horizontal)
}
