package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.layout.FirstBaseline
import com.tencent.kuikly.compose.ui.layout.AlignmentLine
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.layout.Measurable
import com.tencent.kuikly.compose.ui.layout.IntrinsicMeasurable
import com.tencent.kuikly.compose.ui.layout.IntrinsicMeasureScope
import com.tencent.kuikly.compose.ui.layout.MeasureScope
import com.tencent.kuikly.compose.ui.layout.MeasureResult
import com.tencent.kuikly.compose.ui.layout.MeasurePolicy
import com.tencent.kuikly.compose.ui.layout.layout
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.constrainHeight
import com.tencent.kuikly.compose.ui.unit.constrainWidth
import com.tencent.kuikly.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

internal data class A2UIFlexItem(
    val basis: Float,
    val min: Float = 0f,
    val max: Float = Float.POSITIVE_INFINITY,
    val grow: Float = 0f,
    val shrink: Float = 1f,
    val shrinkBasis: Float = basis,
    val absolute: Boolean = false,
)

/** Sizes include margins; shrinkBasis excludes them. Unbounded axes never flex. */
internal fun solveFlex(items: List<A2UIFlexItem>, available: Float?, gap: Float = 0f): List<Float> {
    val sizes = items.map { it.basis.coerceAtLeast(0f).coerceIn(it.min, it.max) }.toMutableList()
    val flow = items.indices.filter { !items[it].absolute }
    if (available == null || !available.isFinite() || flow.isEmpty()) return sizes
    val target = (available - gap.coerceAtLeast(0f) * (flow.size - 1)).coerceAtLeast(0f)
    val growing = target > flow.sumOf { sizes[it].toDouble() }.toFloat()
    val active = flow.filter { index ->
        val item = items[index]
        if (growing) item.grow > 0f && item.basis <= sizes[index]
        else item.shrink > 0f && item.shrinkBasis > 0f && item.basis >= sizes[index]
    }.toMutableSet()
    fun remaining(): Float = target - flow.sumOf { index ->
        (if (index in active) items[index].basis else sizes[index]).toDouble()
    }.toFloat()
    val initialFree = remaining()
    repeat(flow.size + 1) {
        if (active.isEmpty()) return sizes
        var free = remaining()
        val factorSum = active.sumOf { (if (growing) items[it].grow else items[it].shrink).toDouble() }.toFloat()
        if (factorSum < 1f && kotlin.math.abs(initialFree * factorSum) < kotlin.math.abs(free)) free = initialFree * factorSum
        val total = active.sumOf { index ->
            val item = items[index]
            (if (growing) item.grow else item.shrink * item.shrinkBasis).toDouble()
        }.toFloat()
        if (total <= 0f || !total.isFinite()) return sizes
        val violations = active.associateWith { index ->
            val item = items[index]
            val factor = if (growing) item.grow else item.shrink * item.shrinkBasis
            val desired = item.basis + free * factor / total
            sizes[index] = desired.coerceIn(item.min, item.max)
            sizes[index] - desired
        }
        val violation = violations.values.sum()
        if (kotlin.math.abs(violation) < 0.001f) return sizes
        active.removeAll(violations.filterValues { if (violation > 0f) it > 0f else it < 0f }.keys)
    }
    return sizes
}

internal fun flexGrowth(explicit: Float, @Suppress("UNUSED_PARAMETER") fixed: Float?,
    @Suppress("UNUSED_PARAMETER") justifyStretch: Boolean): Float = explicit.coerceAtLeast(0f)

internal sealed class A2UIComposeWeight {
    object Absent : A2UIComposeWeight()
    data class Present(val value: Float) : A2UIComposeWeight()
}

internal fun composeWeight(properties: Map<String, Any?>): A2UIComposeWeight {
    val value = number(properties["weight"])
    return if (value != null && value >= 0f) A2UIComposeWeight.Present(value) else A2UIComposeWeight.Absent
}

internal fun invalidWeight(properties: Map<String, Any?>): Boolean =
    "weight" in properties && composeWeight(properties) is A2UIComposeWeight.Absent

