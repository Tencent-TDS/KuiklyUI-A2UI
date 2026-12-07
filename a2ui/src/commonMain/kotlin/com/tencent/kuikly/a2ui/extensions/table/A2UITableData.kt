package com.tencent.kuikly.a2ui.extensions.table

internal data class A2UITableColumn(val title: String, val width: Float, val align: String)

internal object A2UITableData {
    fun columns(value: Any?): List<A2UITableColumn> = (value as? List<*>)?.mapNotNull { raw ->
        val item = raw as? Map<*, *> ?: return@mapNotNull null
        val title = item["title"] as? String ?: return@mapNotNull null
        A2UITableColumn(title, bounded(item["width"], 120f, 24f, 2000f),
            (item["align"] as? String)?.takeIf { it in setOf("start", "center", "end") } ?: "start")
    }.orEmpty()

    fun rows(value: Any?, columnCount: Int, empty: String): List<List<String>> =
        (value as? List<*>)?.mapNotNull { raw ->
            val cells = raw as? List<*> ?: return@mapNotNull null
            List(columnCount) { index -> cells.getOrNull(index) as? String ?: empty }
        }.orEmpty()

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
    val bordered: Boolean = true, val striped: Boolean = false,
    val emptyText: String = "暂无数据", val emptyCellText: String = "—",
    val headerColor: Long = 0xFFF3F4F6L, val stripeColor: Long = 0xFFF9FAFBL,
) {
    companion object {
        fun from(value: Any?): A2UITableOptions {
            val map = value as? Map<*, *> ?: emptyMap<Any?, Any?>()
            return A2UITableOptions(
                map["showHeader"] as? Boolean ?: true, map["fixedHeader"] as? Boolean ?: true,
                A2UITableData.bounded(map["rowHeight"],44f,24f,200f), A2UITableData.bounded(map["headerHeight"],44f,24f,200f),
                A2UITableData.bounded(map["cellPadding"],8f,0f,32f), map["bordered"] as? Boolean ?: true, map["striped"] as? Boolean ?: false,
                map["emptyText"] as? String ?: "暂无数据", map["emptyCellText"] as? String ?: "—",
                A2UITableData.color(map["headerBackgroundColor"],0xFFF3F4F6L), A2UITableData.color(map["stripeColor"],0xFFF9FAFBL))
        }
    }
}
