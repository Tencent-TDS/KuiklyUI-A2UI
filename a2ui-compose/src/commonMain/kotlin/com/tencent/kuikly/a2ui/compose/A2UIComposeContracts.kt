package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.components.A2UIBorderStyles
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions
import com.tencent.kuikly.a2ui.extensions.table.A2UITableData
import com.tencent.kuikly.a2ui.extensions.table.A2UITableOptions
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

internal object A2UIComposeContracts {
    fun styleKeys(component: String, properties: Map<String, Any?>) {
        val rawStyles = properties["styles"]
        require(rawStyles == null || rawStyles is Map<*, *>) { "Compose styles must be an object" }
        for (key in (rawStyles as? Map<*, *>).orEmpty().keys) {
            require(key is String && A2UIComponentSpecs.acceptsStyle(component, key)) { "Unknown Compose style '$key' for $component" }
        }
    }

    fun standard(component: String, properties: Map<String, Any?>, theme: A2UIThemeResolver): List<String> {
        if (component == "Icon") (properties["name"] as? Map<*, *>)?.let { name ->
            if ("svgPath" in name) {
                val path = name["svgPath"]
                require(path == null || path is String) { "SVG path must resolve to a string" }
                A2UIComposeSvg.parse(path as? String ?: "")
            }
        }
        if (component == "Modal") require(properties["trigger"] == null || properties["trigger"] != properties["content"]) {
            "Modal trigger and content cannot mount the same instance simultaneously"
        }
        styleKeys(component, properties)
        for ((key, value) in (properties["styles"] as? Map<*, *>).orEmpty()) {
            require(value != null) { "Compose style '$key' must not be null" }
        }
        val styles = A2UIComponentSpecs.styles(component, properties)
        val nonNegative = setOf("width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight", "borderRadius", "fontSize", "lineHeight", "lineSpacing", "firstLineHeadIndent", "numberOfLines")
        val signed = setOf("top", "left", "bottom", "right", "margin", "marginTop", "marginLeft", "marginRight", "marginBottom", "padding", "paddingTop", "paddingLeft", "paddingRight", "paddingBottom", "letterSpacing", "zIndex", "opacity")
        for (key in nonNegative + signed) styles[key]?.let { raw ->
            val value = styleNumber(raw)
            require(value != null && (key !in nonNegative || value >= 0.0)) { "Compose style '$key' must be a finite ${if (key in nonNegative) "non-negative " else ""}number" }
            if (key in setOf("fontSize", "numberOfLines")) require(value >= 1.0) { "Compose style '$key' must be at least one" }
            if (key in setOf("numberOfLines", "zIndex")) require(value % 1.0 == 0.0) { "Compose style '$key' must be an integer" }
            if (key == "opacity") require(value in 0.0..1.0) { "Compose opacity must be between zero and one" }
        }
        styles["positionType"]?.let { require(it in setOf("relative", "absolute")) { "Invalid Compose positionType" } }
        styles["visibility"]?.let { require(it is Boolean) { "Compose visibility must be a boolean" } }
        styles["overflow"]?.let { require(it in setOf("visible", "hidden")) { "Invalid Compose overflow" } }
        styles["fontWeight"]?.let { require(it in setOf("normal", "light", "medium", "semibold", "bold", "300", "400", "500", "600", "700", "800", "900")) { "Invalid Compose fontWeight" } }
        styles["fontStyle"]?.let { require(it in setOf("normal", "italic")) { "Invalid Compose fontStyle" } }
        styles["fontFamily"]?.let { require(it is String) { "Compose fontFamily must be a string" } }
        styles["textAlign"]?.let { require(it in setOf("left", "center", "right")) { "Invalid Compose textAlign" } }
        styles["textDecoration"]?.let { require(it in setOf("none", "underline", "line-through")) { "Invalid Compose textDecoration" } }
        for (axis in listOf("Width", "Height")) {
            val min = styleNumber(styles["min$axis"]) ?: 0.0
            val max = styleNumber(styles["max$axis"]) ?: Double.POSITIVE_INFINITY
            require(min >= 0 && max >= min) { "Invalid $axis size interval" }
        }
        for (key in listOf("backgroundColor", "color")) styles[key]?.let { validateColorToken(it, theme, key) }
        styles["border"]?.let { raw ->
            val border = requireNotNull(A2UIBorderStyles.parse(raw)) { "Invalid Compose border" }
            require(border.width.toFloat().isFinite()) { "Compose border width exceeds the supported range" }
            color(border.color, theme)
        }
        styles["backgroundLinearGradient"]?.let { validateGradient(it, theme) }
        if (component == "Text") {
            val text = A2UIComponentSpecs.textStyle(properties, theme)
            color(text["color"] as? String ?: "text_primary", theme)
            validateComposeTextStyles(text, theme)
        }
        for (key in listOf("boxShadow", "textShadow")) styles[key]?.let { raw ->
            require(raw is Map<*, *>) { "Compose $key must be an object" }
            val fields = setOf("offsetX", "offsetY", "radius", "color") + if (key == "boxShadow") setOf("fill") else emptySet()
            require(raw.keys.all { it is String && it in fields }) { "Compose $key contains an unknown field" }
            validateColorToken(raw["color"], theme, "$key.color")
            for (field in listOf("offsetX", "offsetY", "radius")) {
                val value = raw[field]
                if (key == "textShadow" || field in raw) {
                    val parsed = styleNumber(value)
                    require(parsed != null && (field != "radius" || parsed >= 0.0)) { "Invalid Compose $key.$field" }
                }
            }
            if ("fill" in raw) require(key == "boxShadow" && raw["fill"] is Boolean) { "Invalid Compose $key.fill" }
        }
        if (component == "DateTimeInput") validateDateTime(properties)
        return A2UIComposeTransforms.diagnostics(styles) +
            if (component == "Text") ComposeMarkdownParser.diagnostics(properties["text"]?.toString().orEmpty(), properties) else emptyList()
    }

