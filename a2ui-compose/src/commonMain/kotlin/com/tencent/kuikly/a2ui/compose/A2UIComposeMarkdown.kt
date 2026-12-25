package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tencent.kuikly.a2ui.markdown.MarkdownParser
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.foundation.layout.width
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.AnnotatedString
import com.tencent.kuikly.compose.ui.unit.dp

/** The host owns navigation. A null handler leaves links non-interactive. */
val LocalA2UIMarkdownLinkHandler = staticCompositionLocalOf<((String) -> Unit)?> { null }

internal fun safeMarkdownLink(raw: String): String? {
    if (raw.isEmpty() || raw != raw.trim() || raw.any { it.isWhitespace() || it.code < 32 || it.code == 127 || it == '\\' }) return null
    val scheme = raw.substringBefore(':', "").lowercase()
    if (scheme == "mailto") return raw.takeIf { it.substringAfter(':').isNotEmpty() && !it.contains(Regex("%0[ad]", RegexOption.IGNORE_CASE)) }
    if (scheme !in setOf("http", "https") || !raw.substringAfter(':').startsWith("//")) return null
    val authority = raw.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
    return raw.takeIf { authority.isNotBlank() && !authority.contains('@') && !authority.startsWith(':') }
}

internal sealed interface ComposeMarkdownBlock {
    data class Paragraph(val text: String) : ComposeMarkdownBlock
    data class Code(val text: String) : ComposeMarkdownBlock
    data class Quote(val blocks: List<ComposeMarkdownBlock>) : ComposeMarkdownBlock
    data class ListBlock(val start: Int?, val items: List<List<ComposeMarkdownBlock>>) : ComposeMarkdownBlock
    data class Picture(val alt: String, val url: String) : ComposeMarkdownBlock
    data class Table(val headers: List<String>, val alignment: List<String>, val rows: List<List<String>>) : ComposeMarkdownBlock
}

internal object ComposeMarkdownParser {
    private val fence = Regex("^ {0,3}(`{3,}|~{3,})(.*)$")
    private val delimiter = Regex(":?-{3,}:?")
    private data class PictureMatch(val start: Int, val end: Int, val alt: String, val url: String)
    private fun pictures(text: String): List<PictureMatch> {
        val result = mutableListOf<PictureMatch>()
        var index = 0
        var code = 0
        while (index < text.length) {
            if (text[index] == '\\') { index += 2; continue }
            if (text[index] == '`') {
                var end = index
                while (end < text.length && text[end] == '`') end++
                val count = end - index
                if (code == 0) code = count else if (code == count) code = 0
                index = end; continue
            }
            if (code != 0 || !text.startsWith("![", index)) { index++; continue }
            var labelEnd = index + 2
            while (labelEnd < text.length && text[labelEnd] != ']' && text[labelEnd] != '\n')
                labelEnd += if (text[labelEnd] == '\\') 2 else 1
            if (labelEnd >= text.length || !text.startsWith("](", labelEnd)) { index++; continue }
            var end = labelEnd + 2
            var depth = 1
            var angle = false
            var quote: Char? = null
            while (end < text.length && text[end] != '\n' && depth > 0) {
                val char = text[end]
                if (char == '\\') { end += 2; continue }
                if (quote != null) { if (char == quote) quote = null }
                else if (angle) { if (char == '>') angle = false }
                else when (char) {
                    '<' -> if (end == labelEnd + 2) angle = true
                    '"', '\'' -> if (end > labelEnd + 2 && text[end - 1].isWhitespace()) quote = char
                    '(' -> { depth++; require(depth <= 32) { "Markdown image destination nesting exceeds limit" } }
                    ')' -> depth--
                }
                if (depth > 0) end++
            }
            if (depth != 0 || end >= text.length) { index++; continue }
            val destination = text.substring(labelEnd + 2, end).trim()
            val url = if (destination.startsWith('<') && '>' in destination) destination.substringAfter('<').substringBefore('>')
                else destination.substringBefore(' ').substringBefore('\t')
            result.add(PictureMatch(index, end + 1, text.substring(index + 2, labelEnd).replace("\\]", "]"), url.replace("\\(", "(").replace("\\)", ")")))
            index = end + 1
        }
        return result
    }

