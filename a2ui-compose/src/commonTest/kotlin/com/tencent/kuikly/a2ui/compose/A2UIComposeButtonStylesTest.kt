package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.test.Test
import kotlin.test.assertEquals

class A2UIComposeButtonStylesTest {
    @Test fun explicitProtocolAppearanceOverridesDefaultsExactlyOnce() {
        val styles = composeButtonStyles(mapOf("styles" to mapOf("backgroundColor" to "bg_primary", "borderRadius" to 8,
            "paddingLeft" to 14, "paddingRight" to 14, "paddingTop" to 4, "paddingBottom" to 4, "marginRight" to 8)), A2UIThemeResolver())
        assertEquals("bg_primary", styles["backgroundColor"])
        assertEquals(14, styles["paddingLeft"])
        assertEquals(4, styles["paddingTop"])
        assertEquals(8, styles["marginRight"])
        assertEquals(8, styles["borderRadius"])
    }

    @Test fun allPaddingAndZeroPaddingDoNotAcquireMaterialMinimums() {
        for (padding in listOf(0, 4, 12)) {
            val styles = composeButtonStyles(mapOf("variant" to "primary", "styles" to mapOf("padding" to padding)), A2UIThemeResolver())
            assertEquals(0f, styles["borderWidth"])
            for (side in listOf("Left", "Right", "Top", "Bottom")) assertEquals(padding.toFloat(), number(styles["padding$side"]))
            assertEquals(null, styles["minHeight"])
        }
    }
}
