package com.tencent.kuikly.a2ui.catalog

internal const val CATALOG_XID_PATTERN = "^[\\p{XID_Start}_][\\p{XID_Continue}]*$"
internal fun compileCatalogPattern(value: Any?, label: String) {
    val pattern = value as? String ?: throw A2UICatalogException("$label must be a string")
    if (pattern == CATALOG_XID_PATTERN) return
    try { Regex(pattern) } catch (_: Exception) { throw A2UICatalogException("Unsupported or invalid regex at $label") }
}
internal fun catalogPatternMatches(pattern: String, value: String): Boolean = if (pattern == CATALOG_XID_PATTERN) isCatalogIdentifier(value) else Regex(pattern).containsMatchIn(value)
internal fun catalogCodePoints(value: String): List<Int> {
    val result = mutableListOf<Int>()
    var index = 0
    while (index < value.length) {
        val first = value[index++].code
        if (first in 0xd800..0xdbff && index < value.length && value[index].code in 0xdc00..0xdfff) result += 0x10000 + ((first - 0xd800) shl 10) + value[index++].code - 0xdc00
        else result += first
    }
    return result
}
internal fun isCatalogIdentifier(value: String): Boolean {
    val points = catalogCodePoints(value)
    fun inRanges(point: Int, ranges: IntArray): Boolean {
        var low = 0
        var high = ranges.size / 2 - 1
        while (low <= high) {
            val middle = (low + high) / 2
            if (point < ranges[middle * 2]) high = middle - 1
            else if (point > ranges[middle * 2 + 1]) low = middle + 1
            else return true
        }
        return false
    }
    return points.isNotEmpty() && (points[0] == 95 || inRanges(points[0], A2UICatalogUnicode.startRanges)) && points.drop(1).all { inRanges(it, A2UICatalogUnicode.continueRanges) }
}