    private val quote = Regex("^ {0,3}> ?(.*)$")
    private val listItem = Regex("^ {0,3}([-+*]|[0-9]{1,9}[.)]) +(.+)$")
    fun parse(raw: String): List<ComposeMarkdownBlock> = parse(raw, 0, intArrayOf(0))
    private fun parse(raw: String, depth: Int, budget: IntArray): List<ComposeMarkdownBlock> {
        require(depth <= 8) { "Markdown block nesting exceeds limit" }
        require(raw.length <= 131072) { "Markdown exceeds the text input limit" }
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<ComposeMarkdownBlock>()
        val paragraph = mutableListOf<String>()
        fun add(block: ComposeMarkdownBlock) { require(budget[0]++ < 512) { "Markdown exceeds the block limit" }; blocks.add(block) }
        fun flush() {
            if (paragraph.isEmpty()) return
            val text = paragraph.joinToString("\n")
            val matches = pictures(text)
            var position = 0
            for (match in matches) {
                if (match.start > position) add(ComposeMarkdownBlock.Paragraph(text.substring(position, match.start)))
                add(ComposeMarkdownBlock.Picture(match.alt, match.url))
                position = match.end
            }
            if (position < text.length || matches.isEmpty()) add(ComposeMarkdownBlock.Paragraph(text.substring(position)))
            paragraph.clear()
        }
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val opening = fence.matchEntire(line)
            if (opening != null) {
                flush()
                val marker = opening.groupValues[1]
                val code = mutableListOf<String>()
                index++
                while (index < lines.size) {
                    val trimmed = lines[index].trim()
                    if (trimmed.length >= marker.length && trimmed.all { it == marker.first() }) { index++; break }
                    code.add(lines[index++])
                }
                add(ComposeMarkdownBlock.Code(code.joinToString("\n")))
                continue
            }
            if (quote.matches(line)) {
                flush()
                val body = mutableListOf<String>()
                while (index < lines.size) {
                    val quoted = quote.matchEntire(lines[index]) ?: break
                    body.add(quoted.groupValues[1]); index++
                }
                add(ComposeMarkdownBlock.Quote(parse(body.joinToString("\n"), depth + 1, budget)))
                continue
            }
            val firstItem = listItem.matchEntire(line)
            if (firstItem != null) {
                flush()
                val start = firstItem.groupValues[1].dropLast(1).toIntOrNull()
                val items = mutableListOf<List<ComposeMarkdownBlock>>()
                while (index < lines.size) {
                    val item = listItem.matchEntire(lines[index]) ?: break
                    if ((item.groupValues[1].dropLast(1).toIntOrNull() != null) != (start != null)) break
                    val indent = item.value.length - item.groupValues[2].length
                    val body = mutableListOf(item.groupValues[2]); index++
                    while (index < lines.size && lines[index].takeWhile { it == ' ' }.length >= indent) {
                        body.add(lines[index].drop(indent)); index++
                    }
                    items.add(parse(body.joinToString("\n"), depth + 1, budget))
                }
                add(ComposeMarkdownBlock.ListBlock(start, items))
                continue
            }
            val header = cells(line)
            val divider = lines.getOrNull(index + 1)?.let(::cells)
            if (header.size >= 1 && line.contains('|') && divider != null && divider.size == header.size && divider.all { delimiter.matches(it) }) {
                flush()
                require(header.size <= 32) { "Markdown table exceeds the column limit" }
                val align = divider.map { when { it.startsWith(':') && it.endsWith(':') -> "center"; it.endsWith(':') -> "right"; else -> "left" } }
                val rows = mutableListOf<List<String>>()
                index += 2
                while (index < lines.size && lines[index].isNotBlank() && lines[index].contains('|') && fence.matchEntire(lines[index]) == null) {
                    require(rows.size < 256) { "Markdown table exceeds the row limit" }
                    val row = cells(lines[index++])
                    rows.add(List(header.size) { row.getOrElse(it) { "" } })
                }
                add(ComposeMarkdownBlock.Table(header, align, rows))
                continue
            }
            if (line.isBlank()) flush() else paragraph.add(line)
            index++
        }
        flush()
        return blocks
    }

    fun cells(line: String): List<String> {
        val text = line.trim()
        val cells = mutableListOf<String>()
        val builder = StringBuilder()
        var position = 0
        var codeMarker = 0
        while (position < text.length) {
            val char = text[position]
            if (char == '\\' && position + 1 < text.length && text[position + 1] == '|') { builder.append('|'); position += 2; continue }
            if (char == '`') {
                val count = text.substring(position).takeWhile { it == '`' }.length
                if (codeMarker == 0) codeMarker = count else if (codeMarker == count) codeMarker = 0
                repeat(count) { builder.append('`') }; position += count; continue
            }
            if (char == '|' && codeMarker == 0) { cells.add(builder.toString().trim()); builder.clear() } else builder.append(char)
            position++
        }
        cells.add(builder.toString().trim())
        if (text.startsWith('|') && cells.firstOrNull() == "") cells.removeAt(0)
        if (text.endsWith('|') && !text.endsWith("\\|") && cells.lastOrNull() == "") cells.removeAt(cells.lastIndex)
        return cells
    }

    private fun flatten(blocks: List<ComposeMarkdownBlock>): List<ComposeMarkdownBlock> = blocks.flatMap { block ->
        listOf(block) + when (block) {
            is ComposeMarkdownBlock.Quote -> flatten(block.blocks)
            is ComposeMarkdownBlock.ListBlock -> block.items.flatMap(::flatten)
            else -> emptyList()
        }
    }

    fun diagnostics(raw: String, properties: Map<String, Any?>): List<String> {
        val blocks = flatten(parse(raw))
        return buildList {
            if (blocks.filterIsInstance<ComposeMarkdownBlock.Paragraph>().any { Regex("</?[A-Za-z][^>]*>").containsMatchIn(it.text) })
                add("Compose Markdown HTML is displayed as literal text; HTML rendering is not implemented")
            if (blocks.any { it !is ComposeMarkdownBlock.Paragraph } && (properties["styles"] as? Map<*, *>)?.containsKey("numberOfLines") == true)
                add("Compose Markdown numberOfLines applies per text block, not to the entire block document")
            if (blocks.filterIsInstance<ComposeMarkdownBlock.Picture>().any { safeMarkdownLink(it.url)?.substringBefore(':')?.lowercase() !in setOf("http", "https") })
                add("Compose Markdown image URL is not allowed; only HTTP/HTTPS images are loaded")
            if (blocks.filterIsInstance<ComposeMarkdownBlock.Paragraph>().any { block -> MarkdownParser.parse(block.text).any { it.link != null && safeMarkdownLink(it.link!!) == null } })
                add("Compose Markdown unsafe or relative link is non-interactive")
        }
    }
}

