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
    fun configurationFieldsAreAlphabeticallyOrdered() {
        fun assertOrdered(value: Map<*, *>, path: String) {
            val keys = value.keys.map { it.toString() }
            assertEquals(keys.sorted(), keys, "Unsorted fields in $path")
            value.forEach { (key, child) ->
                if (child is Map<*, *>) assertOrdered(child, "$path.$key")
            }
        }
        for (json in listOf(A2UIThemeDefaults.JSON, File("../theme/tokens.json").readText())) {
            val theme = A2UIThemeJson.parse(json)
            for (section in listOf("colors", "typography", "shape")) {
                assertOrdered(theme[section] as Map<*, *>, section)
            }
        }
    }

    @Test
    fun documentationFieldsFollowConfigurationOrderWithoutSupplementalGroups() {
        val document = File("../theme/a2ui-theme.md").readText()
        val sections = listOf("colors" to "## 4.", "typography" to "## 5.", "shape" to "## 6.")
        val theme = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)
        val row = Regex("(?m)^\\| `([a-z][a-z0-9_]*)` \\|")
        for ((section, heading) in sections) {
            val text = document.substringAfter(heading).substringBefore("\n## ")
            val keys = (theme[section] as Map<*, *>).keys.map { it.toString() }.sorted()
            val documented = row.findAll(text).map { it.groupValues[1] }.filter { it in keys }.toList()
            assertEquals(keys, documented, "Documentation order or coverage differs for $section")
        }
        val fields = listOf("color", "font_family", "letter_spacing", "line_height", "size", "weight")
        val fieldTable = document.substringAfter("### 字段说明").substringBefore("### 样式角色")
        assertEquals(fields, row.findAll(fieldTable).map { it.groupValues[1] }.toList())
        assertTrue(!document.contains("补充") && !document.contains("（补）") && !document.contains("已补项"))
    }

    @Test
    fun basicColorTokensUseUnprefixedNames() {
        val theme = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)
        val colors = theme["colors"] as Map<*, *>
        assertEquals(52, colors.size)
        assertTrue(colors.keys.none { it.toString().startsWith("basic_") })
        for (token in listOf(
            "bg_primary", "divider_default", "divider_soft", "function_blue", "function_green",
            "function_orange", "function_red", "text_link", "text_primary", "text_secondary",
            "text_tertiary", "transparent",
        )) {
            assertTrue(colors.containsKey(token), "Missing colors.$token")
        }
        for ((role, fields) in theme["typography"] as Map<*, *>) {
            val token = (fields as Map<*, *>)["color"] as String
            assertTrue(colors.containsKey(token), "Unknown typography.$role.color: $token")
        }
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
        val document = File("../theme/a2ui-theme.md").readText()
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
