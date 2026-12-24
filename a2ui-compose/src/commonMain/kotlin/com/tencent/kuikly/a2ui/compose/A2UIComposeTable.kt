package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import com.tencent.kuikly.a2ui.extensions.table.A2UITableColumn
import com.tencent.kuikly.a2ui.extensions.table.A2UITableData
import com.tencent.kuikly.a2ui.extensions.table.A2UITableOptions
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.border
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

private val tableHorizontalKey = A2UIComposeStateKey<A2UIComposeScrollPosition>()
private val tableVerticalKey = A2UIComposeStateKey<A2UIComposeScrollPosition>()

@Composable
internal fun ComposeTable(scope: A2UIComposeComponentScope) {
    val columns = A2UITableData.columns(scope.properties["columns"])
    val options = A2UITableOptions.from(scope.properties["options"], scope.theme)
    val rows = A2UITableData.rows(scope.properties["rows"], columns.size, options.emptyCellText)
    val fixedHeight = number(scope.properties["height"])?.takeIf { it >= 0 }
    val naturalHeight = A2UITableData.contentHeight(rows.size, columns.isNotEmpty(), options).coerceAtMost(options.maxHeight)
    BoxWithConstraints(scope.modifier.height((fixedHeight ?: naturalHeight).dp)) {
        val widths = A2UITableData.widths(columns, if (constraints.hasBoundedWidth) maxWidth.value else 0f, options.minColumnWidth)
        val tableWidth = widths.sum().coerceAtLeast(if (constraints.hasBoundedWidth) maxWidth.value else options.minColumnWidth)
        val height = if (constraints.hasBoundedHeight) maxHeight.value else fixedHeight ?: naturalHeight
        val horizontallyBounded = constraints.hasBoundedWidth
        val content: @Composable () -> Unit = {
            Column(Modifier.width(tableWidth.dp)) {
                if (options.showHeader && options.fixedHeader) TableRow(scope, columns, widths, options, columns.map { it.title }, true, -1)
                val header = if (options.showHeader && options.fixedHeader) options.headerHeight else 0f
                LazyColumn(Modifier.height((height - header).coerceAtLeast(0f).dp).width(tableWidth.dp),
                    state = scope.rememberScrollState(tableVerticalKey), userScrollEnabled = scope.interactionEnabled()) {
                    if (options.showHeader && !options.fixedHeader) item(key = "header") { TableRow(scope, columns, widths, options, columns.map { it.title }, true, -1) }
                    if (rows.isEmpty() || columns.isEmpty()) item(key = "empty") {
                        Box(Modifier.width(tableWidth.dp).height(options.rowHeight.dp), contentAlignment = Alignment.Center) { Text(options.emptyText) }
                    } else items(rows.size, key = { it }) { index -> TableRow(scope, columns, widths, options, rows[index], false, index) }
                }
            }
        }
        androidx.compose.runtime.key(horizontallyBounded) {
            if (horizontallyBounded) LazyRow(Modifier.height(height.dp), state = scope.rememberScrollState(tableHorizontalKey, listOf("table")),
                userScrollEnabled = scope.interactionEnabled()) { item(key = "table") { content() } }
            else content()
        }
    }
}

@Composable
private fun TableRow(scope: A2UIComposeComponentScope, columns: List<A2UITableColumn>, widths: List<Float>, options: A2UITableOptions, values: List<String>, header: Boolean, index: Int) {
    var modifier: Modifier = Modifier.height((if (header) options.headerHeight else options.rowHeight).dp)
    if (header) modifier = modifier.background(Color(options.headerColor))
    else {
        if (options.striped && index % 2 == 1) modifier = modifier.background(Color(options.stripeColor))
        modifier = modifier.clickable(enabled = scope.node.action != null && scope.interactionEnabled(scope.node.validation.valid)) { scope.dispatchAction() }
    }
    Row(modifier) {
        columns.forEachIndexed { cellIndex, column ->
            var cell = Modifier.width(widths[cellIndex].dp).height((if (header) options.headerHeight else options.rowHeight).dp)
            if (options.bordered) cell = cell.border(scope.theme.shape("table_border_width").dp, color("table_border", scope.theme))
            Box(cell.padding(options.cellPadding.dp), contentAlignment = when (column.resolvedAlign) {
                "center" -> Alignment.Center; "end" -> Alignment.CenterEnd; else -> Alignment.CenterStart
            }) {
                val typography = scope.theme.typography(if (header) "table_header" else "table_cell")
                Text(values.getOrElse(cellIndex) { options.emptyCellText }, maxLines = 1,
                    fontSize = (number(typography["fontSize"]) ?: 14f).sp,
                    fontWeight = fontWeight(typography["fontWeight"]),
                    fontFamily = fontFamily(typography["fontFamily"], LocalA2UIFontResolver.current),
                    color = color(typography["color"] as? String ?: "text_primary", scope.theme))
            }
        }
    }
}
