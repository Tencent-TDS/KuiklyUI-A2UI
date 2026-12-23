package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions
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

/** Legacy KuiklyChart typed adapters; parsing belongs exclusively to the neutral model. */
internal object A2UIChartData {
    val types: Set<String> get() = A2UIChartModel.types

    fun slices(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): List<ChartSlice> =
        A2UIChartModel.slices(value, resolver).map { ChartSlice(it.label, it.value, it.color) }

    fun series(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): List<ChartSeries> =
        A2UIChartModel.series(value, resolver).map { series ->
            ChartSeries(series.name, series.points.map { ChartDataPoint(it.label, it.x, it.y, it.color) }, series.color)
        }

    fun radar(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): A2UIRadarData {
        val parsed = A2UIChartModel.radar(value, resolver)
        return A2UIRadarData(parsed.dimensions.map { RadarDimension(it.label, it.maxValue) },
            parsed.series.map { RadarSeries(it.name, it.values, it.color) })
    }

    fun color(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): Long? = A2UIChartModel.color(value, resolver)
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
            val parsed = A2UIChartRenderOptions.from(value, resolver)
            return A2UIChartOptions(parsed.showLegend, parsed.showGrid, parsed.showXAxis, parsed.showYAxis,
                parsed.smooth, parsed.showPoints, parsed.stacked, parsed.horizontal, parsed.ringWidth, parsed.centerText,
                A2UIChartAnimationOptions.fromNeutral(parsed.animation))
        }
    }
}
