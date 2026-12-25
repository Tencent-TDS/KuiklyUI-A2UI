package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.layout.Layout
import com.tencent.kuikly.compose.ui.unit.Constraints
import com.tencent.kuikly.compose.ui.unit.constrainWidth
import com.tencent.kuikly.compose.ui.unit.constrainHeight
import com.tencent.kuikly.compose.ui.unit.dp

internal fun markdownColumnWidths(natural: List<Int>, minimum: Int, maximum: Int, available: Int?): List<Int> {
    require(minimum >= 0 && maximum >= minimum && natural.all { it >= 0 })
    val widths = natural.map { it.coerceIn(minimum, maximum) }
    if (widths.isEmpty() || available == null || available <= widths.sum()) return widths
    val extra = available - widths.sum()
    return widths.mapIndexed { index, width -> (width + extra / widths.size + if (index < extra % widths.size) 1 else 0).coerceAtMost(maximum) }
}
internal fun markdownRowHeights(cells: List<Int>, columns: Int): List<Int> {
    require(columns > 0 && cells.size % columns == 0 && cells.all { it >= 0 })
    return cells.chunked(columns).map { it.maxOrNull() ?: 0 }
}

/** Text cells have supported intrinsic widths; each is measured once at its final column width. */
@Composable
internal fun ComposeMarkdownTable(scope: A2UIComposeComponentScope, table: ComposeMarkdownBlock.Table, style: Map<String, Any?>, availableWidth: Int?) {
    val rows = listOf(table.headers) + table.rows
    val resolver = LocalA2UIFontResolver.current
    Layout(content = {
        rows.forEachIndexed { row, cells -> cells.forEachIndexed { column, text ->
            val cellStyle = style + mapOf("textAlign" to table.alignment[column]) + if (row == 0) mapOf("fontWeight" to 600) else emptyMap()
            ComposeStyledText(scope, markdownText(text, scope.theme, resolver), cellStyle,
                Modifier.background(color(if (row == 0) "input_bg" else "transparent", scope.theme)).padding(8.dp))
        } }
    }) { measurables, constraints ->
        val columns = table.headers.size
        val natural = (0 until columns).map { column -> rows.indices.maxOf { row ->
            measurables[row * columns + column].maxIntrinsicWidth(Constraints.Infinity).coerceAtLeast(0)
        } }
        val widths = markdownColumnWidths(natural, 80.dp.roundToPx(), 320.dp.roundToPx(), availableWidth)
        val measured = measurables.mapIndexed { index, cell -> cell.measure(Constraints(minWidth = widths[index % columns], maxWidth = widths[index % columns])) }
        val heights = markdownRowHeights(measured.map { it.height }, columns)
        val x = widths.runningFold(0, Int::plus)
        val y = heights.runningFold(0, Int::plus)
        layout(constraints.constrainWidth(x.last()), constraints.constrainHeight(y.last())) {
            measured.forEachIndexed { index, cell -> cell.placeRelative(x[index % columns], y[index / columns]) }
        }
    }
}
