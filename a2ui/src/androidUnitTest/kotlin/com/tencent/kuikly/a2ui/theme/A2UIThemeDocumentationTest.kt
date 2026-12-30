package com.tencent.kuikly.a2ui.theme

import java.io.File
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class A2UIThemeDocumentationTest {
    private fun luminance(hex: String): Double {
        val channels = listOf(1, 3, 5).map { index ->
            val value = hex.substring(index, index + 2).toInt(16) / 255.0
            if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722
    }

    @Test
    fun exampleIsTheCompleteSdkDefault() {
        val example = File("../theme/tokens.json")
        assertTrue(example.isFile, "The complete client configuration must be checked in")
        assertEquals(A2UIThemeJson.parse(A2UIThemeDefaults.JSON), A2UIThemeJson.parse(example.readText()))
    }

    @Test
    fun defaultPrimaryButtonTitleIsNearBlackInBothModes() {
        val colors = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)["colors"] as Map<*, *>
        val title = colors["button_primary_title"] as Map<*, *>
        assertEquals("#0E1522", title["light"])
        assertEquals("#0E1522", title["dark"])
    }

    @Test
    fun defaultDayAndNightColorsAreDistinctAndReadable() {
        val colors = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)["colors"] as Map<*, *>
        fun hex(token: String, mode: String) = (colors[token] as Map<*, *>)[mode] as String
        for (token in colors.keys.map { it.toString() }.filter { it !in setOf("transparent", "button_primary_title") }) {
            assertTrue(hex(token, "light") != hex(token, "dark"), "Identical day/night color: $token")
        }
        assertTrue(luminance(hex("bg_primary", "light")) > 0.9)
        assertTrue(luminance(hex("bg_primary", "dark")) < 0.03)
        for (mode in listOf("light", "dark")) {
            for ((foreground, background) in listOf(
                "text_primary" to "bg_primary", "text_secondary" to "bg_primary",
                "text_tertiary" to "input_bg", "text_link" to "bg_primary",
                "button_primary_title" to "button_primary", "button_gray_title" to "button_gray",
                "choice_selected_title" to "choice_selected_bg", "choice_unselected_title" to "choice_unselected_bg",
                "tabs_selected_title" to "tabs_selected_bg", "tabs_unselected_title" to "tabs_track",
                "function_red" to "bg_primary", "markdown_code_text" to "bg_primary",
            )) {
                val first = luminance(hex(foreground, mode))
                val second = luminance(hex(background, mode))
                val contrast = (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
                assertTrue(contrast >= 4.5, "$mode: $foreground/$background contrast is $contrast")
            }
        }
    }

    @Test
    fun chartSeriesAndLabelsMeetContrastInBothModes() {
        val demoThemes = File("../androidAppForKuiklyPage/src/main/assets/v1_0/theme_config")
        for ((name, json) in mapOf(
            "SDK default" to A2UIThemeDefaults.JSON,
            "tokens1.json" to demoThemes.resolve("tokens1.json").readText(),
            "tokens2.json" to demoThemes.resolve("tokens2.json").readText(),
        )) {
            assertChartContrast(name, json)
        }
    }

    private fun assertChartContrast(name: String, json: String) {
        val theme = A2UIThemeJson.parse(json)
        val colors = theme["colors"] as Map<*, *>
        val typography = theme["typography"] as Map<*, *>
        val legendToken = (typography["chart_legend"] as Map<*, *>)["color"] as String
        val titleToken = (typography["chart_title"] as Map<*, *>)["color"] as String
        fun hex(token: String, mode: String) = (colors[token] as Map<*, *>)[mode] as String
        for (mode in listOf("light", "dark")) {
            val series = (1..10).map { "chart_series_$it" } + "chart_series_others"
            assertEquals(series.size, series.map { hex(it, mode) }.toSet().size, "$name/$mode: duplicate series colors")
            fun assertContrast(first: String, second: String, minimum: Double, firstMode: String = mode) {
                val a = luminance(hex(first, firstMode))
                val b = luminance(if (second.startsWith("#")) second else hex(second, mode))
                val contrast = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
                assertTrue(contrast >= minimum, "$name/$mode: $first/$second contrast is $contrast; required $minimum")
            }
            assertContrast("chart_label", "bg_primary", 4.5)
            assertContrast(titleToken, "bg_primary", 4.5)
            assertContrast(legendToken, "bg_primary", 4.5)
            assertContrast(legendToken, "#F5F6FA", 4.5, firstMode = "light")
            for (token in series) {
                assertContrast(token, "bg_primary", 3.0)
                assertContrast("chart_label", token, 4.5)
            }
        }
    }

    @Test
    fun olderCompleteThemeKeepsItsChartTextColor() {
        val defaults = A2UIThemeDefaults.JSON
        val older = defaults.lineSequence().filterNot { it.trimStart().startsWith("\"chart_label\":") }
            .joinToString("\n").replace("\"color\":\"chart_label\"", "\"color\":\"text_secondary\"")
        try {
            A2UITheme.setDefaultTheme(older)
            for (mode in listOf("light", "dark")) {
                A2UITheme.setColorMode(mode)
                val resolver = A2UITheme.globalResolver
                assertEquals(resolver.color("text_secondary"), resolver.color("chart_label"))
            }
        } finally {
            A2UITheme.setDefaultTheme(defaults)
            A2UITheme.setColorMode("light")
        }
    }

    @Test
    fun documentedTypographyAndShapeDefaultsMatchConfigurationValues() {
        val document = File("../theme/a2ui-theme.md").readText()
        val theme = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)
        val row = Regex("(?m)^\\| `([a-z][a-z0-9_]*)` \\| (.*) \\|$")
        val shapeRows = row.findAll(document.substringAfter("## 6.").substringBefore("\n## "))
            .associate { it.groupValues[1] to it.groupValues[2].substringAfterLast(" | ").trim().trim('`') }
        for ((key, value) in theme["shape"] as Map<*, *>) {
            assertEquals(value.toString(), shapeRows[key], "Incorrect documented shape.$key")
        }
        val typeRows = row.findAll(document.substringAfter("## 5.").substringBefore("\n## "))
            .associate { it.groupValues[1] to it.groupValues[2].split(" | ") }
        for ((role, fields) in theme["typography"] as Map<*, *>) {
            val values = fields as Map<*, *>
            val columns = typeRows.getValue(role.toString())
            val sizes = columns[1].split(" / ").map { it.toDouble() }
            assertEquals(listOf("size", "line_height", "weight").map { (values[it] as Number).toDouble() }, sizes)
            assertEquals(values["color"], columns[2].trim('`'), "Incorrect documented typography.$role.color")
        }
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
        assertEquals(53, colors.size)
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

    @Test
    fun warmClientThemeIsCompleteAndReadableInBothModes() {
        val file = File("../androidAppForKuiklyPage/src/main/assets/v1_0/theme_config/tokens2.json")
        val json = file.readText()
        val warm = A2UIThemeJson.parse(json)
        val defaults = A2UIThemeJson.parse(A2UIThemeDefaults.JSON)
        for (section in listOf("colors", "typography", "shape")) {
            assertEquals((defaults[section] as Map<*, *>).keys, (warm[section] as Map<*, *>).keys)
        }
        val resolver = A2UIThemeResolver()
        fun luminance(hex: String): Double {
            val channels = listOf(1, 3, 5).map { index ->
                val value = hex.substring(index, index + 2).toInt(16) / 255.0
                if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
            }
            return channels[0] * 0.2126 + channels[1] * 0.7152 + channels[2] * 0.0722
        }
        try {
            A2UITheme.setDefaultTheme(json)
            assertEquals(warm, A2UITheme.defaultThemeSnapshot())
            for (mode in listOf("light", "dark")) {
                A2UITheme.setColorMode(mode)
                val brand = resolver.color("brand_primary")
                assertTrue(brand.substring(1, 3).toInt(16) > brand.substring(5, 7).toInt(16), "Warm brand must favor red over blue")
                assertEquals(10, (1..10).map { resolver.color("chart_series_$it") }.toSet().size)
                for ((foreground, background) in listOf(
                    "text_primary" to "bg_primary", "text_secondary" to "bg_primary",
                    "text_tertiary" to "input_bg", "text_link" to "bg_primary",
                    "button_primary_title" to "button_primary", "button_gray_title" to "button_gray",
                    "choice_selected_title" to "choice_selected_bg", "choice_unselected_title" to "choice_unselected_bg",
                    "tabs_selected_title" to "tabs_selected_bg", "tabs_unselected_title" to "tabs_track",
                    "function_red" to "bg_primary", "markdown_code_text" to "bg_primary",
                )) {
                    val first = luminance(resolver.color(foreground))
                    val second = luminance(resolver.color(background))
                    val contrast = (maxOf(first, second) + 0.05) / (minOf(first, second) + 0.05)
                    assertTrue(contrast >= 4.5, "$mode: $foreground/$background contrast is $contrast")
                }
            }
        } finally {
            A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
            A2UITheme.setColorMode("light")
        }
    }
}
