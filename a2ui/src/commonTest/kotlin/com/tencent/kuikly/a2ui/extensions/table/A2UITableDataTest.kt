package com.tencent.kuikly.a2ui.extensions.table

import kotlin.test.Test
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class A2UITableDataTest {
    @Test fun sourceOptionColorsRejectNonTokensWhileInternalHexConversionStillWorks() {
        val surface = A2UIThemeResolver()
        for (invalid in listOf("#123456", "#80123456", "4281558681", "red", "rgb(1,2,3)", "missing_token")) {
            assertFailsWith<IllegalArgumentException> { surface.resolveColor(invalid) }
        }
        assertEquals(0xFF123456L, A2UITableData.color("#123456", 0L, surface))
        assertEquals(0x80123456L, A2UITableData.color("#80123456", 0L, surface))
    }

    @Test fun surfaceOptionsResolveTokensAndDimensionsAtEachRefresh() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"shape":{"table_row_height":52},"colors":{"table_header_bg":{"light":"#123456","dark":"#123456"},"table_stripe_bg":{"light":"#654321","dark":"#654321"}}}""")
        val source = mapOf("striped" to true)
        val first = A2UITableOptions.from(source, surface)
        assertEquals(52f, first.rowHeight)
        assertEquals(0xFF123456L, first.headerColor)
        assertEquals(0xFF654321L, first.stripeColor)
        surface.patch("""{"colors":{"table_stripe_bg":{"light":"#ABCDEF","dark":"#ABCDEF"}}}""")
        val second = A2UITableOptions.from(source, surface)
        assertEquals(0xFF123456L, second.headerColor)
        assertEquals(0xFFABCDEFL, second.stripeColor)
        assertEquals(first.rowHeight, second.rowHeight)
        assertEquals(36f, A2UITableOptions.from(mapOf("rowHeight" to 36), surface).rowHeight)
        assertEquals(0xFF112233L, A2UITableData.color("#112233", 0L, surface))
        assertEquals(7L, A2UITableData.color("invalid", 7L, surface))
    }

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
        assertEquals(40f, defaults.headerHeight)
        assertEquals(40f, defaults.rowHeight)
        assertEquals(120f, A2UITableData.contentHeight(2, true, defaults))
        assertEquals(80f, A2UITableData.contentHeight(0, true, defaults))
        assertEquals(80f, A2UITableData.contentHeight(50, false, defaults))
        assertEquals(320f, A2UITableData.contentHeight(8, true, defaults).coerceAtMost(defaults.maxHeight))
        assertEquals(80f, A2UITableData.contentHeight(2, true, defaults.copy(showHeader = false)))
        assertEquals(320f, defaults.maxHeight)
        assertEquals(80f, defaults.minColumnWidth)
        val options = A2UITableOptions.from(mapOf("maxHeight" to 160, "minColumnWidth" to 100, "rowHeight" to 32))
        assertEquals(160f, options.maxHeight)
        assertEquals(100f, options.minColumnWidth)
        assertEquals(32f, options.rowHeight)
        assertEquals(320f, A2UITableOptions.from(mapOf("maxHeight" to -1)).maxHeight)
    }

    @Test fun omittedOptionsUseCatalogDefaultsAndSurfaceOverridesStayOptional() {
        val surface = A2UIThemeResolver()
        val defaults = A2UITableOptions.from(null, surface)
        assertEquals(A2UITableOptions(), defaults)
        assertEquals(40f, defaults.rowHeight)
        assertEquals(40f, defaults.headerHeight)
        assertEquals(8f, defaults.cellPadding)
        assertEquals(80f, defaults.minColumnWidth)
        assertEquals(320f, defaults.maxHeight)
        assertEquals(true, defaults.showHeader)
        assertEquals(true, defaults.fixedHeader)
        assertEquals(true, defaults.bordered)
        assertEquals(false, defaults.striped)
        assertEquals("暂无数据", defaults.emptyText)
        assertEquals("—", defaults.emptyCellText)
        surface.patch("""{"shape":{"table_row_height":52,"table_header_height":60,"table_cell_padding":12,"table_min_column_width":100,"table_max_height":240}}""")
        val themed = A2UITableOptions.from(emptyMap<String, Any?>(), surface)
        assertEquals(listOf(52f, 60f, 12f, 100f, 240f),
            listOf(themed.rowHeight, themed.headerHeight, themed.cellPadding, themed.minColumnWidth, themed.maxHeight))
        assertEquals(164f, A2UITableData.contentHeight(2, true, themed))
        assertEquals(defaults, A2UITableOptions.from(null, A2UIThemeResolver()))
        surface.clear()
        assertEquals(defaults, A2UITableOptions.from(null, surface))
    }

    @Test fun validExplicitDimensionsWinOverThemeAndInvalidValuesFallBackToTheme() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"shape":{"table_row_height":52,"table_header_height":60,"table_cell_padding":12,"table_min_column_width":100,"table_max_height":240}}""")
        val dimensions = listOf("rowHeight", "headerHeight", "cellPadding", "minColumnWidth", "maxHeight")
        val explicit = A2UITableOptions.from(dimensions.zip(listOf(32, 36, 4, 120, 160)).toMap(), surface)
        assertEquals(listOf(32f, 36f, 4f, 120f, 160f),
            listOf(explicit.rowHeight, explicit.headerHeight, explicit.cellPadding, explicit.minColumnWidth, explicit.maxHeight))
        assertEquals(100f, A2UITableData.contentHeight(2, true, explicit))
        val themed = A2UITableOptions.from(null, surface)
        for (invalid in listOf(null, "44", -1, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(themed, A2UITableOptions.from(dimensions.associateWith { invalid }, surface))
        }
        assertEquals(themed, A2UITableOptions.from(dimensions.zip(listOf(201, 201, 33, 2001, 10001)).toMap(), surface))
        val boundary = A2UITableOptions.from(dimensions.zip(listOf(24, 200, 0, 2000, 10000)).toMap(), surface)
        assertEquals(listOf(24f, 200f, 0f, 2000f, 10000f),
            listOf(boundary.rowHeight, boundary.headerHeight, boundary.cellPadding, boundary.minColumnWidth, boundary.maxHeight))
    }

    @Test fun optionsRetainDisplayFlagsBoundsAndColors() {
        val surface = A2UIThemeResolver()
        surface.patch("""{"colors":{"table_header_bg":{"light":"#123456","dark":"#123456"},"table_stripe_bg":{"light":"#80123456","dark":"#80123456"}}}""")
        val options = A2UITableOptions.from(mapOf("rowHeight" to -1, "headerHeight" to 200,
            "cellPadding" to 33, "showHeader" to false, "fixedHeader" to false, "bordered" to false,
            "striped" to true, "emptyText" to "Empty", "emptyCellText" to "?"), surface)
        assertEquals(40f, options.rowHeight)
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
        for (key in listOf("headerBackgroundColor", "stripeColor")) {
            for (value in listOf("table_stripe_bg", "#123456", "red", null)) {
                assertFailsWith<IllegalArgumentException> { A2UITableOptions.from(mapOf(key to value), surface) }
            }
        }
    }
}
