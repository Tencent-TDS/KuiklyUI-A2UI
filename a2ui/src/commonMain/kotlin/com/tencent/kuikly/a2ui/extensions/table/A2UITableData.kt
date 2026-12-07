package com.tencent.kuikly.a2ui.extensions.table

internal data class A2UITableColumn(val key: String, val title: String, val field: String, val width: Float, val align: String, val type: String)
internal data class A2UITableRow(val key: String?, val cells: List<String>)

internal object A2UITableData {
    fun columns(value: Any?): List<A2UITableColumn> {
        val keys = mutableSetOf<String>()
        return (value as? List<*>)?.mapNotNull { raw ->
            val item = raw as? Map<*, *> ?: return@mapNotNull null
            val key = (item["key"] as? String)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val title = item["title"] as? String ?: return@mapNotNull null
            if (!keys.add(key)) return@mapNotNull null
            A2UITableColumn(key, title, (item["field"] as? String)?.takeIf { it.isNotEmpty() } ?: key,
                bounded(item["width"], 120f, 24f, 2000f),
                (item["align"] as? String)?.takeIf { it in setOf("start", "center", "end") } ?: "start",
                (item["type"] as? String)?.takeIf { it in setOf("text", "number", "boolean") } ?: "text")
        }.orEmpty()
    }

    fun rows(value: Any?, columns: List<A2UITableColumn>, rowKey: String, empty: String): List<A2UITableRow> {
        val items = (value as? List<*>)?.mapNotNull { it as? Map<*, *> }.orEmpty()
        val counts = items.mapNotNull { (it[rowKey] as? String)?.takeIf(String::isNotEmpty) }.groupingBy { it }.eachCount()
        return items.map { item ->
            val key = (item[rowKey] as? String)?.takeIf { it.isNotEmpty() && counts[it] == 1 }
            A2UITableRow(key, columns.map { column ->
                val cell = item[column.field]
                when (column.type) {
                    "number" -> if (cell is Number && cell.toDouble().isFinite()) cell.toString() else empty
                    "boolean" -> if (cell is Boolean) if (cell) "true" else "false" else empty
                    else -> when (cell) {
                        is String, is Boolean -> cell.toString()
                        is Number -> if (cell.toDouble().isFinite()) cell.toString() else empty
                        else -> empty
                    }
                }
            })
        }
    }

    fun selected(value: Any?): List<String> = (value as? List<*>)?.mapNotNull { (it as? String)?.takeIf(String::isNotEmpty) }?.distinct().orEmpty()
    fun bounded(value: Any?, default: Float, min: Float, max: Float): Float = (value as? Number)?.toFloat()?.takeIf { it.isFinite() && it in min..max } ?: default
    fun color(value: Any?, default: Long): Long {
        val text = (value as? String)?.takeIf { it.startsWith("#") }?.drop(1) ?: return default
        if ((text.length != 6 && text.length != 8) || text.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return default
        val number = text.toLongOrNull(16) ?: return default
        return if (text.length == 6) number or 0xFF000000L else number
    }
}

internal data class A2UITableOptions(
    val showHeader: Boolean = true, val fixedHeader: Boolean = true,
    val rowHeight: Float = 44f, val headerHeight: Float = 44f, val cellPadding: Float = 8f,
    val bordered: Boolean = true, val striped: Boolean = false, val selectionMode: String = "none",
    val emptyText: String = "暂无数据", val emptyCellText: String = "—",
    val headerColor: Long = 0xFFF3F4F6L, val stripeColor: Long = 0xFFF9FAFBL, val selectedColor: Long = 0xFFE8F0FEL,
) {
    companion object {
        fun from(value: Any?): A2UITableOptions {
            val map = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
            return A2UITableOptions(
                map["showHeader"] as? Boolean ?: true, map["fixedHeader"] as? Boolean ?: true,
                A2UITableData.bounded(map["rowHeight"],44f,24f,200f), A2UITableData.bounded(map["headerHeight"],44f,24f,200f),
                A2UITableData.bounded(map["cellPadding"],8f,0f,32f), map["bordered"] as? Boolean ?: true, map["striped"] as? Boolean ?: false,
                (map["selectionMode"] as? String)?.takeIf { it in setOf("none","single","multiple") } ?: "none",
                map["emptyText"] as? String ?: "暂无数据", map["emptyCellText"] as? String ?: "—",
                A2UITableData.color(map["headerBackgroundColor"],0xFFF3F4F6L), A2UITableData.color(map["stripeColor"],0xFFF9FAFBL), A2UITableData.color(map["selectedRowColor"],0xFFE8F0FEL))
        }
    }
}
