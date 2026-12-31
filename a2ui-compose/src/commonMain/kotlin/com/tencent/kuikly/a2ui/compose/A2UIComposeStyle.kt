package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.components.A2UIBorderStyles
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.runtime.A2UISemanticNode
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.layout.fillMaxHeight
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.absolutePadding
import com.tencent.kuikly.compose.foundation.layout.sizeIn
import com.tencent.kuikly.compose.ui.layout.LayoutModifier
import com.tencent.kuikly.compose.ui.layout.IntrinsicMeasurable
import com.tencent.kuikly.compose.ui.layout.IntrinsicMeasureScope
import com.tencent.kuikly.compose.ui.layout.Measurable
import com.tencent.kuikly.compose.ui.layout.MeasureScope
import com.tencent.kuikly.compose.ui.layout.MeasureResult
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.draw.drawWithContent
import com.tencent.kuikly.compose.ui.graphics.Path
import com.tencent.kuikly.compose.ui.graphics.TransformOrigin
import com.tencent.kuikly.compose.ui.graphics.drawscope.Stroke
import com.tencent.kuikly.compose.ui.graphics.graphicsLayer
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.graphics.Brush
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.geometry.Rect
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
private val hexColorPattern = Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
internal fun color(value: String, theme: A2UIThemeResolver): Color {
    val hex = if (value.startsWith('#')) value else theme.color(value)
    require(hexColorPattern.matches(hex)) { "Unsupported color '$value'" }
    val parsed = hex.drop(1).toLong(16)
    return Color(if (hex.length == 7) parsed or 0xff000000L else parsed)
}

// Compose renders Button directly; its modifier already belongs to the interactive box.
internal fun hasSeparateControlSize(component: String): Boolean = when (component) {
    "Button" -> false
    "ChoicePicker", "Modal" -> true
    else -> A2UIComponentSpecs.sizesApplyToInnerControl(component)
}

internal fun withoutControlSize(styles: Map<String, Any?>): Map<String, Any?> =
    styles.filterKeys { it !in A2UIComponentSpecs.sizeStyleKeys }

internal fun controlSizeModifier(component: String, properties: Map<String, Any?>): Modifier =
    Modifier.componentSize(A2UIComponentSpecs.styles(component, properties))

private fun Modifier.componentSize(styles: Map<String, Any?>): Modifier {
    val width = axisSize(styles, "Width")
    val height = axisSize(styles, "Height")
    var modifier = this
    if (width.min > 0f || height.min > 0f || width.max.isFinite() || height.max.isFinite()) {
        modifier = modifier.sizeIn(minWidth = width.min.dp, minHeight = height.min.dp, maxWidth = width.max.dp, maxHeight = height.max.dp)
    }
    if (styles["width"] == "100%") modifier = modifier.fillMaxWidth()
    if (styles["height"] == "100%") modifier = modifier.fillMaxHeight()
    if (width.fixed != null || height.fixed != null) modifier = modifier.then(A2UIComposePreferredSize(width.fixed, height.fixed))
    return modifier
}

