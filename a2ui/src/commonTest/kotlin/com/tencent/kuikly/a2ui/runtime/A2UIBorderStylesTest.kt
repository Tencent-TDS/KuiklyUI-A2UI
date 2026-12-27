package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.components.A2UIBorderStyles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class A2UIBorderStylesTest {
    @Test fun objectAndShorthandShareWidthStyleAndToken() {
        for (style in listOf("solid", "dotted", "dashed")) {
            for ((width, value) in listOf("0" to 0.0, "1.5" to 1.5, ".5" to 0.5)) {
                val parsed = A2UIBorderStyles.parse("$width $style card_border")!!
                assertEquals(A2UIBorderStyles.Border(value, style, "card_border"), parsed)
                assertEquals(parsed, A2UIBorderStyles.parse(mapOf("width" to value, "style" to style, "color" to "card_border")))
                assertEquals("$value $style 4294967295", parsed.toShorthand("4294967295"))
            }
        }
    }

    @Test fun malformedValuesDoNotBecomeNativeBorders() {
        for (value in listOf(null, 1, "1px solid card_border", "-1 solid card_border", "1 double card_border",
            "1 solid #ffffff", "1  solid card_border", " 1 solid card_border", "1 solid card_border extra",
            mapOf("width" to 1, "color" to "card_border"),
            mapOf("width" to "1", "style" to "solid", "color" to "card_border"),
            mapOf("width" to -1, "style" to "solid", "color" to "card_border"),
            mapOf("width" to Double.NaN, "style" to "solid", "color" to "card_border"),
            mapOf("width" to Double.POSITIVE_INFINITY, "style" to "solid", "color" to "card_border"),
            mapOf("width" to 1, "style" to "solid", "color" to "card_border", "extra" to 1))) {
            assertNull(A2UIBorderStyles.parse(value), value.toString())
        }
    }

    @Test fun resolvedColorsAreAllowedOnlyAtTheBackendBoundary() {
        assertNull(A2UIBorderStyles.parse("1 solid 4294967295"))
        assertEquals(A2UIBorderStyles.Border(1.0, "solid", "4294967295"),
            A2UIBorderStyles.parse("1 solid 4294967295", requireColorToken = false))
    }
}
