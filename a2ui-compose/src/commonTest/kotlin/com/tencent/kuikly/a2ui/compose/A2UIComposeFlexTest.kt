package com.tencent.kuikly.a2ui.compose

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

    @Test fun justifyStretchOnlyAddsImplicitGrowthToAutoSizedChildren() {
        assertEquals(1f, flexGrowth(0f, null, true))
        assertEquals(0f, flexGrowth(0f, 40f, true))
        assertEquals(3f, flexGrowth(3f, 40f, true))
        assertEquals(0f, flexGrowth(0f, null, false))
        sizes(listOf(40f, 80f, 80f), solveFlex(listOf(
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

    @Test fun ordinaryOrDefaultAlignedRowsKeepTheExistingNonIntrinsicPath() {
        assertFalse(needsFlexLayout(emptyMap(), listOf(emptyMap(), emptyMap()), true))
        assertFalse(needsFlexLayout(mapOf("align" to "center"), listOf(emptyMap()), true))
        assertFalse(needsFlexLayout(emptyMap(), listOf(mapOf("styles" to mapOf("alignSelf" to "auto"))), true))
        assertFalse(needsFlexLayout(emptyMap(), listOf(mapOf("weight" to 1)), true))
        assertFalse(needsFlexLayout(emptyMap(), listOf(emptyMap()), false))
        assertTrue(needsFlexLayout(mapOf("align" to "stretch"), listOf(emptyMap()), true))
        assertFalse(needsFlexLayout(emptyMap(), listOf(mapOf("styles" to mapOf("alignSelf" to "stretch"))), true))
        assertFalse(needsFlexLayout(emptyMap(), listOf(mapOf("styles" to mapOf("alignSelf" to "baseline"))), true))
        assertFalse(needsFlexLayout(emptyMap(), listOf(mapOf("styles" to mapOf("flexBasis" to 0, "flexShrink" to 1))), false))
        assertTrue(needsFlexLayout(emptyMap(), listOf(mapOf("styles" to mapOf("positionType" to "absolute"))), false))
        assertTrue(needsFlexLayout(emptyMap(), listOf(mapOf("styles" to mapOf("left" to 4))), true))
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
}
