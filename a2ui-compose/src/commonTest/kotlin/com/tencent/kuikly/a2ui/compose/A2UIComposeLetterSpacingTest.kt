package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.compose.ui.text.AnnotatedString
import com.tencent.kuikly.compose.ui.text.SpanStyle
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class A2UIComposeLetterSpacingTest {
    @Test fun negativeAndPositiveSpacingAreExplicitSpansWithoutLosingTextOrLinks() {
        val text = AnnotatedString.Builder().apply {
            append("15 深圳")
            addStyle(SpanStyle(fontWeight = FontWeight.Bold), 3, 5)
            addStringAnnotation("URL", "https://example.com", 3, 5)
        }.toAnnotatedString()
        for (spacing in listOf(-2f, -1f, 0.5f, 1f)) {
            val rendered = composeLetterSpacing(text, spacing)
            assertEquals(text.text, rendered.text)
            assertEquals(spacing.sp, rendered.spanStyles.first().item.letterSpacing)
            assertEquals(0, rendered.spanStyles.first().start)
            assertEquals(text.length, rendered.spanStyles.first().end)
            assertEquals(text.spanStyles.last(), rendered.spanStyles.last())
            assertEquals(text.getStringAnnotations("URL", 0, text.length), rendered.getStringAnnotations("URL", 0, text.length))
        }
        assertSame(text, composeLetterSpacing(text, 0f))
    }
}
