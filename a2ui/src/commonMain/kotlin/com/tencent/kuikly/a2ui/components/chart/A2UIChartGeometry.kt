package com.tencent.kuikly.a2ui.components.chart

import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel as A2UIChartData
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions as A2UIChartOptions
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRadarData as A2UIRadarData
import com.tencent.kuikly.a2ui.components.chart.A2UIChartSeries as ChartSeries
import com.tencent.kuikly.a2ui.components.chart.A2UIChartSlice as ChartSlice
import com.tencent.kuiklybase.chart.core.animation.chartSweepWithProgress
import com.tencent.kuiklybase.chart.core.animation.chartXWithProgress
import com.tencent.kuiklybase.chart.core.animation.chartYWithProgress
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Renderer-independent geometry. Coordinates and hit regions use the same viewport units. */
data class A2UIChartCoordinate(val x: Float, val y: Float)

data class A2UIChartRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    fun contains(x: Float, y: Float): Boolean = width > 0f && height > 0f && x >= left && x <= right && y >= top && y <= bottom
}

/** Double precision avoids overflow for opposite Float extrema and stacked totals. */
data class A2UIChartRange(val min: Double, val max: Double) {
    init { require(min.isFinite() && max.isFinite() && max > min) }
    fun fraction(value: Double): Float {
        if (value.isNaN() || value <= min) return 0f
        if (value >= max) return 1f
        val span = max - min
        val result = if (span.isFinite()) (value - min) / span else {
            val scale = kotlin.math.max(abs(min), abs(max))
            (value / scale - min / scale) / (max / scale - min / scale)
        }
        return result.coerceIn(0.0, 1.0).toFloat()
    }
}

data class A2UIChartHit(val seriesIndex: Int, val pointIndex: Int, val label: String)
data class A2UIChartMarker(val position: A2UIChartCoordinate, val color: Long, val radius: Float, val hit: A2UIChartHit, val visible: Boolean)
data class A2UIChartPath(val points: List<A2UIChartCoordinate>, val color: Long, val closed: Boolean = false, val fill: Boolean = false, val baseline: Float? = null)
data class A2UIChartBar(val rect: A2UIChartRect, val color: Long, val hit: A2UIChartHit)
data class A2UIChartSector(val center: A2UIChartCoordinate, val radius: Float, val innerRadius: Float, val startAngle: Float, val sweepAngle: Float, val color: Long, val hit: A2UIChartHit)
data class A2UIChartTick(val position: A2UIChartCoordinate, val text: String, val xAxis: Boolean)

data class A2UIChartScene(
    val plot: A2UIChartRect = A2UIChartRect(0f, 0f, 0f, 0f),
    val hasData: Boolean = false,
    val xRange: A2UIChartRange? = null,
    val yRange: A2UIChartRange? = null,
    val paths: List<A2UIChartPath> = emptyList(),
    val markers: List<A2UIChartMarker> = emptyList(),
    val bars: List<A2UIChartBar> = emptyList(),
    val sectors: List<A2UIChartSector> = emptyList(),
    val grid: List<List<A2UIChartCoordinate>> = emptyList(),
    val axes: List<List<A2UIChartCoordinate>> = emptyList(),
    val ticks: List<A2UIChartTick> = emptyList(),
) {
    /** Empty pixels, doughnut holes, zero bars and not-yet-revealed sectors never dispatch. */
    fun hitTest(x: Float, y: Float, tolerance: Float = 10f): A2UIChartHit? {
        if (!hasData || !x.isFinite() || !y.isFinite() || !plot.contains(x, y)) return null
        bars.asReversed().firstOrNull { it.rect.contains(x, y) }?.let { return it.hit }
        sectors.asReversed().firstOrNull { sector ->
            val dx = x.toDouble() - sector.center.x
            val dy = y.toDouble() - sector.center.y
            val distance = hypot(dx, dy)
            val angle = ((atan2(dy, dx) * 180.0 / PI - sector.startAngle) % 360.0 + 360.0) % 360.0
            sector.sweepAngle > 0f && distance <= sector.radius && distance >= sector.innerRadius &&
                (sector.sweepAngle >= 360f || angle < sector.sweepAngle)
        }?.let { return it.hit }
        val safeTolerance = tolerance.takeIf { it.isFinite() && it >= 0f } ?: 0f
        return markers.asReversed().map { marker ->
            marker to hypot(x.toDouble() - marker.position.x, y.toDouble() - marker.position.y)
        }.filter { (marker, distance) -> distance <= max(marker.radius, safeTolerance) }
            .minByOrNull { it.second }?.first?.hit
    }
}

