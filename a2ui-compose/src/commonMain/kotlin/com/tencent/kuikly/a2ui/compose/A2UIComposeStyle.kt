package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.runtime.A2UISemanticNode
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.sizeIn
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.zIndex
import com.tencent.kuikly.compose.ui.semantics.contentDescription
import com.tencent.kuikly.compose.ui.semantics.semantics
import com.tencent.kuikly.compose.ui.unit.dp

internal fun number(value: Any?): Float? = (value as? Number)?.toFloat()?.takeIf { it.isFinite() }
internal fun color(value: String, theme: A2UIThemeResolver): Color {
    val hex = if (value.startsWith('#')) value else theme.color(value)
    require(hex.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))) { "Unsupported color '$value'" }
    val parsed = hex.drop(1).toLong(16)
    return Color(if (hex.length == 7) parsed or 0xff000000L else parsed)
}

internal fun componentModifier(node: A2UISemanticNode, theme: A2UIThemeResolver): Modifier {
    val styles = A2UIComponentSpecs.styles(node.component, node.properties)
    var modifier: Modifier = Modifier
    val margin = number(styles["margin"]) ?: 0f
    modifier = modifier.padding(
        start = (number(styles["marginLeft"]) ?: margin).coerceAtLeast(0f).dp,
        top = (number(styles["marginTop"]) ?: margin).coerceAtLeast(0f).dp,
        end = (number(styles["marginRight"]) ?: margin).coerceAtLeast(0f).dp,
        bottom = (number(styles["marginBottom"]) ?: margin).coerceAtLeast(0f).dp,
    )
    number(styles["zIndex"])?.let { modifier = modifier.zIndex(it) }
    if (styles["width"] == "100%") modifier = modifier.fillMaxWidth()
    else number(styles["width"])?.let { modifier = modifier.width(it.coerceAtLeast(0f).dp) }
    if (styles["height"] == "100%") modifier = modifier.fillMaxHeight()
    else number(styles["height"])?.let { modifier = modifier.height(it.coerceAtLeast(0f).dp) }
    modifier = modifier.sizeIn(
        minWidth = (number(styles["minWidth"]) ?: 0f).coerceAtLeast(0f).dp,
        minHeight = (number(styles["minHeight"]) ?: 0f).coerceAtLeast(0f).dp,
        maxWidth = (number(styles["maxWidth"]) ?: Float.POSITIVE_INFINITY).coerceAtLeast(0f).dp,
        maxHeight = (number(styles["maxHeight"]) ?: Float.POSITIVE_INFINITY).coerceAtLeast(0f).dp,
    )
    val radius = number(styles["borderRadius"]) ?: if (node.component == "Card") theme.shape("card_corner_radius") else 0f
    val shape = RoundedCornerShape(radius.coerceAtLeast(0f).dp)
    if (radius > 0) modifier = modifier.clip(shape)
    val background = styles["backgroundColor"] as? String ?: if (node.component == "Card") "bg_primary" else null
    background?.let { modifier = modifier.background(color(it, theme), shape) }
    val gradient = styles["backgroundLinearGradient"] as? Map<*, *>
    val stops = (gradient?.get("colorStops") as? List<*>)?.mapNotNull { raw ->
        val stop = raw as? Map<*, *> ?: return@mapNotNull null
        val value = stop["color"] as? String ?: return@mapNotNull null
        val position = number(stop["stop"]) ?: return@mapNotNull null
        position.coerceIn(0f, 1f) to color(value, theme)
    }.orEmpty().sortedBy { it.first }
    if (stops.size >= 2) {
        val brush = when (gradient?.get("direction")) {
            "to-right" -> Brush.horizontalGradient(*stops.toTypedArray())
            "to-left" -> Brush.horizontalGradient(*stops.map { (stop, value) -> 1f - stop to value }.sortedBy { it.first }.toTypedArray())
            "to-top" -> Brush.verticalGradient(*stops.map { (stop, value) -> 1f - stop to value }.sortedBy { it.first }.toTypedArray())
            else -> Brush.linearGradient(*stops.toTypedArray(), start = Offset.Zero, end = Offset(0f, Float.POSITIVE_INFINITY))
        }
        modifier = modifier.background(brush, shape)
    }
    val border = number(styles["borderWidth"]) ?: if (node.component == "Card") theme.shape("card_border_width") else 0f
    if (border > 0) modifier = modifier.border(border.dp, color(styles["borderColor"] as? String ?: "card_border", theme), shape)
    number(styles["opacity"])?.let { modifier = modifier.alpha(it.coerceIn(0f, 1f)) }
    val padding = number(styles["padding"]) ?: if (node.component == "Card") theme.shape("card_padding") else 0f
    modifier = modifier.padding(
        start = (number(styles["paddingLeft"]) ?: padding).coerceAtLeast(0f).dp,
        top = (number(styles["paddingTop"]) ?: padding).coerceAtLeast(0f).dp,
        end = (number(styles["paddingRight"]) ?: padding).coerceAtLeast(0f).dp,
        bottom = (number(styles["paddingBottom"]) ?: padding).coerceAtLeast(0f).dp,
    )
    (node.accessibility["label"] as? String)?.let { label -> modifier = modifier.semantics { contentDescription = label } }
    return modifier
}
