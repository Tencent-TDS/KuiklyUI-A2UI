package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeTransformsTest {
    @Test fun structuredDefaultsAndScalePairsRespectOfficialShape() {
        assertNull(A2UIComposeTransforms.parse(null))
        assertEquals(A2UIComposeTransform(), A2UIComposeTransforms.parse(emptyMap<String, Any>()))
        assertEquals(2f, A2UIComposeTransforms.parse(mapOf("scale" to 2))!!.scaleY)
        assertEquals(3f, A2UIComposeTransforms.parse(mapOf("scale" to listOf(2, 3)))!!.scaleY)
        assertEquals(0.2f, A2UIComposeTransforms.parse(mapOf("translate" to mapOf("x" to 0.1, "y" to 0.2)))!!.translateY)
    }

    @Test fun krStringPreservesFixedGroupPositionsAndUnitlessNumbers() {
        val parsed = A2UIComposeTransforms.parse("9e1|2 2|.25 -.5|0 1|0 0|10 20")!!
        assertEquals(90f, parsed.rotate); assertEquals(2f, parsed.scaleX)
        assertEquals(-0.5f, parsed.translateY); assertEquals(0f, parsed.anchorX)
        assertEquals(20f, parsed.rotateY)
        assertEquals(A2UIComposeTransform(), A2UIComposeTransforms.parse("0|1 1|0 0|.5 .5"))
    }

    @Test fun translationRatiosScaleWithOwnFrameRatherThanDensityOrDp() {
        val transform = A2UIComposeTransform(translateX = 0.1f, translateY = -0.2f)
        assertEquals(A2UIComposePoint(10f, -10f), transform.layerTranslation(100f, 50f))
        assertEquals(A2UIComposePoint(20f, -20f), transform.layerTranslation(200f, 100f))
    }

    @Test fun anchorCompensatesCenterBasedTwoDimensionalScaleAndRotation() {
        val point = A2UIComposeTransform(rotate = 90f, anchorX = 0f, anchorY = 0f).layerTranslation(100f, 50f)
        assertEquals(-75f, point.x, 0.001f); assertEquals(25f, point.y, 0.001f)
        assertEquals(A2UIComposePoint(50f, 25f), A2UIComposeTransform(scaleX = 2f, scaleY = 2f, anchorX = 0f, anchorY = 0f).layerTranslation(100f, 50f))
        assertEquals(A2UIComposePoint(0f, 0f), A2UIComposeTransform(anchorX = 0f, anchorY = 0f).layerTranslation(100f, 50f))
    }

    @Test fun malformedStructuresUnitsAndUnsafeRatiosAreRejected() {
        for (raw in listOf<Any>(mapOf("scale" to -1), mapOf("scale" to listOf(1, -1)), mapOf("unknown" to 1),
            mapOf("translate" to listOf(1)), mapOf("translate" to mapOf("x" to 1)), mapOf("rotate" to "90"),
            mapOf("anchor" to listOf(1.1, 0)), mapOf("scale" to Double.NaN), mapOf("translate" to listOf(3e38, 0)),
            "0|1 1|1dp 0|0.5 0.5", "0|1|0 0|0.5 0.5", "0||0 0|0.5 0.5", "0|1 1|0 0"))
            assertFailsWith<IllegalArgumentException>(raw.toString()) { A2UIComposeTransforms.parse(raw) }
    }

    @Test fun unsupportedBackendMatrixCombinationsProduceExplicitDiagnostics() {
        assertTrue(A2UIComposeTransforms.diagnostics(mapOf("transform" to mapOf("rotate" to 15, "scale" to 2))).isEmpty())
        assertTrue(A2UIComposeTransforms.diagnostics(mapOf("transform" to mapOf("skew" to listOf(1, 0)))).single().contains("skew"))
        assertTrue(A2UIComposeTransforms.diagnostics(mapOf("transform" to mapOf("anchor" to listOf(0, 0), "rotateXY" to listOf(20, 0)))).single().contains("non-center anchor"))
        assertTrue(A2UIComposeTransforms.diagnostics(mapOf("transform" to mapOf("rotate" to 15, "scale" to listOf(2, 3)))).single().contains("non-uniform"))
        assertTrue(A2UIComposeTransforms.diagnostics(mapOf("boxShadow" to mapOf("radius" to 2))).single().contains("boxShadow"))
    }

    @Test fun dashedRangesHaveTrueGapsAndClampLastDashToContour() {
        assertEquals(listOf(A2UIComposeBorderRange(0.0, 6.0), A2UIComposeBorderRange(12.0, 18.0), A2UIComposeBorderRange(24.0, 25.0)), A2UIComposeBorders.dashRanges(25.0, 2f))
        assertTrue(A2UIComposeBorders.dashRanges(0.0, 2f).isEmpty())
    }

    @Test fun dottedPositionsDistributeClosingPhaseWithoutDuplicatingSeam() {
        assertEquals(listOf(0.0, 4.0, 8.0, 12.0, 16.0), A2UIComposeBorders.dotPositions(20.0, 2f))
        assertEquals(listOf(0.0), A2UIComposeBorders.dotPositions(1.0, 2f))
        assertTrue(A2UIComposeBorders.dotPositions(0.0, 2f).isEmpty())
    }

    @Test fun roundedContourClosesAndSupportsCircularOrZeroSizeShapes() {
        val contour = A2UIComposeBorderContour(100f, 50f, 2f, 10f)
        val start = contour.pointAt(0.0)
        assertEquals(start, contour.pointAt(contour.length))
        assertTrue(contour.length > 200)
        val circle = A2UIComposeBorderContour(20f, 20f, 2f, 20f)
        assertEquals((2 * kotlin.math.PI * 9).toFloat(), circle.length.toFloat(), 0.01f)
        assertEquals(0.0, A2UIComposeBorderContour(0f, 0f, 2f, 0f).length)
    }

    @Test fun knownPathologicalPatternComplexityIsRejectedBeforeDrawing() {
        assertFailsWith<IllegalArgumentException> { A2UIComposeTransforms.diagnostics(mapOf("border" to "0.001 dotted card_border")) }
        assertFailsWith<IllegalArgumentException> { A2UIComposeTransforms.diagnostics(mapOf("border" to mapOf("width" to 0.01,
            "style" to "dotted", "color" to "card_border"), "width" to 100000, "height" to 100000)) }
        assertFailsWith<IllegalArgumentException> { A2UIComposeBorders.dashRanges(Double.POSITIVE_INFINITY, 2f) }
        assertFailsWith<IllegalArgumentException> { A2UIComposeBorders.dotPositions(100.0, 0f) }
    }
}