@OptIn(com.tencent.kuikly.compose.ui.ExperimentalComposeUiApi::class)
internal fun componentModifier(node: A2UISemanticNode, theme: A2UIThemeResolver, reportDiagnostic: (String?) -> Unit = {}): Modifier {
    val styles = when {
        node.component == "Button" -> composeButtonStyles(node.properties, theme)
        hasSeparateControlSize(node.component) -> withoutControlSize(A2UIComponentSpecs.styles(node.component, node.properties))
        else -> A2UIComponentSpecs.styles(node.component, node.properties)
    }
    var modifier: Modifier = Modifier
    val margin = number(styles["margin"]) ?: 0f
    val marginLeft = number(styles["marginLeft"]) ?: margin
    val marginRight = number(styles["marginRight"]) ?: margin
    val marginTop = number(styles["marginTop"]) ?: margin
    val marginBottom = number(styles["marginBottom"]) ?: margin
    if (marginLeft != 0f || marginRight != 0f || marginTop != 0f || marginBottom != 0f) {
        modifier = modifier.layout { measurable, constraints ->
            val left = marginLeft.dp.roundToPx()
            val right = marginRight.dp.roundToPx()
            val top = marginTop.dp.roundToPx()
            val bottom = marginBottom.dp.roundToPx()
            val placeable = measurable.measure(constraints.offset(-left - right, -top - bottom))
            layout(constraints.constrainWidth((placeable.width + left + right).coerceAtLeast(0)),
                constraints.constrainHeight((placeable.height + top + bottom).coerceAtLeast(0))) { placeable.place(left, top) }
        }
    }
    number(styles["zIndex"])?.let { modifier = modifier.zIndex(it) }
    modifier = modifier.componentSize(styles)
    A2UIComposeTransforms.parse(styles["transform"])?.let { transform ->
        modifier = modifier.graphicsLayer {
            rotationZ = transform.rotate % 360f
            rotationX = transform.rotateX % 360f
            rotationY = transform.rotateY % 360f
            scaleX = transform.scaleX
            scaleY = transform.scaleY
            val translation = transform.layerTranslation(size.width, size.height)
            translationX = translation.x
            translationY = translation.y
            transformOrigin = TransformOrigin.Center
            clip = false
        }
    }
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
    val border = A2UIBorderStyles.parse(styles["border"]) ?: if (node.component == "Card")
        A2UIBorderStyles.parse(mapOf("width" to theme.shape("card_border_width"), "style" to "solid", "color" to "card_border")) else null
    if (border != null && border.width > 0.0) {
        val borderWidth = border.width.toFloat()
        val borderColor = color(border.color, theme)
        modifier = when (border.style) {
            "solid" -> modifier.border(borderWidth.dp, borderColor, shape)
            "dotted" -> modifier.patternBorder(borderWidth, borderColor, radius, true, reportDiagnostic)
            "dashed" -> modifier.patternBorder(borderWidth, borderColor, radius, false, reportDiagnostic)
            else -> modifier
        }
    }
    number(styles["opacity"])?.let { modifier = modifier.alpha(it.coerceIn(0f, 1f)) }
    val padding = number(styles["padding"]) ?: if (node.component == "Card") theme.shape("card_padding") else 0f
    val borderInset = border?.width?.toFloat()?.coerceAtLeast(0f) ?: 0f
    val paddingLeft = (number(styles["paddingLeft"]) ?: padding).coerceAtLeast(0f) + borderInset
    val paddingTop = (number(styles["paddingTop"]) ?: padding).coerceAtLeast(0f) + borderInset
    val paddingRight = (number(styles["paddingRight"]) ?: padding).coerceAtLeast(0f) + borderInset
    val paddingBottom = (number(styles["paddingBottom"]) ?: padding).coerceAtLeast(0f) + borderInset
    if (paddingLeft > 0f || paddingTop > 0f || paddingRight > 0f || paddingBottom > 0f) {
        modifier = modifier.absolutePadding(left = paddingLeft.dp, top = paddingTop.dp, right = paddingRight.dp, bottom = paddingBottom.dp)
    }
    if (styles["overflow"] == "hidden") modifier = modifier.clipToBounds()
    if (hidden(node.properties)) modifier = modifier.alpha(0f)
    modifier = modifier.semantics {
        accessibilityDescription(node.accessibility)?.let { contentDescription = it }
        when (node.accessibility["live"]) { "polite" -> liveRegion = LiveRegionMode.Polite; "assertive" -> liveRegion = LiveRegionMode.Assertive }
        if (node.accessibility["hidden"] == true || hidden(node.properties)) invisibleToUser()
    }
    return modifier
}

internal data class A2UIComposePreferredSize(val width: Float?, val height: Float?) : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val fixedWidth = width?.dp?.roundToPx()?.coerceIn(constraints.minWidth, constraints.maxWidth)
        val fixedHeight = height?.dp?.roundToPx()?.coerceIn(constraints.minHeight, constraints.maxHeight)
        val child = measurable.measure(Constraints(fixedWidth ?: constraints.minWidth, fixedWidth ?: constraints.maxWidth,
            fixedHeight ?: constraints.minHeight, fixedHeight ?: constraints.maxHeight))
        return layout(child.width, child.height) { child.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.minIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        measurable.minIntrinsicHeight(width)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        width?.dp?.roundToPx() ?: measurable.maxIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        height?.dp?.roundToPx() ?: measurable.maxIntrinsicHeight(width)
}

internal data class A2UIComposePatternPlan(val contour: A2UIComposeBorderContour?, val diagnostic: String?)

