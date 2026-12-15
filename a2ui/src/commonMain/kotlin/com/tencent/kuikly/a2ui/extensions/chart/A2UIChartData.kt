package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuiklybase.chart.model.ChartDataPoint
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuiklybase.chart.model.ChartSeries
import com.tencent.kuiklybase.chart.model.ChartSlice
import com.tencent.kuiklybase.chart.model.RadarDimension
import com.tencent.kuiklybase.chart.model.RadarSeries

internal data class A2UIRadarData(
    val dimensions: List<RadarDimension> = emptyList(),
    val series: List<RadarSeries> = emptyList(),
)

internal object A2UIChartData {
    private fun seriesColor(index: Int, resolver: A2UIThemeResolver): Long =
        color(resolver.color(if (index < 10) "chart_series_${index + 1}" else "chart_series_others"), resolver) ?: 0L
    val types = setOf("pie", "doughnut", "line", "area", "bar", "scatter", "radar")

    fun slices(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): List<ChartSlice> {
        rejectSourceColors(value)
        return (value as? List<*>)?.mapIndexedNotNull { index, entry ->
            val item = entry as? Map<*, *> ?: return@mapIndexedNotNull null
            val label = item["label"] as? String ?: return@mapIndexedNotNull null
            val amount = number(item["value"]) ?: return@mapIndexedNotNull null
            if (amount < 0f) return@mapIndexedNotNull null
            ChartSlice(label, amount, seriesColor(index, resolver))
        }.orEmpty()
    }

    fun series(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): List<ChartSeries> {
        rejectSourceColors(value)
        return (value as? List<*>)?.mapIndexedNotNull { index, entry ->
            val item = entry as? Map<*, *> ?: return@mapIndexedNotNull null
            val name = item["name"] as? String ?: return@mapIndexedNotNull null
            val rawPoints = item["points"] as? List<*> ?: return@mapIndexedNotNull null
            val seriesColor = seriesColor(index, resolver)
            val points = rawPoints.mapNotNull { raw ->
                val point = raw as? Map<*, *> ?: return@mapNotNull null
                val x = number(point["x"]) ?: return@mapNotNull null
                val y = number(point["y"]) ?: return@mapNotNull null
                ChartDataPoint(point["label"] as? String ?: "", x, y, seriesColor)
            }
            ChartSeries(name, points, seriesColor)
        }.orEmpty()
    }

    fun radar(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): A2UIRadarData {
        rejectSourceColors(value)
        val data = value as? Map<*, *> ?: return A2UIRadarData()
        val rawDimensions = data["dimensions"] as? List<*> ?: return A2UIRadarData()
        if (rawDimensions.size < 3) return A2UIRadarData()
        val dimensions = rawDimensions.map { raw ->
            val dimension = raw as? Map<*, *> ?: return A2UIRadarData()
            val label = dimension["label"] as? String ?: return A2UIRadarData()
            val maxValue = number(dimension["maxValue"])?.takeIf { it > 0f } ?: return A2UIRadarData()
            RadarDimension(label, maxValue)
        }
        val series = (data["series"] as? List<*>)?.mapIndexedNotNull { index, raw ->
            val item = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            val name = item["name"] as? String ?: return@mapIndexedNotNull null
            val rawValues = item["values"] as? List<*> ?: return@mapIndexedNotNull null
            if (rawValues.size != dimensions.size) return@mapIndexedNotNull null
            val values = rawValues.map { number(it)?.takeIf { it >= 0f } }
            if (values.any { it == null }) return@mapIndexedNotNull null
            RadarSeries(name, values.filterNotNull(), seriesColor(index, resolver))
        }.orEmpty()
        return A2UIRadarData(dimensions, series)
    }

    private fun rejectSourceColors(value: Any?, path: String = "chartData") {
        when (value) {
            is Map<*, *> -> value.forEach { (key, child) ->
                val childPath = "$path.$key"
                require(key != "color") { "$childPath is not allowed; chart colors are assigned by the client theme" }
                rejectSourceColors(child, childPath)
            }
            is List<*> -> value.forEachIndexed { index, child -> rejectSourceColors(child, "$path[$index]") }
        }
    }

    fun color(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): Long? {
        if (value is Number) return value.toLong()
        val raw = value as? String ?: return null
        raw.toLongOrNull()?.let { return it }
        val resolved = if (raw.startsWith("#")) raw else try { resolver.color(raw) } catch (_: IllegalArgumentException) { return null }
        val hex = resolved.takeIf { it.startsWith("#") }?.drop(1) ?: return null
        if (hex.length != 6 && hex.length != 8) return null
        val number = hex.toLongOrNull(16) ?: return null
        return if (hex.length == 6) number or 0xFF000000L else number
    }

    private fun number(value: Any?): Float? = (value as? Number)?.toFloat()?.takeIf { it.isFinite() }
}

internal data class A2UIChartOptions(
    val showLegend: Boolean = true,
    val showGrid: Boolean = true,
    val showXAxis: Boolean = true,
    val showYAxis: Boolean = true,
    val smooth: Boolean = false,
    val showPoints: Boolean? = null,
    val stacked: Boolean = false,
    val horizontal: Boolean = false,
    val ringWidth: Float = A2UITheme.globalResolver.shape("chart_ring_width"),
    val centerText: String = "",
    val animation: A2UIChartAnimationOptions = A2UIChartAnimationOptions(),
) {
    companion object {
        fun from(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): A2UIChartOptions {
            val options = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
            return A2UIChartOptions(
                showLegend = options["showLegend"] as? Boolean ?: true,
                showGrid = options["showGrid"] as? Boolean ?: true,
                showXAxis = options["showXAxis"] as? Boolean ?: true,
                showYAxis = options["showYAxis"] as? Boolean ?: true,
                smooth = options["smooth"] as? Boolean ?: false,
                showPoints = options["showPoints"] as? Boolean,
                stacked = options["stacked"] as? Boolean ?: false,
                horizontal = options["horizontal"] as? Boolean ?: false,
                ringWidth = (options["ringWidth"] as? Number)?.toFloat()?.takeIf { it.isFinite() && it >= 0f } ?: resolver.shape("chart_ring_width"),
                centerText = options["centerText"] as? String ?: "",
                animation = A2UIChartAnimationOptions.from(options["animation"]),
            )
        }
    }
}
