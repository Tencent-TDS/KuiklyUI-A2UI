package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import kotlin.test.Test
import kotlin.test.assertEquals

class A2UIComposeButtonStylesTest {
    @Test fun explicitProtocolAppearanceOverridesDefaultsWithoutLosingThemePadding() {
        val theme = A2UIThemeResolver()
        val styles = composeButtonStyles(mapOf("styles" to mapOf("backgroundColor" to "bg_primary", "borderRadius" to 8,
            "border" to "2 dashed card_border", "marginRight" to 8)), theme)
        assertEquals("bg_primary", styles["backgroundColor"])
        assertEquals("2 dashed card_border", styles["border"])
        assertEquals(theme.shape("button_padding_horizontal"), styles["paddingLeft"])
        assertEquals(theme.shape("button_padding_vertical"), styles["paddingTop"])
        assertEquals(8, styles["marginRight"])
        assertEquals(8, styles["borderRadius"])
    }

    @Test fun themePaddingSurvivesForEveryVariantAndCannotBeOverriddenExternally() {
        val theme = A2UIThemeResolver()
        for (variant in listOf("default", "primary", "borderless")) {
            val styles = composeButtonStyles(mapOf("variant" to variant, "styles" to mapOf("padding" to 0,
                "paddingLeft" to 99, "paddingRight" to 99, "paddingTop" to 99, "paddingBottom" to 99)), theme)
            val border = com.tencent.kuikly.a2ui.components.A2UIBorderStyles.parse(styles["border"])!!
            assertEquals(if (variant == "default") theme.shape("button_border_width").toDouble() else 0.0, border.width)
            assertEquals("solid", border.style)
            assertEquals("button_gray_border", border.color)
            for (side in listOf("Left", "Right")) assertEquals(theme.shape("button_padding_horizontal"), styles["padding$side"])
            for (side in listOf("Top", "Bottom")) assertEquals(theme.shape("button_padding_vertical"), styles["padding$side"])
            assertEquals(null, styles["minHeight"])
        }
    }
}