internal fun stretchCrossSize(parent: Float, min: Float, max: Float): Float = parent.coerceIn(min, max)

internal data class A2UIAbsoluteAxis(val size: Float, val offset: Float)

internal fun absoluteAxis(
    available: Float?, natural: Float, fixed: Float? = null, start: Float? = null, end: Float? = null,
    min: Float = 0f, max: Float = Float.POSITIVE_INFINITY,
): A2UIAbsoluteAxis {
    val size = (fixed ?: if (available != null && start != null && end != null) available - start - end else natural)
        .coerceAtLeast(0f).coerceIn(min, max)
    val offset = start ?: if (available != null && end != null) available - end - size else 0f
    return A2UIAbsoluteAxis(size, offset)
}

internal fun relativeOffset(start: Float?, end: Float?): Float = start ?: end?.let { -it } ?: 0f

internal fun physicalFlowOffset(parent: Float, child: Float, logical: Float, rtl: Boolean, absolute: Boolean): Float =
    if (rtl && !absolute) parent - child - logical else logical

internal data class A2UIBaselineMetrics(val before: Int, val after: Int) {
    val size: Int get() = before + after
}

internal fun baselineMetrics(sizes: List<Int>, baselines: List<Int?>): A2UIBaselineMetrics {
    require(sizes.size == baselines.size)
    return A2UIBaselineMetrics(
        sizes.indices.maxOfOrNull { (baselines[it] ?: sizes[it]).coerceIn(0, sizes[it]) } ?: 0,
        sizes.indices.maxOfOrNull { sizes[it] - (baselines[it] ?: sizes[it]).coerceIn(0, sizes[it]) } ?: 0,
    )
}

private data class FlexChild(
    val styles: Map<String, Any?>,
    val align: String,
    val main: A2UIComposeAxisSize,
    val cross: A2UIComposeAxisSize,
    val mainMargin: Int,
    val crossMargin: Int,
    val grow: Float,
    val absolute: Boolean,
)

internal fun requireNaturalSize(value: Int?, horizontal: Boolean): Int {
    check(value != null && value >= 0 && value != Constraints.Infinity) {
        "A2UI Compose cannot infer natural ${if (horizontal) "width" else "height"} for a child without intrinsic measurement support; " +
            "declare styles.${if (horizontal) "width" else "height"}. " +
            "Absolute children may instead declare both opposing edges; natural cross-axis stretch requires an explicit child size or fixed parent cross size. " +
            "When a final main-axis budget is already known, an explicit minWidth:0 or minHeight:0 may opt out of automatic minimum sizing; it does not supply a missing natural size."
    }
    return value
}

internal fun naturalMeasureAllowed(absolute: Boolean, grow: Float, shrink: Float, explicitStretch: Boolean, knownCross: Boolean,
    resolvedMain: Boolean = false): Boolean =
    !absolute && (resolvedMain || grow == 0f && shrink == 0f) && (!explicitStretch || knownCross)

internal fun absoluteNeedsNatural(fixed: Float?, start: Float?, end: Float?): Boolean =
    fixed == null && (start == null || end == null)

private fun Measurable.natural(horizontal: Boolean, cross: Int): Int {
    val value = try {
        if (horizontal) maxIntrinsicWidth(cross) else maxIntrinsicHeight(cross)
    } catch (_: IllegalStateException) { null }
    return requireNaturalSize(value, horizontal)
}

private fun axisConstraints(horizontal: Boolean, minMain: Int, maxMain: Int, minCross: Int, maxCross: Int): Constraints =
    if (horizontal) Constraints(minMain, maxMain, minCross, maxCross)
    else Constraints(minCross, maxCross, minMain, maxMain)