    private fun styleNumber(raw: Any?): Double? =
        (raw as? Number)?.toDouble()?.takeIf { it.isFinite() && it.toFloat().isFinite() }

    private val colorTokenPattern = Regex("[a-z][a-z0-9_]*")

    private fun validateColorToken(raw: Any?, theme: A2UIThemeResolver, field: String) {
        require(raw is String && colorTokenPattern.matches(raw)) { "Compose $field requires a color token" }
        color(raw, theme)
    }

    private fun validateGradient(raw: Any?, theme: A2UIThemeResolver) {
        require(raw is Map<*, *>) { "Compose backgroundLinearGradient must be an object" }
        require(raw.keys.all { it in setOf("direction", "colorStops") }) { "Compose backgroundLinearGradient contains an unknown field" }
        require(raw["direction"] in setOf("to-top", "to-bottom", "to-left", "to-right", "to-bottom-right")) { "Invalid Compose gradient direction" }
        val stops = raw["colorStops"]
        require(stops is List<*> && stops.size >= 2) { "Compose gradient requires at least two color stops" }
        for (stop in stops) {
            require(stop is Map<*, *> && stop.keys.all { it in setOf("color", "stop") }) { "Invalid Compose gradient color stop" }
            validateColorToken(stop["color"], theme, "gradient.color")
            val position = styleNumber(stop["stop"])
            require(position != null && position in 0.0..1.0) { "Compose gradient stop must be between zero and one" }
        }
    }

    private fun validateDateTime(properties: Map<String, Any?>) {
        val date = properties["enableDate"] == true
        val time = properties["enableTime"] == true
        val min = properties["min"] as? String ?: ""
        val max = properties["max"] as? String ?: ""
        val value = properties["value"] as? String ?: ""
        if (!date && !time) { require(value.isEmpty() && min.isEmpty() && max.isEmpty()) { "DateTimeInput has no enabled mode" }; return }
        for (bound in listOf(min, max)) if (bound.isNotEmpty()) {
            require(A2UIComposeDateTimeValues.normalize(bound, date, time) != null) { "Invalid DateTimeInput ISO boundary" }
            require(A2UIComposeDateTimeValues.accept(bound, date, time, min, max) != null) { "Invalid DateTimeInput boundary interval" }
        }
        require(A2UIComposeDateTimeValues.accept(value, date, time, min, max) != null) { "Invalid or out-of-range DateTimeInput ISO value" }
    }

    fun table(properties: Map<String, Any?>, theme: A2UIThemeResolver): List<String> {
        val columns = A2UITableData.columns(properties["columns"])
        val options = A2UITableOptions.from(properties["options"], theme)
        A2UITableData.rows(properties["rows"], columns.size, options.emptyCellText)
        return standard("Table", properties, theme)
    }

    fun chart(properties: Map<String, Any?>, theme: A2UIThemeResolver): List<String> {
        A2UIChartRenderOptions.from(properties["options"], theme)
        val styles = A2UIComponentSpecs.styles("Chart", properties)
        val explicit = (properties["styles"] as? Map<*, *>).orEmpty()
        for (key in listOf("titleColor", "textColor", "axisColor", "gridColor"))
            A2UIChartModel.color(explicit[key] ?: styles[key] ?: properties[key], theme)
        when (properties["type"]) {
            "pie", "doughnut" -> A2UIChartModel.slices(properties["chartData"], theme)
            "radar" -> A2UIChartModel.radar(properties["chartData"], theme)
            else -> A2UIChartModel.series(properties["chartData"], theme)
        }
        return standard("Chart", properties, theme)
    }
}
