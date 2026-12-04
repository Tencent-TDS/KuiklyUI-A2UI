package com.tencent.kuikly.a2ui.extensions.chart

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension

internal object A2UIChartExtension {
    const val VIEW_NAME = "A2UIBuiltinChart"

    val descriptor = A2UIComponentExtension(
        catalogId = KUIKLY_BASIC_CATALOG_ID,
        name = "Chart",
        viewName = VIEW_NAME,
        defaultProps = mapOf(
            "height" to 240f,
            "alignSelf" to "stretch",
            "title" to "",
            "chartData" to emptyList<Any?>(),
            "options" to emptyMap<String, Any?>(),
            "touchEnable" to 0,
        ),
        creator = { A2UIChartView() },
    )
}
