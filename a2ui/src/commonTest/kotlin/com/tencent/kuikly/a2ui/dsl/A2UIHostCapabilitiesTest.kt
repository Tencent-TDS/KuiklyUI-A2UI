package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.a2ui.adapter.A2UIComponentMapper
import com.tencent.kuikly.a2ui.adapter.A2UIIconRegistry
import com.tencent.kuikly.a2ui.adapter.A2UIValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class A2UIHostCapabilitiesTest {
    @Test
    fun nativePropertiesDoNotForwardWebExtensions() {
        val props = mapOf("a2uiSvgPath" to "M0 0", "a2uiHidden" to true, "a2uiObjectFit" to "none",
            "a2uiImageDescription" to "image", "a2uiAlt" to "alt", "text" to "Native glyph", "opacity" to 0f,
            "touchEnable" to 0, "__accessibilityHidden" to true, "src" to "image.png")
        val filtered = a2uiHostProperties(props, web = false)
        assertFalse(filtered.keys.any { it.startsWith("a2ui") })
        assertEquals("Native glyph", filtered["text"])
        assertEquals(0f, filtered["opacity"])
        assertEquals(0, filtered["touchEnable"])
        assertEquals(true, filtered["__accessibilityHidden"])
        assertEquals("image.png", filtered["src"])
    }

    @Test
    fun webExtensionsAndTheirClearingMarkersRemainIntact() {
        val props = mapOf("a2uiSvgPath" to null, "a2uiHidden" to false, "a2uiObjectFit" to "scale-down")
        assertSame(props, a2uiHostProperties(props, web = true))
        assertTrue("a2uiSvgPath" in a2uiHostProperties(props, web = true))
    }

    @Test
    fun sourceSetControlsSvgMappingRatherThanBlankingNativeText() {
        A2UIIconRegistry.clear()
        val mapped = A2UIComponentMapper.mapProp("Icon", "name", mapOf("svgPath" to "M0 0 L24 24"))!!
        if (supportsA2UIWebHostProperties) {
            assertEquals("a2uiSvgPath", mapped.first)
            assertEquals("M0 0 L24 24", (mapped.second as A2UIValue.Literal).value)
        } else {
            assertEquals("text", mapped.first)
            assertEquals("●", (mapped.second as A2UIValue.Literal).value)
        }
    }

    @Test
    fun partialSliderBoundsRetainOmittedConstraints() {
        assertEquals(10f to 50f, updatedSliderBounds(mapOf("max" to 50), 10f, 30f))
        assertEquals(20f to 30f, updatedSliderBounds(mapOf("min" to 20), 10f, 30f))
        assertEquals(10f to 30f, updatedSliderBounds(mapOf("value" to 25), 10f, 30f))
    }

    @Test
    fun explicitSliderNullConstraintsRestoreDefaults() {
        assertEquals(0f to 30f, updatedSliderBounds(mapOf("min" to null), 10f, 30f))
        assertEquals(10f to 1f, updatedSliderBounds(mapOf("max" to null), 10f, 30f))
    }

    @Test
    fun sliderRangeParsingKeepsFiniteValuesAndExistingStringSupport() {
        assertEquals(10f to 50f, updatedSliderBounds(mapOf("min" to "10", "max" to "50"), 0f, 1f))
        assertEquals(0f to 1f, updatedSliderBounds(mapOf("min" to Float.NaN, "max" to Float.POSITIVE_INFINITY), 10f, 30f))
    }
}