@Composable
internal fun ComposeMarkdown(scope: A2UIComposeComponentScope, blocks: List<ComposeMarkdownBlock>, style: Map<String, Any?>,
    modifier: Modifier = scope.modifier) {
    val resolver = LocalA2UIFontResolver.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block -> androidx.compose.runtime.key(index, block::class) {
            when (block) {
                is ComposeMarkdownBlock.Quote -> ComposeMarkdown(scope, block.blocks, style,
                    Modifier.background(color("input_bg", scope.theme)).padding(8.dp))
                is ComposeMarkdownBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEachIndexed { item, blocks -> Row {
                        ComposeStyledText(scope, AnnotatedString(block.start?.let { "${it + item}." } ?: "•"), style, Modifier.width(36.dp))
                        ComposeMarkdown(scope, blocks, style, Modifier.weight(1f))
                    } }
                }
                is ComposeMarkdownBlock.Paragraph -> ComposeStyledText(scope, markdownText(block.text, scope.theme, resolver), style)
                is ComposeMarkdownBlock.Code -> ComposeStyledText(scope, AnnotatedString(block.text), style + scope.theme.typography("code") + mapOf("fontFamily" to "monospace"),
                    Modifier.background(color("input_bg", scope.theme)).padding(8.dp))
                is ComposeMarkdownBlock.Picture -> {
                    val source = safeMarkdownLink(block.url)?.takeIf { it.substringBefore(':').lowercase() in setOf("http", "https") }
                    if (source == null) ComposeStyledText(scope, AnnotatedString(block.alt), style)
                    else androidx.compose.runtime.key(scope.node.handle, source) {
                        ComposeImage(scope, source, block.alt, Modifier.height(160.dp), ContentScale.Fit)
                    }
                }
                is ComposeMarkdownBlock.Table -> BoxWithConstraints {
                    val bounded = constraints.hasBoundedWidth
                    val available = constraints.maxWidth.takeIf { bounded }
                    val content: @Composable () -> Unit = { ComposeMarkdownTable(scope, block, style, available) }
                    androidx.compose.runtime.key(bounded) {
                        if (bounded) LazyRow(userScrollEnabled = scope.interactionEnabled()) {
                            item(key = "markdown-table") { content() }
                        } else content()
                    }
                }
            }
        } }
    }
}
