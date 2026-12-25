package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.ui.text.LinkAnnotation
import com.tencent.kuikly.compose.ui.unit.Density
import kotlin.test.*

class A2UIComposeMarkdownTest {
    @Test fun safeLinksRejectDangerousSchemesControlCharactersAndMissingHosts() {
        for (url in listOf("https://example.com/a?q=1#x", "HTTP://example.com", "mailto:hello@example.com")) assertEquals(url, safeMarkdownLink(url))
        for (url in listOf("javascript:alert(1)", "data:text/html,test", "file:///tmp/a", "/relative", "https://", " https://example.com", "https://example.com\n", "https:\\example.com", "https://user@example.com", "mailto:a%0d%0aBcc:test")) assertNull(safeMarkdownLink(url), url)
    }

    @Test fun tablesParseEscapedPipesCodeAlignmentAndMissingCells() {
        val table = ComposeMarkdownParser.parse("| Name | Value | Extra |\n| :--- | ---: | :---: |\n| a\\|b | `x|y` | 1 |\n| end | 2 |").single() as ComposeMarkdownBlock.Table
        assertEquals(listOf("Name", "Value", "Extra"), table.headers)
        assertEquals(listOf("left", "right", "center"), table.alignment)
        assertEquals(listOf("a|b", "`x|y`", "1"), table.rows[0])
        assertEquals(listOf("end", "2", ""), table.rows[1])
    }

    @Test fun fencedCodeDoesNotBecomeTableOrImageAndUnclosedFenceRemainsLiteral() {
        val raw = "```kotlin\n![alt](https://example.com/a)\n| A |\n| --- |\n```\nAfter"
        val blocks = ComposeMarkdownParser.parse(raw)
        assertEquals(2, blocks.size)
        assertTrue(blocks[0] is ComposeMarkdownBlock.Code)
        assertTrue((blocks[0] as ComposeMarkdownBlock.Code).text.contains("![alt]"))
        assertEquals(ComposeMarkdownBlock.Paragraph("After"), blocks[1])
        assertEquals(ComposeMarkdownBlock.Code("literal"), ComposeMarkdownParser.parse("~~~\nliteral").single())
    }

    @Test fun listContinuationIndentPreservesMarkersRepeatedInBody() {
        val list = ComposeMarkdownParser.parse("  12. prefix 12. body\n      continued\n      - nested\n\nAfter")
        val first = list[0] as ComposeMarkdownBlock.ListBlock
        assertEquals(12, first.start)
        assertEquals(ComposeMarkdownBlock.Paragraph("prefix 12. body\ncontinued"), first.items.single()[0])
        assertTrue(first.items.single()[1] is ComposeMarkdownBlock.ListBlock)
        assertEquals(ComposeMarkdownBlock.Paragraph("After"), list[1])
        val unordered = ComposeMarkdownParser.parse("- prefix - body\n  next").single() as ComposeMarkdownBlock.ListBlock
        assertEquals(ComposeMarkdownBlock.Paragraph("prefix - body\nnext"), unordered.items.single().single())
    }

    @Test fun mixedImageTextKeepsOrderButCodeAndEscapesAreNotImages() {
        val blocks = ComposeMarkdownParser.parse("Before ![alt](https://example.com/a.png) after")
        assertEquals(listOf(ComposeMarkdownBlock.Paragraph("Before "), ComposeMarkdownBlock.Picture("alt", "https://example.com/a.png"), ComposeMarkdownBlock.Paragraph(" after")), blocks)
        assertTrue(ComposeMarkdownParser.parse("`![alt](https://example.com/a.png)`").all { it is ComposeMarkdownBlock.Paragraph })
        assertTrue(ComposeMarkdownParser.parse("\\![alt](https://example.com/a.png)").all { it is ComposeMarkdownBlock.Paragraph })
    }

    @Test fun boundedBlockAndTableInputsFailBeforeRendering() {
        assertFailsWith<IllegalArgumentException> { ComposeMarkdownParser.parse("a".repeat(131073)) }
        assertFailsWith<IllegalArgumentException> { ComposeMarkdownParser.parse((1..513).joinToString("\n\n") { "paragraph" }) }
        assertFailsWith<IllegalArgumentException> { ComposeMarkdownParser.parse("| a |\n| --- |\n" + "| row |\n".repeat(257)) }
        assertFailsWith<IllegalArgumentException> { ComposeMarkdownParser.parse("|" + List(33) { "a" }.joinToString("|") + "|\n|" + List(33) { "---" }.joinToString("|") + "|") }
    }

    @Test fun unsupportedHtmlAndUnsafeResourcesHaveExplicitDiagnostics() {
        assertTrue(ComposeMarkdownParser.diagnostics("<div>literal</div>", emptyMap()).single().contains("HTML"))
        assertTrue(ComposeMarkdownParser.diagnostics("![alt](data:image/png,abc)", emptyMap()).single().contains("image URL"))
        assertTrue(ComposeMarkdownParser.diagnostics("[unsafe](javascript:evil)", emptyMap()).any { it.contains("non-interactive") })
        assertTrue(ComposeMarkdownParser.diagnostics("| A |\n| --- |", mapOf("styles" to mapOf("numberOfLines" to 1))).single().contains("per text block"))
    }

    @Test fun linksAreBoundToTheirOwnSpanRatherThanWholeParagraph() {
        val text = markdownText("[one](https://one.example) plain [two](https://two.example)", A2UIThemeResolver()) { null }
        assertEquals("https://one.example", markdownLinkAtOffset(text, 0))
        assertNull(markdownLinkAtOffset(text, 4))
        assertEquals("https://two.example", markdownLinkAtOffset(text, text.length - 1))
        assertNull(markdownLinkAtOffset(text, text.length))
        val bound = bindMarkdownLinks(text) {}
        assertEquals(2, bound.getLinkAnnotations(0, bound.length).size)
        assertTrue(bound.getLinkAnnotations(0, bound.length).all { it.item is LinkAnnotation.Clickable })
    }

    @Test fun textSpacingIndentAndShadowUseTheDeclaredLogicalUnits() {
        val style = mapOf("lineHeight" to 20, "lineSpacing" to 4, "firstLineHeadIndent" to 8,
            "textShadow" to mapOf("offsetX" to 2, "offsetY" to -3, "radius" to 4, "color" to "text_primary"))
        val density = Density(2f, 1f)
        assertEquals(24f, composeTextLineHeight(style, density).value)
        assertEquals(8f, composeTextIndent(style).value)
        val shadow = assertNotNull(composeTextShadow(style, A2UIThemeResolver(), density))
        assertEquals(4f, shadow.offset.x); assertEquals(-6f, shadow.offset.y); assertEquals(8f, shadow.blurRadius)
    }
}
