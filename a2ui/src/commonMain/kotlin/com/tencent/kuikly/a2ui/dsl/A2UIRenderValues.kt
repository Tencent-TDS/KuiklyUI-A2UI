/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

internal object A2UIRenderValues {
    fun theme(props: Map<String, Any?>): A2UIThemeResolver =
        props["__theme"] as? A2UIThemeResolver ?: A2UITheme.globalResolver

    fun themedColor(value: Any?, props: Map<String, Any?>): Color =
        toColor(if (value is String && !value.startsWith("#") && value.toLongOrNull() == null) theme(props).color(value) else value)

    fun effectiveOpacity(props: Map<String, Any?>): Float {
        val visible = when (val value = props["visibility"]) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value !in setOf("false", "0", "hidden")
            else -> true
        }
        if (!visible) return 0f
        return toFloat(props["opacity"] ?: if (props["__disabled"] == true) theme(props).shape("button_disabled_opacity") else 1f)
            .coerceIn(0f, 1f)
    }

    fun gapLines(sizes: List<Float>, available: Float, gap: Float, wrap: Boolean): List<Int> {
        var line = 0
        var occupied = 0f
        var count = 0
        return sizes.map { raw ->
            val size = raw.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
            if (wrap && available > 0f && count > 0 && occupied + gap + size > available + 0.01f) {
                line++
                occupied = 0f
                count = 0
            }
            occupied += size + if (count > 0) gap else 0f
            count++
            line
        }
    }

    fun fontWeight(value: Any?): String = when (value?.toString()?.lowercase()) {
        "light", "300" -> "300"
        "medium", "500" -> "500"
        "semibold", "600" -> "600"
        "bold", "700" -> "700"
        "800", "extrabold" -> "800"
        "900", "black" -> "900"
        else -> "400"
    }

    fun toFloat(value: Any?): Float {
        return when (value) {
            is Number -> value.toFloat()
            is String -> value.toFloatOrNull() ?: 0f
            else -> 0f
        }
    }

    /**
     * Convert a color value to a Color object.
     * Supports:
     * - "#RRGGBB" -> Color with alpha 0xFF
     * - "#AARRGGBB" -> Color with explicit alpha
     * - Integer/Long ARGB value (as Number or numeric String)
     */
    fun toColor(value: Any?): Color {
        if (value == null) return Color.BLACK
        val str = value.toString()
        if (str.startsWith("#")) {
            val hex = str.removePrefix("#")
            return when (hex.length) {
                6 -> {
                    // #RRGGBB -> add FF alpha
                    val rgb = hex.toLongOrNull(16) ?: 0L
                    Color(0xFF000000L or rgb)
                }
                8 -> {
                    // #AARRGGBB
                    val argb = hex.toLongOrNull(16) ?: 0L
                    Color(argb)
                }
                else -> Color.BLACK
            }
        }
        // Try as numeric ARGB value
        val longVal = str.toLongOrNull()
        if (longVal != null) {
            return Color(longVal)
        }
        // Fallback: pass as color string (for token-based colors)
        return Color(str)
    }
    fun snapSliderValue(value: Float, min: Float, max: Float, steps: Int?): Float {
        if (!min.isFinite()) return 0f
        if (!max.isFinite() || max <= min) return min
        val clamped = value.takeIf { it.isFinite() }?.coerceIn(min, max) ?: min
        if (steps == null || steps <= 0) return clamped
        val span = max.toDouble() - min.toDouble()
        val stop = kotlin.math.round((clamped.toDouble() - min) / span * steps)
        return (min + stop / steps * span).toFloat().coerceIn(min, max)
    }

    fun sliderProgress(value: Float, min: Float, max: Float, steps: Int?): Float {
        val snapped = snapSliderValue(value, min, max, steps)
        if (!min.isFinite() || !max.isFinite() || max <= min) return 0f
        return ((snapped.toDouble() - min) / (max.toDouble() - min)).toFloat().coerceIn(0f, 1f)
    }
}
