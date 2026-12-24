package com.tencent.kuikly.a2ui.theme

import com.tencent.kuikly.a2ui.adapter.A2UIJsonValue
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class A2UIThemeTest {
    @AfterTest
    fun restoreDefaults() {
        A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
        A2UITheme.setColorMode("light")
    }

    @Test
    fun repeatedDefaultsRemainANoopAndFailuresDoNotPoisonTheLastSuccessfulTheme() {
        A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
        val firstRevision = A2UITheme.revision
        A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
        assertEquals(firstRevision, A2UITheme.revision)
        repeat(2) { assertFailsWith<IllegalArgumentException> { A2UITheme.setDefaultTheme("{\"shape\":{}}") } }
        assertEquals(firstRevision, A2UITheme.revision)
        val defaults = A2UITheme.defaultThemeSnapshot().toMutableMap()
        defaults["shape"] = (defaults["shape"] as Map<*, *>).mapKeys { it.key.toString() } + ("card_padding" to 23)
        val changed = A2UIJsonValue.buildJsonString(defaults)
        A2UITheme.setDefaultTheme(changed)
        assertEquals(23f, A2UIThemeResolver().shape("card_padding"))
        val changedRevision = A2UITheme.revision
        A2UITheme.setDefaultTheme(changed)
        assertEquals(changedRevision, A2UITheme.revision)
        A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
        assertTrue(A2UITheme.revision > changedRevision)
    }

    @Test
    fun surfaceStoresOnlyExplicitLeaves() {
        val theme = A2UIThemeResolver()
        assertEquals(0, theme.overrideCount)
        theme.patch("""{"shape":{"card_corner_radius":24}}""")
        assertEquals(1, theme.overrideCount)
        assertEquals(mapOf("shape" to mapOf("card_corner_radius" to 24L)), theme.overrideSnapshot())
        assertEquals(24f, theme.shape("card_corner_radius"))
        assertEquals(A2UITheme.globalResolver.shape("button_corner_radius"), theme.shape("button_corner_radius"))
    }

    @Test
    fun repeatedPatchesAccumulateWithoutCopyingDefaults() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"card_corner_radius":24}}""")
        theme.patch("""{"shape":{"card_padding":3}}""")
        assertEquals(2, theme.overrideCount)
        assertEquals(24f, theme.shape("card_corner_radius"))
        assertEquals(3f, theme.shape("card_padding"))
    }

    @Test
    fun defaultChangesRemainLiveForUnspecifiedFields() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"card_corner_radius":24}}""")
        val defaults = A2UITheme.defaultThemeSnapshot().toMutableMap()
        @Suppress("UNCHECKED_CAST")
        val shape = (defaults["shape"] as Map<String, Any?>).toMutableMap()
        shape["button_corner_radius"] = 19
        shape["card_corner_radius"] = 21
        defaults["shape"] = shape
        A2UITheme.setDefaultTheme(A2UIJsonValue.buildJsonString(defaults))
        assertEquals(24f, theme.shape("card_corner_radius"))
        assertEquals(19f, theme.shape("button_corner_radius"))
        assertEquals(1, theme.overrideCount)
    }

    @Test
    fun nullRemovesOnlyTheRequestedOverride() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"card_corner_radius":24,"card_padding":3}}""")
        theme.patch("""{"shape":{"card_corner_radius":null}}""")
        assertEquals(A2UITheme.globalResolver.shape("card_corner_radius"), theme.shape("card_corner_radius"))
        assertEquals(3f, theme.shape("card_padding"))
        theme.patch("""{"shape":null}""")
        assertEquals(0, theme.overrideCount)
    }

    @Test
    fun zeroIsARealOverride() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"button_padding_vertical":0}}""")
        assertEquals(0f, theme.shape("button_padding_vertical"))
        assertEquals(1, theme.overrideCount)
    }

    @Test
    fun colorsAreResolvedForTheCurrentGlobalMode() {
        val first = A2UIThemeResolver()
        val second = A2UIThemeResolver()
        first.patch("""{"colors":{"text_primary":{"light":"#112233","dark":"#445566"}}}""")
        second.patch("""{"colors":{"text_primary":{"light":"#AABBCC","dark":"#DDEEFF"}}}""")
        A2UITheme.setColorMode("light")
        assertEquals("#112233", first.color("text_primary"))
        A2UITheme.setColorMode("dark")
        assertEquals("#445566", first.color("text_primary"))
        assertEquals("#DDEEFF", second.color("text_primary"))
        A2UITheme.setColorMode("light")
        assertEquals("#AABBCC", second.color("text_primary"))
    }

    @Test
    fun aSingleModeOverrideInheritsTheOtherMode() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"colors":{"text_primary":{"dark":"#445566"}}}""")
        A2UITheme.setColorMode("light")
        assertEquals(A2UITheme.globalResolver.color("text_primary"), theme.color("text_primary"))
        A2UITheme.setColorMode("dark")
        assertEquals("#445566", theme.color("text_primary"))
        assertEquals(1, theme.overrideCount)
    }

    @Test
    fun customColorRequiresBothModesAndCanBeRemoved() {
        val theme = A2UIThemeResolver()
        assertFailsWith<IllegalArgumentException> {
            theme.patch("""{"colors":{"business_accent":{"light":"#123456"}}}""")
        }
        assertEquals(0, theme.overrideCount)
        theme.patch("""{"colors":{"business_accent":{"light":"#123456","dark":"#654321"}},"extensions":{"business":{"spacing":7}}}""")
        assertEquals(3, theme.overrideCount)
        assertEquals(7L, theme.value("extensions.business.spacing"))
        assertEquals("#123456", theme.resolveColor("business_accent"))
        theme.patch("""{"colors":{"business_accent":null}}""")
        assertEquals(1, theme.overrideCount)
        assertFailsWith<IllegalArgumentException> { theme.color("business_accent") }
    }

    @Test
    fun invalidPatchIsAtomic() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"card_corner_radius":24}}""")
        val original = theme.overrideSnapshot()
        val revision = theme.revision
        assertFailsWith<IllegalArgumentException> {
            theme.patch("""{"shape":{"card_corner_radius":31,"button_disabled_opacity":2}}""")
        }
        assertEquals(original, theme.overrideSnapshot())
        assertEquals(revision, theme.revision)
    }

    @Test
    fun fullDefaultIsRequiredAndInvalidChangesAreAtomic() {
        val original = A2UITheme.defaultThemeSnapshot()
        assertFailsWith<IllegalArgumentException> { A2UITheme.setDefaultTheme("""{"shape":{"card_corner_radius":24}}""") }
        assertEquals(original, A2UITheme.defaultThemeSnapshot())
        A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
    }

    @Test
    fun typographyResolvesTheWholeRoleAndItsToken() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"typography":{"body":{"size":15,"weight":600,"line_height":22,"color":"text_link","font_family":"Example Font","letter_spacing":1.5}}}""")
        val props = theme.typography("body")
        assertEquals(15f, props["fontSize"])
        assertEquals(22f, props["lineHeight"])
        assertEquals("600", props["fontWeight"])
        assertEquals(theme.color("text_link"), props["color"])
        assertEquals("Example Font", props["fontFamily"])
        assertEquals(1.5, props["letterSpacing"])
        assertFalse(props.containsKey("line_height"))
        assertFalse(props.containsKey("font_family"))
        assertFalse(props.containsKey("letter_spacing"))
    }

    @Test
    fun customTypographyInheritsBodyFontAndCanBeRemoved() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"typography":{"body":{"font_family":"Example Font","letter_spacing":2},"custom_label":{"size":12,"line_height":18,"weight":400,"color":"text_primary"}}}""")
        val props = theme.typography("custom_label")
        assertEquals(12f, props["fontSize"])
        assertEquals(18f, props["lineHeight"])
        assertEquals("Example Font", props["fontFamily"])
        assertEquals(2L, props["letterSpacing"])
        theme.patch("""{"typography":{"custom_label":null}}""")
        assertFailsWith<IllegalArgumentException> { theme.typography("custom_label") }
        assertEquals(2, theme.overrideCount)
        theme.patch("""{"typography":{"body":{"font_family":null,"letter_spacing":null}}}""")
        assertEquals(0, theme.overrideCount)
        assertEquals(A2UITheme.globalResolver.typography("body"), theme.typography("body"))
    }

    @Test
    fun invalidTypographyNamesAndLineHeightsAreAtomic() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"typography":{"field_label":{"size":12}}}""")
        val original = theme.overrideSnapshot()
        val revision = theme.revision
        for (invalid in listOf(
            """{"typography":{"fieldLabel":{"size":12}}}""",
            """{"typography":{"fieldLabel":null}}""",
            """{"typography":{"fieldLabel":{}}}""",
            """{"typography":{"body":{"lineHeight":22}}}""",
            """{"typography":{"body":{"fontFamily":"Example Font"}}}""",
            """{"typography":{"body":{"letterSpacing":1}}}""",
            """{"typography":{"body":{"lineHeight":null}}}""",
            """{"typography":{"body":{"line_height":0}}}""",
            """{"typography":{"body":{"line_height":-1}}}""",
        )) {
            assertFailsWith<IllegalArgumentException>(invalid) { theme.patch(invalid) }
            assertEquals(original, theme.overrideSnapshot())
            assertEquals(revision, theme.revision)
        }
    }

    @Test
    fun defaultTypographyRejectsCamelCaseWithoutMutation() {
        val original = A2UITheme.defaultThemeSnapshot()
        val revision = A2UITheme.revision
        for ((current, legacy) in listOf("field_label" to "fieldLabel", "line_height" to "lineHeight", "font_family" to "fontFamily", "letter_spacing" to "letterSpacing")) {
            val invalid = A2UIThemeDefaults.JSON.replace("\"$current\"", "\"$legacy\"")
            assertFailsWith<IllegalArgumentException> { A2UITheme.setDefaultTheme(invalid) }
            assertEquals(original, A2UITheme.defaultThemeSnapshot())
            assertEquals(revision, A2UITheme.revision)
        }
    }

    @Test
    fun authorColorsAreStrictTokensNotLiterals() {
        val theme = A2UIThemeResolver()
        for (invalid in listOf("#FFFFFF", "red", "unknown_color", "4294967295", "missing_token")) {
            assertFailsWith<IllegalArgumentException> { theme.resolveColor(invalid) }
        }
        assertEquals("#00000000", theme.resolveColor("transparent"))
        assertFailsWith<IllegalArgumentException> { theme.resolveColor("basic_text_primary") }
        assertFailsWith<IllegalArgumentException> { theme.resolveColor("basic_transparent") }
    }

    @Test
    fun nestedInternalColorsResolveWithoutResolvingThemTwice() {
        val theme = A2UIThemeResolver()
        val input = mapOf("boxShadow" to mapOf("color" to "card_shadow"), "stops" to listOf(mapOf("color" to "text_link")))
        val resolved = theme.resolveColors(input)
        assertEquals(resolved, theme.resolveColors(resolved))
        @Suppress("UNCHECKED_CAST")
        val shadow = (resolved as Map<String, Any?>)["boxShadow"] as Map<String, Any?>
        assertEquals(theme.color("card_shadow"), shadow["color"])
    }

    @Test
    fun malformedJsonIsRejectedWithoutMutation() {
        val theme = A2UIThemeResolver()
        for (invalid in listOf("{} garbage", "{", "{\"shape\":{\"card_padding\":1,}}", "{\"shape\":true}", "{\"shape\":{\"card_padding\":01}}", "{\"shape\":{},\"shape\":{}}", "{\"shape\":{\"card_padding\":{}}}")) {
            assertFailsWith<IllegalArgumentException> { theme.patch(invalid) }
            assertEquals(0, theme.overrideCount)
        }
    }

    @Test
    fun schemaContainersRemainObjectsAndUnrelatedExtensionPrefixesStayValid() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"extensions":{"business":{"spacing":7}}}""")
        val original = theme.overrideSnapshot()
        val revision = theme.revision
        for (invalid in listOf(
            """{"colors":{"text_primary":"#112233"}}""",
            """{"typography":{"body":12}}""",
            """{"shape":{"card_padding":{"nested":1}}}""",
        )) {
            assertFailsWith<IllegalArgumentException>(invalid) { theme.patch(invalid) }
            assertEquals(original, theme.overrideSnapshot())
            assertEquals(revision, theme.revision)
        }
        theme.patch("""{"extensions":{"shape":{"card_padding":{"nested":1}}}}""")
        assertEquals(1L, theme.value("extensions.shape.card_padding.nested"))
    }

    @Test
    fun globalListenersAreRemovableAndRepeatedModeIsANoop() {
        A2UITheme.setColorMode("light")
        var calls = 0
        val listener: () -> Unit = { calls++ }
        A2UITheme.addListener(listener)
        try {
            val original = A2UITheme.revision
            A2UITheme.setColorMode("dark")
            assertEquals(1, calls)
            assertNotEquals(original, A2UITheme.revision)
            A2UITheme.setColorMode("dark")
            assertEquals(1, calls)
        } finally {
            A2UITheme.removeListener(listener)
        }
        A2UITheme.setColorMode("light")
        assertEquals(1, calls)
    }

    @Test
    fun customFieldsCanReplaceAnObjectWithAScalarAndBack() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"extensions":{"custom":{"spacing":7}}}""")
        theme.patch("""{"extensions":{"custom":9}}""")
        assertEquals(1, theme.overrideCount)
        assertEquals(mapOf("extensions" to mapOf("custom" to 9L)), theme.overrideSnapshot())
        theme.patch("""{"extensions":{"custom":{"spacing":8}}}""")
        assertEquals(1, theme.overrideCount)
        assertEquals(8L, theme.value("extensions.custom.spacing"))
    }

    @Test
    fun clearDropsOverridesButNotSharedDefaults() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"card_corner_radius":24}}""")
        assertFalse(theme.overrideSnapshot().isEmpty())
        theme.clear()
        assertTrue(theme.overrideSnapshot().isEmpty())
        assertEquals(A2UITheme.globalResolver.shape("card_corner_radius"), theme.shape("card_corner_radius"))
    }

    @Test
    fun snakeCaseShapeOverridesSupportOffsetsOpacityWeightAndTabsStyleAndCanBeRemoved() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"card_shadow_offset_x":-2,"card_shadow_offset_y":-3,"button_disabled_opacity":0.25,"button_title_weight":600,"tabs_style":"underline"}}""")
        assertEquals(-2f, theme.shape("card_shadow_offset_x"))
        assertEquals(-3f, theme.shape("card_shadow_offset_y"))
        assertEquals(0.25f, theme.shape("button_disabled_opacity"))
        assertEquals(600f, theme.shape("button_title_weight"))
        assertEquals("underline", theme.value("shape.tabs_style"))
        assertEquals(5, theme.overrideCount)
        theme.patch("""{"shape":{"card_shadow_offset_x":null,"card_shadow_offset_y":null,"button_disabled_opacity":null,"button_title_weight":null,"tabs_style":null}}""")
        assertEquals(0, theme.overrideCount)
        assertTrue(theme.overrideSnapshot().isEmpty())
        for (key in listOf("card_shadow_offset_x", "card_shadow_offset_y", "button_disabled_opacity", "button_title_weight", "tabs_style")) {
            assertEquals(A2UITheme.globalResolver.value("shape.$key"), theme.value("shape.$key"), key)
        }
    }

    @Test
    fun invalidShapeNamesAndValuesAreRejectedWithoutChangingOverridesOrRevision() {
        val theme = A2UIThemeResolver()
        theme.patch("""{"shape":{"card_padding":7}}""")
        val original = theme.overrideSnapshot()
        val revision = theme.revision
        for (invalid in listOf(
            """{"shape":{"card_corner_radius":31,"cardPadding":8}}""",
            """{"shape":{"card_corner_radius":31,"cardPadding":null}}""",
            """{"shape":{"card_corner_radius":31,"cardPadding":{}}}""",
            """{"shape":{"card_corner_radius":31,"button_disabled_opacity":1.1}}""",
            """{"shape":{"card_corner_radius":31,"card_padding":-1}}""",
            """{"shape":{"card_corner_radius":31,"button_title_weight":450}}""",
            """{"shape":{"card_corner_radius":31,"tabs_style":"invalid"}}""",
        )) {
            assertFailsWith<IllegalArgumentException>(invalid) { theme.patch(invalid) }
            assertEquals(original, theme.overrideSnapshot(), invalid)
            assertEquals(revision, theme.revision, invalid)
        }
    }

    @Test
    fun defaultShapeRejectsCamelCaseWithoutChangingSnapshotOrRevision() {
        val original = A2UITheme.defaultThemeSnapshot()
        val revision = A2UITheme.revision
        val invalid = A2UIThemeDefaults.JSON.replace("\"card_padding\"", "\"cardPadding\"")
        assertNotEquals(A2UIThemeDefaults.JSON, invalid)
        assertFailsWith<IllegalArgumentException> { A2UITheme.setDefaultTheme(invalid) }
        assertEquals(original, A2UITheme.defaultThemeSnapshot())
        assertEquals(revision, A2UITheme.revision)
    }
}
