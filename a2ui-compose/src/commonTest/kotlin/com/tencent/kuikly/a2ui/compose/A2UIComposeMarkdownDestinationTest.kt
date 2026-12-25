package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeMarkdownDestinationTest {
    @Test fun nestedAndEscapedImageDestinationsKeepExactUrlAndOrder() {
        for ((source, url) in listOf(
            "![a](https://example.com/a(b(c)).png)" to "https://example.com/a(b(c)).png",
            "![a](https://example.com/a\\(b\\).png)" to "https://example.com/a(b).png",
            "![a](<https://example.com/a(b).png> \"caption\")" to "https://example.com/a(b).png",
            "![a](https://example.com/a.png 'caption (text)')" to "https://example.com/a.png")) {
            val blocks = ComposeMarkdownParser.parse("before $source after")
            assertEquals(3, blocks.size)
            assertEquals(ComposeMarkdownBlock.Paragraph("before "), blocks[0])
            assertEquals(url, (blocks[1] as ComposeMarkdownBlock.Picture).url)
            assertEquals(ComposeMarkdownBlock.Paragraph(" after"), blocks[2])
        }
    }
    @Test fun codeEscapesAndMalformedDestinationsCannotCreateRequests() {
        for (raw in listOf("`![a](https://example.com/a(b))`", "\\![a](https://example.com/a)", "![a](https://example.com/a(b)", "![a](<https://example.com/a)"))
            assertTrue(ComposeMarkdownParser.parse(raw).none { it is ComposeMarkdownBlock.Picture }, raw)
        assertFailsWith<IllegalArgumentException> { ComposeMarkdownParser.parse("![a](https://example.com/" + "(".repeat(33) + ")".repeat(34)) }
    }
}
