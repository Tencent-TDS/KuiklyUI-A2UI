package com.tencent.kuikly.a2ui.extensions.table

import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension

internal object A2UITableExtension {
    const val VIEW_NAME = "A2UIBuiltinTable"
    val descriptor = A2UIComponentExtension(
        catalogId = KUIKLY_BASIC_CATALOG_ID, name = "Table", viewName = VIEW_NAME,
        defaultProps = mapOf("height" to null, "alignSelf" to "stretch", "columns" to emptyList<Any?>(),
            "rows" to emptyList<Any?>(), "options" to emptyMap<String, Any?>(), "touchEnable" to 0),
        creator = { A2UITableView() },
    )
}