@Composable
internal fun ComposeFlex(
    scope: A2UIComposeComponentScope,
    horizontal: Boolean,
    modifier: Modifier = scope.modifier,
    gapValue: Float = number(scope.properties["gap"]) ?: scope.theme.shape(if (horizontal) "row_gap" else "column_gap"),
) {
    val childProperties = scope.node.children.indices.map { scope.childLayoutProperties(it) }
    val applyWeight = scope.node.component == "Row" || scope.node.component == "Column"
    androidx.compose.runtime.SideEffect {
        val invalid = if (applyWeight) childProperties.indices.filter { invalidWeight(childProperties[it]) } else emptyList()
        scope.reportRenderDiagnostic("layout-weight", if (invalid.isEmpty()) null else
            "Invalid weight for ${invalid.joinToString { scope.node.children[it] }}; using absent weight (natural basis).")
    }
    Layout(modifier = modifier, content = {
        scope.node.children.indices.forEach { index ->
            key(scope.node.children[index]) { Box(propagateMinConstraints = true) { scope.ChildAt(index) } }
        }
    }, measurePolicy = linearMeasurePolicy(scope.properties, childProperties, horizontal, gapValue, applyWeight))
}

internal fun linearMeasurePolicy(properties: Map<String, Any?>, childProperties: List<Map<String, Any?>>,
    horizontal: Boolean, gapValue: Float = 0f, applyWeight: Boolean = true): MeasurePolicy {
    val measurePolicy = MeasurePolicy { measurables, constraints ->
        require(measurables.size == childProperties.size)
        val mainBound = if (horizontal) constraints.maxWidth else constraints.maxHeight
        val crossBound = if (horizontal) constraints.maxHeight else constraints.maxWidth
        val mainMin = if (horizontal) constraints.minWidth else constraints.minHeight
        val crossMin = if (horizontal) constraints.minHeight else constraints.minWidth
        val boundedMain = mainBound != Constraints.Infinity
        val boundedCross = crossBound != Constraints.Infinity
        val gap = gapValue.coerceAtLeast(0f).dp.roundToPx()
        fun px(value: Float): Float = value.dp.toPx()
        fun pxLimit(value: Float): Float = if (value.isFinite()) px(value) else Float.POSITIVE_INFINITY
        fun margin(styles: Map<String, Any?>, first: String, second: String): Int {
            val all = number(styles["margin"]) ?: 0f
            return (number(styles[first]) ?: all).dp.roundToPx() + (number(styles[second]) ?: all).dp.roundToPx()
        }
        val children = measurables.indices.map { index ->
            val props = childProperties[index]
            val styles = A2UIComponentSpecs.styles("Column", props)
            FlexChild(styles, childAlignment(props, properties["align"]),
                axisSize(styles, if (horizontal) "Width" else "Height"),
                axisSize(styles, if (horizontal) "Height" else "Width"),
                margin(styles, if (horizontal) "marginLeft" else "marginTop", if (horizontal) "marginRight" else "marginBottom"),
                margin(styles, if (horizontal) "marginTop" else "marginLeft", if (horizontal) "marginBottom" else "marginRight"),
                if (applyWeight && styles["positionType"] != "absolute") layoutWeight(props, boundedMain) else 0f,
                styles["positionType"] == "absolute")
        }
        val placeables = arrayOfNulls<com.tencent.kuikly.compose.ui.layout.Placeable>(children.size)
        fun measureNatural(index: Int, resolvedMain: Int?) {
            val child = children[index]
            val stretch = child.align == "stretch" && child.cross.fixed == null
            val fixedMain = resolvedMain ?: child.main.fixed?.let { (px(it) + child.mainMargin).roundToInt() }
            val fixedCross = child.cross.fixed?.let { (px(it) + child.crossMargin).roundToInt() }
                ?: if (stretch && boundedCross) crossBound else null
            fun lower(value: Float, margin: Int) = (px(value).roundToInt() + margin).coerceAtLeast(0)
            fun upper(value: Float, margin: Int, bound: Int) = if (value.isFinite())
                (px(value).roundToInt() + margin).coerceIn(0, bound) else bound
            val maxMain = fixedMain ?: upper(child.main.max, child.mainMargin, mainBound)
            val maxCross = (fixedCross ?: crossBound).coerceIn(0, upper(child.cross.max, child.crossMargin, crossBound))
            placeables[index] = measurables[index].measure(axisConstraints(horizontal,
                fixedMain ?: lower(child.main.min, child.mainMargin).coerceAtMost(maxMain), maxMain,
                fixedCross?.coerceAtMost(maxCross) ?: lower(child.cross.min, child.crossMargin).coerceAtMost(maxCross), maxCross))
        }
        fun naturalSize(index: Int, widthAxis: Boolean, cross: Int, resolvedMain: Int? = null): Int {
            placeables[index]?.let { return if (widthAxis) it.width else it.height }
            val child = children[index]
            val stretch = child.align == "stretch" && child.cross.fixed == null
            val definiteCross = child.cross.fixed != null || boundedCross && crossMin == crossBound
            if (!boundedMain && naturalMeasureAllowed(child.absolute, child.grow, 0f, stretch, definiteCross)) {
                measureNatural(index, resolvedMain)
            } else {
                try { return measurables[index].natural(widthAxis, cross) } catch (error: IllegalStateException) {
                    if (!naturalMeasureAllowed(child.absolute, child.grow, if (boundedMain) 1f else 0f, stretch,
                            child.cross.fixed != null || boundedCross, resolvedMain != null)) throw error
                    measureNatural(index, resolvedMain)
                }
            }
            return placeables[index]!!.let { if (widthAxis) it.width else it.height }
        }
        val definiteMain = boundedMain && mainMin == mainBound
        val items = children.mapIndexed { index, child ->
            val weighted = applyWeight && composeWeight(childProperties[index]) is A2UIComposeWeight.Present && !child.absolute
            val zeroBasis = weighted && definiteMain
            val anchored = child.absolute && !absoluteNeedsNatural(child.main.fixed,
                number(child.styles[if (horizontal) "left" else "top"]), number(child.styles[if (horizontal) "right" else "bottom"]))
            val intrinsicCross = child.cross.fixed?.let { (px(it).roundToInt() + child.crossMargin).coerceIn(0, crossBound) } ?: crossBound
            val basis = if (zeroBasis) child.mainMargin.toFloat() else child.main.fixed?.let { px(it) + child.mainMargin }
                ?: if (anchored) 0f else naturalSize(index, horizontal, intrinsicCross).toFloat()
            val maximum = (pxLimit(child.main.max) + child.mainMargin).coerceAtLeast(0f)
            val explicitMin = "min${if (horizontal) "Width" else "Height"}" in child.styles
            val minimum = if (explicitMin || child.absolute || child.styles["overflow"] == "hidden") {
                (px(child.main.min) + child.mainMargin).coerceAtLeast(0f)
            } else {
                val cached = placeables[index]?.takeIf { !boundedMain }?.let { if (horizontal) it.width else it.height }
                val intrinsic = cached ?: try {
                    if (horizontal) measurables[index].minIntrinsicWidth(intrinsicCross) else measurables[index].minIntrinsicHeight(intrinsicCross)
                } catch (_: IllegalStateException) { null }
                val content = intrinsic?.takeIf { it >= 0 && it != Constraints.Infinity }?.toFloat()
                    ?: child.main.fixed?.let { px(it) + child.mainMargin }
                    ?: basis.takeIf { !boundedMain }
                    ?: requireNaturalSize(null, horizontal).toFloat()
                content.coerceAtMost(child.main.fixed?.let { px(it) + child.mainMargin } ?: Float.POSITIVE_INFINITY)
                    .coerceAtMost(maximum).coerceAtLeast(0f)
            }
            A2UIFlexItem(basis, minimum.coerceAtMost(maximum), maximum, child.grow,
                if (boundedMain) 1f else 0f, (basis - child.mainMargin).coerceAtLeast(0f), child.absolute)
        }
        val flow = children.indices.filter { !children[it].absolute }
        val naturalMain = flow.sumOf { items[it].basis.coerceIn(items[it].min, items[it].max).toDouble() }.toFloat() +
            gap * (flow.size - 1).coerceAtLeast(0)
        val resolvedMain = naturalMain.roundToInt().coerceAtLeast(mainMin).let { if (boundedMain) it.coerceAtMost(mainBound) else it }
        val sizes = solveFlex(items, resolvedMain.toFloat().takeIf { boundedMain }, gap.toFloat())
        val roundedMain = sizes.map { it.roundToInt().coerceAtLeast(0) }.toMutableList()
        var totalMain = 0f
        var roundedTotal = 0
        flow.forEach { index ->
            totalMain += sizes[index]
            val next = totalMain.roundToInt()
            roundedMain[index] = (next - roundedTotal).coerceAtLeast(0)
            roundedTotal = next
        }
        val crossNatural = children.indices.map { index ->
            val child = children[index]
            val fixed = child.cross.fixed
            val anchored = child.absolute && !absoluteNeedsNatural(fixed,
                number(child.styles[if (horizontal) "top" else "left"]), number(child.styles[if (horizontal) "bottom" else "right"]))
            val knownStretch = !child.absolute && child.align == "stretch" && boundedCross && crossMin == crossBound
            val cached = placeables[index]?.let { if (horizontal) it.height else it.width }
            val finalMain = if (child.absolute) absoluteAxis(resolvedMain.toFloat(), sizes[index],
                child.main.fixed?.let { px(it) + child.mainMargin },
                number(child.styles[if (horizontal) "left" else "top"])?.let { px(it) },
                number(child.styles[if (horizontal) "right" else "bottom"])?.let { px(it) },
                items[index].min, items[index].max).size.roundToInt() else roundedMain[index]
            val natural = cached ?: fixed?.let { px(it).roundToInt() + child.crossMargin }
                ?: if (anchored) 0 else if (knownStretch) crossBound
                else naturalSize(index, !horizontal, finalMain, finalMain)
            natural.coerceAtLeast((px(child.cross.min).roundToInt() + child.crossMargin).coerceAtLeast(0))
                .let { if (child.cross.max.isFinite()) it.coerceAtMost((px(child.cross.max).roundToInt() + child.crossMargin).coerceAtLeast(0)) else it }
        }
        val parentMain = resolvedMain
        val desiredCross = (flow.maxOfOrNull { crossNatural[it] } ?: 0).coerceAtLeast(crossMin)
        var parentCross = if (boundedCross) desiredCross.coerceAtMost(crossBound) else desiredCross
        val absoluteMain = arrayOfNulls<A2UIAbsoluteAxis>(children.size)
        val absoluteCross = arrayOfNulls<A2UIAbsoluteAxis>(children.size)
        fun main(index: Int): Int = placeables[index]!!.let { if (horizontal) it.width else it.height }
        fun cross(index: Int): Int = placeables[index]!!.let { if (horizontal) it.height else it.width }
        fun stretches(index: Int): Boolean = children[index].align == "stretch" && children[index].cross.fixed == null &&
            children[index].styles[if (horizontal) "height" else "width"] != "100%"
        fun measureFlow(index: Int, stretch: Boolean = stretches(index)) {
            if (placeables[index] != null) return
            val child = children[index]
            val mainSize = roundedMain[index]
            val exactCross = child.cross.fixed != null || stretch
            val crossSize = if (stretch) stretchCrossSize(parentCross.toFloat(),
                (px(child.cross.min) + child.crossMargin).coerceAtLeast(0f),
                (pxLimit(child.cross.max) + child.crossMargin).coerceAtLeast(0f)).roundToInt() else crossNatural[index]
            val crossLimit = if (child.cross.max.isFinite()) (px(child.cross.max).roundToInt() + child.crossMargin).coerceIn(0, crossBound) else crossBound
            val maxCross = if (exactCross) crossSize.coerceIn(0, crossLimit) else crossLimit
            val minCross = if (exactCross) maxCross else (px(child.cross.min).roundToInt() + child.crossMargin).coerceIn(0, maxCross)
            placeables[index] = measurables[index].measure(axisConstraints(horizontal, mainSize, mainSize, minCross, maxCross))
        }
        val naturalChildren = flow.filter { !stretches(it) }
        naturalChildren.forEach { measureFlow(it, stretch = false) }
        val baselineChildren = flow.filter { horizontal && children[it].align == "baseline" }
        val metrics = baselineMetrics(baselineChildren.map { cross(it) }, baselineChildren.map { index ->
            placeables[index]!![FirstBaseline].takeUnless { it == AlignmentLine.Unspecified }
        })
        parentCross = max(parentCross, max(naturalChildren.maxOfOrNull { cross(it) } ?: 0, metrics.size))
            .let { if (boundedCross) it.coerceAtMost(crossBound) else it }
        flow.filter { placeables[it] == null }.forEach { measureFlow(it) }
        children.indices.filter { children[it].absolute }.forEach { index ->
            val child = children[index]
            fun position(first: String, second: String, size: Int, natural: Int, axis: A2UIComposeAxisSize, margins: Int): A2UIAbsoluteAxis =
                absoluteAxis(size.toFloat(), natural.toFloat(), axis.fixed?.let { px(it) + margins },
                    number(child.styles[first])?.let { px(it) }, number(child.styles[second])?.let { px(it) },
                    (px(axis.min) + margins).coerceAtLeast(0f), (pxLimit(axis.max) + margins).coerceAtLeast(0f))
            absoluteMain[index] = position(if (horizontal) "left" else "top", if (horizontal) "right" else "bottom", parentMain, sizes[index].roundToInt(), child.main, child.mainMargin)
            absoluteCross[index] = position(if (horizontal) "top" else "left", if (horizontal) "bottom" else "right", parentCross, crossNatural[index], child.cross, child.crossMargin)
            val mainSize = absoluteMain[index]!!.size.roundToInt()
            val crossSize = absoluteCross[index]!!.size.roundToInt()
            placeables[index] = measurables[index].measure(axisConstraints(horizontal, mainSize, mainSize, crossSize, crossSize))
        }
        val actualCross = parentCross
        val width = constraints.constrainWidth(if (horizontal) parentMain else actualCross)
        val height = constraints.constrainHeight(if (horizontal) actualCross else parentMain)
        val spare = (parentMain - flow.sumOf { main(it) } - gap * (flow.size - 1).coerceAtLeast(0)).coerceAtLeast(0).toFloat()
        val justify = properties["justify"]
        val extraGap = when (justify) { "spaceBetween" -> if (flow.size > 1) spare / (flow.size - 1) else 0f
            "spaceAround" -> if (flow.isNotEmpty()) spare / flow.size else 0f
            "spaceEvenly" -> spare / (flow.size + 1); else -> 0f }
        var cursor = when (justify) { "center" -> spare / 2; "end" -> spare; "spaceAround" -> extraGap / 2; "spaceEvenly" -> extraGap; else -> 0f }
        val positions = flow.associateWith { index -> cursor.also { cursor += main(index) + gap + extraGap } }
        val rtl = layoutDirection == com.tencent.kuikly.compose.ui.unit.LayoutDirection.Rtl
        layout(width, height, if (horizontal && baselineChildren.isNotEmpty()) mapOf(FirstBaseline to metrics.before) else emptyMap()) {
            children.indices.forEach { index ->
                val child = children[index]
                val mainOffset = absoluteMain[index]?.offset ?: positions.getValue(index)
                val crossOffset = absoluteCross[index]?.offset ?: when (child.align) {
                    "center" -> (actualCross - cross(index)) / 2f
                    "end" -> (actualCross - cross(index)).toFloat()
                    "baseline" -> if (horizontal) (metrics.before - (placeables[index]!![FirstBaseline].takeUnless { it == AlignmentLine.Unspecified } ?: cross(index))).toFloat() else 0f
                    else -> 0f
                }
                val placeable = placeables[index]!!
                var x = physicalFlowOffset(width.toFloat(), placeable.width.toFloat(),
                    if (horizontal) mainOffset else crossOffset, rtl, child.absolute)
                var y = if (horizontal) crossOffset else mainOffset
                if (!child.absolute) {
                    x += relativeOffset(number(child.styles["left"])?.let { px(it) }, number(child.styles["right"])?.let { px(it) })
                    y += relativeOffset(number(child.styles["top"])?.let { px(it) }, number(child.styles["bottom"])?.let { px(it) })
                }
                placeable.place(x.roundToInt(), y.roundToInt())
            }
        }
    }
    return object : MeasurePolicy {
        override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult =
            with(measurePolicy) { measure(measurables, constraints) }
        override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
            linearIntrinsicSize(measurables, childProperties, horizontal, true, height, true, gapValue, applyWeight)
        override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
            linearIntrinsicSize(measurables, childProperties, horizontal, true, height, false, gapValue, applyWeight)
        override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
            linearIntrinsicSize(measurables, childProperties, horizontal, false, width, true, gapValue, applyWeight)
        override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
            linearIntrinsicSize(measurables, childProperties, horizontal, false, width, false, gapValue, applyWeight)
    }
}

