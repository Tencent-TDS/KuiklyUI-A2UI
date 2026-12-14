package com.tencent.kuikly.a2ui.theme

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class A2UIThemeDocumentationTest {
    @Test
    fun exampleIsTheCompleteSdkDefault() {
        val example = File("../theme/tokens.json")
        assertTrue(example.isFile, "The complete client configuration must be checked in")
        assertEquals(A2UIThemeJson.parse(A2UIThemeDefaults.JSON), A2UIThemeJson.parse(example.readText()))
    }

    @Test
    fun componentColorTokensUseUnprefixedNames() {
        val defaults = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)
        val colors = defaults["colors"] as Map<*, *>
        assertTrue(colors.keys.none { it.toString().startsWith("components_") })
        for (token in listOf(
            "button_primary", "button_primary_title", "button_gray", "button_gray_title",
            "button_gray_border", "button_borderless_title", "input_bg", "input_border",
            "input_border_focus", "choice_selected_bg", "choice_selected_title",
            "choice_unselected_bg", "choice_unselected_title", "choice_unselected_border",
            "tabs_selected_bg", "tabs_selected_title", "tabs_unselected_title",
        )) {
            assertTrue(colors.containsKey(token), "Missing colors.$token")
        }
    }

    @Test
    fun typographyRolesAndFieldsUseSnakeCase() {
        val typography = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)["typography"] as Map<*, *>
        val names = Regex("^[a-z][a-z0-9_]*$")
        assertEquals(16, typography.size)
        for ((role, fields) in typography) {
            assertTrue(names.matches(role.toString()), "Invalid typography role: $role")
            val values = fields as Map<*, *>
            assertEquals(setOf("size", "line_height", "weight", "color", "font_family", "letter_spacing"), values.keys)
        }
        for (role in listOf("field_label", "field_hint", "table_header", "table_cell", "chart_title", "chart_legend")) {
            assertTrue(typography.containsKey(role), "Missing typography.$role")
        }
    }

    @Test
    fun shapeFieldsUseSnakeCaseAndOneFieldPerLine() {
        val shape = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)["shape"] as Map<*, *>
        val names = Regex("^[a-z][a-z0-9_]*$")
        assertEquals(105, shape.size)
        for (name in shape.keys) {
            assertTrue(names.matches(name.toString()), "Invalid shape field: $name")
        }
        for (json in listOf(A2UIThemeDefaults.JSON, File("../theme/tokens.json").readText())) {
            val lines = json.substringAfter("\"shape\": {").substringBefore("  }").lines().filter { it.isNotBlank() }
            assertEquals(shape.size, lines.size)
            assertTrue(lines.all { it.count { char -> char == ':' } == 1 }, "Shape fields must occupy separate lines")
        }
    }

    @Test
    fun everyBuiltInTokenHasAChineseDocumentationRow() {
        val document = File("../docs/a2ui-theme.md").readText()
        val defaults = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)
        for (section in listOf("colors", "typography", "shape")) {
            val tokens = defaults[section] as Map<*, *>
            for (token in tokens.keys) {
                assertTrue(document.contains("| `$token` |"), "Missing $section.$token documentation row")
            }
        }
        for (field in listOf("size", "line_height", "weight", "color", "font_family", "letter_spacing")) {
            assertTrue(document.contains("| `$field` |"), "Missing typography field documentation: $field")
        }
    }
}
