package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuiklybase.chart.core.animation.ChartAnimationConfig
import com.tencent.kuiklybase.chart.core.animation.ChartAnimationMode
import com.tencent.kuiklybase.chart.core.animation.ChartEasing

internal data class A2UIChartAnimationOptions(
    val enabled: Boolean = false,
    val mode: String = "auto",
    val durationMs: Int = 800,
    val easing: ChartEasing = ChartEasing.EASE_OUT,
    val animateDataChange: Boolean = false,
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
        fun from(value: Any?): A2UIChartAnimationOptions {
            val options = value as? Map<*, *> ?: return A2UIChartAnimationOptions()
            val duration = (options["durationMs"] as? Number)?.toDouble()
                ?.takeIf { it.isFinite() && it in 0.0..10000.0 && it % 1.0 == 0.0 }?.toInt() ?: 800
            return A2UIChartAnimationOptions(
                enabled = options["enabled"] as? Boolean ?: false,
                mode = when (val mode = options["mode"]) {
                    null -> "auto"
                    "auto", "none" -> mode as String
                    else -> "none"
                },
                durationMs = duration,
                easing = when (options["easing"]) {
                    "linear" -> ChartEasing.LINEAR
                    "easeIn" -> ChartEasing.EASE_IN
                    "easeInOut" -> ChartEasing.EASE_IN_OUT
                    else -> ChartEasing.EASE_OUT
                },
                animateDataChange = options["animateDataChange"] as? Boolean ?: false,
            )
        }
    }
}
