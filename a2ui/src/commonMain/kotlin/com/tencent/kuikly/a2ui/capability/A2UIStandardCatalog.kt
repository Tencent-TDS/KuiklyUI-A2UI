package com.tencent.kuikly.a2ui.capability

internal object A2UIStandardCatalog {
    val ids = setOf(OFFICIAL_BASIC_CATALOG_ID, KUIKLY_BASIC_CATALOG_ID)
    val components = setOf(
        "Text", "Image", "Icon", "Video", "AudioPlayer", "Row", "Column", "List", "Card",
        "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput",
    )
}
