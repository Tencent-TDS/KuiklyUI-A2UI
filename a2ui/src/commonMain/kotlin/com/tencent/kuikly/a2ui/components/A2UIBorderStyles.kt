package com.tencent.kuikly.a2ui.components

object A2UIBorderStyles {
    data class Border(val width: Double, val style: String, val color: String) {
        fun toShorthand(color: String = this.color): String = "$width $style $color"
    }

    private val widthPattern = "(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)"
    private val shorthandPattern = Regex("($widthPattern) (solid|dotted|dashed) (\\S+)")
    private val tokenPattern = Regex("[a-z][a-z0-9_]*")
    private val fields = setOf("width", "style", "color")
    private val lineStyles = setOf("solid", "dotted", "dashed")

    fun parse(raw: Any?, requireColorToken: Boolean = true): Border? {
        val border = when (raw) {
            is String -> {
                val match = shorthandPattern.matchEntire(raw) ?: return null
                Border(match.groupValues[1].toDoubleOrNull() ?: return null, match.groupValues[2], match.groupValues[3])
            }
            is Map<*, *> -> {
                if (raw.keys != fields) return null
                Border((raw["width"] as? Number)?.toDouble() ?: return null,
                    raw["style"] as? String ?: return null, raw["color"] as? String ?: return null)
            }
            else -> return null
        }
        if (!border.width.isFinite() || border.width < 0 || border.style !in lineStyles ||
            border.color.isBlank() || border.color.any { it.isWhitespace() } ||
            requireColorToken && !tokenPattern.matches(border.color)) return null
        return border
    }
}
