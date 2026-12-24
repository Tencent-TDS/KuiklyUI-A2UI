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
import com.tencent.kuikly.compose.ui.semantics.invisibleToUser
import com.tencent.kuikly.compose.ui.semantics.liveRegion
import com.tencent.kuikly.compose.ui.semantics.LiveRegionMode
import com.tencent.kuikly.compose.ui.draw.clipToBounds
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.unit.offset
import com.tencent.kuikly.compose.ui.unit.constrainWidth
import com.tencent.kuikly.compose.ui.unit.constrainHeight
import com.tencent.kuikly.compose.ui.unit.dp

internal fun accessibilityDescription(attributes: Map<String, Any?>): String? =
    listOfNotNull(attributes["label"] as? String, attributes["description"] as? String).filter { it.isNotBlank() }.distinct().joinToString(". ").takeIf { it.isNotEmpty() }

internal fun hidden(properties: Map<String, Any?>): Boolean {
    val visibility = A2UIComponentSpecs.styles("Text", properties)["visibility"]
    return visibility == false || visibility == "hidden"
}

internal fun number(value: Any?): Float? = (value as? Number)?.toFloat()?.takeIf { it.isFinite() }
internal fun color(value: String, theme: A2UIThemeResolver): Color {
    val hex = if (value.startsWith('#')) value else theme.color(value)
    require(hex.matches(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?"))) { "Unsupported color '$value'" }
    val parsed = hex.drop(1).toLong(16)
    return Color(if (hex.length == 7) parsed or 0xff000000L else parsed)
}

@OptIn(com.tencent.kuikly.compose.ui.ExperimentalComposeUiApi::class)
internal fun componentModifier(node: A2UISemanticNode, theme: A2UIThemeResolver): Modifier {
    val styles = A2UIComponentSpecs.styles(node.component, node.properties)
    var modifier: Modifier = Modifier
    val margin = number(styles["margin"]) ?: 0f
    modifier = modifier.layout { measurable, constraints ->
        val left = (number(styles["marginLeft"]) ?: margin).dp.roundToPx()
        val right = (number(styles["marginRight"]) ?: margin).dp.roundToPx()
        val top = (number(styles["marginTop"]) ?: margin).dp.roundToPx()
        val bottom = (number(styles["marginBottom"]) ?: margin).dp.roundToPx()
        val placeable = measurable.measure(constraints.offset(-left - right, -top - bottom))
        layout(constraints.constrainWidth((placeable.width + left + right).coerceAtLeast(0)),
            constraints.constrainHeight((placeable.height + top + bottom).coerceAtLeast(0))) { placeable.placeRelative(left, top) }
    }
    number(styles["zIndex"])?.let { modifier = modifier.zIndex(it) }
    val width = axisSize(styles, "Width")
    val height = axisSize(styles, "Height")
    modifier = modifier.sizeIn(minWidth = width.min.dp, minHeight = height.min.dp, maxWidth = width.max.dp, maxHeight = height.max.dp)
    if (styles["width"] == "100%") modifier = modifier.fillMaxWidth()
    else width.fixed?.let { modifier = modifier.width(it.dp) }
    if (styles["height"] == "100%") modifier = modifier.fillMaxHeight()
    else height.fixed?.let { modifier = modifier.height(it.dp) }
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
    if (styles["overflow"] == "hidden") modifier = modifier.clipToBounds()
    if (hidden(node.properties)) modifier = modifier.alpha(0f)
    modifier = modifier.semantics {
        accessibilityDescription(node.accessibility)?.let { contentDescription = it }
        when (node.accessibility["live"]) { "polite" -> liveRegion = LiveRegionMode.Polite; "assertive" -> liveRegion = LiveRegionMode.Assertive }
        if (node.accessibility["hidden"] == true || hidden(node.properties)) invisibleToUser()
    }
    return modifier
}
