package com.tencent.kuikly.a2ui.components.chart

import com.tencent.kuikly.a2ui.extensions.chart.A2UIChartAnimationOptions
import com.tencent.kuikly.a2ui.extensions.chart.A2UIChartData
import com.tencent.kuikly.a2ui.extensions.chart.A2UIChartOptions
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIChartModelTest {
    @Test fun adapterPreservesParsedCoordinatesLabelsAndClientColors() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"colors":{"chart_series_1":{"light":"#123456","dark":"#123456"}}}""")
        val series = A2UIChartModel.series(listOf(mapOf("name" to "S", "points" to listOf(mapOf("label" to "A", "x" to 1, "y" to -2)))), theme).single()
        assertEquals(A2UIChartSeries("S", listOf(A2UIChartPoint("A", 1f, -2f, 0xFF123456L)), 0xFF123456L), series)
        assertEquals(A2UIChartSlice("A", 2f, 0xFF123456L), A2UIChartModel.slices(listOf(mapOf("label" to "A", "value" to 2)), theme).single())
        val radar = A2UIChartModel.radar(mapOf("dimensions" to (1..3).map { mapOf("label" to "D$it", "maxValue" to 10) },
            "series" to listOf(mapOf("name" to "R", "values" to listOf(1, 2, 3)))), theme)
        assertEquals(listOf("D1", "D2", "D3"), radar.dimensions.map { it.label })
        assertEquals(A2UIChartRadarSeries("R", listOf(1f, 2f, 3f), 0xFF123456L), radar.series.single())
    }

    @Test fun adapterKeepsEmptyAndSourceColorRejectionContracts() {
        assertTrue(A2UIChartModel.series(null).isEmpty())
        assertTrue(A2UIChartModel.slices(null).isEmpty())
        assertEquals(A2UIChartRadarData(), A2UIChartModel.radar(null))
        assertFailsWith<IllegalArgumentException> {
            A2UIChartModel.series(listOf(mapOf("name" to "S", "points" to emptyList<Any>(), "color" to null)))
        }
        assertFailsWith<IllegalArgumentException> {
            A2UIChartModel.slices(listOf(mapOf("label" to "A", "value" to 1, "color" to "chart_series_1")))
        }
    }

    @Test fun legacyTypedAdaptersPreserveCanonicalSeriesSlicesRadarAndRejectionPaths() {
        val theme = A2UIThemeResolver()
        val series = listOf(mapOf("name" to "S", "points" to listOf(mapOf("label" to "A", "x" to 1, "y" to -2), mapOf("x" to 2, "y" to Double.NaN))))
        assertEquals(A2UIChartModel.series(series, theme), A2UIChartData.series(series, theme).map { item ->
            A2UIChartSeries(item.name, item.points.map { A2UIChartPoint(it.label, it.x, it.y, it.color) }, item.color)
        })
        val slices = listOf(mapOf("label" to "A", "value" to 1), mapOf("label" to "B", "value" to -1))
        assertEquals(A2UIChartModel.slices(slices, theme), A2UIChartData.slices(slices, theme).map { A2UIChartSlice(it.label, it.value, it.color) })
        val radar = mapOf("dimensions" to (1..3).map { mapOf("label" to "D$it", "maxValue" to 10) },
            "series" to listOf(mapOf("name" to "R", "values" to listOf(1, 2, 3))))
        val legacyRadar = A2UIChartData.radar(radar, theme)
        assertEquals(A2UIChartModel.radar(radar, theme), A2UIChartRadarData(legacyRadar.dimensions.map { A2UIChartRadarDimension(it.label, it.maxValue) },
            legacyRadar.series.map { A2UIChartRadarSeries(it.name, it.values, it.color) }))
        val rejected = listOf(mapOf("label" to "A", "value" to 1, "color" to null))
        val canonicalError = assertFailsWith<IllegalArgumentException> { A2UIChartModel.slices(rejected, theme) }
        val legacyError = assertFailsWith<IllegalArgumentException> { A2UIChartData.slices(rejected, theme) }
        assertEquals(canonicalError.message, legacyError.message)
        assertEquals(A2UIChartModel.types, A2UIChartData.types)
    }

    @Test fun legacyOptionsAndAnimationAreOnlyCanonicalTypeAdapters() {
        val raw = mapOf("showLegend" to false, "showGrid" to false, "showXAxis" to false, "showYAxis" to false, "smooth" to true,
            "showPoints" to false, "stacked" to true, "horizontal" to true, "ringWidth" to 13, "centerText" to "Center",
            "animation" to mapOf("enabled" to true, "mode" to "auto", "durationMs" to 200, "easing" to "easeInOut", "animateDataChange" to false))
        val canonical = A2UIChartRenderOptions.from(raw)
        val legacy = A2UIChartOptions.from(raw)
        assertEquals(listOf(canonical.showLegend, canonical.showGrid, canonical.showXAxis, canonical.showYAxis, canonical.smooth,
            canonical.showPoints, canonical.stacked, canonical.horizontal, canonical.ringWidth, canonical.centerText),
            listOf(legacy.showLegend, legacy.showGrid, legacy.showXAxis, legacy.showYAxis, legacy.smooth,
                legacy.showPoints, legacy.stacked, legacy.horizontal, legacy.ringWidth, legacy.centerText))
        for (value in listOf(null, raw["animation"], mapOf("durationMs" to Double.NaN), mapOf("mode" to "invalid"))) {
            val animation = A2UIChartRenderAnimationOptions.from(value)
            val typed = A2UIChartAnimationOptions.from(value)
            assertEquals(listOf(animation.enabled, animation.mode, animation.durationMs, animation.easing.name, animation.animateDataChange, animation.isActive),
                listOf(typed.enabled, typed.mode, typed.durationMs, typed.easing.name, typed.animateDataChange, typed.isActive))
        }
        assertEquals(canonical.animation.easing.name, legacy.animation.easing.name)
    }

    @Test fun neutralOptionsPreserveValidatedDefaultsAndAnimationEasing() {
        val options = A2UIChartRenderOptions.from(mapOf("showLegend" to false, "horizontal" to true, "stacked" to true, "ringWidth" to 12,
            "animation" to mapOf("durationMs" to 300, "easing" to "easeIn", "animateDataChange" to false)))
        assertFalse(options.showLegend)
        assertTrue(options.horizontal && options.stacked && options.animation.isActive)
        assertEquals(12f, options.ringWidth)
        assertEquals(300, options.animation.durationMs)
        assertFalse(options.animation.animateDataChange)
        assertEquals(0.25f, options.animation.easing.apply(0.5f))
        assertEquals(800, A2UIChartRenderAnimationOptions.from(mapOf("durationMs" to 0.5)).durationMs)
        assertFalse(A2UIChartRenderAnimationOptions.from(mapOf("mode" to "none")).isActive)
        for (easing in A2UIChartEasing.entries) {
            assertEquals(0f, easing.apply(0f))
            assertEquals(1f, easing.apply(1f))
            assertEquals(1f, easing.apply(Float.NaN))
        }
    }
}
