package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.markdown.MarkdownParser
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.geometry.Offset
import com.tencent.kuikly.compose.ui.graphics.Shadow
import com.tencent.kuikly.compose.ui.platform.LocalDensity
import com.tencent.kuikly.compose.ui.text.AnnotatedString
import com.tencent.kuikly.compose.ui.text.LinkAnnotation
import com.tencent.kuikly.compose.ui.text.LinkInteractionListener
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontFamily
import com.tencent.kuikly.compose.ui.text.font.FontStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
import com.tencent.kuikly.compose.ui.text.style.TextIndent
import com.tencent.kuikly.compose.ui.unit.Density
import com.tencent.kuikly.compose.ui.unit.TextUnit
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

/** Resolve registered host fonts; no downloads or platform font registration are performed here. */
val LocalA2UIFontResolver = staticCompositionLocalOf<(String) -> FontFamily?> { { null } }
internal val LocalA2UITextDefaults = staticCompositionLocalOf<Map<String, Any?>> { emptyMap() }

internal fun fontWeight(value: Any?): FontWeight = FontWeight((number(value)?.toInt() ?: (value as? String)?.toIntOrNull() ?: when (value?.toString()?.lowercase()) {
    "light" -> 300
    "medium" -> 500
    "semibold" -> 600
    "bold" -> 700
    else -> 400
}).coerceIn(1, 1000))

internal fun fontFamily(name: Any?, resolver: (String) -> FontFamily?): FontFamily {
    val value = name as? String ?: return FontFamily.Default
    return resolver(value) ?: when (value.lowercase()) {
        "serif" -> FontFamily.Serif
        "sans-serif", "sansserif" -> FontFamily.SansSerif
        "monospace" -> FontFamily.Monospace
        else -> FontFamily.Default
    }
}

internal fun textStyle(properties: Map<String, Any?>, theme: A2UIThemeResolver, inherited: Map<String, Any?>): Map<String, Any?> =
    A2UIComponentSpecs.textStyle(properties, theme) +
        (if (properties["variant"] == null || properties["variant"] == "body") inherited else emptyMap()) +
        A2UIComponentSpecs.styles("Text", properties)

internal fun markdownText(raw: String, theme: A2UIThemeResolver, resolver: (String) -> FontFamily?): AnnotatedString {
    val builder = AnnotatedString.Builder()
    MarkdownParser.parse(raw).forEach { span ->
        val start = builder.length
        builder.append(span.text)
        val role = when { span.code -> "code"; span.headingLevel > 0 -> "h${span.headingLevel}"; else -> null }
        val typography = role?.let(theme::typography).orEmpty()
        builder.addStyle(SpanStyle(
            fontWeight = if (span.bold) FontWeight.Bold else typography["fontWeight"]?.let(::fontWeight),
            fontStyle = if (span.italic) FontStyle.Italic else null,
            fontFamily = if (span.code) resolver(theme.value("typography.code.font_family") as? String ?: "monospace") ?: FontFamily.Monospace else null,
            fontSize = number(typography["fontSize"])?.sp ?: com.tencent.kuikly.compose.ui.unit.TextUnit.Unspecified,
            color = when { span.link != null -> color("text_link", theme); span.code -> color("markdown_code_text", theme); else -> com.tencent.kuikly.compose.ui.graphics.Color.Unspecified },
            textDecoration = when { span.strikethrough -> TextDecoration.LineThrough; span.link != null -> TextDecoration.Underline; else -> null },
        ), start, builder.length)
        span.link?.let(::safeMarkdownLink)?.let { builder.addStringAnnotation("URL", it, start, builder.length) }
    }
    return builder.toAnnotatedString()
}

/** Pure validation entry for the registry's preflight contract. */
internal fun validateComposeTextStyles(style: Map<String, Any?>, theme: A2UIThemeResolver) {
    for (key in listOf("fontSize", "lineHeight", "lineSpacing", "firstLineHeadIndent", "letterSpacing", "numberOfLines")) {
        val value = style[key] ?: continue
        val parsed = requireNotNull(number(value)) { "Text $key must be a finite number" }
        if (key in setOf("fontSize", "lineHeight", "lineSpacing")) require(parsed >= 0f) { "Text $key must be non-negative" }
    }
    val raw = style["textShadow"] ?: return
    val shadow = requireNotNull(raw as? Map<*, *>) { "Text textShadow must be a structured map" }
    for (key in listOf("offsetX", "offsetY", "radius")) {
        val parsed = shadow[key]?.let { requireNotNull(number(it)) { "Text textShadow.$key must be a finite number" } } ?: 0f
        if (key == "radius") require(parsed >= 0f) { "Text textShadow.radius must be non-negative" }
    }
    val value = shadow["color"]
    require(value == null || value is String) { "Text textShadow.color must be a color token or hex string" }
    color(value as? String ?: "text_primary", theme)
}

internal fun composeTextShadow(style: Map<String, Any?>, theme: A2UIThemeResolver, density: Density): Shadow? {
    val shadow = style["textShadow"] as? Map<*, *> ?: return null
    return Shadow(color = color(shadow["color"] as? String ?: "text_primary", theme),
        offset = with(density) { Offset((number(shadow["offsetX"]) ?: 0f).dp.toPx(), (number(shadow["offsetY"]) ?: 0f).dp.toPx()) },
        blurRadius = with(density) { (number(shadow["radius"]) ?: 0f).dp.toPx() })
}

