package com.tencent.kuikly.a2ui.extensions.table

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class A2UITableDataTest {
    private val columns = A2UITableData.columns(listOf(
        mapOf("key" to "name", "title" to "Name"),
        mapOf("key" to "count", "title" to "Count", "type" to "number"),
        mapOf("key" to "active", "title" to "Active", "type" to "boolean"),
    ))

    @Test fun cellsPreserveZeroFalseAndRejectComplexValues() {
        val rows = A2UITableData.rows(listOf(
            mapOf("id" to "a", "name" to false, "count" to 0, "active" to false),
            mapOf("id" to "b", "name" to mapOf("@path" to "/secret"), "count" to Double.NaN, "active" to 1),
            mapOf("id" to "c", "name" to listOf("x"), "count" to "42", "active" to null),
        ), columns, "id", "—")
        assertEquals(listOf("false", "0", "false"), rows[0].cells)
        assertEquals(listOf("—", "—", "—"), rows[1].cells)
        assertEquals(listOf("—", "—", "—"), rows[2].cells)
    }

    @Test fun invalidAndDuplicateRowKeysAreNeverIndexIdentities() {
        val rows = A2UITableData.rows(listOf(mapOf("id" to "a"), mapOf("id" to "a"),
            mapOf("id" to ""), mapOf("id" to 0), mapOf("id" to "valid")), columns, "id", "—")
        rows.take(4).forEach { assertNull(it.key) }
        assertEquals("valid", rows[4].key)
    }

    @Test fun columnsUseDirectFieldsAndDeduplicateKeys() {
        val parsed = A2UITableData.columns(listOf(mapOf("key" to "name", "title" to "Name", "field" to "literal.field"),
            mapOf("key" to "name", "title" to "Duplicate"), mapOf("key" to "", "title" to "Invalid")))
        assertEquals(1, parsed.size)
        assertEquals(120f, parsed.single().width)
        assertEquals(listOf("direct"), A2UITableData.rows(listOf(mapOf("literal.field" to "direct")), parsed, "id", "—").single().cells)
        assertEquals(listOf("a", "b"), A2UITableData.selected(listOf("a", "a", "", false, "b")))
    }

    @Test fun optionsParseBoundsAndColorsConservatively() {
        val options = A2UITableOptions.from(mapOf("rowHeight" to -1, "headerHeight" to 200,
            "cellPadding" to 33, "selectionMode" to "invalid", "headerBackgroundColor" to "#123456",
            "stripeColor" to "#80123456", "selectedRowColor" to "red"))
        assertEquals(44f, options.rowHeight)
        assertEquals(200f, options.headerHeight)
        assertEquals(8f, options.cellPadding)
        assertEquals("none", options.selectionMode)
        assertEquals(0xFF123456L, options.headerColor)
        assertEquals(0x80123456L, options.stripeColor)
        assertEquals(0xFFE8F0FEL, options.selectedColor)
    }
}
