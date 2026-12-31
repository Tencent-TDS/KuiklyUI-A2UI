package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs

internal fun applyLinearLayoutDefaults(componentType: String, props: MutableMap<String, Any?>) {
    props["__a2uiLinear"] = true
    props["flexDirection"] = if (componentType == "Row") "row" else "column"
    props["alignSelf"] = "stretch"
    props["alignItems"] = "stretch"
    props["justifyContent"] = "flex-start"
    props["flexWrap"] = "nowrap"
    props["alignContent"] = "flex-start"
}

internal fun applyProjectedWeight(weight: Any?, parentType: Any?, props: MutableMap<String, Any?>) {
    if (weight == null || parentType !in setOf("Row", "Column")) return
    val numeric = (weight as? Number)?.toFloat()
    if (numeric == null || !numeric.isFinite() || numeric < 0f) {
        props["__a2uiInvalidWeight"] = weight
        return
    }
    props["flex"] = weight
    props["__a2uiWeight"] = weight
}

private val wrappedOuterKeys = setOf("flex", "__a2uiWeight", "margin", "marginTop", "marginRight", "marginBottom", "marginLeft",
    "positionType", "top", "left", "bottom", "right", "alignSelf")

internal fun wrappedControlOuterProperties(componentType: String, props: Map<String, Any?>): Map<String, Any?> {
    val explicit = (props["__explicitStyleKeys"] as? Collection<*>)?.filterIsInstance<String>().orEmpty().toSet()
    val keepInnerSize = A2UIComponentSpecs.sizesApplyToInnerControl(componentType)
    val outer = props.filterKeys {
        it in wrappedOuterKeys || !keepInnerSize && it in A2UIComponentSpecs.sizeStyleKeys && it in explicit
    }.toMutableMap()
    outer["flexDirection"] = if (componentType == "CheckBox") "row" else "column"
    outer["alignItems"] = if (componentType == "CheckBox") "center" else "stretch"
    outer["flexWrap"] = "nowrap"
    if ("alignSelf" !in outer) outer["alignSelf"] = "stretch"
    outer["__explicitStyleKeys"] = explicit.filter { it in outer }
    props[com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.FULL_SNAPSHOT]?.let {
        outer[com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.FULL_SNAPSHOT] = it
    }
    return outer
}

internal fun wrappedControlInnerProperties(componentType: String, props: Map<String, Any?>): Map<String, Any?> {
    val outer = wrappedControlOuterProperties(componentType, props)
    val explicit = (props["__explicitStyleKeys"] as? Collection<*>)?.filterIsInstance<String>().orEmpty()
    val moved = wrappedOuterKeys + A2UIComponentSpecs.sizeStyleKeys.filter { it in outer }
    val inner = props.filterKeys { it !in moved && it != "__checkError" }.toMutableMap()
    // Explicit row dimensions can replace the default width/height in the projected
    // props. Restore the native checkbox's own square after moving those values out.
    if (componentType == "CheckBox") props["checkBoxSize"]?.let { size ->
        inner["width"] = size
        inner["height"] = size
    }
    inner["alignSelf"] = if (componentType == "CheckBox") "center" else "stretch"
    inner["__explicitStyleKeys"] = explicit.filter { it !in moved }
    return inner
}

internal fun applyParentAlignment(componentType: String, parent: Map<String, Any?>?, props: MutableMap<String, Any?>) {
    val type = parent?.get("component")
    if (type !in setOf("Row", "Column")) return
    val align = parent?.get("align") as? String ?: "stretch"
    val axis = if (type == "Row") "height" else "width"
    if (props[axis] != null || align != "stretch") {
        if (componentType == "Text" && type == "Column" && props["width"] == null && props["maxWidth"] == null) {
            props["__textAlignPostLayout"] = align
        } else {
            props["alignSelf"] = "auto"
        }
    }
}