internal fun composeTextLineHeight(style: Map<String, Any?>, density: Density): TextUnit =
    ((number(style["lineHeight"]) ?: 26f) + with(density) { (number(style["lineSpacing"]) ?: 0f).dp.toSp().value }).sp

/** Kuikly's text backend forwards this value as a logical HEAD_INDENT without font scaling. */
internal fun composeTextIndent(style: Map<String, Any?>): TextUnit =
    (number(style["firstLineHeadIndent"]) ?: 0f).sp

@Composable
internal fun ComposeText(scope: A2UIComposeComponentScope) {
    val style = textStyle(scope.properties, scope.theme, LocalA2UITextDefaults.current)
    val resolver = LocalA2UIFontResolver.current
    val raw = scope.properties["text"]?.toString().orEmpty()
    val blocks = remember(raw) { ComposeMarkdownParser.parse(raw) }
    if (blocks.any { it !is ComposeMarkdownBlock.Paragraph }) {
        ComposeMarkdown(scope, blocks, style)
    } else {
        val text = remember(raw, scope.themeRevision, resolver) {
            if (MarkdownParser.containsMarkdown(raw)) markdownText(raw, scope.theme, resolver) else AnnotatedString(raw)
        }
        ComposeStyledText(scope, text, style, scope.modifier)
    }
}

/** The supplied modifier belongs to this text only; block children never reuse scope.modifier. */
@Composable
internal fun ComposeStyledText(scope: A2UIComposeComponentScope, text: AnnotatedString, style: Map<String, Any?>,
    modifier: Modifier = Modifier) {
    validateComposeTextStyles(style, scope.theme)
    val density = LocalDensity.current
    val resolver = LocalA2UIFontResolver.current
    val resolvedShadow = composeTextShadow(style, scope.theme, density)
    val lineHeight = composeTextLineHeight(style, density)
    val indent = composeTextIndent(style)
    val handler = LocalA2UIMarkdownLinkHandler.current
    val latestScope by rememberUpdatedState(scope)
    val latestHandler by rememberUpdatedState(handler)
    val enabled = handler != null && scope.interactionEnabled(scope.node.validation.valid)
    val spacing = number(style["letterSpacing"]) ?: 0f
    val spacedText = remember(text, spacing) { composeLetterSpacing(text, spacing) }
    val interactiveText = remember(spacedText, scope.node.handle, enabled) {
        if (!enabled) spacedText else bindMarkdownLinks(spacedText) { url ->
            if (latestScope.interactionEnabled(latestScope.node.validation.valid)) latestHandler?.invoke(url)
        }
    }
    Text(text = interactiveText, modifier = modifier,
        style = TextStyle(shadow = resolvedShadow, textIndent = TextIndent(indent)),
        color = color(style["color"] as? String ?: "text_primary", scope.theme),
        fontSize = (number(style["fontSize"]) ?: 16f).sp,
        lineHeight = lineHeight,
        fontWeight = fontWeight(style["fontWeight"]),
        letterSpacing = TextUnit.Unspecified,
        fontFamily = fontFamily(style["fontFamily"], resolver) ?: if (style["fontFamily"] == "monospace") FontFamily.Monospace else null,
        fontStyle = if (style["fontStyle"] == "italic") FontStyle.Italic else FontStyle.Normal,
        textDecoration = when (style["textDecoration"]) { "underline" -> TextDecoration.Underline; "line-through", "strikethrough" -> TextDecoration.LineThrough; else -> TextDecoration.None },
        maxLines = (number(style["numberOfLines"])?.toInt() ?: Int.MAX_VALUE).coerceAtLeast(1), overflow = TextOverflow.Ellipsis,
        textAlign = when (style["textAlign"]) { "center" -> TextAlign.Center; "end", "right" -> TextAlign.End; else -> TextAlign.Start })
}

internal fun composeLetterSpacing(text: AnnotatedString, spacing: Float): AnnotatedString =
    if (spacing == 0f || text.isEmpty()) text else AnnotatedString.Builder().apply {
        pushStyle(SpanStyle(letterSpacing = spacing.sp))
        append(text)
        pop()
    }.toAnnotatedString()

internal fun markdownLinkAtOffset(text: AnnotatedString, offset: Int): String? =
    if (offset !in text.text.indices) null else text.getStringAnnotations("URL", offset, offset)
        .firstOrNull { offset >= it.start && offset < it.end }?.item?.let(::safeMarkdownLink)

/** Published Kuikly Compose lowers Clickable annotations onto individual native text spans. */
internal fun bindMarkdownLinks(text: AnnotatedString, onClick: (String) -> Unit): AnnotatedString {
    val builder = AnnotatedString.Builder().apply { append(text) }
    text.getStringAnnotations("URL", 0, text.length).forEach { annotation ->
        val url = safeMarkdownLink(annotation.item) ?: return@forEach
        if (annotation.start >= annotation.end) return@forEach
        builder.addLink(LinkAnnotation.Clickable(tag = url, linkInteractionListener = LinkInteractionListener { link ->
            (link as? LinkAnnotation.Clickable)?.tag?.let(::safeMarkdownLink)?.let(onClick)
        }), annotation.start, annotation.end)
    }
    return builder.toAnnotatedString()
}

internal fun interactionEnabled(properties: Map<String, Any?>, valid: Boolean): Boolean =
    A2UIComponentSpecs.enabled(properties, valid) && properties["touchEnable"] != false && number(properties["touchEnable"]) != 0f && properties["touchEnable"] != "0" && !hidden(properties)