internal fun patternBorderPlan(width: Float, height: Float, stroke: Float, radius: Float, dotted: Boolean): A2UIComposePatternPlan {
    if (listOf(width, height, stroke, radius).any { !it.isFinite() || it < 0f })
        return A2UIComposePatternPlan(null, "Compose patterned border skipped: invalid dynamic frame or stroke")
    val contour = A2UIComposeBorderContour(width, height, stroke, radius)
    val count = if (contour.strokeWidth == 0f || contour.length == 0.0) 0.0 else if (dotted)
        kotlin.math.max(1.0, kotlin.math.floor(contour.length / (contour.strokeWidth * 2.0)))
        else kotlin.math.ceil(contour.length / (contour.strokeWidth * 6.0))
    return if (count > 100_000.0) A2UIComposePatternPlan(null, "Compose patterned border skipped: dynamic frame exceeds 100000 dots or dashes")
        else A2UIComposePatternPlan(contour, null)
}

private fun Modifier.patternBorder(width: Float, color: Color, radius: Float, dotted: Boolean,
    reportDiagnostic: (String?) -> Unit): Modifier = drawWithContent {
    drawContent()
    val plan = patternBorderPlan(size.width, size.height, width.dp.toPx(), radius.coerceAtLeast(0f).dp.toPx(), dotted)
    reportDiagnostic(plan.diagnostic)
    val contour = plan.contour ?: return@drawWithContent
    if (contour.length > 0.0 && contour.strokeWidth > 0f) {
        if (dotted) {
            A2UIComposeBorders.dotPositions(contour.length, contour.strokeWidth).forEach { distance ->
                val point = contour.pointAt(distance)
                drawCircle(color, contour.strokeWidth / 2f, Offset(point.x, point.y))
            }
        } else {
            val path = Path()
            A2UIComposeBorders.dashRanges(contour.length, contour.strokeWidth).forEach { range ->
                val segments = contour.segments(range.start, range.end)
                segments.firstOrNull()?.start?.let { path.moveTo(it.x, it.y) }
                segments.forEach { segment ->
                    val center = segment.center
                    if (center == null) path.lineTo(segment.end.x, segment.end.y)
                    else path.arcTo(Rect(center.x - segment.radius, center.y - segment.radius,
                        center.x + segment.radius, center.y + segment.radius), segment.startDegrees, segment.sweepDegrees, false)
                }
            }
            drawPath(path, color, style = Stroke(contour.strokeWidth))
        }
    }
}

internal data class A2UIComposePoint(val x: Float, val y: Float)

internal data class A2UIComposeTransform(
    val rotate: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val translateX: Float = 0f,
    val translateY: Float = 0f,
    val anchorX: Float = 0.5f,
    val anchorY: Float = 0.5f,
    val skewX: Float = 0f,
    val skewY: Float = 0f,
    val rotateX: Float = 0f,
    val rotateY: Float = 0f,
) {
    val hasPerspectiveRotation: Boolean get() = rotateX % 360f != 0f || rotateY % 360f != 0f
    val hasNonCenterAnchor: Boolean get() = anchorX != 0.5f || anchorY != 0.5f

    fun layerTranslation(frameWidth: Float, frameHeight: Float): A2UIComposePoint {
        require(frameWidth.isFinite() && frameHeight.isFinite() && frameWidth >= 0f && frameHeight >= 0f) {
            "Compose transform requires a finite non-negative frame"
        }
        var x = translateX.toDouble() * frameWidth
        var y = translateY.toDouble() * frameHeight
        if (!hasPerspectiveRotation && hasNonCenterAnchor) {
            val dx = (anchorX.toDouble() - 0.5) * frameWidth
            val dy = (anchorY.toDouble() - 0.5) * frameHeight
            val radians = (rotate % 360f).toDouble() * kotlin.math.PI / 180.0
            val cosine = kotlin.math.cos(radians)
            val sine = kotlin.math.sin(radians)
            x += dx - (cosine * scaleX * dx - sine * scaleY * dy)
            y += dy - (sine * scaleX * dx + cosine * scaleY * dy)
        }
        require(x.toFloat().isFinite() && y.toFloat().isFinite()) { "Compose transform overflows its frame" }
        return A2UIComposePoint(x.toFloat(), y.toFloat())
    }
}

