package com.tencent.kuikly.a2ui.dsl

internal expect val supportsA2UIWebHostProperties: Boolean

internal fun a2uiHostProperties(props: Map<String, Any?>, web: Boolean = supportsA2UIWebHostProperties): Map<String, Any?> =
    com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.values(props).let { values ->
        if (web) values else values.filterKeys { it !in A2UI_WEB_HOST_KEYS }
    }

private val A2UI_WEB_HOST_KEYS = setOf("a2uiSvgPath", "a2uiObjectFit", "a2uiImageDescription", "a2uiMediaDescription", "a2uiAlt", "a2uiHidden")

internal fun updatedSliderBounds(props: Map<String, Any?>, previousMin: Float, previousMax: Float): Pair<Float, Float> {
    val min = (if ("min" in props) A2UIRenderValues.toFloat(props["min"] ?: 0f) else previousMin).takeIf { it.isFinite() } ?: 0f
    val max = (if ("max" in props) A2UIRenderValues.toFloat(props["max"] ?: 1f) else previousMax).takeIf { it.isFinite() } ?: 1f
    return min to max
}
