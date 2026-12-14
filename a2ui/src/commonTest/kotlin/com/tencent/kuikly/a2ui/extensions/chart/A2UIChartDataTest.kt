package com.tencent.kuikly.a2ui.extensions.chart

import kotlin.test.Test
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class A2UIChartDataTest {
    @Test fun sourceColorsRejectHexArgbCssAndUnknownTokensButInternalHexRemainsSupported() {
        val surface = A2UIThemeResolver()
        for (invalid in listOf("#123456", "#80123456", "4281558681", "rgb(1,2,3)", "var(--brand)", "missing_token")) {
            assertFailsWith<IllegalArgumentException> { surface.resolveColor(invalid) }
        }
        assertEquals(0xFF123456L, A2UIChartData.color("#123456", surface))
        assertEquals(0x80123456L, A2UIChartData.color("#80123456", surface))
    }

    @Test fun clientPaletteRefreshesWithoutChangingData() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"colors":{"chart_series_1":{"light":"#123456","dark":"#123456"}}}""")
        val data = listOf(mapOf("name" to "A", "points" to listOf(mapOf("x" to 1, "y" to 2))))
        val before = A2UIChartData.series(data, surface).single()
        assertEquals(0xFF123456L, before.color)
        assertEquals(before.color, before.points.single().color)
        surface.patch("""{"colors":{"chart_series_1":{"light":"#ABCDEF","dark":"#ABCDEF"}}}""")
        val after = A2UIChartData.series(data, surface).single()
        assertEquals(0xFFABCDEFL, after.color)
        assertEquals(after.color, after.points.single().color)
        assertEquals(before.points.map { it.x to it.y }, after.points.map { it.x to it.y })
        assertEquals(0xFFABCDEFL, A2UIChartData.slices(listOf(mapOf("label" to "A", "value" to 2)), surface).single().color)
        assertEquals(0xFF112233L, A2UIChartData.color("#112233", surface))
        assertNull(A2UIChartData.color("invalid", surface))
    }

    @Test fun sliceDataUsesLabelsValuesAndDeterministicClientPalette() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"colors":{"chart_series_1":{"light":"#123456","dark":"#123456"}}}""")
        val value = listOf(
            mapOf("label" to "A", "value" to 12),
            mapOf("label" to "B", "value" to 7.5),
        )
        val slices = A2UIChartData.slices(value, surface)
        assertEquals(listOf("A", "B"), slices.map { it.label })
        assertEquals(listOf(12f, 7.5f), slices.map { it.value })
        assertEquals(0xFF123456L, slices.first().color)
        assertEquals(slices, A2UIChartData.slices(value, surface))
    }

    @Test fun seriesDataPreservesCoordinatesAndPointsInheritClientSeriesColor() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"colors":{"chart_series_1":{"light":"#80442211","dark":"#80442211"}}}""")
        val value = listOf(mapOf("name" to "Sales", "points" to listOf(
            mapOf("label" to "Jan", "x" to 0, "y" to -2),
            mapOf("x" to 1.5, "y" to 3),
        )))
        val series = A2UIChartData.series(value, surface).single()
        assertEquals("Sales", series.name)
        assertEquals(0x80442211L, series.color)
        assertEquals(listOf(0f, 1.5f), series.points.map { it.x })
        assertEquals(listOf(-2f, 3f), series.points.map { it.y })
        assertEquals(series.color, series.points.first().color)
        assertEquals(series.color, series.points.last().color)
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

    @Test fun radarPreservesDimensionOrderSeriesValuesAndClientColors() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"colors":{"chart_series_1":{"light":"#123456","dark":"#123456"}}}""")
        val data = A2UIChartData.radar(mapOf(
            "dimensions" to listOf(mapOf("label" to "A", "maxValue" to 100), mapOf("label" to "B", "maxValue" to 80), mapOf("label" to "C", "maxValue" to 60)),
            "series" to listOf(mapOf("name" to "S", "values" to listOf(90, 40, 75))),
        ), surface)
        assertEquals(listOf("A", "B", "C"), data.dimensions.map { it.label })
        assertEquals(listOf(100f, 80f, 60f), data.dimensions.map { it.maxValue })
        assertEquals(listOf(90f, 40f, 75f), data.series.single().values)
        assertEquals(0xFF123456L, data.series.single().color)
        assertEquals("S", data.series.single().name)
    }

    @Test fun radarRejectsInvalidDimensionsAndDoesNotShiftMismatchedValues() {
        assertEquals(A2UIRadarData(), A2UIChartData.radar(null))
        assertEquals(A2UIRadarData(), A2UIChartData.radar(""))
        assertEquals(A2UIRadarData(), A2UIChartData.radar(emptyList<Any>()))
        val dimensions = listOf(mapOf("label" to "A", "maxValue" to 100), mapOf("label" to "B", "maxValue" to 80), mapOf("label" to "C", "maxValue" to 60))
        for (invalid in listOf(dimensions.take(2), dimensions + mapOf("label" to "D", "maxValue" to 0), dimensions + mapOf("label" to "D", "maxValue" to Double.NaN))) {
            assertEquals(A2UIRadarData(), A2UIChartData.radar(mapOf("dimensions" to invalid, "series" to emptyList<Any>())))
        }
        for (values in listOf(listOf(1, 2), listOf(1, 2, 3, 4), listOf(-1, 2, 3), listOf(1, Double.NaN, 3))) {
            val data = A2UIChartData.radar(mapOf("dimensions" to dimensions, "series" to listOf(mapOf("name" to "S", "values" to values))))
            assertEquals(3, data.dimensions.size)
            assertTrue(data.series.isEmpty())
        }
        assertTrue(A2UIChartData.radar(mapOf("dimensions" to dimensions, "series" to emptyList<Any>())).series.isEmpty())
    }

    @Test fun clientPaletteUsesFirstTenthAndSharedOthersWithoutCyclingForEveryChartKind() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"colors":{"chart_series_1":{"light":"#123456","dark":"#123456"},"chart_series_10":{"light":"#ABCDEF","dark":"#ABCDEF"},"chart_series_others":{"light":"#80442211","dark":"#80442211"}}}""")
        val middleColors = (2..9).joinToString(",") {
            val color = "#${it.toString(16).padStart(6, '0')}"
            "\"chart_series_$it\":{\"light\":\"$color\",\"dark\":\"$color\"}"
        }
        surface.patch("""{"colors":{$middleColors}}""")
        val slices = (0 until 12).map { mapOf("label" to "Slice$it", "value" to it + 1) }
        val series = (0 until 12).map { mapOf("name" to "Series$it", "points" to listOf(mapOf("x" to 0, "y" to it + 1))) }
        val radar = mapOf("dimensions" to (1..3).map { mapOf("label" to "D$it", "maxValue" to 100) },
            "series" to (0 until 12).map { mapOf("name" to "Series$it", "values" to listOf(it + 1, 20, 30)) })
        for (type in A2UIChartData.types) {
            val colors = when (type) {
                "pie", "doughnut" -> A2UIChartData.slices(slices, surface).map { it.color }
                "radar" -> A2UIChartData.radar(radar, surface).series.map { it.color }
                else -> A2UIChartData.series(series, surface).map { item ->
                    assertTrue(item.points.all { it.color == item.color }, "$type points must inherit their series color")
                    item.color
                }
            }
            assertEquals(12, colors.size, type)
            assertEquals(0xFF123456L, colors[0], "$type first item")
            for (number in 2..9) assertEquals(0xFF000000L + number, colors[number - 1], "$type item $number")
            assertEquals(0xFFABCDEFL, colors[9], "$type tenth item")
            assertEquals(0x80442211L, colors[10], "$type eleventh item")
            assertEquals(colors[10], colors[11], "$type twelfth item must share others, not cycle")
        }
    }

    @Test fun sourceColorIsRejectedWithItsPathEvenWhenNullOrTheEntryIsInvalid() {
        val dimensions = (1..3).map { mapOf("label" to "D$it", "maxValue" to 100) }
        for (color in listOf(null, "chart_series_1", "#123456", 0xFF123456L)) {
            val sliceError = assertFailsWith<IllegalArgumentException> {
                A2UIChartData.slices(listOf(mapOf("label" to "A", "value" to 1, "color" to color)))
            }
            assertTrue(sliceError.message.orEmpty().contains("chartData[0].color"))
            val seriesError = assertFailsWith<IllegalArgumentException> {
                A2UIChartData.series(listOf(mapOf("name" to "S", "points" to emptyList<Any>(), "color" to color)))
            }
            assertTrue(seriesError.message.orEmpty().contains("chartData[0].color"))
            val pointError = assertFailsWith<IllegalArgumentException> {
                A2UIChartData.series(listOf(mapOf("name" to "S", "points" to listOf(mapOf("color" to color)))))
            }
            assertTrue(pointError.message.orEmpty().contains("chartData[0].points[0].color"))
            val radarError = assertFailsWith<IllegalArgumentException> {
                A2UIChartData.radar(mapOf("dimensions" to dimensions,
                    "series" to listOf(mapOf("name" to "S", "values" to listOf(1, 2, 3), "color" to color))))
            }
            assertTrue(radarError.message.orEmpty().contains("chartData.series[0].color"))
        }
        val invalidError = assertFailsWith<IllegalArgumentException> {
            A2UIChartData.slices(listOf(mapOf("value" to -1, "color" to null)))
        }
        assertTrue(invalidError.message.orEmpty().contains("chartData[0].color"))
        val invalidRadarError = assertFailsWith<IllegalArgumentException> {
            A2UIChartData.radar(mapOf("series" to listOf(mapOf("color" to null))))
        }
        assertTrue(invalidRadarError.message.orEmpty().contains("chartData.series[0].color"))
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
