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
        if (growing) item.grow > 0 && sizes[index] < item.max
        else item.shrink > 0 && item.shrinkBasis > 0 && sizes[index] > item.min
    }.toMutableSet()
    repeat(flow.size + 1) {
        val free = target - flow.sumOf { sizes[it].toDouble() }.toFloat()
        if (kotlin.math.abs(free) < 0.001f || active.isEmpty()) return sizes
        val total = active.sumOf { index ->
            val item = items[index]
            (if (growing) item.grow else item.shrink * item.shrinkBasis).toDouble()
        }.toFloat()
        if (total <= 0 || !total.isFinite()) return sizes
        val frozen = mutableListOf<Int>()
        for (index in active) {
            val item = items[index]
            val factor = if (growing) item.grow else item.shrink * item.shrinkBasis
            val desired = sizes[index] + free * factor / total
            sizes[index] = desired.coerceIn(item.min, item.max)
            if (sizes[index] != desired) frozen += index
        }
        if (frozen.isEmpty()) return sizes
        active.removeAll(frozen.toSet())
    }
    return sizes
}

internal fun flexGrowth(explicit: Float, fixed: Float?, justifyStretch: Boolean): Float =
    if (explicit > 0f) explicit else if (justifyStretch && fixed == null) 1f else 0f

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

internal fun needsFlexLayout(properties: Map<String, Any?>, children: List<Map<String, Any?>>, horizontal: Boolean): Boolean =
    properties["justify"] == "stretch" || (horizontal && properties["align"] == "stretch") ||
        children.any { child ->
            val styles = A2UIComponentSpecs.styles("Column", child)
            styles.keys.any { it in setOf("flexBasis", "flexShrink", "positionType", "top", "left", "right", "bottom") } ||
                styles["alignSelf"] == "baseline" || (horizontal && styles["alignSelf"] == "stretch")
        }

