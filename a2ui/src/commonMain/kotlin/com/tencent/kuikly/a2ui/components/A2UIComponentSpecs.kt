package com.tencent.kuikly.a2ui.components

import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

/** Renderer-neutral rules. Structured styles stay structured until a backend applies them. */
object A2UIComponentSpecs {
    private val commonStyles = setOf(
        "width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight",
        "flex", "flexGrow", "flexShrink", "flexBasis", "alignSelf",
        "margin", "marginTop", "marginBottom", "marginLeft", "marginRight",
        "padding", "paddingTop", "paddingBottom", "paddingLeft", "paddingRight",
        "backgroundColor", "backgroundLinearGradient", "borderRadius", "borderWidth", "borderColor", "borderStyle",
        "opacity", "visibility", "overflow", "zIndex", "boxShadow", "transform", "positionType", "top", "left", "bottom", "right",
    )
    private val textStyles = setOf(
        "fontSize", "color", "fontWeight", "fontStyle", "fontFamily", "textAlign", "textDecoration",
        "lineHeight", "lineSpacing", "letterSpacing", "numberOfLines", "firstLineHeadIndent", "textShadow",
    )

    fun acceptsStyle(component: String, key: String): Boolean =
        key in commonStyles || component == "Text" && key in textStyles || component == "MyA2UIView" && key == "color"

    fun styles(component: String, properties: Map<String, Any?>): Map<String, Any?> =
        (properties["styles"] as? Map<*, *>).orEmpty().entries.mapNotNull { (key, value) ->
            (key as? String)?.takeIf { value != null && acceptsStyle(component, it) }?.let { it to value }
        }.toMap()

    fun typographyRole(variant: String): String = when (val role = variant.lowercase()) {
        "h1", "h2", "h3", "h4", "h5", "caption", "body" -> role
        else -> "body"
    }

    fun textStyle(properties: Map<String, Any?>, theme: A2UIThemeResolver): Map<String, Any?> =
        theme.typography(typographyRole(properties["variant"] as? String ?: "body")) +
            styles("Text", properties).filterKeys { it in textStyles }

    fun enabled(properties: Map<String, Any?>, valid: Boolean): Boolean =
        valid && properties["disabled"] != true && properties["enabled"] != false
}
