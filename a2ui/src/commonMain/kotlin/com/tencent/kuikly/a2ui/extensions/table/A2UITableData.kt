package com.tencent.kuikly.a2ui.extensions.table

import com.tencent.kuikly.a2ui.theme.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

/** Shared table model for the Kuikly and Compose rendering adapters. */
data class A2UITableColumn(val title: String, val width: Float? = null, val align: String? = null, val type: String = "text") {
    val resolvedAlign: String get() = align ?: when (type) { "number" -> "end"; "boolean" -> "center"; else -> "start" }
}

object A2UITableData {
    fun columns(value: Any?): List<A2UITableColumn> = (value as? List<*>)?.mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val title = item["title"] as? String ?: return@mapNotNull null
        A2UITableColumn(title, (item["width"] as? Number)?.toFloat()?.takeIf { it.isFinite() && it in 24f..2000f },
            (item["align"] as? String)?.takeIf { it in setOf("start", "center", "end") },
            (item["type"] as? String)?.takeIf { it in setOf("text", "number", "boolean") } ?: "text")
    }.orEmpty()

    fun rows(value: Any?, columnCount: Int, empty: String): List<List<String>> =
        (value as? List<*>)?.mapNotNull { raw ->
            val cells = raw as? List<*> ?: return@mapNotNull null
            List(columnCount) { index -> cells.getOrNull(index) as? String ?: empty }
        }.orEmpty()

    fun widths(columns: List<A2UITableColumn>, availableWidth: Float, minColumnWidth: Float): List<Float> {
        if (columns.isEmpty()) return emptyList()
        val parentWidth = availableWidth.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
        val automaticWidth = (parentWidth / columns.size).coerceAtLeast(minColumnWidth)
        val base = columns.map { it.width ?: automaticWidth }
        val remainder = (parentWidth - base.sum()).coerceAtLeast(0f) / columns.size
        return base.map { it + remainder }
    }

    fun contentHeight(rowCount: Int, hasColumns: Boolean, options: A2UITableOptions): Float =
        (if (options.showHeader) options.headerHeight else 0f) +
            (if (rowCount == 0 || !hasColumns) 1 else rowCount) * options.rowHeight

    fun bounded(value: Any?, default: Float, min: Float, max: Float): Float = (value as? Number)?.toFloat()?.takeIf { it.isFinite() && it in min..max } ?: default
    fun color(value: Any?, default: Long, resolver: A2UIThemeResolver = A2UITheme.globalResolver): Long {
        if (value is Number) return value.toLong()
        val raw = value as? String ?: return default
        raw.toLongOrNull()?.let { return it }
        val resolved = if (raw.startsWith("#")) raw else try { resolver.color(raw) } catch (_: IllegalArgumentException) { return default }
        val text = resolved.takeIf { it.startsWith("#") }?.drop(1) ?: return default
        if ((text.length != 6 && text.length != 8) || text.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return default
        val number = text.toLongOrNull(16) ?: return default
        return if (text.length == 6) number or 0xFF000000L else number
    }
}

data class A2UITableOptions(
    val showHeader: Boolean = true, val fixedHeader: Boolean = true,
    val rowHeight: Float = A2UITheme.globalResolver.shape("table_row_height"), val headerHeight: Float = A2UITheme.globalResolver.shape("table_header_height"), val cellPadding: Float = A2UITheme.globalResolver.shape("table_cell_padding"),
    val bordered: Boolean = true, val striped: Boolean = false,
    val emptyText: String = "暂无数据", val emptyCellText: String = "—",
    val headerColor: Long = A2UITableData.color("table_header_bg", 0L), val stripeColor: Long = A2UITableData.color("table_stripe_bg", 0L),
    val minColumnWidth: Float = A2UITheme.globalResolver.shape("table_min_column_width"), val maxHeight: Float = A2UITheme.globalResolver.shape("table_max_height"),
) {
    companion object {
        fun from(value: Any?, resolver: A2UIThemeResolver = A2UITheme.globalResolver): A2UITableOptions {
            val map = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
            require("headerBackgroundColor" !in map && "stripeColor" !in map) {
                "Table options colors are configured by the client theme, not A2UI JSON"
            }
            return A2UITableOptions(
                map["showHeader"] as? Boolean ?: true, map["fixedHeader"] as? Boolean ?: true,
                A2UITableData.bounded(map["rowHeight"],resolver.shape("table_row_height"),24f,200f), A2UITableData.bounded(map["headerHeight"],resolver.shape("table_header_height"),24f,200f),
                A2UITableData.bounded(map["cellPadding"],resolver.shape("table_cell_padding"),0f,32f), map["bordered"] as? Boolean ?: true, map["striped"] as? Boolean ?: false,
                map["emptyText"] as? String ?: "暂无数据", map["emptyCellText"] as? String ?: "—",
                A2UITableData.color("table_header_bg",0L,resolver), A2UITableData.color("table_stripe_bg",0L,resolver),
                A2UITableData.bounded(map["minColumnWidth"],resolver.shape("table_min_column_width"),24f,2000f), A2UITableData.bounded(map["maxHeight"],resolver.shape("table_max_height"),24f,10000f))
        }
    }
}
