package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.A2UIComponentMapper
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIComponentSpecsTest {
    @Test fun commonAndTextWhitelistMatchesLegacyMapperWithNormalizedEdges() {
        val source = mapOf<String, Any?>("padding" to 4, "fontSize" to 20, "unsupported" to 8, "height" to null)
        for (component in listOf("Text", "Image", "Icon", "MyA2UIView")) {
            val expected = A2UIComponentMapper.expandStyles(component, source).toMap() + mapOf(
                "paddingTop" to 4, "paddingRight" to 4, "paddingBottom" to 4, "paddingLeft" to 4,
            )
            assertEquals(expected, A2UIComponentSpecs.styles(component, mapOf("styles" to source)))
        }
        assertFalse(A2UIComponentSpecs.acceptsStyle("Icon", "fontSize"))
        assertTrue(A2UIComponentSpecs.acceptsStyle("Text", "fontSize"))
    }

    @Test fun typographyUsesSameVariantsAndExplicitStylePrecedence() {
        val theme = A2UIThemeResolver()
        for (variant in listOf("H1", "h2", "caption", "unknown")) {
            val style = A2UIComponentSpecs.textStyle(mapOf("variant" to variant), theme)
            assertEquals(A2UIComponentMapper.getVariantFontSize(variant, theme), style["fontSize"])
            assertEquals(A2UIComponentMapper.getVariantFontWeight(variant, theme), style["fontWeight"])
            assertEquals(A2UIComponentMapper.getVariantColor(variant, theme), style["color"])
        }
        assertEquals(21, A2UIComponentSpecs.textStyle(mapOf("styles" to mapOf("fontSize" to 21)), theme)["fontSize"])
    }

    @Test fun structuredStylesRemainModelsAndEnabledIsShared() {
        val gradient = mapOf("colors" to listOf("primary", "surface"))
        assertEquals(gradient, A2UIComponentSpecs.styles("Card", mapOf("styles" to mapOf("backgroundLinearGradient" to gradient)))["backgroundLinearGradient"])
        assertTrue(A2UIComponentSpecs.enabled(emptyMap(), true))
        assertFalse(A2UIComponentSpecs.enabled(mapOf("enabled" to false), true))
        assertFalse(A2UIComponentSpecs.enabled(mapOf("disabled" to true), true))
        assertFalse(A2UIComponentSpecs.enabled(emptyMap(), false))
    }
}