internal object A2UIComposeTransforms {
    private val fields = setOf("rotate", "scale", "translate", "anchor", "skew", "rotateXY")
    private val numericToken = Regex("[+-]?(?:\\d+(?:\\.\\d*)?|\\.\\d+)(?:[eE][+-]?\\d+)?")

    fun parse(value: Any?): A2UIComposeTransform? = when (value) {
        null -> null
        is String -> parseString(value)
        is Map<*, *> -> parseMap(value)
        else -> throw IllegalArgumentException("Compose transform must be a KR string or an object")
    }

    fun supportsSkew(transform: A2UIComposeTransform): Boolean = transform.skewX == 0f && transform.skewY == 0f

    fun diagnostics(styles: Map<String, Any?>): List<String> {
        val transform = parse(styles["transform"])
        return buildList {
            if (transform != null) {
                val frameWidth = axisSize(styles, "Width").fixed
                val frameHeight = axisSize(styles, "Height").fixed
                if (frameWidth != null && frameHeight != null) transform.layerTranslation(frameWidth, frameHeight)
                if (!supportsSkew(transform)) {
                    add("Compose transform skew is not implemented: graphicsLayer does not support skewX/skewY")
                }
                if (transform.hasPerspectiveRotation && transform.hasNonCenterAnchor) {
                    add("Compose transform non-center anchor with rotateXY is not implemented: the renderer ignores graphicsLayer transformOrigin")
                }
                if (transform.scaleX != transform.scaleY && (transform.rotate % 360f != 0f || transform.hasPerspectiveRotation)) {
                    add("Compose transform rotation with non-uniform scale is not implemented accurately: the backend matrix decomposition drops generated skew")
                }
            }
            if (styles["boxShadow"] != null) {
                add("Compose boxShadow is not implemented: the backend has no working blur effect matching offset, radius and outer/inner fill")
            }
            styles["border"]?.let { raw ->
                val border = requireNotNull(A2UIBorderStyles.parse(raw)) { "Invalid Compose border" }
                if (border.style == "dotted" || border.style == "dashed")
                    validatePatternBorder(styles, border.width.toFloat(), border.style == "dotted")
            }
        }
    }

    private fun validatePatternBorder(styles: Map<String, Any?>, borderWidth: Float, dotted: Boolean) {
        require(borderWidth.isFinite() && (borderWidth == 0f || borderWidth >= 0.01f)) {
            "Compose patterned border width must be zero or at least 0.01 dp for safe geometry"
        }
        if (borderWidth == 0f) return
        val width = axisSize(styles, "Width").fixed ?: return
        val height = axisSize(styles, "Height").fixed ?: return
        val contour = A2UIComposeBorderContour(width, height, borderWidth, (number(styles["borderRadius"]) ?: 0f).coerceAtLeast(0f))
        if (contour.length == 0.0 || contour.strokeWidth == 0f) return
        val count = if (dotted) kotlin.math.max(1.0, kotlin.math.floor(contour.length / (contour.strokeWidth * 2.0)))
            else kotlin.math.ceil(contour.length / (contour.strokeWidth * 6.0))
        require(count <= 100_000.0) { "Compose patterned border exceeds the safe limit of 100000 dots or dashes" }
    }

    private fun parseMap(value: Map<*, *>): A2UIComposeTransform {
        require(value.keys.all { it is String && it in fields }) { "Compose transform contains an unknown field" }
        val rotate = if (value.containsKey("rotate")) finiteNumber(value["rotate"], "rotate") else 0f
        val scale = when {
            !value.containsKey("scale") -> A2UIComposePoint(1f, 1f)
            value["scale"] is Number -> finiteNumber(value["scale"], "scale").let { A2UIComposePoint(it, it) }
            else -> pair(value["scale"], "scale")
        }
        require(scale.x >= 0f && scale.y >= 0f) { "Compose structured transform scale must be non-negative" }
        fun point(key: String, default: Float = 0f): A2UIComposePoint =
            if (value.containsKey(key)) pair(value[key], key) else A2UIComposePoint(default, default)
        val translate = point("translate")
        val anchor = point("anchor", 0.5f)
        val skew = point("skew")
        val rotateXY = point("rotateXY")
        return validated(A2UIComposeTransform(rotate, scale.x, scale.y, translate.x, translate.y,
            anchor.x, anchor.y, skew.x, skew.y, rotateXY.x, rotateXY.y))
    }

