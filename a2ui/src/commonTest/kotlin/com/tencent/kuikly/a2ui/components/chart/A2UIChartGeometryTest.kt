package com.tencent.kuikly.a2ui.components.chart

import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel as A2UIChartData
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions as A2UIChartOptions
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRadarData as A2UIRadarData
import com.tencent.kuikly.a2ui.components.chart.A2UIChartPoint as ChartDataPoint
import com.tencent.kuikly.a2ui.components.chart.A2UIChartSeries as ChartSeries
import com.tencent.kuikly.a2ui.components.chart.A2UIChartSlice as ChartSlice
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRadarDimension as RadarDimension
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRadarSeries as RadarSeries
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIChartGeometryTest {
    private val options = A2UIChartOptions(showLegend = false, ringWidth = 20f)
    private val color = 0xFF123456L
    private fun series(vararg coordinates: Pair<Float, Float>, name: String = "S") = ChartSeries(name,
        coordinates.mapIndexed { index, (x, y) -> ChartDataPoint("P$index", x, y) }, color)
    private fun scene(type: String, series: List<ChartSeries> = emptyList(), slices: List<ChartSlice> = emptyList(),
        radar: A2UIRadarData = A2UIRadarData(), options: A2UIChartOptions = this.options, progress: Float = 1f) =
        A2UIChartGeometry.build(type, 320f, 240f, options, series, slices, radar, progress = progress)
    private fun close(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 0.001f, "$expected != $actual")
    private fun radarData(values: List<Float> = listOf(50f, 70f, 100f)) = A2UIRadarData(
        listOf(RadarDimension("A", 100f), RadarDimension("B", 100f), RadarDimension("C", 100f)), listOf(RadarSeries("S", values, color)))
    private fun assertFinite(scene: A2UIChartScene) {
        val points = scene.paths.flatMap { it.points } + scene.markers.map { it.position } + scene.grid.flatten() + scene.axes.flatten()
        points.forEach { assertTrue(it.x.isFinite() && it.y.isFinite(), it.toString()) }
        scene.bars.forEach { assertTrue(listOf(it.rect.left, it.rect.top, it.rect.right, it.rect.bottom).all { value -> value.isFinite() }) }
        scene.sectors.forEach { assertTrue(listOf(it.radius, it.innerRadius, it.startAngle, it.sweepAngle).all { value -> value.isFinite() }) }
        assertTrue(scene.ticks.none { it.text.contains("Infinity") || it.text.contains("NaN") })
    }

    @Test fun everyTypeHasRealEmptyStateWithoutFakeGeometryOrHitTargets() {
        for (type in A2UIChartData.types) {
            val result = scene(type)
            assertFalse(result.hasData, type)
            assertTrue(result.paths.isEmpty() && result.markers.isEmpty() && result.bars.isEmpty() && result.sectors.isEmpty(), type)
            assertNull(result.hitTest(100f, 100f), type)
        }
        for (type in listOf("pie", "doughnut")) {
            assertFalse(scene(type, slices = listOf(ChartSlice("zero", 0f, color))).hasData)
            assertFalse(scene(type, slices = listOf(ChartSlice("negative", -1f, color), ChartSlice("invalid", Float.NaN, color))).hasData)
        }
        assertFalse(scene("line", listOf(series())).hasData)
        assertFalse(scene("line", listOf(series(Float.NaN to 2f, 1f to Float.POSITIVE_INFINITY))).hasData)
    }

    @Test fun invalidViewportAndUnknownTypeNeverCreateInvalidGeometry() {
        for ((width, height) in listOf(0f to 240f, 320f to 0f, -1f to 240f, Float.NaN to 240f, 320f to Float.POSITIVE_INFINITY)) {
            val result = A2UIChartGeometry.build("line", width, height, options, listOf(series(0f to 1f)))
            assertFalse(result.hasData)
            assertNull(result.hitTest(1f, 1f))
        }
        assertFalse(scene("unsupported", listOf(series(0f to 1f))).hasData)
        assertFinite(A2UIChartGeometry.build("line", 1f, 1f, options, listOf(series(0f to 1f)), padding = 100f))
    }

    @Test fun equalCoordinatesUseNonZeroRangesAndMapToCenter() {
        val result = scene("line", listOf(series(7f to 4f)))
        val x = assertNotNull(result.xRange)
        val y = assertNotNull(result.yRange)
        assertTrue(x.min < 7.0 && x.max > 7.0)
        assertTrue(y.min < 4.0 && y.max > 4.0)
        val point = result.markers.single().position
        close(result.plot.left + result.plot.width / 2f, point.x)
        close(result.plot.top + result.plot.height / 2f, point.y)
        assertEquals(0, assertNotNull(result.hitTest(point.x, point.y)).pointIndex)
    }

    @Test fun publicRangeMappingHandlesDoubleExtremaAndNonFiniteQueries() {
        val wide = A2UIChartGeometry.range(listOf(-Double.MAX_VALUE, Double.MAX_VALUE))
        assertEquals(0f, wide.fraction(-Double.MAX_VALUE))
        assertEquals(0.5f, wide.fraction(0.0))
        assertEquals(1f, wide.fraction(Double.MAX_VALUE))
        assertEquals(0f, wide.fraction(Double.NaN))
        assertEquals(0f, wide.fraction(Double.NEGATIVE_INFINITY))
        assertEquals(1f, wide.fraction(Double.POSITIVE_INFINITY))
        for (value in listOf(Double.MAX_VALUE, -Double.MAX_VALUE)) {
            val single = A2UIChartGeometry.range(listOf(value))
            assertTrue(single.min.isFinite() && single.max.isFinite() && single.max > single.min)
            assertTrue(single.fraction(value).isFinite())
        }
    }

    @Test fun oppositeFloatExtremaAndLargeStackedSumsRemainFinite() {
        val values = listOf(series(-Float.MAX_VALUE to -Float.MAX_VALUE, Float.MAX_VALUE to Float.MAX_VALUE))
        for (type in listOf("line", "area", "scatter", "bar")) {
            val result = scene(type, values)
            assertTrue(result.hasData)
            assertFinite(result)
        }
        val stacked = scene("bar", List(4) { series(0f to Float.MAX_VALUE) }, options = options.copy(stacked = true))
        assertTrue(assertNotNull(stacked.yRange).max > Float.MAX_VALUE.toDouble())
        assertFinite(stacked)
        val polar = scene("pie", slices = List(4) { ChartSlice("S$it", Float.MAX_VALUE, color) })
        close(360f, polar.sectors.sumOf { it.sweepAngle.toDouble() }.toFloat())
        assertFinite(polar)
    }

    @Test fun lineAndAreaUseOriginalPointOrderAndTypeSpecificMarkerDefaults() {
        val source = listOf(series(3f to 2f, 1f to -2f, 2f to 4f))
        val line = scene("line", source)
        val area = scene("area", source)
        val scatter = scene("scatter", source, options = options.copy(showPoints = false))
        assertEquals(3, line.paths.single().points.size)
        assertTrue(line.paths.single().points[0].x > line.paths.single().points[1].x)
        assertTrue(line.markers.all { it.visible })
        assertFalse(line.paths.single().fill)
        assertTrue(area.paths.single().fill)
        assertNotNull(area.paths.single().baseline)
        assertTrue(area.markers.none { it.visible })
        assertTrue(scatter.paths.isEmpty())
        assertTrue(scatter.markers.all { it.visible && it.radius == 4f })
        assertTrue(scene("area", source, options = options.copy(showPoints = true)).markers.all { it.visible })
        assertTrue(scene("line", source, options = options.copy(showPoints = false)).markers.none { it.visible })
    }

    @Test fun cartesianDisplayOptionsRemoveOnlyRequestedGridAxesAndTicks() {
        val source = listOf(series(0f to 1f, 1f to 2f))
        val result = scene("line", source, options = options.copy(showGrid = false, showXAxis = false, showYAxis = false))
        assertTrue(result.hasData)
        assertTrue(result.grid.isEmpty() && result.axes.isEmpty() && result.ticks.isEmpty())
        assertEquals(8f, result.plot.left)
        val xOnly = scene("line", source, options = options.copy(showYAxis = false))
        assertEquals(1, xOnly.axes.size)
        assertTrue(xOnly.ticks.all { it.xAxis })
    }

    @Test fun pointHitTestingUsesNearestDataPointAndRejectsBlankPixelsAndNonFiniteTouches() {
        val result = scene("scatter", listOf(series(0f to 0f, 2f to 2f)))
        result.markers.forEach { marker -> assertEquals(marker.hit, result.hitTest(marker.position.x, marker.position.y)) }
        assertNull(result.hitTest(result.plot.left + result.plot.width / 2f, result.plot.top + result.plot.height / 2f))
        assertNull(result.hitTest(0f, 0f))
        assertNull(result.hitTest(Float.NaN, 0f))
        assertNull(result.hitTest(Float.POSITIVE_INFINITY, 0f))
        assertNull(result.hitTest(100f, Float.NEGATIVE_INFINITY))
    }

    @Test fun pieSectorHitTestingRespectsSliceOrderAngleAndRemovedZeroSlices() {
        val result = scene("pie", slices = listOf(ChartSlice("zero", 0f, color), ChartSlice("A", 1f, color), ChartSlice("B", 3f, color)))
        assertEquals(listOf(1, 2), result.sectors.map { it.hit.pointIndex })
        close(-90f, result.sectors.first().startAngle)
        close(90f, result.sectors.first().sweepAngle)
        result.sectors.forEach { sector ->
            val angle = (sector.startAngle + sector.sweepAngle / 2f) * PI / 180.0
            val x = sector.center.x + (cos(angle) * sector.radius / 2f).toFloat()
            val y = sector.center.y + (sin(angle) * sector.radius / 2f).toFloat()
            assertEquals(sector.hit, result.hitTest(x, y))
        }
        assertNull(result.hitTest(result.plot.left, result.plot.top))
    }

    @Test fun doughnutHoleIsNeverHitAndRingWidthIsClampedToRadius() {
        val source = listOf(ChartSlice("A", 1f, color))
        val result = scene("doughnut", slices = source)
        val sector = result.sectors.single()
        assertTrue(sector.innerRadius > 0f)
        assertNull(result.hitTest(sector.center.x, sector.center.y))
        assertEquals(sector.hit, result.hitTest(sector.center.x + (sector.radius + sector.innerRadius) / 2f, sector.center.y))
        assertEquals(0f, scene("doughnut", slices = source, options = options.copy(ringWidth = 1000f)).sectors.single().innerRadius)
        assertEquals(0f, scene("pie", slices = source, options = options.copy(ringWidth = 1000f)).sectors.single().innerRadius)
        assertEquals(0f, scene("doughnut", slices = source, options = options.copy(ringWidth = 0f)).sectors.single().innerRadius)
    }

    @Test fun radialSweepDoesNotHitNotYetRevealedSlices() {
        val source = listOf(ChartSlice("A", 1f, color), ChartSlice("B", 1f, color))
        assertTrue(scene("pie", slices = source, progress = 0f).sectors.isEmpty())
        val quarter = scene("pie", slices = source, progress = 0.25f)
        assertEquals(1, quarter.sectors.size)
        val sector = quarter.sectors.single()
        close(90f, sector.sweepAngle)
        assertNull(quarter.hitTest(sector.center.x - sector.radius / 2f, sector.center.y))
        close(360f, scene("pie", slices = source).sectors.sumOf { it.sweepAngle.toDouble() }.toFloat())
    }

    @Test fun groupedBarsUseSameCategoriesAcrossMissingPointsAndEmptySeries() {
        val result = scene("bar", listOf(series(), series(0f to 2f, 2f to 3f), series(2f to 4f)))
        assertEquals(3, result.bars.size)
        val secondCategory = result.bars.filter { it.hit.pointIndex == 1 || it.hit.seriesIndex == 2 }
        assertEquals(2, secondCategory.size)
        close(secondCategory[0].rect.right, secondCategory[1].rect.left)
        assertTrue(secondCategory[0].rect.left > result.bars.first().rect.right)
        result.bars.forEach { bar -> assertEquals(bar.hit, result.hitTest((bar.rect.left + bar.rect.right) / 2f, (bar.rect.top + bar.rect.bottom) / 2f)) }
        assertEquals(listOf("P0", "P1"), result.ticks.filter { it.xAxis }.map { it.text })
    }

    @Test fun stackedBarsSeparatePositiveAndNegativeTotalsInsteadOfCancelling() {
        val result = scene("bar", listOf(series(0f to 3f), series(0f to -2f), series(0f to 4f), series(0f to -5f)), options = options.copy(stacked = true))
        assertEquals(A2UIChartRange(-7.0, 7.0), result.yRange)
        val bars = result.bars
        close(bars[0].rect.top, bars[2].rect.bottom)
        close(bars[1].rect.bottom, bars[3].rect.top)
        close(bars[0].rect.bottom, bars[1].rect.top)
        assertTrue(bars.all { it.rect.left == bars.first().rect.left && it.rect.right == bars.first().rect.right })
        bars.forEach { bar -> assertEquals(bar.hit, result.hitTest((bar.rect.left + bar.rect.right) / 2f, (bar.rect.top + bar.rect.bottom) / 2f)) }
    }

    @Test fun horizontalBarsSwapValueAxisAndKeepHitRegionsAtDrawnRects() {
        val result = scene("bar", listOf(series(0f to -3f, 1f to 6f)), options = options.copy(horizontal = true))
        assertEquals(A2UIChartRange(-3.0, 6.0), result.xRange)
        val negative = result.bars[0]
        val positive = result.bars[1]
        close(negative.rect.right, positive.rect.left)
        assertTrue(negative.rect.top < positive.rect.top)
        assertTrue(result.ticks.any { !it.xAxis && it.text == "P0" })
        result.bars.forEach { bar -> assertEquals(bar.hit, result.hitTest((bar.rect.left + bar.rect.right) / 2f, (bar.rect.top + bar.rect.bottom) / 2f)) }
    }

    @Test fun zeroBarsAndNotYetGrownBarsHaveNoHitArea() {
        val zero = scene("bar", listOf(series(0f to 0f)))
        assertTrue(zero.hasData)
        val rect = zero.bars.single().rect
        assertEquals(0f, rect.height)
        assertNull(zero.hitTest((rect.left + rect.right) / 2f, rect.top))
        for (horizontal in listOf(false, true)) {
            val start = scene("bar", listOf(series(0f to 3f)), options = options.copy(horizontal = horizontal), progress = 0f)
            val bar = start.bars.single().rect
            assertNull(start.hitTest((bar.left + bar.right) / 2f, (bar.top + bar.bottom) / 2f))
        }
    }

    @Test fun cartesianGrowthUsesSharedZeroBaselineAndProgressEndpoints() {
        val source = listOf(series(0f to -2f, 1f to 4f))
        val start = scene("area", source, progress = 0f)
        val half = scene("area", source, progress = 0.5f)
        val end = scene("area", source)
        val baseline = assertNotNull(end.paths.single().baseline)
        start.markers.forEach { close(baseline, it.position.y) }
        end.markers.indices.forEach { index ->
            close(end.markers[index].position.x, start.markers[index].position.x)
            close((baseline + end.markers[index].position.y) / 2f, half.markers[index].position.y)
        }
        assertEquals(end, scene("area", source, progress = 2f))
        assertEquals(end, scene("area", source, progress = Float.NaN))
    }

    @Test fun radarClampsAboveDimensionMaxAndUsesVerticesForActions() {
        val result = scene("radar", radar = radarData(listOf(1000f, 70f, 100f)))
        assertTrue(result.hasData)
        assertEquals(4, result.grid.size)
        assertEquals(3, result.axes.size)
        assertEquals(listOf("A", "B", "C"), result.ticks.map { it.text })
        assertTrue(result.paths.single().closed && result.paths.single().fill)
        close(result.grid.last().first().y, result.markers.first().position.y)
        result.markers.forEach { marker -> assertEquals(marker.hit, result.hitTest(marker.position.x, marker.position.y)) }
        assertFinite(result)
        val withoutGrid = scene("radar", radar = radarData(), options = options.copy(showGrid = false, showPoints = false))
        assertTrue(withoutGrid.grid.isEmpty() && withoutGrid.axes.isEmpty())
        assertTrue(withoutGrid.markers.none { it.visible })
    }

    @Test fun malformedRadarIsEmptyAndValidZeroValuesAreNotInvented() {
        assertFalse(scene("radar", radar = radarData().copy(dimensions = radarData().dimensions.take(2))).hasData)
        assertFalse(scene("radar", radar = radarData().copy(dimensions = listOf(RadarDimension("A", 0f)) + radarData().dimensions.drop(1))).hasData)
        assertFalse(scene("radar", radar = radarData(listOf(1f, 2f))).hasData)
        assertFalse(scene("radar", radar = radarData(listOf(1f, -2f, 3f))).hasData)
        assertFalse(scene("radar", radar = radarData(listOf(1f, Float.NaN, 3f))).hasData)
        val zero = scene("radar", radar = radarData(listOf(0f, 0f, 0f)))
        assertTrue(zero.hasData)
        assertEquals(1, zero.markers.map { it.position }.distinct().size)
        val start = scene("radar", radar = radarData(), progress = 0f)
        assertEquals(zero.markers.map { it.position }, start.markers.map { it.position })
    }

    @Test fun dataReplacementRemovesOldGeometryAndOldHitLocations() {
        val before = scene("scatter", listOf(series(0f to 0f, 10f to 10f)))
        val previous = before.markers.last().position
        val replacement = scene("scatter", listOf(series(5f to 5f)))
        assertEquals(1, replacement.markers.size)
        assertNull(replacement.hitTest(previous.x, previous.y))
        val deleted = scene("scatter")
        assertFalse(deleted.hasData)
        assertNull(deleted.hitTest(previous.x, previous.y))
        val polar = scene("pie", slices = listOf(ChartSlice("new", 2f, color)))
        assertEquals(listOf("new"), polar.sectors.map { it.hit.label })
    }

    @Test fun clientThemeRecoloringChangesPaintWithoutMovingGeometryOrHits() {
        val theme = A2UIThemeResolver()
        val data = listOf(mapOf("name" to "S", "points" to listOf(mapOf("x" to 0, "y" to 1), mapOf("x" to 1, "y" to 2))))
        theme.patch("""{"colors":{"chart_series_1":{"light":"#123456","dark":"#123456"}}}""")
        val before = scene("line", A2UIChartData.series(data, theme))
        theme.patch("""{"colors":{"chart_series_1":{"light":"#ABCDEF","dark":"#ABCDEF"}}}""")
        val after = scene("line", A2UIChartData.series(data, theme))
        assertEquals(before.markers.map { it.position }, after.markers.map { it.position })
        assertEquals(before.markers.map { it.hit }, after.markers.map { it.hit })
        assertEquals(0xFF123456L, before.paths.single().color)
        assertEquals(0xFFABCDEFL, after.paths.single().color)
        assertTrue(after.markers.all { it.color == 0xFFABCDEFL })
    }

    @Test fun manyCategoryLabelsAreThinnedWhileEveryBarRemainsPresent() {
        val values = series(*(0 until 100).map { it.toFloat() to (it + 1).toFloat() }.toTypedArray())
        val result = scene("bar", listOf(values))
        assertEquals(100, result.bars.size)
        assertTrue(result.ticks.count { it.xAxis } in 1..5)
        assertFinite(result)
    }

    @Test fun variedFiniteInputsRemainInsidePlotForAllCartesianTypesAndProgresses() {
        val source = listOf(series(*(-20..20).map { it.toFloat() to ((it * 17) % 13).toFloat() }.toTypedArray()))
        for (type in listOf("line", "area", "scatter", "bar")) for (progress in listOf(0f, 0.2f, 0.7f, 1f)) {
            val result = scene(type, source, progress = progress)
            assertFinite(result)
            result.markers.forEach { marker ->
                assertTrue(marker.position.x in result.plot.left..result.plot.right)
                assertTrue(marker.position.y in result.plot.top..result.plot.bottom)
            }
            result.bars.forEach { bar ->
                assertTrue(bar.rect.left >= result.plot.left && bar.rect.right <= result.plot.right)
                assertTrue(bar.rect.top >= result.plot.top && bar.rect.bottom <= result.plot.bottom)
            }
        }
    }
}
