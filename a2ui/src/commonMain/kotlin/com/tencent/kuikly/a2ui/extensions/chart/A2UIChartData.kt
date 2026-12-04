package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuiklybase.chart.model.ChartDataPoint
import com.tencent.kuiklybase.chart.model.ChartSeries
import com.tencent.kuiklybase.chart.model.ChartSlice

internal object A2UIChartData {
    private val palette = listOf(0xFF5470C6L, 0xFF91CC75L, 0xFFFAC858L, 0xFFEE6666L, 0xFF73C0DEL, 0xFF3BA272L)
    val types = setOf("pie", "doughnut", "line", "area", "bar", "scatter")

    fun slices(value: Any?): List<ChartSlice> = (value as? List<*>)?.mapIndexedNotNull { index, entry ->
        val item = entry as? Map<*, *> ?: return@mapIndexedNotNull null
        val label = item["label"] as? String ?: return@mapIndexedNotNull null
        val amount = number(item["value"]) ?: return@mapIndexedNotNull null
        if (amount < 0f) return@mapIndexedNotNull null
        ChartSlice(label, amount, color(item["color"]) ?: palette[index % palette.size])
    }.orEmpty()

    fun series(value: Any?): List<ChartSeries> = (value as? List<*>)?.mapIndexedNotNull { index, entry ->
        val item = entry as? Map<*, *> ?: return@mapIndexedNotNull null
        val name = item["name"] as? String ?: return@mapIndexedNotNull null
        val rawPoints = item["points"] as? List<*> ?: return@mapIndexedNotNull null
        val points = rawPoints.mapNotNull { raw ->
            val point = raw as? Map<*, *> ?: return@mapNotNull null
            val x = number(point["x"]) ?: return@mapNotNull null
            val y = number(point["y"]) ?: return@mapNotNull null
            ChartDataPoint(point["label"] as? String ?: "", x, y, color(point["color"]))
        }
        ChartSeries(name, points, color(item["color"]) ?: palette[index % palette.size])
    }.orEmpty()

    fun color(value: Any?): Long? {
        val hex = (value as? String)?.takeIf { it.startsWith("#") }?.drop(1) ?: return null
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
    val ringWidth: Float = 40f,
    val centerText: String = "",
) {
    companion object {
        fun from(value: Any?): A2UIChartOptions {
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
                ringWidth = (options["ringWidth"] as? Number)?.toFloat()?.takeIf { it.isFinite() && it >= 0f } ?: 40f,
                centerText = options["centerText"] as? String ?: "",
            )
        }
    }
}
