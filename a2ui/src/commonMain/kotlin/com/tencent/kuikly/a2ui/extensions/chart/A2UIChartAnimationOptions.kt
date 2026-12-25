package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderAnimationOptions
import com.tencent.kuiklybase.chart.core.animation.ChartAnimationConfig
import com.tencent.kuiklybase.chart.core.animation.ChartAnimationMode
import com.tencent.kuiklybase.chart.core.animation.ChartEasing

internal data class A2UIChartAnimationOptions(
    val enabled: Boolean = true,
    val mode: String = "auto",
    val durationMs: Int = 800,
    val easing: ChartEasing = ChartEasing.EASE_OUT,
    val animateDataChange: Boolean = true,
) {
    val isActive: Boolean get() = enabled && mode == "auto" && durationMs > 0

    fun applyTo(config: ChartAnimationConfig, chartType: String) {
        config.enabled = isActive
        config.mode = if (!isActive) ChartAnimationMode.NONE else when (chartType) {
            "pie", "doughnut" -> ChartAnimationMode.RADIAL_SWEEP
            "radar" -> ChartAnimationMode.RADAR_GROW
            "line", "area", "bar", "scatter" -> ChartAnimationMode.Y_GROW
            else -> ChartAnimationMode.NONE
        }
        config.durationMs = durationMs
        config.easing = easing
        config.animateDataChange = animateDataChange
        config.initialDelayMs = 0
    }

    companion object {
        fun from(value: Any?): A2UIChartAnimationOptions = fromNeutral(A2UIChartRenderAnimationOptions.from(value))

        fun fromNeutral(value: A2UIChartRenderAnimationOptions): A2UIChartAnimationOptions = A2UIChartAnimationOptions(
            value.enabled, value.mode, value.durationMs, ChartEasing.valueOf(value.easing.name), value.animateDataChange,
        )
    }
}
