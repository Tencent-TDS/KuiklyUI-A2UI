package com.tencent.kuikly.a2ui.extensions.chart

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIChartDataTest {
    @Test fun sliceDataUsesLabelsValuesColorsAndDeterministicPalette() {
        val value = listOf(
            mapOf("label" to "A", "value" to 12, "color" to "#123456"),
            mapOf("label" to "B", "value" to 7.5),
        )
        val slices = A2UIChartData.slices(value)
        assertEquals(listOf("A", "B"), slices.map { it.label })
        assertEquals(listOf(12f, 7.5f), slices.map { it.value })
        assertEquals(0xFF123456L, slices.first().color)
        assertEquals(slices, A2UIChartData.slices(value))
    }

    @Test fun seriesDataPreservesCoordinatesAndPointColors() {
        val value = listOf(mapOf("name" to "Sales", "color" to "#80442211", "points" to listOf(
            mapOf("label" to "Jan", "x" to 0, "y" to -2, "color" to "#ABCDEF"),
            mapOf("x" to 1.5, "y" to 3),
        )))
        val series = A2UIChartData.series(value).single()
        assertEquals("Sales", series.name)
        assertEquals(0x80442211L, series.color)
        assertEquals(listOf(0f, 1.5f), series.points.map { it.x })
        assertEquals(listOf(-2f, 3f), series.points.map { it.y })
        assertEquals(0xFFABCDEFL, series.points.first().color)
        assertNull(series.points.last().color)
    }

    @Test fun absentAndDeletedDataAreEmptyAndNonFiniteNumbersAreNotDrawn() {
        assertTrue(A2UIChartData.slices(null).isEmpty())
        assertTrue(A2UIChartData.series("").isEmpty())
        assertTrue(A2UIChartData.slices(listOf(mapOf("label" to "A", "value" to -1))).isEmpty())
        assertTrue(A2UIChartData.slices(listOf(mapOf("label" to "A", "value" to Double.NaN))).isEmpty())
        assertTrue(A2UIChartData.series(listOf(mapOf("name" to "A", "points" to listOf(
            mapOf("x" to 0, "y" to Double.POSITIVE_INFINITY),
        )))).single().points.isEmpty())
    }

    @Test fun optionsHaveTypeSpecificPointDefaultsAndSupportReset() {
        assertNull(A2UIChartOptions.from(emptyMap<String, Any?>()).showPoints)
        assertEquals(A2UIChartOptions(), A2UIChartOptions.from(null))
        val options = A2UIChartOptions.from(mapOf("showLegend" to false, "stacked" to true, "ringWidth" to 24))
        assertEquals(false, options.showLegend)
        assertEquals(true, options.stacked)
        assertEquals(24f, options.ringWidth)
        assertEquals(40f, A2UIChartOptions.from(mapOf("ringWidth" to -1)).ringWidth)
    }
}
