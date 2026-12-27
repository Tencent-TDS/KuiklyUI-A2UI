package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.compose.ui.graphics.GraphicsLayerScope
import com.tencent.kuikly.compose.ui.layout.AlignmentLine
import com.tencent.kuikly.compose.ui.layout.Measurable
import com.tencent.kuikly.compose.ui.layout.MeasureResult
import com.tencent.kuikly.compose.ui.layout.MeasureScope
import com.tencent.kuikly.compose.ui.layout.Placeable
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.IntOffset
import com.tencent.kuikly.compose.ui.unit.IntSize
import com.tencent.kuikly.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIComposeFlexTest {
    private fun sizes(expected: List<Float>, actual: List<Float>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (want, got) -> assertEquals(want, got, 0.001f) }
    }

    @Test fun boundedSurplusRespectsGrowthAndGap() {
        sizes(listOf(60f, 100f), solveFlex(listOf(
            A2UIFlexItem(40f, grow = 1f), A2UIFlexItem(40f, grow = 3f)), 170f, 10f))
    }

    @Test fun shortageUsesScaledShrinkRatherThanEqualShares() {
        sizes(listOf(40f, 80f), solveFlex(listOf(A2UIFlexItem(80f), A2UIFlexItem(160f)), 120f))
        sizes(listOf(60f, 60f), solveFlex(listOf(
            A2UIFlexItem(80f, shrink = 1f), A2UIFlexItem(120f, shrink = 2f)), 120f))
    }

    @Test fun shrinkZeroAndZeroBasisAreNotCompressed() {
        sizes(listOf(80f, 20f), solveFlex(listOf(
            A2UIFlexItem(80f, shrink = 0f), A2UIFlexItem(80f)), 100f))
        sizes(listOf(20f, 80f), solveFlex(listOf(
            A2UIFlexItem(20f, min = 20f, shrinkBasis = 0f), A2UIFlexItem(100f)), 100f))
    }

    @Test fun maxFrozenGrowthRedistributesRemainingSpace() {
        sizes(listOf(50f, 100f), solveFlex(listOf(
            A2UIFlexItem(20f, max = 50f, grow = 1f), A2UIFlexItem(20f, grow = 1f)), 150f))
        sizes(listOf(25f, 50f, 75f), solveFlex(listOf(
            A2UIFlexItem(0f, max = 25f, grow = 1f),
            A2UIFlexItem(0f, max = 50f, grow = 1f),
            A2UIFlexItem(0f, grow = 1f)), 150f))
    }

    @Test fun minFrozenShrinkRedistributesDeficit() {
        sizes(listOf(75f, 25f), solveFlex(listOf(
            A2UIFlexItem(100f, min = 75f), A2UIFlexItem(100f)), 100f))
        sizes(listOf(80f, 80f), solveFlex(listOf(
            A2UIFlexItem(100f, min = 80f), A2UIFlexItem(100f, min = 80f)), 100f))
    }

    @Test fun basisClampsToMinMaxBeforeDistribution() {
        sizes(listOf(30f, 50f), solveFlex(listOf(
            A2UIFlexItem(10f, min = 30f, shrink = 0f),
            A2UIFlexItem(80f, max = 50f, shrink = 0f)), 100f))
    }

    @Test fun unboundedAxisKeepsNaturalOrDeclaredBasisDespiteGrowthAndShrink() {
        val items = listOf(A2UIFlexItem(40f, grow = 1f), A2UIFlexItem(90f, grow = 10f))
        sizes(listOf(40f, 90f), solveFlex(items, null, 20f))
        sizes(listOf(40f, 90f), solveFlex(items, Float.POSITIVE_INFINITY, 20f))
    }

    @Test fun marginsDoNotParticipateInScaledShrink() {
        sizes(listOf(70f, 70f), solveFlex(listOf(
            A2UIFlexItem(120f, min = 20f, shrinkBasis = 100f),
            A2UIFlexItem(120f, min = 20f, shrinkBasis = 100f)), 140f))
        sizes(listOf(70f, 80f), solveFlex(listOf(
            A2UIFlexItem(120f, shrinkBasis = 100f),
            A2UIFlexItem(180f, shrinkBasis = 200f)), 150f))
    }

    @Test fun absoluteChildrenDoNotConsumeFlowGapGrowthOrShrink() {
        sizes(listOf(50f, 900f, 50f), solveFlex(listOf(
            A2UIFlexItem(20f, grow = 1f), A2UIFlexItem(900f, grow = 100f, absolute = true),
            A2UIFlexItem(20f, grow = 1f)), 110f, 10f))
        sizes(listOf(0f, 0f), solveFlex(listOf(A2UIFlexItem(50f), A2UIFlexItem(50f)), 0f, 20f))
        assertTrue(solveFlex(emptyList(), 100f).isEmpty())
        sizes(listOf(12f), solveFlex(listOf(A2UIFlexItem(12f, absolute = true)), 0f, 100f))
    }

    @Test fun absoluteExplicitSizeAndLeadingEdgeTakePriority() {
        assertEquals(A2UIAbsoluteAxis(40f, 10f), absoluteAxis(200f, 80f, fixed = 40f, start = 10f, end = 20f))
        assertEquals(A2UIAbsoluteAxis(40f, 140f), absoluteAxis(200f, 80f, fixed = 40f, end = 20f))
    }

    @Test fun opposingAbsoluteEdgesStretchOnlyWithoutExplicitSizeAndRespectLimits() {
        assertEquals(A2UIAbsoluteAxis(170f, 10f), absoluteAxis(200f, 80f, start = 10f, end = 20f))
        assertEquals(A2UIAbsoluteAxis(100f, 10f), absoluteAxis(200f, 80f, start = 10f, end = 20f, max = 100f))
        assertEquals(A2UIAbsoluteAxis(0f, 150f), absoluteAxis(100f, 80f, start = 150f, end = 20f))
        assertEquals(A2UIAbsoluteAxis(50f, 30f), absoluteAxis(100f, 20f, end = 20f, min = 50f))
    }

    @Test fun unboundedAbsoluteAxisUsesNaturalSizeAndIgnoresTrailingAnchor() {
        assertEquals(A2UIAbsoluteAxis(70f, 0f), absoluteAxis(null, 70f, end = 10f))
        assertEquals(A2UIAbsoluteAxis(70f, 15f), absoluteAxis(null, 70f, start = 15f, end = 10f))
    }

    @Test fun relativeLeadingEdgeWinsAndTrailingEdgeOffsetsNegatively() {
        assertEquals(10f, relativeOffset(10f, 20f))
        assertEquals(-20f, relativeOffset(null, 20f))
        assertEquals(0f, relativeOffset(null, null))
        assertEquals(-10f, relativeOffset(-10f, 20f))
    }

    @Test fun rowBaselineUsesMaxAscentPlusMaxDescent() {
        val metrics = baselineMetrics(listOf(30, 30), listOf(25, 10))
        assertEquals(A2UIBaselineMetrics(25, 20), metrics)
        assertEquals(45, metrics.size)
        assertEquals(0, metrics.before - 25)
        assertEquals(15, metrics.before - 10)
    }

    @Test fun missingBaselineFallsBackToBottomAndSingleParticipantStaysAtTop() {
        assertEquals(A2UIBaselineMetrics(20, 5), baselineMetrics(listOf(20, 15), listOf(null, 10)))
        val single = baselineMetrics(listOf(30), listOf(12))
        assertEquals(30, single.size)
        assertEquals(0, single.before - 12)
        assertEquals(A2UIBaselineMetrics(0, 0), baselineMetrics(emptyList(), emptyList()))
    }

    @Test fun justifyStretchNeverAddsImplicitGrowth() {
        assertEquals(0f, flexGrowth(0f, null, true))
        assertEquals(0f, flexGrowth(0f, 40f, true))
        assertEquals(3f, flexGrowth(3f, 40f, true))
        assertEquals(0f, flexGrowth(0f, null, false))
        sizes(listOf(40f, 20f, 20f), solveFlex(listOf(
            A2UIFlexItem(40f, grow = flexGrowth(0f, 40f, true)),
            A2UIFlexItem(20f, grow = flexGrowth(0f, null, true)),
            A2UIFlexItem(20f, grow = flexGrowth(0f, null, true))), 200f))
    }

    @Test fun crossStretchUsesFiniteOrNaturalParentSizeWithMinMaxLimits() {
        assertEquals(80f, stretchCrossSize(80f, 0f, Float.POSITIVE_INFINITY))
        assertEquals(35f, stretchCrossSize(35f, 0f, Float.POSITIVE_INFINITY))
        assertEquals(20f, stretchCrossSize(10f, 20f, 50f))
        assertEquals(50f, stretchCrossSize(80f, 20f, 50f))
    }

    @Test fun singleNaturalMeasureOnlyAdmitsFlowWithoutFutureRedistribution() {
        assertTrue(naturalMeasureAllowed(false, 0f, 0f, false, false))
        assertTrue(naturalMeasureAllowed(false, 0f, 0f, true, true))
        assertFalse(naturalMeasureAllowed(true, 0f, 0f, false, true))
        assertFalse(naturalMeasureAllowed(false, 1f, 0f, false, true))
        assertFalse(naturalMeasureAllowed(false, 0f, 1f, false, true))
        assertFalse(naturalMeasureAllowed(false, 0f, 0f, true, false))
        assertTrue(naturalMeasureAllowed(false, 1f, 2f, false, false, resolvedMain = true))
        assertTrue(naturalMeasureAllowed(false, 1f, 2f, true, true, resolvedMain = true))
        assertFalse(naturalMeasureAllowed(false, 1f, 2f, true, false, resolvedMain = true))
        assertFalse(naturalMeasureAllowed(true, 1f, 2f, false, true, resolvedMain = true))
    }

    @Test fun unavailableIntrinsicMustNotPretendToBeZeroNaturalContent() {
        val error = assertFailsWith<IllegalStateException> { requireNaturalSize(null, true) }
        assertTrue(error.message!!.contains("styles.width"))
        assertFalse(error.message!!.contains("flexBasis"))
        assertTrue(error.message!!.contains("intrinsic"))
        assertFailsWith<IllegalStateException> { requireNaturalSize(Int.MAX_VALUE, false) }
        assertFailsWith<IllegalStateException> { requireNaturalSize(-1, true) }
        assertEquals(0, requireNaturalSize(0, true))
        assertEquals(42, requireNaturalSize(42, false))
    }

    @Test fun absoluteKnownSizeOrOpposingEdgesNeverNeedIntrinsic() {
        assertFalse(absoluteNeedsNatural(80f, null, null))
        assertFalse(absoluteNeedsNatural(null, 0f, 20f))
        assertFalse(absoluteNeedsNatural(80f, 10f, 20f))
        assertTrue(absoluteNeedsNatural(null, 10f, null))
        assertTrue(absoluteNeedsNatural(null, null, 20f))
        assertTrue(absoluteNeedsNatural(null, null, null))
    }

    @Test fun weightSourceRetainsAbsentZeroAndPositiveWithoutReadingDeletedStyles() {
        assertEquals(A2UIComposeWeight.Absent, composeWeight(emptyMap()))
        assertEquals(A2UIComposeWeight.Present(0f), composeWeight(mapOf("weight" to 0)))
        assertEquals(A2UIComposeWeight.Present(2f), composeWeight(mapOf("weight" to 2)))
        assertEquals(A2UIComposeWeight.Absent, composeWeight(mapOf("weight" to -1)))
        assertEquals(A2UIComposeWeight.Absent, composeWeight(mapOf("weight" to Double.NaN)))
        assertEquals(A2UIComposeWeight.Absent, composeWeight(mapOf("styles" to mapOf("flexGrow" to 1))))
        assertEquals(A2UIComposeWeight.Present(2f), composeWeight(mapOf("weight" to 2, "styles" to mapOf("flexGrow" to 0))))
        assertFalse(invalidWeight(emptyMap()))
        assertFalse(invalidWeight(mapOf("weight" to 0)))
        assertTrue(invalidWeight(mapOf("weight" to -1)))
        assertTrue(invalidWeight(mapOf("weight" to Double.POSITIVE_INFINITY)))
    }

    @Test fun rtlMirrorsFlowBeforeApplyingPhysicalRelativeEdgesButNeverMirrorsAbsolute() {
        assertEquals(10f, physicalFlowOffset(200f, 40f, 10f, rtl = false, absolute = false))
        assertEquals(150f, physicalFlowOffset(200f, 40f, 10f, rtl = true, absolute = false))
        assertEquals(156f, physicalFlowOffset(200f, 40f, 10f, rtl = true, absolute = false) + relativeOffset(6f, null))
        assertEquals(144f, physicalFlowOffset(200f, 40f, 10f, rtl = true, absolute = false) + relativeOffset(null, 6f))
        val left = absoluteAxis(200f, 40f, fixed = 40f, start = 10f)
        val right = absoluteAxis(200f, 40f, fixed = 40f, end = 10f)
        assertEquals(10f, physicalFlowOffset(200f, left.size, left.offset, rtl = true, absolute = true))
        assertEquals(150f, physicalFlowOffset(200f, right.size, right.offset, rtl = true, absolute = true))
    }

    @Test fun alignmentInheritsOnlyTheParentAndAxisFunctionsRemainAvailable() {
        assertEquals("center", childAlignment(mapOf("styles" to mapOf("alignSelf" to "baseline")), "center"))
        assertEquals("stretch", childAlignment(mapOf("styles" to mapOf("alignSelf" to "flex-end")), "stretch"))
        assertEquals("center", childAlignment(mapOf("styles" to mapOf("alignSelf" to "auto")), "center"))
        assertEquals(A2UIComposeAxisSize(80f, 20f, 80f), axisSize(mapOf("width" to 100, "minWidth" to 20, "maxWidth" to 80), "Width"))
        assertTrue(absoluteChild(mapOf("styles" to mapOf("positionType" to "absolute"))))
    }

    private class Child(val naturalWidth: Int, val naturalHeight: Int = 10,
        val minimumWidth: Int = naturalWidth, val intrinsic: Boolean = true, val wraps: Boolean = false) : Measurable {
        override val parentData: Any? = null
        var measures = 0
        var intrinsicQueries = 0
        var finalConstraints: Constraints? = null
        var placed: IntOffset? = null
        var size: IntSize? = null
        private fun supported(value: Int): Int { intrinsicQueries++; check(intrinsic) { "No intrinsic support" }; return value }
        private fun height(width: Int): Int = if (wraps) ceil(naturalWidth.toDouble() / width.coerceAtLeast(1)).toInt() * naturalHeight else naturalHeight
        override fun minIntrinsicWidth(height: Int): Int = supported(minimumWidth)
        override fun maxIntrinsicWidth(height: Int): Int = supported(naturalWidth)
        override fun minIntrinsicHeight(width: Int): Int = supported(height(width))
        override fun maxIntrinsicHeight(width: Int): Int = supported(height(width))
        override fun measure(constraints: Constraints): Placeable {
            check(++measures == 1) { "Measured a child twice in one pass" }
            finalConstraints = constraints
            val width = naturalWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
            val measured = IntSize(width, height(width).coerceIn(constraints.minHeight, constraints.maxHeight))
            size = measured
            return object : Placeable() {
                init { measurementConstraints = constraints; measuredSize = measured }
                override fun get(alignmentLine: AlignmentLine): Int = AlignmentLine.Unspecified
                override fun placeAt(position: IntOffset, zIndex: Float, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
                    placed = position
                }
            }
        }
    }

    private fun measure(children: List<Measurable>, props: List<Map<String, Any?>>, constraints: Constraints,
        horizontal: Boolean = true, parent: Map<String, Any?> = emptyMap(), gap: Float = 0f,
        applyWeight: Boolean = true, rtl: Boolean = false): MeasureResult {
        val scope = object : MeasureScope {
            override val density = 1f
            override val fontScale = 1f
            override val layoutDirection = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        }
        val policy = linearMeasurePolicy(parent, props, horizontal, gap, applyWeight)
        val result = with(policy) { scope.measure(children, constraints) }
        result.placeChildren()
        assertTrue(children.filterIsInstance<Child>().all { it.measures == 1 })
        return result
    }

    private fun styled(child: Child, width: Float?, height: Float? = null): Measurable {
        val modifier = A2UIComposePreferredSize(width, height)
        val scope = object : MeasureScope {
            override val density = 1f
            override val fontScale = 1f
            override val layoutDirection = LayoutDirection.Ltr
        }
        return object : Measurable {
            override val parentData: Any? = null
            override fun minIntrinsicWidth(height: Int): Int = with(modifier) { scope.minIntrinsicWidth(child, height) }
            override fun maxIntrinsicWidth(height: Int): Int = with(modifier) { scope.maxIntrinsicWidth(child, height) }
            override fun minIntrinsicHeight(width: Int): Int = with(modifier) { scope.minIntrinsicHeight(child, width) }
            override fun maxIntrinsicHeight(width: Int): Int = with(modifier) { scope.maxIntrinsicHeight(child, width) }
            override fun measure(constraints: Constraints): Placeable {
                val result = with(modifier) { scope.measure(child, constraints) }
                return object : Placeable() {
                    init { measurementConstraints = constraints; measuredSize = IntSize(result.width, result.height) }
                    override fun get(alignmentLine: AlignmentLine): Int = result.alignmentLines[alignmentLine] ?: AlignmentLine.Unspecified
                    override fun placeAt(position: IntOffset, zIndex: Float, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
                        result.placeChildren()
                    }
                }
            }
        }
    }

    private fun props(weight: Float? = null, vararg styles: Pair<String, Any?>): Map<String, Any?> =
        mapOf("styles" to styles.toMap()) + if (weight == null) emptyMap() else mapOf("weight" to weight)

    @Test fun actualPolicyDistinguishesAbsentZeroAndPositiveWithExplicitWidth() {
        val children = List(3) { Child(40) }
        measure(children, listOf(props(null, "width" to 40, "minWidth" to 0),
            props(0f, "width" to 40, "minWidth" to 0), props(1f, "width" to 40, "minWidth" to 0)),
            Constraints(minWidth = 200, maxWidth = 200, maxHeight = 80))
        assertEquals(listOf(40, 0, 160), children.map { it.size!!.width })
        assertEquals(listOf(0, 40, 40), children.map { it.placed!!.x })
    }

    @Test fun actualPolicyAgendaKeepsFixed58AndAllocatesFinalContentWidth() {
        for (width in listOf(120, 200, 360)) {
            val children = listOf(Child(58), Child(220, minimumWidth = 20, wraps = true))
            measure(children, listOf(props(null, "width" to 58), props(1f, "minWidth" to 0)),
                Constraints(minWidth = width, maxWidth = width, maxHeight = 200), gap = 10f)
            assertEquals(58, children[0].size!!.width)
            assertEquals(width - 68, children[1].finalConstraints!!.maxWidth)
            assertEquals(68, children[1].placed!!.x)
            assertEquals(ceil(220.0 / (width - 68)).toInt() * 10, children[1].size!!.height)
        }
    }

    @Test fun actualPolicyFractionalGrowthPreservesJustificationSpaceAndFreezesMax() {
        val children = listOf(Child(100), Child(100))
        measure(children, List(2) { props(0.25f, "minWidth" to 0) }, Constraints.fixed(200, 20),
            parent = mapOf("justify" to "center"))
        assertEquals(listOf(50, 50), children.map { it.size!!.width })
        assertEquals(listOf(50, 100), children.map { it.placed!!.x })
        val frozen = listOf(Child(100), Child(100))
        measure(frozen, listOf(props(0.25f, "minWidth" to 0, "maxWidth" to 20), props(0.25f, "minWidth" to 0)),
            Constraints.fixed(200, 20))
        assertEquals(listOf(20, 50), frozen.map { it.size!!.width })
    }

    @Test fun actualPolicyFiniteUpperBoundAndUnboundedAxesKeepNaturalBasis() {
        for (constraints in listOf(Constraints(maxWidth = 300, maxHeight = 80), Constraints(maxHeight = 80))) {
            val children = listOf(Child(80), Child(40))
            val result = measure(children, listOf(props(1f, "minWidth" to 0), props(null, "width" to 40)), constraints)
            assertEquals(120, result.width)
            assertEquals(listOf(80, 40), children.map { it.size!!.width })
        }
        val children = listOf(Child(80), Child(40))
        measure(children, listOf(props(1f, "minWidth" to 0), props(null, "width" to 40)),
            Constraints(minWidth = 200, maxWidth = 300, maxHeight = 80))
        assertEquals(listOf(160, 40), children.map { it.size!!.width })
    }

    @Test fun actualPolicyShrinkFreezesMinimumAndExcludesMarginFromScaledBasis() {
        val children = listOf(Child(100), Child(100))
        measure(children, listOf(props(null, "width" to 100, "minWidth" to 75), props(null, "width" to 100, "minWidth" to 0)),
            Constraints.fixed(100, 20))
        assertEquals(listOf(75, 25), children.map { it.size!!.width })
        val margins = listOf(Child(120), Child(120))
        val styles = props(null, "width" to 100, "minWidth" to 0, "marginLeft" to 10, "marginRight" to 10)
        measure(margins, listOf(styles, styles), Constraints.fixed(150, 20), gap = 10f)
        assertEquals(listOf(70, 70), margins.map { it.size!!.width })
        assertEquals(80, margins[1].placed!!.x)
    }

    @Test fun actualPolicyAutomaticMinimumDiffersFromExplicitZero() {
        val children = listOf(Child(100, minimumWidth = 30), Child(100, minimumWidth = 30))
        measure(children, listOf(props(0f), props(0f, "minWidth" to 0)), Constraints.fixed(100, 20))
        assertEquals(listOf(30, 0), children.map { it.size!!.width })
    }

    @Test fun actualPolicyJustifyStretchDoesNotCreateWeightsAndDefaultsMatchExplicitValues() {
        for (parent in listOf(emptyMap(), mapOf("align" to "stretch", "justify" to "start"), mapOf("justify" to "stretch"))) {
            val children = listOf(Child(30), Child(40))
            val result = measure(children, List(2) { props() }, Constraints(maxWidth = 200, maxHeight = 80), parent = parent, gap = 5f)
            assertEquals(75, result.width)
            assertEquals(listOf(30, 40), children.map { it.size!!.width })
            assertEquals(35, children[1].placed!!.x)
        }
    }

    @Test fun actualPolicyCrossStretchUsesNaturalParentAndHonorsExplicitSizeAndMax() {
        val children = listOf(Child(20, 10), Child(20, 30), Child(20, 5))
        val result = measure(children, listOf(props(), props(), props(null, "height" to 5)),
            Constraints(maxWidth = 200, maxHeight = 80))
        assertEquals(30, result.height)
        assertEquals(listOf(30, 30, 5), children.map { it.size!!.height })
        val fixed = listOf(Child(20, 10), Child(20, 10))
        measure(fixed, listOf(props(null, "maxHeight" to 20), props(null, "height" to 10)), Constraints.fixed(100, 80))
        assertEquals(listOf(20, 10), fixed.map { it.size!!.height })
        val column = listOf(Child(30, 10), Child(10, 10))
        val columnResult = measure(column, listOf(props(), props(null, "width" to 10)),
            Constraints(maxWidth = 200, maxHeight = 200), horizontal = false)
        assertEquals(30, columnResult.width)
        assertEquals(listOf(30, 10), column.map { it.size!!.width })
    }

    @Test fun actualPolicyAbsoluteEdgesAndRelativeOffsetsDoNotChangeFlowOrGap() {
        val children = listOf(Child(40), Child(40), Child(900, 900, intrinsic = false))
        measure(children, listOf(props(null, "width" to 40, "left" to 7), props(null, "width" to 40),
            props(100f, "positionType" to "absolute", "left" to 10, "right" to 20, "top" to 4, "bottom" to 6)),
            Constraints.fixed(200, 80), gap = 10f)
        assertEquals(listOf(7, 50, 10), children.map { it.placed!!.x })
        assertEquals(IntSize(170, 70), children[2].size)
        assertEquals(4, children[2].placed!!.y)
    }

    @Test fun actualPolicyWeightOnlyAppliesToLogicalRowOrColumnChildren() {
        val children = listOf(Child(30), Child(40))
        measure(children, List(2) { props(1f, "minWidth" to 0) }, Constraints.fixed(200, 20), applyWeight = false)
        assertEquals(listOf(30, 40), children.map { it.size!!.width })
    }

    @Test fun actualPolicyKnownDimensionsSupportNonIntrinsicAndUnknownNaturalSizeFailsClearly() {
        val known = listOf(Child(50, intrinsic = false))
        measure(known, listOf(props(1f, "minWidth" to 0, "height" to 12)), Constraints.fixed(100, 20))
        assertEquals(IntSize(100, 12), known[0].size)
        val unknown = Child(50, intrinsic = false)
        val error = assertFailsWith<IllegalStateException> {
            measure(listOf(unknown), listOf(props()), Constraints(maxWidth = 100, maxHeight = 100))
        }
        assertEquals(0, unknown.measures)
        assertTrue(error.message!!.contains("intrinsic"))
        assertTrue(error.message!!.contains("styles.width"))
    }

    @Test fun actualPolicyRepeatedDefinitionsAndPhysicalRtlEdgesDoNotAccumulate() {
        for (weight in listOf<Float?>(null, 1f, 0f, null, 1f)) {
            val child = Child(40)
            val result = measure(listOf(child), listOf(props(weight, "minWidth" to 0, "left" to 6)),
                Constraints.fixed(100, 20), rtl = true)
            val width = when (weight) { null -> 40; 0f -> 0; else -> 100 }
            assertEquals(width, child.size!!.width)
            assertEquals(result.width - width + 6, child.placed!!.x)
        }
    }

    @Test fun actualPolicyRoundingKeepsTotalAllocatedSpaceAndEmptyStretchParticipants() {
        val children = List(3) { Child(40) }
        measure(children, List(3) { props(1f, "minWidth" to 0) }, Constraints.fixed(101, 20))
        assertEquals(listOf(34, 33, 34), children.map { it.size!!.width })
        assertEquals(101, children.sumOf { it.size!!.width })
        val cross = listOf(Child(20, 0), Child(20, 30))
        measure(cross, List(2) { props() }, Constraints(maxWidth = 100, maxHeight = 80))
        assertEquals(listOf(30, 30), cross.map { it.size!!.height })
        val empty = measure(emptyList(), emptyList(), Constraints(maxWidth = 100, maxHeight = 80))
        assertEquals(0, empty.width)
        assertEquals(0, empty.height)
    }

    @Test fun actualPolicyMixedMinimumAndMaximumViolationsFreezeOnlyTheRequiredGroup() {
        val children = listOf(Child(100), Child(100))
        measure(children, listOf(props(1f, "minWidth" to 80), props(1f, "minWidth" to 0, "maxWidth" to 20)),
            Constraints.fixed(150, 20))
        assertEquals(listOf(130, 20), children.map { it.size!!.width })
    }

    @Test fun actualPolicyColumnHasTheSameDefiniteWeightAndNaturalCrossContract() {
        val children = listOf(Child(10, 40), Child(30, 40))
        val result = measure(children, List(2) { props(0.25f, "minHeight" to 0) },
            Constraints(minHeight = 200, maxHeight = 200, maxWidth = 100), horizontal = false)
        assertEquals(30, result.width)
        assertEquals(listOf(50, 50), children.map { it.size!!.height })
        assertEquals(listOf(0, 50), children.map { it.placed!!.y })
    }

    @Test fun actualPolicySingleFinalMeasureCanProvideNonIntrinsicNaturalCrossWhenNotStretching() {
        val children = listOf(Child(50, 12, intrinsic = false))
        measure(children, listOf(props(1f, "minWidth" to 0)), Constraints(minWidth = 100, maxWidth = 100, maxHeight = 80),
            parent = mapOf("align" to "start"))
        assertEquals(IntSize(100, 12), children[0].size)
        val unbounded = listOf(Child(50, 12, intrinsic = false))
        measure(unbounded, listOf(props(null, "height" to 12)), Constraints(maxHeight = 80))
        assertEquals(IntSize(50, 12), unbounded[0].size)
    }

    @Test fun actualPreferredSizeModifierPreservesContentMinimumAndFinalWidthMeasurement() {
        val content = List(2) { Child(100, minimumWidth = 20, wraps = true) }
        val boxes = content.map { styled(it, 100f) }
        assertEquals(20, boxes[0].minIntrinsicWidth(80))
        assertEquals(100, boxes[0].maxIntrinsicWidth(80))
        val result = measure(boxes, List(2) { props(null, "width" to 100) },
            Constraints(minWidth = 100, maxWidth = 100, maxHeight = 80))
        assertEquals(20, result.height)
        assertEquals(listOf(IntSize(50, 20), IntSize(50, 20)), content.map { it.size })
        assertTrue(content.all { it.measures == 1 })
        val growing = Child(100, minimumWidth = 20)
        measure(listOf(styled(growing, 100f, 40f)), listOf(props(1f, "width" to 100, "height" to 40)),
            Constraints.fixed(200, 80))
        assertEquals(IntSize(200, 40), growing.size)
        assertEquals(1, growing.measures)
    }

    @Test fun actualPolicyAbsoluteContentUsesOpposingEdgesFinalWidthForIntrinsicHeight() {
        val children = listOf(Child(40), Child(240, minimumWidth = 10, wraps = true))
        val result = measure(children, listOf(props(), props(null, "positionType" to "absolute", "left" to 10, "right" to 10)),
            Constraints(minWidth = 100, maxWidth = 100, maxHeight = 100))
        assertEquals(10, result.height)
        assertEquals(IntSize(80, 30), children[1].size)
        assertEquals(10, children[1].placed!!.x)
    }

    @Test fun actualPolicyNonIntrinsicVerticalFallbackKeepsWidthAndHeightOnTheirAxes() {
        val child = Child(30, 12, intrinsic = false)
        val result = measure(listOf(child), listOf(props(null, "width" to 30)), Constraints(maxWidth = 80), horizontal = false)
        assertEquals(30, result.width)
        assertEquals(12, result.height)
        assertEquals(IntSize(30, 12), child.size)
    }

    @Test fun actualPolicyUnboundedColumnMeasuresNonIntrinsicContentWithFiniteStretchWidthOnce() {
        val child = Child(240, 12, intrinsic = false, wraps = true)
        val result = measure(listOf(child), listOf(props()), Constraints(maxWidth = 80), horizontal = false)
        assertEquals(80, result.width)
        assertEquals(36, result.height)
        assertEquals(IntSize(80, 36), child.size)
        assertEquals(1, child.measures)
    }

    @Test fun actualPolicyHostAssignedWidthMeasuresUnboundedContentWithoutAnyIntrinsicQuery() {
        val child = Child(240, 12, intrinsic = false, wraps = true)
        val result = measure(listOf(child), listOf(props()), Constraints(minWidth = 80, maxWidth = 80), horizontal = false)
        assertEquals(80, result.width)
        assertEquals(36, result.height)
        assertEquals(IntSize(80, 36), child.size)
        assertEquals(0, child.intrinsicQueries)
        assertEquals(1, child.measures)
    }

    @Test fun actualPolicyUnboundedColumnRetainsIntrinsicNaturalWidthWithoutFallback() {
        val child = Child(30, 12)
        val result = measure(listOf(child), listOf(props()), Constraints(maxWidth = 80), horizontal = false)
        assertEquals(30, result.width)
        assertEquals(12, result.height)
        assertEquals(IntSize(30, 12), child.size)
    }

    @Test fun actualPolicyColumnUsesExplicitCrossWidthForNaturalContentHeight() {
        val child = Child(240, minimumWidth = 10, wraps = true)
        val result = measure(listOf(styled(child, 30f)), listOf(props(null, "width" to 30)),
            Constraints(maxWidth = 100, maxHeight = 200), horizontal = false)
        assertEquals(30, result.width)
        assertEquals(80, result.height)
        assertEquals(IntSize(30, 80), child.size)
        assertEquals(1, child.measures)
    }
}
