package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeMarkdownBlocksTest {
    @Test fun quotesAndListsNestCodeImagesAndTablesWithoutHtmlExecution() {
        val quote = ComposeMarkdownParser.parse("> intro\n> - first\n>   ![image](https://example.com/a.png)\n> - second\n>   ```\n>   <b>literal</b>\n>   ```").single() as ComposeMarkdownBlock.Quote
        assertEquals(ComposeMarkdownBlock.Paragraph("intro"), quote.blocks[0])
        val list = quote.blocks[1] as ComposeMarkdownBlock.ListBlock
        assertNull(list.start); assertEquals(2, list.items.size)
        assertTrue(list.items[0].any { it is ComposeMarkdownBlock.Picture })
        assertTrue(list.items[1].any { it is ComposeMarkdownBlock.Code })
        val ordered = ComposeMarkdownParser.parse("3. third\n4. fourth").single() as ComposeMarkdownBlock.ListBlock
        assertEquals(3, ordered.start)
        assertEquals(2, ordered.items.size)
        val table = (ComposeMarkdownParser.parse("> | A | B |\n> | --- | --- |\n> | long | value |").single() as ComposeMarkdownBlock.Quote).blocks.single()
        assertTrue(table is ComposeMarkdownBlock.Table)
        assertTrue(ComposeMarkdownParser.diagnostics("> <b>literal</b>", emptyMap()).single().contains("HTML"))
        assertTrue(ComposeMarkdownParser.diagnostics("> ![x](data:bad)", emptyMap()).single().contains("image URL"))
    }
    @Test fun nestingAndWholeDocumentBlockBudgetRemainBounded() {
        assertFailsWith<IllegalArgumentException> { ComposeMarkdownParser.parse("> ".repeat(9) + "deep") }
        assertFailsWith<IllegalArgumentException> { ComposeMarkdownParser.parse((1..256).joinToString("\n") { "> - item $it\n>   another\n>   \n" }) }
        assertTrue(ComposeMarkdownParser.parse("```\n> - literal\n```").single() is ComposeMarkdownBlock.Code)
    }
    @Test fun dynamicColumnsRespectNaturalMinMaxAndAvailableWidth() {
        assertEquals(listOf(80, 160, 320), markdownColumnWidths(listOf(10, 160, 10000), 80, 320, null))
        assertEquals(listOf(150, 250), markdownColumnWidths(listOf(100, 200), 80, 320, 400))
        assertEquals(listOf(100, 200), markdownColumnWidths(listOf(100, 200), 80, 320, 200))
        assertEquals(listOf(320, 320), markdownColumnWidths(listOf(100, 200), 80, 320, 1000))
        assertEquals(listOf(101, 100), markdownColumnWidths(listOf(80, 80), 80, 320, 201))
    }
    @Test fun rowsUseMaximumMeasuredCellHeightAndNeverFixedLineBudget() {
        assertEquals(listOf(24, 120, 48), markdownRowHeights(listOf(24, 16, 80, 120, 48, 24), 2))
        assertFailsWith<IllegalArgumentException> { markdownRowHeights(listOf(1), 2) }
        assertFailsWith<IllegalArgumentException> { markdownColumnWidths(listOf(-1), 80, 320, null) }
    }
}