object A2UIChartGeometry {
    fun range(values: List<Double>, includeZero: Boolean = false): A2UIChartRange {
        val finite = values.filter { it.isFinite() }
        var low = finite.minOrNull() ?: 0.0
        var high = finite.maxOrNull() ?: 1.0
        if (includeZero) { low = min(0.0, low); high = max(0.0, high) }
        if (low == high) {
            val margin = max(1.0, abs(low) * 0.1)
            low = (low - margin).coerceAtLeast(-Double.MAX_VALUE)
            high = (high + margin).coerceAtMost(Double.MAX_VALUE)
        }
        return A2UIChartRange(low, high)
    }

    fun build(
        type: String,
        width: Float,
        height: Float,
        options: A2UIChartOptions,
        series: List<ChartSeries> = emptyList(),
        slices: List<ChartSlice> = emptyList(),
        radar: A2UIRadarData = A2UIRadarData(),
        padding: Float = 8f,
        pointRadius: Float = 3f,
        scatterRadius: Float = 4f,
        progress: Float = 1f,
    ): A2UIChartScene {
        if (type !in A2UIChartData.types || !width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return A2UIChartScene()
        val inset = padding.takeIf { it.isFinite() && it >= 0f }?.coerceAtMost(min(width, height) / 4f) ?: 0f
        val cartesian = type !in setOf("pie", "doughnut", "radar")
        val plot = A2UIChartRect(inset + if (cartesian && options.showYAxis) min(44f, width / 4f) else 0f,
            inset, width - inset, height - inset - if (cartesian && options.showXAxis) min(24f, height / 4f) else 0f)
        if (plot.width <= 0f || plot.height <= 0f) return A2UIChartScene()
        val fraction = progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        val radius = pointRadius.takeIf { it.isFinite() && it >= 0f } ?: 3f
        val scatter = scatterRadius.takeIf { it.isFinite() && it >= 0f } ?: 4f
        return when (type) {
            "pie", "doughnut" -> polar(type, plot, slices, options, fraction)
            "radar" -> radar(plot, radar, options, radius, fraction)
            "bar" -> bars(plot, series, options, fraction)
            else -> cartesian(type, plot, series, options, if (type == "scatter") scatter else radius, fraction)
        }
    }

    private fun polar(type: String, plot: A2UIChartRect, slices: List<ChartSlice>, options: A2UIChartOptions, progress: Float): A2UIChartScene {
        val total = slices.sumOf { if (it.value.isFinite() && it.value > 0f) it.value.toDouble() else 0.0 }
        if (total <= 0.0) return A2UIChartScene(plot)
        val center = A2UIChartCoordinate(plot.left + plot.width / 2f, plot.top + plot.height / 2f)
        val radius = min(plot.width, plot.height) / 2f
        val ringWidth = options.ringWidth.takeIf { it.isFinite() && it > 0f } ?: 0f
        val inner = if (type == "doughnut" && ringWidth > 0f) (radius - ringWidth).coerceAtLeast(0f) else 0f
        val reveal = chartSweepWithProgress(360f, progress).toDouble()
        var consumed = 0.0
        val sectors = slices.mapIndexedNotNull { index, slice ->
            if (!slice.value.isFinite() || slice.value <= 0f) return@mapIndexedNotNull null
            val sweep = slice.value.toDouble() / total * 360.0
            val visible = min(sweep, max(0.0, reveal - consumed)).toFloat()
            val sector = A2UIChartSector(center, radius, inner, (consumed - 90.0).toFloat(), visible, slice.color, A2UIChartHit(0, index, slice.label))
            consumed += sweep
            sector.takeIf { visible > 0f }
        }
        return A2UIChartScene(plot, true, sectors = sectors)
    }

    private fun validSeries(series: List<ChartSeries>): List<ChartSeries> = series.map { item ->
        item.copy(points = item.points.filter { it.x.isFinite() && it.y.isFinite() })
    }

    private fun cartesian(type: String, plot: A2UIChartRect, source: List<ChartSeries>, options: A2UIChartOptions, radius: Float, progress: Float): A2UIChartScene {
        val series = validSeries(source)
        val points = series.flatMap { it.points }
        if (points.isEmpty()) return A2UIChartScene(plot)
        val xRange = range(points.map { it.x.toDouble() })
        val yRange = range(points.map { it.y.toDouble() }, type == "area")
        fun x(value: Double) = plot.left + xRange.fraction(value) * plot.width
        fun y(value: Double) = plot.bottom - yRange.fraction(value) * plot.height
        val baseline = y(0.0)
        val markers = mutableListOf<A2UIChartMarker>()
        val paths = series.mapIndexedNotNull { seriesIndex, item ->
            val coordinates = item.points.mapIndexed { pointIndex, point ->
                val position = A2UIChartCoordinate(x(point.x.toDouble()), chartYWithProgress(y(point.y.toDouble()), baseline, progress))
                markers.add(A2UIChartMarker(position, point.resolveColor(item.color), radius, A2UIChartHit(seriesIndex, pointIndex, point.label),
                    type == "scatter" || (options.showPoints ?: (type == "line"))))
                position
            }
            if (type == "scatter" || coordinates.isEmpty()) null
            else A2UIChartPath(coordinates, item.color, fill = type == "area", baseline = if (type == "area") baseline else null)
        }
        val decoration = decorations(plot, xRange, yRange, options)
        return A2UIChartScene(plot, true, xRange, yRange, paths, markers, grid = decoration.grid, axes = decoration.axes, ticks = decoration.ticks)
    }

    private data class BarValue(val seriesIndex: Int, val pointIndex: Int, val category: Float, val from: Double, val to: Double)

    private fun bars(plot: A2UIChartRect, source: List<ChartSeries>, options: A2UIChartOptions, progress: Float): A2UIChartScene {
        val series = validSeries(source)
        val categories = series.flatMap { it.points }.map { it.x }.distinct().sorted()
        if (categories.isEmpty()) return A2UIChartScene(plot)
        val positive = mutableMapOf<Float, Double>()
        val negative = mutableMapOf<Float, Double>()
        val values = series.flatMapIndexed { seriesIndex, item -> item.points.mapIndexed { pointIndex, point ->
            val y = point.y.toDouble()
            val totals = if (y >= 0.0) positive else negative
            val from = if (options.stacked) totals[point.x] ?: 0.0 else 0.0
            val to = from + y
            if (options.stacked) totals[point.x] = to
            BarValue(seriesIndex, pointIndex, point.x, from, to)
        } }
        val valueRange = range(values.flatMap { listOf(it.from, it.to) }, true)
        val categoryRange = A2UIChartRange(-0.5, categories.size - 0.5)
        val categoryIndexes = categories.withIndex().associate { it.value to it.index }
        val band = (if (options.horizontal) plot.height else plot.width) / categories.size
        val seriesCount = series.count { it.points.isNotEmpty() }.coerceAtLeast(1)
        val slots = series.withIndex().filter { it.value.points.isNotEmpty() }.mapIndexed { slot, item -> item.index to slot }.toMap()
        val thickness = band * 0.8f / if (options.stacked) 1 else seriesCount
        fun valuePosition(value: Double) = if (options.horizontal) plot.left + valueRange.fraction(value) * plot.width else plot.bottom - valueRange.fraction(value) * plot.height
        val baseline = valuePosition(0.0)
        val bars = values.map { value ->
            val item = series[value.seriesIndex]
            val point = item.points[value.pointIndex]
            val category = categoryIndexes.getValue(value.category)
            val start = (if (options.horizontal) plot.top else plot.left) + category * band + band * 0.1f + if (options.stacked) 0f else slots.getValue(value.seriesIndex) * thickness
            val from = if (options.horizontal) chartXWithProgress(valuePosition(value.from), baseline, progress) else chartYWithProgress(valuePosition(value.from), baseline, progress)
            val to = if (options.horizontal) chartXWithProgress(valuePosition(value.to), baseline, progress) else chartYWithProgress(valuePosition(value.to), baseline, progress)
            val rect = if (options.horizontal) A2UIChartRect(min(from, to), start, max(from, to), start + thickness)
                else A2UIChartRect(start, min(from, to), start + thickness, max(from, to))
            A2UIChartBar(rect, point.resolveColor(item.color), A2UIChartHit(value.seriesIndex, value.pointIndex, point.label))
        }
        val xRange = if (options.horizontal) valueRange else categoryRange
        val yRange = if (options.horizontal) categoryRange else valueRange
        val decoration = decorations(plot, xRange, yRange, options, categories, series, options.horizontal)
        return A2UIChartScene(plot, true, xRange, yRange, bars = bars, grid = decoration.grid, axes = decoration.axes, ticks = decoration.ticks)
    }

    private fun decorations(plot: A2UIChartRect, x: A2UIChartRange, y: A2UIChartRange, options: A2UIChartOptions,
        categories: List<Float>? = null, series: List<ChartSeries> = emptyList(), horizontal: Boolean = false): A2UIChartScene {
        val grid = mutableListOf<List<A2UIChartCoordinate>>()
        val ticks = mutableListOf<A2UIChartTick>()
        val axes = mutableListOf<List<A2UIChartCoordinate>>()
        if (options.showXAxis) axes.add(listOf(A2UIChartCoordinate(plot.left, plot.bottom), A2UIChartCoordinate(plot.right, plot.bottom)))
        if (options.showYAxis) axes.add(listOf(A2UIChartCoordinate(plot.left, plot.top), A2UIChartCoordinate(plot.left, plot.bottom)))
        for (index in 0..4) {
            val fraction = index / 4f
            val px = plot.left + fraction * plot.width
            val py = plot.bottom - fraction * plot.height
            if (options.showGrid) {
                if (categories == null || horizontal) grid.add(listOf(A2UIChartCoordinate(px, plot.top), A2UIChartCoordinate(px, plot.bottom)))
                if (categories == null || !horizontal) grid.add(listOf(A2UIChartCoordinate(plot.left, py), A2UIChartCoordinate(plot.right, py)))
            }
            if (options.showXAxis && (categories == null || horizontal)) ticks.add(A2UIChartTick(A2UIChartCoordinate(px, plot.bottom), format(x.min + (x.max - x.min) * fraction), true))
            if (options.showYAxis && (categories == null || !horizontal)) ticks.add(A2UIChartTick(A2UIChartCoordinate(plot.left, py), format(y.min + (y.max - y.min) * fraction), false))
        }
        if (categories != null && if (horizontal) options.showYAxis else options.showXAxis) {
            val maxLabels = ((if (horizontal) plot.height / 24f else plot.width / 64f).toInt()).coerceAtLeast(1)
            val stride = ((categories.size + maxLabels - 1) / maxLabels).coerceAtLeast(1)
            categories.forEachIndexed { index, category ->
                if (index % stride != 0) return@forEachIndexed
                val fraction = (index + 0.5f) / categories.size
                val position = if (horizontal) A2UIChartCoordinate(plot.left, plot.top + fraction * plot.height)
                    else A2UIChartCoordinate(plot.left + fraction * plot.width, plot.bottom)
                val label = series.asSequence().flatMap { it.points.asSequence() }.firstOrNull { it.x == category && it.label.isNotEmpty() }?.label ?: format(category.toDouble())
                ticks.add(A2UIChartTick(position, label, !horizontal))
            }
        }
        return A2UIChartScene(plot, grid = grid, axes = axes, ticks = ticks)
    }

    private fun radar(plot: A2UIChartRect, data: A2UIRadarData, options: A2UIChartOptions, radius: Float, progress: Float): A2UIChartScene {
        if (data.dimensions.size < 3 || data.dimensions.any { !it.maxValue.isFinite() || it.maxValue <= 0f }) return A2UIChartScene(plot)
        val series = data.series.filter { it.values.size == data.dimensions.size && it.values.all { value -> value.isFinite() && value >= 0f } }
        if (series.isEmpty()) return A2UIChartScene(plot)
        val center = A2UIChartCoordinate(plot.left + plot.width / 2f, plot.top + plot.height / 2f)
        val outerRadius = min(plot.width, plot.height) * 0.4f
        fun vertex(index: Int, fraction: Float): A2UIChartCoordinate {
            val angle = -PI / 2.0 + 2.0 * PI * index / data.dimensions.size
            return A2UIChartCoordinate(center.x + (cos(angle) * outerRadius * fraction).toFloat(), center.y + (sin(angle) * outerRadius * fraction).toFloat())
        }
        val grid = if (options.showGrid) (1..4).map { level -> (data.dimensions.indices.map { vertex(it, level / 4f) }).let { it + it.first() } } else emptyList()
        val axes = if (options.showGrid) data.dimensions.indices.map { listOf(center, vertex(it, 1f)) } else emptyList()
        val markers = mutableListOf<A2UIChartMarker>()
        val paths = series.mapIndexed { seriesIndex, item ->
            val points = item.values.mapIndexed { index, value ->
                val fraction = (value.toDouble() / data.dimensions[index].maxValue).coerceIn(0.0, 1.0).toFloat()
                val target = vertex(index, fraction)
                val position = A2UIChartCoordinate(chartXWithProgress(target.x, center.x, progress), chartYWithProgress(target.y, center.y, progress))
                markers.add(A2UIChartMarker(position, item.color, radius, A2UIChartHit(seriesIndex, index, data.dimensions[index].label), options.showPoints ?: true))
                position
            }
            A2UIChartPath(points, item.color, closed = true, fill = true)
        }
        val ticks = data.dimensions.mapIndexed { index, dimension -> A2UIChartTick(vertex(index, 1.15f), dimension.label, true) }
        return A2UIChartScene(plot, true, paths = paths, markers = markers, grid = grid, axes = axes, ticks = ticks)
    }

    private fun format(value: Double): String {
        if (value == 0.0) return "0"
        if (abs(value) >= 1e7 || abs(value) < 0.001) return value.toString()
        val rounded = kotlin.math.round(value * 100.0) / 100.0
        return if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString() else rounded.toString()
    }
}