internal fun needsFlexLayout(scope: A2UIComposeComponentScope, horizontal: Boolean): Boolean =
    needsFlexLayout(scope.properties, scope.node.children.indices.map { scope.childProperties(it) }, horizontal)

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
            "declare styles.${if (horizontal) "width (or flexBasis on the horizontal main axis)" else "height (or flexBasis on the vertical main axis)"}. " +
            "Absolute children may instead declare both opposing edges; natural cross-axis stretch requires an explicit child size or fixed parent cross size."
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
    Layout(modifier = modifier, content = {
        scope.node.children.indices.forEach { index ->
            key(scope.node.children[index]) { Box(propagateMinConstraints = true) { scope.ChildAt(index) } }
        }
    }) { measurables, constraints ->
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
            val props = scope.childProperties(index)
            val styles = A2UIComponentSpecs.styles("Column", props)
            FlexChild(styles, childAlignment(props, scope.properties["align"]),
                axisSize(styles, if (horizontal) "Width" else "Height"),
                axisSize(styles, if (horizontal) "Height" else "Width"),
                margin(styles, if (horizontal) "marginLeft" else "marginTop", if (horizontal) "marginRight" else "marginBottom"),
                margin(styles, if (horizontal) "marginTop" else "marginLeft", if (horizontal) "marginBottom" else "marginRight"),
                layoutWeight(props, boundedMain), styles["positionType"] == "absolute")
        }
        val placeables = arrayOfNulls<com.tencent.kuikly.compose.ui.layout.Placeable>(children.size)
        fun naturalSize(index: Int, onMain: Boolean, cross: Int, resolvedMain: Int? = null): Int {
            placeables[index]?.let { return if (onMain == horizontal) it.width else it.height }
            return try { measurables[index].natural(onMain, cross) } catch (error: IllegalStateException) {
                val child = children[index]
                val stretch = child.styles["alignSelf"] == "stretch" || scope.properties["align"] == "stretch"
                val knownCross = child.cross.fixed != null || (boundedCross && (!horizontal || crossMin == crossBound))
                val grow = flexGrowth(child.grow, child.main.fixed, scope.properties["justify"] == "stretch")
                if (!naturalMeasureAllowed(child.absolute, grow, number(child.styles["flexShrink"]) ?: 0f, stretch, knownCross,
                        resolvedMain = resolvedMain != null)) throw error
                val fixedMain = resolvedMain ?: (number(child.styles["flexBasis"]) ?: child.main.fixed)?.let { (px(it) + child.mainMargin).roundToInt() }
                val fixedCross = child.cross.fixed?.let { (px(it) + child.crossMargin).roundToInt() }
                    ?: if (stretch && knownCross) crossBound else null
                fun lower(value: Float, margin: Int) = (px(value).roundToInt() + margin).coerceAtLeast(0)
                fun upper(value: Float, margin: Int, bound: Int) = if (value.isFinite())
                    (px(value).roundToInt() + margin).coerceIn(0, bound) else bound
                val maxMain = fixedMain ?: upper(child.main.max, child.mainMargin, mainBound)
                val maxCross = fixedCross ?: upper(child.cross.max, child.crossMargin, crossBound)
                val measured = measurables[index].measure(axisConstraints(horizontal,
                    fixedMain ?: lower(child.main.min, child.mainMargin).coerceAtMost(maxMain), maxMain,
                    fixedCross ?: lower(child.cross.min, child.crossMargin).coerceAtMost(maxCross), maxCross))
                placeables[index] = measured
                if (onMain == horizontal) measured.width else measured.height
            }
        }
        val items = children.mapIndexed { index, child ->
            val basis = number(child.styles["flexBasis"]) ?: child.main.fixed
            val anchored = child.absolute && !absoluteNeedsNatural(child.main.fixed,
                number(child.styles[if (horizontal) "left" else "top"]), number(child.styles[if (horizontal) "right" else "bottom"]))
            val natural = basis?.let { px(it) + child.mainMargin }
                ?: if (anchored) 0f else naturalSize(index, horizontal, crossBound).toFloat()
            val grow = flexGrowth(child.grow, child.main.fixed, scope.properties["justify"] == "stretch")
            A2UIFlexItem(natural, (px(child.main.min) + child.mainMargin).coerceAtLeast(0f),
                (pxLimit(child.main.max) + child.mainMargin).coerceAtLeast(0f), grow,
                (number(child.styles["flexShrink"]) ?: 0f).coerceAtLeast(0f),
                (natural - child.mainMargin).coerceAtLeast(0f), child.absolute)
        }
        val sizes = solveFlex(items, mainBound.toFloat().takeIf { boundedMain }, gap.toFloat())
        val flow = children.indices.filter { !children[it].absolute }
        val crossNatural = children.indices.map { index ->
            val child = children[index]
            val fixed = child.cross.fixed
            val anchored = child.absolute && !absoluteNeedsNatural(fixed,
                number(child.styles[if (horizontal) "top" else "left"]), number(child.styles[if (horizontal) "bottom" else "right"]))
            val knownStretch = !child.absolute && child.align == "stretch" && boundedCross && (!horizontal || crossMin == crossBound)
            val cached = placeables[index]?.let { if (horizontal) it.height else it.width }
            val natural = cached ?: fixed?.let { px(it).roundToInt() + child.crossMargin }
                ?: if (anchored) 0 else if (knownStretch) crossBound
                else naturalSize(index, !horizontal, sizes[index].roundToInt().coerceAtLeast(0), sizes[index].roundToInt().coerceAtLeast(0))
            natural.coerceAtLeast((px(child.cross.min).roundToInt() + child.crossMargin).coerceAtLeast(0))
                .let { if (child.cross.max.isFinite()) it.coerceAtMost((px(child.cross.max).roundToInt() + child.crossMargin).coerceAtLeast(0)) else it }
        }
        val flowMain = flow.sumOf { sizes[it].toDouble() }.toFloat() + gap * (flow.size - 1).coerceAtLeast(0)
        val desiredMain = if (boundedMain && (items.any { !it.absolute && it.grow > 0f } || scope.properties["justify"] != null)) mainBound
            else flowMain.roundToInt().coerceAtLeast(mainMin)
        var parentMain = desiredMain.coerceAtLeast(mainMin).let { if (boundedMain) it.coerceAtMost(mainBound) else it }
        val desiredCross = if (!horizontal && boundedCross && flow.any { children[it].align == "stretch" && children[it].cross.fixed == null }) crossBound
            else (flow.maxOfOrNull { crossNatural[it] } ?: 0).coerceAtLeast(crossMin)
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
            val naturalMain = number(child.styles["flexBasis"]) == null && child.main.fixed == null &&
                (!boundedMain || (items[index].basis == 0f && items[index].grow == 0f && items[index].shrink == 0f))
            val mainSize = sizes[index].roundToInt().coerceAtLeast(0)
            val exactCross = child.cross.fixed != null || stretch
            val crossSize = if (stretch) stretchCrossSize(parentCross.toFloat(),
                (px(child.cross.min) + child.crossMargin).coerceAtLeast(0f),
                (pxLimit(child.cross.max) + child.crossMargin).coerceAtLeast(0f)).roundToInt() else crossNatural[index]
            val maxCross = if (exactCross) crossSize.coerceAtLeast(0) else if (boundedCross) crossBound else Constraints.Infinity
            placeables[index] = measurables[index].measure(axisConstraints(horizontal,
                if (naturalMain) (px(child.main.min).roundToInt() + child.mainMargin).coerceAtLeast(0).let { if (boundedMain) it.coerceAtMost(mainBound) else it } else mainSize,
                if (naturalMain) mainBound else mainSize,
                if (exactCross) maxCross else 0, maxCross))
        }
        val naturalChildren = flow.filter { !stretches(it) || crossNatural[it] == 0 }
        naturalChildren.forEach { measureFlow(it, stretch = false) }
        val baselineChildren = flow.filter { horizontal && children[it].align == "baseline" }
        val metrics = baselineMetrics(baselineChildren.map { cross(it) }, baselineChildren.map { index ->
            placeables[index]!![FirstBaseline].takeUnless { it == AlignmentLine.Unspecified }
        })
        parentCross = max(parentCross, max(naturalChildren.maxOfOrNull { cross(it) } ?: 0, metrics.size))
            .let { if (boundedCross) it.coerceAtMost(crossBound) else it }
        flow.filter { placeables[it] == null }.forEach { measureFlow(it) }
        if (!boundedMain || (items.none { !it.absolute && it.grow > 0f } && scope.properties["justify"] == null)) {
            parentMain = (flow.sumOf { main(it) } + gap * (flow.size - 1).coerceAtLeast(0)).coerceAtLeast(mainMin)
                .let { if (boundedMain) it.coerceAtMost(mainBound) else it }
        }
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
        val justify = scope.properties["justify"]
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
}

internal fun relativeChildModifier(properties: Map<String, Any?>, horizontal: Boolean): Modifier {
    val styles = A2UIComponentSpecs.styles("Column", properties)
    return Modifier.layout { measurable, constraints ->
        val axis = axisSize(styles, if (horizontal) "Width" else "Height")
        val basis = number(styles["flexBasis"])?.coerceIn(axis.min, axis.max)?.dp?.roundToPx()
        val margin = number(styles["margin"]) ?: 0f
        val mainMargin = (number(styles[if (horizontal) "marginLeft" else "marginTop"]) ?: margin).dp.roundToPx() +
            (number(styles[if (horizontal) "marginRight" else "marginBottom"]) ?: margin).dp.roundToPx()
        val size = basis?.let { (it + mainMargin).coerceAtLeast(0) }
        val childConstraints = if (size == null) constraints else if (horizontal)
            constraints.copy(minWidth = constraints.constrainWidth(size), maxWidth = constraints.constrainWidth(size))
        else constraints.copy(minHeight = constraints.constrainHeight(size), maxHeight = constraints.constrainHeight(size))
        val placeable = measurable.measure(childConstraints)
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
            val styles = A2UIComponentSpecs.styles("Column", scope.childProperties(index))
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