private fun IntrinsicMeasureScope.linearIntrinsicSize(measurables: List<IntrinsicMeasurable>,
    childProperties: List<Map<String, Any?>>, horizontal: Boolean, width: Boolean, available: Int,
    minimum: Boolean, gapValue: Float, applyWeight: Boolean): Int {
    require(measurables.size == childProperties.size)
    val flow = measurables.indices.filter { !absoluteChild(childProperties[it]) }
    val gap = gapValue.coerceAtLeast(0f).dp.roundToPx()
    val styles = childProperties.map { A2UIComponentSpecs.styles("Column", it) }
    fun margin(index: Int, widthAxis: Boolean): Int {
        val all = number(styles[index]["margin"]) ?: 0f
        val first = if (widthAxis) "marginLeft" else "marginTop"
        val second = if (widthAxis) "marginRight" else "marginBottom"
        return (number(styles[index][first]) ?: all).dp.roundToPx() + (number(styles[index][second]) ?: all).dp.roundToPx()
    }
    fun query(index: Int, widthAxis: Boolean, cross: Int, min: Boolean): Int {
        val axis = axisSize(styles[index], if (widthAxis) "Width" else "Height")
        val value = axis.fixed?.dp?.roundToPx() ?: if (widthAxis) {
            if (min) measurables[index].minIntrinsicWidth(cross) else measurables[index].maxIntrinsicWidth(cross)
        } else {
            if (min) measurables[index].minIntrinsicHeight(cross) else measurables[index].maxIntrinsicHeight(cross)
        }
        val limit = if (axis.max.isFinite()) axis.max.dp.roundToPx() else Constraints.Infinity
        return requireNaturalSize(value, widthAxis).coerceIn(axis.min.dp.roundToPx().coerceAtLeast(0), limit)
    }
    if (width == horizontal) {
        val total = flow.sumOf { index -> query(index, width, available, minimum).toLong() + margin(index, width) } +
            gap.toLong() * (flow.size - 1).coerceAtLeast(0)
        return total.coerceIn(0L, (Constraints.Infinity - 1).toLong()).toInt()
    }
    if (available == Constraints.Infinity) {
        return flow.maxOfOrNull { index -> query(index, width, available, minimum) + margin(index, width) }?.coerceAtLeast(0) ?: 0
    }
    val items = flow.map { index ->
        val axis = axisSize(styles[index], if (horizontal) "Width" else "Height")
        val outerMargin = margin(index, horizontal)
        val weighted = applyWeight && composeWeight(childProperties[index]) is A2UIComposeWeight.Present && available != Constraints.Infinity
        val basis = if (weighted) outerMargin.toFloat() else query(index, horizontal, Constraints.Infinity, false) + outerMargin.toFloat()
        val min = if ("min${if (horizontal) "Width" else "Height"}" in styles[index] || styles[index]["overflow"] == "hidden")
            axis.min.dp.toPx() + outerMargin else query(index, horizontal, Constraints.Infinity, true) + outerMargin.toFloat()
        val max = if (axis.max.isFinite()) axis.max.dp.toPx() + outerMargin else Float.POSITIVE_INFINITY
        A2UIFlexItem(basis, min.coerceAtMost(max).coerceAtLeast(0f), max,
            if (applyWeight) layoutWeight(childProperties[index], available != Constraints.Infinity) else 0f,
            if (available != Constraints.Infinity) 1f else 0f, (basis - outerMargin).coerceAtLeast(0f))
    }
    val sizes = solveFlex(items, available.toFloat().takeIf { available != Constraints.Infinity }, gap.toFloat())
    return flow.mapIndexed { slot, index ->
        val main = (sizes[slot].roundToInt() - margin(index, horizontal)).coerceAtLeast(0)
        query(index, width, main, minimum) + margin(index, width)
    }.maxOrNull()?.coerceAtLeast(0) ?: 0
}

