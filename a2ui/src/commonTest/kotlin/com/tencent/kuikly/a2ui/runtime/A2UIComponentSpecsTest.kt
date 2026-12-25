package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.A2UIComponentMapper
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class A2UIComponentSpecsTest {
    @Test fun allComponentsUseCatalogStyleFamiliesAndNormalizeOnlyAcceptedEdges() {
        val containers = setOf("Row", "Column", "Card", "List", "Tabs", "Modal")
        val components = containers + setOf("Text", "Image", "Icon", "Video", "AudioPlayer", "Divider", "Button",
            "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput", "Chart", "Table")
        val common = setOf("width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight",
            "margin", "marginTop", "marginBottom", "marginLeft", "marginRight", "backgroundColor",
            "backgroundLinearGradient", "borderRadius", "border", "opacity", "visibility", "overflow", "zIndex",
            "boxShadow", "transform", "positionType", "top", "left", "bottom", "right")
        val text = setOf("fontSize", "color", "fontWeight", "fontStyle", "fontFamily", "textAlign", "textDecoration",
            "lineHeight", "lineSpacing", "letterSpacing", "numberOfLines", "firstLineHeadIndent", "textShadow")
        val padding = setOf("padding", "paddingTop", "paddingBottom", "paddingLeft", "paddingRight")
        val removed = setOf("flex", "flexGrow", "flexShrink", "flexBasis", "alignSelf", "borderWidth", "borderColor", "borderStyle")
        assertEquals(20, components.size)
        assertEquals(26, common.size)
        for (component in components) {
            for (key in common) assertTrue(A2UIComponentSpecs.acceptsStyle(component, key), "$component.$key")
            for (key in text) assertEquals(component == "Text", A2UIComponentSpecs.acceptsStyle(component, key), "$component.$key")
            for (key in padding) assertEquals(component in containers, A2UIComponentSpecs.acceptsStyle(component, key), "$component.$key")
            for (key in removed + "unsupported") assertFalse(A2UIComponentSpecs.acceptsStyle(component, key), "$component.$key")
            val source = mapOf<String, Any?>("padding" to 4, "fontSize" to 20, "margin" to 2, "unsupported" to 8, "height" to null)
            val expected = A2UIComponentMapper.expandStyles(component, source).toMap() + mapOf(
                "marginTop" to 2, "marginRight" to 2, "marginBottom" to 2, "marginLeft" to 2,
            ) + if (component in containers) mapOf("paddingTop" to 4, "paddingRight" to 4, "paddingBottom" to 4, "paddingLeft" to 4) else emptyMap()
            assertEquals(expected, A2UIComponentSpecs.styles(component, mapOf("styles" to source)), component)
        }
        assertTrue(A2UIComponentSpecs.acceptsStyle("MyA2UIView", "color"))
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
