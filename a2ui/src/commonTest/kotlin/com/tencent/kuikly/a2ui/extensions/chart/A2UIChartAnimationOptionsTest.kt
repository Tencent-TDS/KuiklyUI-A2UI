package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuiklybase.chart.core.animation.ChartAnimationConfig
import com.tencent.kuiklybase.chart.core.animation.ChartAnimationMode
import com.tencent.kuiklybase.chart.core.animation.ChartEasing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIChartAnimationOptionsTest {
    @Test fun defaultsActivateEntranceAndDataChangeReplayForAllTypes() {
        for (options in listOf(A2UIChartAnimationOptions(), A2UIChartAnimationOptions.from(null), A2UIChartAnimationOptions.from(emptyMap<String, Any?>()))) {
            assertTrue(options.isActive)
            assertTrue(options.animateDataChange)
            for (type in A2UIChartData.types) {
                val config = ChartAnimationConfig()
                options.applyTo(config, type)
                assertTrue(config.enabled)
                assertEquals(when (type) {
                    "pie", "doughnut" -> ChartAnimationMode.RADIAL_SWEEP
                    "radar" -> ChartAnimationMode.RADAR_GROW
                    else -> ChartAnimationMode.Y_GROW
                }, config.mode)
                assertEquals(800, config.durationMs)
                assertEquals(ChartEasing.EASE_OUT, config.easing)
                assertTrue(config.animateDataChange)
            }
        }
    }

    @Test fun partialOptionsKeepDefaultsAndExplicitFalseOverridesThem() {
        val partial = A2UIChartAnimationOptions.from(mapOf("durationMs" to 400))
        assertTrue(partial.isActive)
        assertTrue(partial.animateDataChange)
        assertEquals(400, partial.durationMs)
        val disabled = A2UIChartAnimationOptions.from(mapOf("enabled" to false))
        assertFalse(disabled.isActive)
        val disabledConfig = ChartAnimationConfig()
        disabled.applyTo(disabledConfig, "pie")
        assertFalse(disabledConfig.enabled)
        assertEquals(ChartAnimationMode.NONE, disabledConfig.mode)
        val entranceOnly = A2UIChartAnimationOptions.from(mapOf("animateDataChange" to false))
        assertTrue(entranceOnly.isActive)
        assertFalse(entranceOnly.animateDataChange)
        val config = ChartAnimationConfig()
        entranceOnly.applyTo(config, "pie")
        assertTrue(config.enabled)
        assertFalse(config.animateDataChange)
    }

    @Test fun sevenTypesMapToTheirSafeModes() {
        val options = A2UIChartAnimationOptions.from(mapOf("enabled" to true, "durationMs" to 400, "easing" to "easeInOut", "animateDataChange" to true))
        assertTrue(options.isActive)
        for (type in A2UIChartData.types) {
            val config = ChartAnimationConfig()
            options.applyTo(config, type)
            assertEquals(when (type) {
                "pie", "doughnut" -> ChartAnimationMode.RADIAL_SWEEP
                "radar" -> ChartAnimationMode.RADAR_GROW
                else -> ChartAnimationMode.Y_GROW
            }, config.mode)
            assertEquals(400, config.durationMs)
            assertEquals(ChartEasing.EASE_IN_OUT, config.easing)
            assertTrue(config.animateDataChange)
            assertEquals(0, config.initialDelayMs)
        }
    }

    @Test fun noneZeroDurationAndUnknownModeDisableAnimation() {
        for (values in listOf(mapOf("mode" to "none"), mapOf("durationMs" to 0), mapOf("mode" to "xReveal"))) {
            val options = A2UIChartAnimationOptions.from(mapOf("enabled" to true) + values)
            assertFalse(options.isActive)
            val config = ChartAnimationConfig()
            options.applyTo(config, "pie")
            assertEquals(ChartAnimationMode.NONE, config.mode)
            assertFalse(config.enabled)
        }
    }

    @Test fun durationIsBoundedAndEasingIsExplicitlyMapped() {
        for (duration in listOf(-1, 10001, 1.5, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(800, A2UIChartAnimationOptions.from(mapOf("durationMs" to duration)).durationMs)
        }
        val easings = mapOf("linear" to ChartEasing.LINEAR, "easeIn" to ChartEasing.EASE_IN, "easeOut" to ChartEasing.EASE_OUT, "easeInOut" to ChartEasing.EASE_IN_OUT)
        easings.forEach { (name, expected) -> assertEquals(expected, A2UIChartAnimationOptions.from(mapOf("easing" to name)).easing) }
        assertEquals(10000, A2UIChartAnimationOptions.from(mapOf("durationMs" to 10000)).durationMs)
    }

    @Test fun optionsSnapshotResetAndEqualityIncludeAnimation() {
        val value = mapOf("animation" to mapOf("enabled" to true))
        val options = A2UIChartOptions.from(value)
        assertTrue(options.animation.isActive)
        assertEquals(options, A2UIChartOptions.from(value))
        for (value in listOf(null, emptyMap<String, Any?>(), mapOf("animation" to emptyMap<String, Any?>()), mapOf("showLegend" to false))) {
            val defaults = A2UIChartOptions.from(value).animation
            assertTrue(defaults.isActive)
            assertTrue(defaults.animateDataChange)
        }
        assertFalse(A2UIChartOptions.from(mapOf("animation" to mapOf("enabled" to false))).animation.isActive)
    }
}