internal fun relativeChildModifier(properties: Map<String, Any?>, @Suppress("UNUSED_PARAMETER") horizontal: Boolean): Modifier {
    val styles = A2UIComponentSpecs.styles("Column", properties)
    return Modifier.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val x = relativeOffset(number(styles["left"]), number(styles["right"])).dp.roundToPx()
        val y = relativeOffset(number(styles["top"]), number(styles["bottom"])).dp.roundToPx()
        layout(placeable.width, placeable.height) { placeable.place(x, y) }
    }
}

internal fun absoluteChild(properties: Map<String, Any?>): Boolean =
    A2UIComponentSpecs.styles("Column", properties)["positionType"] == "absolute"

/** The scroll viewport is measured first; absolute children never enter its items or spacing. */
@Composable
internal fun ComposeListOverlay(scope: A2UIComposeComponentScope, absolute: List<Int>, content: @Composable () -> Unit) {
    Layout(content = {
        Box(propagateMinConstraints = true) { content() }
        absolute.forEach { index -> key(scope.node.children[index]) { Box(propagateMinConstraints = true) { scope.ChildAt(index) } } }
    }) { measurables, constraints ->
        val flow = measurables.first().measure(constraints)
        val width = constraints.constrainWidth(flow.width)
        val height = constraints.constrainHeight(flow.height)
        val positions = mutableListOf<Pair<Int, Int>>()
        val children = absolute.mapIndexed { slot, index ->
            val styles = A2UIComponentSpecs.styles("Column", scope.childLayoutProperties(index))
            fun axis(name: String, available: Int, natural: Int, first: String, second: String): A2UIAbsoluteAxis {
                val size = axisSize(styles, name)
                val all = number(styles["margin"]) ?: 0f
                val margins = (number(styles["margin${first.replaceFirstChar { it.uppercase() }}"]) ?: all).dp.toPx() +
                    (number(styles["margin${second.replaceFirstChar { it.uppercase() }}"]) ?: all).dp.toPx()
                return absoluteAxis(available.toFloat(), natural.toFloat(), size.fixed?.let { it.dp.toPx() + margins },
                    number(styles[first])?.dp?.toPx(), number(styles[second])?.dp?.toPx(),
                    (size.min.dp.toPx() + margins).coerceAtLeast(0f),
                    (if (size.max.isFinite()) size.max.dp.toPx() + margins else Float.POSITIVE_INFINITY).coerceAtLeast(0f))
            }
            val measurable = measurables[slot + 1]
            fun natural(name: String, horizontal: Boolean, cross: Int, first: String, second: String): Int =
                if (absoluteNeedsNatural(axisSize(styles, name).fixed, number(styles[first]), number(styles[second])))
                    measurable.natural(horizontal, cross) else 0
            val x = axis("Width", width, natural("Width", true, height, "left", "right"), "left", "right")
            val y = axis("Height", height, natural("Height", false, x.size.roundToInt(), "top", "bottom"), "top", "bottom")
            positions += x.offset.roundToInt() to y.offset.roundToInt()
            measurable.measure(Constraints.fixed(x.size.roundToInt(), y.size.roundToInt()))
        }
        layout(width, height) {
            flow.placeRelative(0, 0)
            children.forEachIndexed { index, child -> child.place(positions[index].first, positions[index].second) }
        }
    }
}