    private fun parseString(value: String): A2UIComposeTransform {
        val groups = value.split('|')
        require(groups.size in 4..6) { "Compose transform KR string requires 4 to 6 positional groups" }
        fun tokens(index: Int, count: Int): List<Float> {
            val group = groups[index].trim()
            require(group.isNotEmpty()) { "Compose transform group $index must not be empty" }
            val parts = group.split(Regex("\\s+"))
            require(parts.size == count) { "Compose transform group $index requires $count values" }
            return parts.map { token ->
                require(numericToken.matches(token)) { "Compose transform group $index requires unitless KR numbers" }
                token.toFloatOrNull()?.takeIf { it.isFinite() }
                    ?: throw IllegalArgumentException("Compose transform group $index requires finite numbers")
            }
        }
        val rotate = tokens(0, 1).single()
        val scale = tokens(1, 2)
        val translate = tokens(2, 2)
        val anchor = tokens(3, 2)
        val skew = if (groups.size >= 5) tokens(4, 2) else listOf(0f, 0f)
        val rotateXY = if (groups.size == 6) tokens(5, 2) else listOf(0f, 0f)
        return validated(A2UIComposeTransform(rotate, scale[0], scale[1], translate[0], translate[1],
            anchor[0], anchor[1], skew[0], skew[1], rotateXY[0], rotateXY[1]))
    }

    private fun finiteNumber(value: Any?, field: String): Float {
        require(value is Number) { "Compose transform $field requires a number" }
        return value.toFloat().takeIf { it.isFinite() }
            ?: throw IllegalArgumentException("Compose transform $field requires a finite number")
    }

    private fun pair(value: Any?, field: String): A2UIComposePoint = when (value) {
        is List<*> -> {
            require(value.size == 2) { "Compose transform $field requires exactly two values" }
            A2UIComposePoint(finiteNumber(value[0], "$field.x"), finiteNumber(value[1], "$field.y"))
        }
        is Map<*, *> -> {
            require(value.keys == setOf("x", "y")) { "Compose transform $field requires exactly x and y" }
            A2UIComposePoint(finiteNumber(value["x"], "$field.x"), finiteNumber(value["y"], "$field.y"))
        }
        else -> throw IllegalArgumentException("Compose transform $field requires [x, y] or {x, y}")
    }

    private fun validated(value: A2UIComposeTransform): A2UIComposeTransform {
        require(value.anchorX in 0f..1f && value.anchorY in 0f..1f) { "Compose transform anchor must be within 0..1" }
        require(listOf(value.scaleX, value.scaleY, value.translateX, value.translateY).all { kotlin.math.abs(it) <= 1_000_000f }) {
            "Compose transform scale and translation ratios must have absolute values <= 1000000 for safe dynamic-frame geometry"
        }
        return value
    }
}

internal data class A2UIComposeBorderRange(val start: Double, val end: Double)

internal object A2UIComposeBorders {
    fun dashRanges(length: Double, width: Float): List<A2UIComposeBorderRange> {
        validate(length, width)
        if (length == 0.0) return emptyList()
        val on = width.toDouble() * 3.0
        val period = on * 2.0
        val count = kotlin.math.ceil(length / period)
        require(count <= 100_000.0) { "Compose dashed border exceeds safe geometry complexity" }
        return List(count.toInt()) { index ->
            val start = index * period
            A2UIComposeBorderRange(start, kotlin.math.min(start + on, length))
        }
    }

    fun dotPositions(length: Double, width: Float): List<Double> {
        validate(length, width)
        if (length == 0.0) return emptyList()
        val count = kotlin.math.max(1.0, kotlin.math.floor(length / (width.toDouble() * 2.0)))
        require(count <= 100_000.0) { "Compose dotted border exceeds safe geometry complexity" }
        return List(count.toInt()) { index -> index * length / count }
    }

    private fun validate(length: Double, width: Float) {
        require(length.isFinite() && length >= 0.0 && width.isFinite() && width > 0f) {
            "Compose border geometry requires a finite non-negative length and positive width"
        }
    }
}

internal data class A2UIComposeBorderSegment(
    val start: A2UIComposePoint,
    val end: A2UIComposePoint,
    val center: A2UIComposePoint? = null,
    val radius: Float = 0f,
    val startDegrees: Float = 0f,
    val sweepDegrees: Float = 0f,
)

