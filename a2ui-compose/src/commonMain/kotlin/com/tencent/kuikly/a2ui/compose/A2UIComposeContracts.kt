package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.components.chart.A2UIChartModel
import com.tencent.kuikly.a2ui.components.chart.A2UIChartRenderOptions
import com.tencent.kuikly.a2ui.extensions.table.A2UITableData
import com.tencent.kuikly.a2ui.extensions.table.A2UITableOptions
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

internal object A2UIComposeContracts {
    fun standard(component: String, properties: Map<String, Any?>, theme: A2UIThemeResolver): List<String> {
        if (component == "Icon") require((properties["name"] as? Map<*, *>)?.containsKey("svgPath") != true) {
            "Icon.svgPath requires a registered pure Compose SVG backend"
        }
        if (component == "Modal") require(properties["trigger"] == null || properties["trigger"] != properties["content"]) {
            "Modal trigger and content cannot mount the same instance simultaneously"
        }
        val styles = A2UIComponentSpecs.styles(component, properties)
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
            for (key in listOf("fontSize", "lineHeight")) require((number(text[key]) ?: 0f) >= 0f) { "Text $key must be non-negative" }
        }
        if (component == "DateTimeInput") validateDateTime(properties)
        val unsupported = styles.keys.intersect(setOf("flexShrink", "flexBasis", "positionType", "top", "left", "right", "bottom", "transform", "boxShadow", "textShadow", "firstLineHeadIndent", "lineSpacing"))
        return unsupported.sorted().map { "Compose style '$it' is not implemented; use a custom renderer for this layout contract" } +
            (if (styles["borderStyle"] != null && styles["borderStyle"] != "solid") listOf("Compose supports solid borders only") else emptyList()) +
            (if (properties["justify"] == "stretch") listOf("Compose justify=stretch requires explicit child weight") else emptyList()) +
            (if (styles["alignSelf"] == "baseline") listOf("Compose alignSelf=baseline requires a custom baseline layout") else emptyList()) +
            (if (component == "Row" && properties["align"] == "stretch" && styles["height"] == null) listOf("Compose Row stretch requires a finite explicit row height") else emptyList())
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
