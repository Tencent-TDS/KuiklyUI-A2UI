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
        assertEquals(null, parsed[0].width)
        assertEquals(null, parsed[0].align)
        assertEquals("start", parsed[0].resolvedAlign)
        assertEquals(160f, parsed[1].width)
        assertEquals("end", parsed[1].align)
    }

    @Test fun columnBoundsAndAlignmentParseConservatively() {
        val parsed = A2UITableData.columns(listOf(mapOf("title" to "A", "width" to 23, "align" to "left"), mapOf("title" to "B", "width" to 2000, "align" to "center")))
        assertEquals(A2UITableColumn("A"), parsed[0])
        assertEquals(A2UITableColumn("B", 2000f, "center"), parsed[1])
    }

    @Test fun typeHintsSetDefaultAlignmentButExplicitAlignWins() {
        val parsed = A2UITableData.columns(listOf(mapOf("title" to "Text"), mapOf("title" to "Number", "type" to "number"),
            mapOf("title" to "Boolean", "type" to "boolean"), mapOf("title" to "Override", "type" to "number", "align" to "start")))
        assertEquals(listOf("start", "end", "center", "start"), parsed.map { it.resolvedAlign })
        assertEquals(listOf(listOf("12", "false", "")), A2UITableData.rows(listOf(listOf("12", "false", "")), 3, "—"))
    }

    @Test fun widthsShareParentRespectMinimumAndDistributePositiveRemainder() {
        val automatic = List(3) { A2UITableColumn("$it") }
        assertEquals(listOf(100f, 100f, 100f), A2UITableData.widths(automatic, 300f, 80f))
        assertEquals(listOf(80f, 80f, 80f), A2UITableData.widths(automatic, 180f, 80f))
        assertEquals(listOf(100f, 140f), A2UITableData.widths(listOf(A2UITableColumn("A", 60f), A2UITableColumn("B", 100f)), 240f, 80f))
        assertEquals(listOf(200f, 160f), A2UITableData.widths(listOf(A2UITableColumn("A", 200f), A2UITableColumn("B")), 320f, 80f))
        assertEquals(listOf(140f, 260f), A2UITableData.widths(listOf(A2UITableColumn("A", 80f), A2UITableColumn("B")), 400f, 80f))
        assertEquals(listOf(80f, 80f, 80f), A2UITableData.widths(automatic, 0f, 80f))
        assertEquals(emptyList(), A2UITableData.widths(emptyList(), 300f, 80f))
    }

    @Test fun heightUsesDefaultsAndIncludesHeaderAndEmptyBody() {
        val defaults = A2UITableOptions()
        assertEquals(132f, A2UITableData.contentHeight(2, true, defaults))
        assertEquals(88f, A2UITableData.contentHeight(0, true, defaults))
        assertEquals(88f, A2UITableData.contentHeight(50, false, defaults))
        assertEquals(320f, A2UITableData.contentHeight(8, true, defaults).coerceAtMost(defaults.maxHeight))
        assertEquals(88f, A2UITableData.contentHeight(2, true, defaults.copy(showHeader = false)))
        assertEquals(320f, defaults.maxHeight)
        assertEquals(80f, defaults.minColumnWidth)
        val options = A2UITableOptions.from(mapOf("maxHeight" to 160, "minColumnWidth" to 100, "rowHeight" to 32))
        assertEquals(160f, options.maxHeight)
        assertEquals(100f, options.minColumnWidth)
        assertEquals(32f, options.rowHeight)
        assertEquals(320f, A2UITableOptions.from(mapOf("maxHeight" to -1)).maxHeight)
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
