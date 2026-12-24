package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.markdown.MarkdownParser
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.AnnotatedString
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.font.FontFamily
import com.tencent.kuikly.compose.ui.text.font.FontStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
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
        span.link?.let { builder.addStringAnnotation("URL", it, start, builder.length) }
    }
    return builder.toAnnotatedString()
}

@Composable
internal fun ComposeText(scope: A2UIComposeComponentScope) {
    val props = scope.properties
    val style = textStyle(props, scope.theme, LocalA2UITextDefaults.current)
    val resolver = LocalA2UIFontResolver.current
    val raw = props["text"]?.toString().orEmpty()
    val text = remember(raw, scope.themeRevision, resolver) {
        if (MarkdownParser.containsMarkdown(raw)) markdownText(raw, scope.theme, resolver) else AnnotatedString(raw)
    }
    Text(text = text, modifier = scope.modifier,
        color = color(style["color"] as? String ?: "text_primary", scope.theme),
        fontSize = (number(style["fontSize"]) ?: 16f).sp,
        lineHeight = (number(style["lineHeight"]) ?: 26f).sp,
        fontWeight = fontWeight(style["fontWeight"]),
        letterSpacing = (number(style["letterSpacing"]) ?: 0f).sp,
        fontFamily = fontFamily(style["fontFamily"], resolver),
        fontStyle = if (style["fontStyle"] == "italic") FontStyle.Italic else FontStyle.Normal,
        textDecoration = when (style["textDecoration"]) { "underline" -> TextDecoration.Underline; "line-through", "strikethrough" -> TextDecoration.LineThrough; else -> TextDecoration.None },
        maxLines = (number(style["numberOfLines"])?.toInt() ?: Int.MAX_VALUE).coerceAtLeast(1), overflow = TextOverflow.Ellipsis,
        textAlign = when (style["textAlign"]) { "center" -> TextAlign.Center; "end", "right" -> TextAlign.End; else -> TextAlign.Start })
}

internal fun interactionEnabled(properties: Map<String, Any?>, valid: Boolean): Boolean =
    A2UIComponentSpecs.enabled(properties, valid) && properties["touchEnable"] != false && number(properties["touchEnable"]) != 0f && properties["touchEnable"] != "0" && !hidden(properties)