internal class A2UIComposeBorderContour(width: Float, height: Float, borderWidth: Float, radius: Float) {
    val strokeWidth: Float
    private val sections: List<Section>
    val length: Double

    init {
        require(listOf(width, height, borderWidth, radius).all { it.isFinite() && it >= 0f }) {
            "Compose rounded border requires finite non-negative dimensions"
        }
        strokeWidth = kotlin.math.min(borderWidth, kotlin.math.min(width, height))
        val inset = strokeWidth / 2f
        val left = inset
        val right = width - inset
        val top = inset
        val bottom = height - inset
        val r = (kotlin.math.min(radius, kotlin.math.min(width, height) / 2f) - inset).coerceAtLeast(0f)
        fun point(x: Float, y: Float) = A2UIComposePoint(x, y)
        fun line(start: A2UIComposePoint, end: A2UIComposePoint) = Section(start, end,
            kotlin.math.abs(end.x.toDouble() - start.x) + kotlin.math.abs(end.y.toDouble() - start.y))
        fun arc(start: A2UIComposePoint, end: A2UIComposePoint, center: A2UIComposePoint, degrees: Float) =
            Section(start, end, r.toDouble() * kotlin.math.PI / 2.0, center, r, degrees)
        sections = listOf(
            line(point(left + r, top), point(right - r, top)),
            arc(point(right - r, top), point(right, top + r), point(right - r, top + r), -90f),
            line(point(right, top + r), point(right, bottom - r)),
            arc(point(right, bottom - r), point(right - r, bottom), point(right - r, bottom - r), 0f),
            line(point(right - r, bottom), point(left + r, bottom)),
            arc(point(left + r, bottom), point(left, bottom - r), point(left + r, bottom - r), 90f),
            line(point(left, bottom - r), point(left, top + r)),
            arc(point(left, top + r), point(left + r, top), point(left + r, top + r), 180f),
        ).filter { it.length > 0.0 }
        length = sections.sumOf { it.length }
    }

    fun pointAt(distance: Double): A2UIComposePoint {
        require(distance.isFinite() && distance >= 0.0 && distance <= length) { "Compose border position is outside its contour" }
        if (sections.isEmpty()) return A2UIComposePoint(strokeWidth / 2f, strokeWidth / 2f)
        if (distance == length) return sections.first().start
        var remaining = distance
        for (section in sections) {
            if (remaining <= section.length) return section.pointAt(remaining)
            remaining -= section.length
        }
        return sections.first().start
    }

    fun segments(start: Double, end: Double): List<A2UIComposeBorderSegment> {
        require(start.isFinite() && end.isFinite() && start >= 0.0 && end >= start && end <= length) {
            "Compose border segment is outside its contour"
        }
        return buildList {
            var offset = 0.0
            for (section in sections) {
                val from = kotlin.math.max(start, offset)
                val to = kotlin.math.min(end, offset + section.length)
                if (to > from) {
                    val localFrom = from - offset
                    val localTo = to - offset
                    add(A2UIComposeBorderSegment(section.pointAt(localFrom), section.pointAt(localTo),
                        section.center, section.radius,
                        section.startDegrees + (localFrom / section.length * 90.0).toFloat(),
                        ((localTo - localFrom) / section.length * 90.0).toFloat()))
                }
                offset += section.length
            }
        }
    }

    private data class Section(
        val start: A2UIComposePoint,
        val end: A2UIComposePoint,
        val length: Double,
        val center: A2UIComposePoint? = null,
        val radius: Float = 0f,
        val startDegrees: Float = 0f,
    ) {
        fun pointAt(distance: Double): A2UIComposePoint {
            if (distance <= 0.0) return start
            if (distance >= length) return end
            val fraction = distance / length
            val center = center ?: return A2UIComposePoint(
                (start.x + (end.x.toDouble() - start.x) * fraction).toFloat(),
                (start.y + (end.y.toDouble() - start.y) * fraction).toFloat())
            val radians = (startDegrees + fraction * 90.0) * kotlin.math.PI / 180.0
            return A2UIComposePoint((center.x + radius * kotlin.math.cos(radians)).toFloat(),
                (center.y + radius * kotlin.math.sin(radians)).toFloat())
        }
    }
}
