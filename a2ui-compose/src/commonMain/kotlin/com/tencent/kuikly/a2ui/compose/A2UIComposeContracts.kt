package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions
import com.tencent.kuikly.a2ui.extensions.table.A2UITableData
import com.tencent.kuikly.a2ui.extensions.table.A2UITableOptions
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

internal object A2UIComposeContracts {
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
        val styles = A2UIComponentSpecs.styles(component, properties)
        val nonNegative = setOf("width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight", "flex", "flexGrow", "flexShrink", "flexBasis", "borderWidth", "borderRadius", "fontSize", "lineHeight", "lineSpacing", "firstLineHeadIndent")
        val signed = setOf("top", "left", "bottom", "right", "margin", "marginTop", "marginLeft", "marginRight", "marginBottom", "padding", "paddingTop", "paddingLeft", "paddingRight", "paddingBottom", "letterSpacing", "zIndex", "opacity")
        for (key in nonNegative + signed) styles[key]?.let { raw ->
            if (key !in setOf("width", "height") || raw != "100%") {
                val value = number(raw)
                require(value != null && (key !in nonNegative || value >= 0f)) { "Compose style '$key' must be a finite ${if (key in nonNegative) "non-negative " else ""}number" }
            }
        }
        styles["positionType"]?.let { require(it in setOf("relative", "absolute")) { "Invalid Compose positionType" } }
        styles["borderStyle"]?.let { require(it in setOf("solid", "dotted", "dashed")) { "Invalid Compose borderStyle" } }
        for (axis in listOf("Width", "Height")) {
            val min = number(styles["min$axis"]) ?: 0f
            val max = number(styles["max$axis"]) ?: Float.POSITIVE_INFINITY
            require(min >= 0 && max >= min) { "Invalid $axis size interval" }
        }
        for (key in listOf("backgroundColor", "borderColor")) (styles[key] as? String)?.let { color(it, theme) }
        val gradient = styles["backgroundLinearGradient"] as? Map<*, *>
        (gradient?.get("colorStops") as? List<*>)?.forEach { stop -> ((stop as? Map<*, *>)?.get("color") as? String)?.let { color(it, theme) } }
        if (component == "Text") {
            val text = A2UIComponentSpecs.textStyle(properties, theme)
            color(text["color"] as? String ?: "text_primary", theme)
            validateComposeTextStyles(text, theme)
        }
        for (key in listOf("boxShadow", "textShadow")) styles[key]?.let { raw ->
            require(raw is Map<*, *>) { "Compose $key must be an object" }
            require(raw["color"] is String) { "Compose $key requires a color token" }
            color(raw["color"] as String, theme)
            for (field in listOf("offsetX", "offsetY", "radius")) {
                val value = raw[field]
                if (key == "textShadow" || value != null) require(number(value) != null && (field != "radius" || number(value)!! >= 0f)) { "Invalid Compose $key.$field" }
            }
            if ("fill" in raw) require(key == "boxShadow" && raw["fill"] is Boolean) { "Invalid Compose $key.fill" }
        }
        if (component == "DateTimeInput") validateDateTime(properties)
        return A2UIComposeTransforms.diagnostics(styles) +
            if (component == "Text") ComposeMarkdownParser.diagnostics(properties["text"]?.toString().orEmpty(), properties) else emptyList()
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
