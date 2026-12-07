package com.tencent.kuikly.a2ui.extensions.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class A2UITableDataTest {
    @Test fun stringsKeepOrderAndPreserveEmptyZeroFalseAndSpecialText() {
        val input = listOf(listOf("", "0", "false"), listOf("12.50", "张三", "a\tb\nc"))
        assertEquals(input, A2UITableData.rows(input, 3, "—"))
    }

    @Test fun missingCellsUsePlaceholderAndExtraCellsAreIgnored() {
        assertEquals(listOf(listOf("A", "—"), listOf("B", "C"), listOf("—", "—")),
            A2UITableData.rows(listOf(listOf("A"), listOf("B", "C", "extra"), emptyList<String>()), 2, "—"))
    }

    @Test fun invalidRowsAndNonStringCellsAreNotConvertedOrEvaluated() {
        val rows = A2UITableData.rows(listOf(mapOf("name" to "legacy"), "legacy", null,
            listOf(0, false, mapOf("@path" to "/secret"), listOf("x"), null)), 5, "—")
        assertEquals(listOf(List(5) { "—" }), rows)
        assertTrue(A2UITableData.rows(null, 2, "—").isEmpty())
    }

    @Test fun columnsKeepDuplicateTitlesAndApplyDisplayDefaults() {
        val parsed = A2UITableData.columns(listOf(mapOf("title" to "Name"), mapOf("title" to "Name", "width" to 160, "align" to "end"), mapOf("title" to "")))
        assertEquals(listOf("Name", "Name", ""), parsed.map { it.title })
        assertEquals(120f, parsed[0].width)
        assertEquals("start", parsed[0].align)
        assertEquals(160f, parsed[1].width)
        assertEquals("end", parsed[1].align)
    }

    @Test fun columnBoundsAndAlignmentParseConservatively() {
        val parsed = A2UITableData.columns(listOf(mapOf("title" to "A", "width" to 23, "align" to "left"), mapOf("title" to "B", "width" to 2000, "align" to "center")))
        assertEquals(A2UITableColumn("A", 120f, "start"), parsed[0])
        assertEquals(A2UITableColumn("B", 2000f, "center"), parsed[1])
    }

    @Test fun optionsRetainDisplayFlagsBoundsAndColors() {
        val options = A2UITableOptions.from(mapOf("rowHeight" to -1, "headerHeight" to 200,
            "cellPadding" to 33, "showHeader" to false, "fixedHeader" to false, "bordered" to false,
            "striped" to true, "emptyText" to "Empty", "emptyCellText" to "?",
            "headerBackgroundColor" to "#123456", "stripeColor" to "#80123456"))
        assertEquals(44f, options.rowHeight)
        assertEquals(200f, options.headerHeight)
        assertEquals(8f, options.cellPadding)
        assertEquals(false, options.showHeader)
        assertEquals(false, options.fixedHeader)
        assertEquals(false, options.bordered)
        assertEquals(true, options.striped)
        assertEquals("Empty", options.emptyText)
        assertEquals("?", options.emptyCellText)
        assertEquals(0xFF123456L, options.headerColor)
        assertEquals(0x80123456L, options.stripeColor)
        assertEquals(0xFFF9FAFBL, A2UITableOptions.from(mapOf("stripeColor" to "red")).stripeColor)
    }
}
