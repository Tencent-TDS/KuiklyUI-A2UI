package com.tencent.kuikly.a2ui.components.chart

import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

/** Public renderer DTOs deliberately expose no KuiklyChart dependency types. */
data class A2UIChartPoint(val label: String, val x: Float, val y: Float, val color: Long? = null) {
    fun resolveColor(seriesColor: Long): Long = color ?: seriesColor
}
data class A2UIChartSeries(val name: String, val points: List<A2UIChartPoint>, val color: Long)
data class A2UIChartSlice(val label: String, val value: Float, val color: Long)
data class A2UIChartRadarDimension(val label: String, val maxValue: Float)
data class A2UIChartRadarSeries(val name: String, val values: List<Float>, val color: Long)
data class A2UIChartRadarData(val dimensions: List<A2UIChartRadarDimension> = emptyList(), val series: List<A2UIChartRadarSeries> = emptyList())

enum class A2UIChartEasing {
    LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT;

    fun apply(fraction: Float): Float {
        val t = fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        return when (this) {
            LINEAR -> t
            EASE_IN -> t * t
            EASE_OUT -> 1f - (1f - t) * (1f - t)
            EASE_IN_OUT -> if (t < 0.5f) 2f * t * t else 1f - 2f * (1f - t) * (1f - t)
        }
    }
}

data class A2UIChartRenderAnimationOptions(
    val enabled: Boolean = true,
    val mode: String = "auto",
    val durationMs: Int = 800,
    val easing: A2UIChartEasing = A2UIChartEasing.EASE_OUT,
    val animateDataChange: Boolean = true,
) {
    val isActive: Boolean get() = enabled && mode == "auto" && durationMs > 0

    companion object {
        fun from(value: Any?): A2UIChartRenderAnimationOptions {
            val options = value as? Map<*, *> ?: return A2UIChartRenderAnimationOptions()
            val duration = (options["durationMs"] as? Number)?.toDouble()
                ?.takeIf { it.isFinite() && it in 0.0..10000.0 && it % 1.0 == 0.0 }?.toInt() ?: 800
            return A2UIChartRenderAnimationOptions(
                enabled = options["enabled"] as? Boolean ?: true,
                mode = when (val mode = options["mode"]) {
                    null -> "auto"
                    "auto", "none" -> mode as String
                    else -> "none"
                },
                durationMs = duration,
                easing = when (options["easing"]) {
                    "linear" -> A2UIChartEasing.LINEAR
                    "easeIn" -> A2UIChartEasing.EASE_IN
                    "easeInOut" -> A2UIChartEasing.EASE_IN_OUT
                    else -> A2UIChartEasing.EASE_OUT
                },
                animateDataChange = options["animateDataChange"] as? Boolean ?: true,
            )
        }
    }
}

data class A2UIChartRenderOptions(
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
    val animation: A2UIChartRenderAnimationOptions = A2UIChartRenderAnimationOptions(),
) {
    companion object {
        fun from(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): A2UIChartRenderOptions {
            val options = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
            return A2UIChartRenderOptions(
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
                animation = A2UIChartRenderAnimationOptions.from(options["animation"]),
            )
        }
    }
}

/** Canonical chart parser shared by Compose and the legacy typed DSL adapters. */
object A2UIChartModel {
    val types: Set<String> = setOf("pie", "doughnut", "line", "area", "bar", "scatter", "radar")
    private fun seriesColor(index: Int, resolver: A2UIThemeResolver): Long =
        color(resolver.color(if (index < 10) "chart_series_${index + 1}" else "chart_series_others"), resolver) ?: 0L

    fun slices(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): List<A2UIChartSlice> {
        rejectSourceColors(value)
        return (value as? List<*>)?.mapIndexedNotNull { index, entry ->
            val item = entry as? Map<*, *> ?: return@mapIndexedNotNull null
            val label = item["label"] as? String ?: return@mapIndexedNotNull null
            val amount = number(item["value"]) ?: return@mapIndexedNotNull null
            if (amount < 0f) return@mapIndexedNotNull null
            A2UIChartSlice(label, amount, seriesColor(index, resolver))
        }.orEmpty()
    }

    fun series(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): List<A2UIChartSeries> {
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
                A2UIChartPoint(point["label"] as? String ?: "", x, y, seriesColor)
            }
            A2UIChartSeries(name, points, seriesColor)
        }.orEmpty()
    }

    fun radar(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): A2UIChartRadarData {
        rejectSourceColors(value)
        val data = value as? Map<*, *> ?: return A2UIChartRadarData()
        val rawDimensions = data["dimensions"] as? List<*> ?: return A2UIChartRadarData()
        if (rawDimensions.size < 3) return A2UIChartRadarData()
        val dimensions = rawDimensions.map { raw ->
            val dimension = raw as? Map<*, *> ?: return A2UIChartRadarData()
            val label = dimension["label"] as? String ?: return A2UIChartRadarData()
            val maxValue = number(dimension["maxValue"])?.takeIf { it > 0f } ?: return A2UIChartRadarData()
            A2UIChartRadarDimension(label, maxValue)
        }
        val series = (data["series"] as? List<*>)?.mapIndexedNotNull { index, raw ->
            val item = raw as? Map<*, *> ?: return@mapIndexedNotNull null
            val name = item["name"] as? String ?: return@mapIndexedNotNull null
            val rawValues = item["values"] as? List<*> ?: return@mapIndexedNotNull null
            if (rawValues.size != dimensions.size) return@mapIndexedNotNull null
            val values = rawValues.map { number(it)?.takeIf { it >= 0f } }
            if (values.any { it == null }) return@mapIndexedNotNull null
            A2UIChartRadarSeries(name, values.filterNotNull(), seriesColor(index, resolver))
        }.orEmpty()
        return A2UIChartRadarData(dimensions, series)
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
