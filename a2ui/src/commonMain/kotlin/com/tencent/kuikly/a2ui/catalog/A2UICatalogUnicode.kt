package com.tencent.kuikly.a2ui.catalog

internal object A2UICatalogUnicode {
    const val unicodeVersion = "13.0.0"
    val startRanges: IntArray = decode(CATALOG_XID_START_A + " " + CATALOG_XID_START_B)
    val continueRanges: IntArray = merge(startRanges, decode(CATALOG_XID_CONTINUE_A + " " + CATALOG_XID_CONTINUE_B + " " + CATALOG_XID_CONTINUE_C))
    private fun decode(encoded: String): IntArray = encoded.split(' ').flatMap { range -> range.split('-').map { it.toInt(16) } }.toIntArray()
    private fun merge(first: IntArray, second: IntArray): IntArray {
        val ranges = (first.toList().chunked(2) + second.toList().chunked(2)).sortedBy { it[0] }
        val result = mutableListOf<Int>()
        for (range in ranges) {
            if (result.isNotEmpty() && range[0] <= result.last() + 1) result[result.lastIndex] = maxOf(result.last(), range[1])
            else { result += range[0]; result += range[1] }
        }
        return result.toIntArray()
    }
}
