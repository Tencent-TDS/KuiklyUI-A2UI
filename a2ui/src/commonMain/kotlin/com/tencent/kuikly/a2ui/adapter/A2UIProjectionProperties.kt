/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.hexToKuiklyColor
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.normalizeColorFieldsInPlace
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.normalizeHexInShorthand
import com.tencent.kuikly.a2ui.adapter.A2UIColorSupport.withNormalizedColors
import com.tencent.kuikly.a2ui.adapter.A2UIDataPath.parsePathSegments
import com.tencent.kuikly.a2ui.dsl.supportsA2UIWebHostProperties
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.addThousandsSeparator
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.coerceToBool
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.coerceToInt
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.doubleToPlainString
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.findMatchingBrace
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.formatDateString
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.formatDouble
import com.tencent.kuikly.a2ui.adapter.A2UIValueFormatting.splitArguments
import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolDefaults
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.protocol.A2UISurfaceConfig
import com.tencent.kuikly.a2ui.protocol.ProtocolKeys
import com.tencent.kuikly.a2ui.protocol.ValidationResult
import com.tencent.kuikly.a2ui.rpc.A2UIRpcDispatcher
import com.tencent.kuikly.a2ui.rpc.A2UIRpcError
import com.tencent.kuikly.a2ui.rpc.A2UIRpcRequest
import com.tencent.kuikly.a2ui.rpc.A2UIRpcResponse

internal fun A2UIComponentProjection.injectAccessibilityProps(
        compMap: Map<String, Any?>,
        props: MutableMap<String, Any?>
    ) {
        val a11y = readAccessibilityKey(compMap) ?: return
        val componentId = compMap["id"] as? String

        // description -> __accessibility (only if component mapper didn't already set it)
        if (!props.containsKey("__accessibility")) {
            val description = a11y["description"]
            if (description != null) {
                val resolved = resolveValue(
                    A2UIComponentMapper.resolveTextValue(description),
                    componentId
                )?.toString()
                if (!resolved.isNullOrEmpty()) {
                    props["__accessibility"] = resolved
                }
            }
        }

        // live -> __accessibilityLive (enum string, resolved via the same
        // DynamicString pipeline so bindings work)
        a11y["live"]?.let { live ->
            val resolved = resolveValue(
                A2UIComponentMapper.resolveTextValue(live),
                componentId
            )?.toString()?.lowercase()
            if (resolved == "off" || resolved == "polite" || resolved == "assertive") {
                props["__accessibilityLive"] = resolved
            }
        }

        // hidden -> __accessibilityHidden (DynamicBoolean)
        a11y["hidden"]?.let { hidden ->
            val resolved = resolveValue(hidden, componentId)
            val bool = when (resolved) {
                is Boolean -> resolved
                is Number -> resolved.toInt() != 0
                is String -> resolved == "true" || resolved == "1"
                else -> null
            }
            if (bool != null) {
                props["__accessibilityHidden"] = bool
            }
        }
    }
internal fun A2UIComponentProjection.resolveThemeProperty(
    key: String,
    raw: Any?,
    componentId: String?,
    item: Map<String, Any?>? = null,
    path: String = key,
): Any? {
    fun evaluate(value: Any?): Any? = if (item == null) resolveValue(value, componentId)
        else resolveValueWithScope(value, item, componentId)
    val value = evaluate(raw)
    return try {
        if (key.equals("color", true) || key.endsWith("Color", true)) {
            require(path.startsWith("styles.")) { "Theme colors are only allowed in styles, not '$path'" }
        }
        when {
            value == null -> null
            key.equals("color", true) || key.endsWith("Color", true) -> {
                require(value is String) { "Color '$value' must resolve to a theme token" }
                theme.resolveColor(value)
            }
            value is Map<*, *> -> value.entries.associate { (nestedKey, nestedValue) ->
                val name = nestedKey.toString()
                name to resolveThemeProperty(name, nestedValue, componentId, item, "$path.$name")
            }
            value is List<*> -> value.mapIndexed { index, nested ->
                resolveThemeProperty("", nested, componentId, item, "$path[$index]")
            }
            key == "border" && value is String -> {
                val parts = value.trim().split(Regex("\\s+"))
                require(parts.size == 3) { "border must contain width, style and color token" }
                "${parts[0]} ${parts[1]} ${hexToKuiklyColor(theme.resolveColor(parts[2]))}"
            }
            key == "boxShadow" && value is String -> {
                val parts = value.trim().split(Regex("\\s+"))
                require(parts.size in 4..5) { "boxShadow must contain a color token" }
                parts.mapIndexed { index, part -> if (index == 3) hexToKuiklyColor(theme.resolveColor(part)) else part }.joinToString(" ")
            }
            key == "backgroundLinearGradient" && value is String -> {
                require(value.startsWith("linear-gradient(") && value.endsWith(")")) { "Invalid gradient" }
                val parts = value.removePrefix("linear-gradient(").dropLast(1).split(',')
                require(parts.size >= 3) { "Gradient requires at least two color stops" }
                "linear-gradient(" + parts.mapIndexed { index, part ->
                    if (index == 0) part.trim() else {
                        val stop = part.trim().split(Regex("\\s+"))
                        hexToKuiklyColor(theme.resolveColor(stop.first())) + " " + stop.drop(1).joinToString(" ")
                    }
                }.joinToString(", ") + ")"
            }
            else -> value
        }
    } catch (error: IllegalArgumentException) {
        throw IllegalArgumentException("Component '${componentId ?: "unknown"}' property '$path': ${error.message}", error)
    }
}

internal fun A2UIComponentProjection.expandThemeStyles(
    componentType: String,
    styles: Map<*, *>,
    componentId: String?,
    item: Map<String, Any?>? = null,
): List<Pair<String, Any?>> {
    val resolved = styles.entries.associate { (key, value) ->
        val name = key.toString()
        name to resolveThemeProperty(name, value, componentId, item, "styles.$name")
    }
    return A2UIComponentMapper.expandStyles(componentType, resolved)
}

internal fun A2UIComponentProjection.textThemeProps(role: String): Map<String, Any?> {
    val resolvedRole = when (role.lowercase()) {
        "label" -> "field_label"
        else -> role.lowercase()
    }
    return theme.typography(resolvedRole) + mapOf("__theme" to theme, "__themeTypographyRole" to resolvedRole)
}

internal fun A2UIComponentProjection.fieldLabelThemeProps(text: String): Map<String, Any?> =
    withNormalizedColors(textThemeProps("field_label") + mapOf("text" to text, "marginBottom" to theme.shape("field_label_gap"), "alignSelf" to "stretch"))

internal fun A2UIComponentProjection.errorThemeProps(): Map<String, Any?> =
    withNormalizedColors(textThemeProps("field_hint") + mapOf("color" to theme.color("function_red"), "marginLeft" to theme.shape("field_hint_gap"), "marginTop" to theme.shape("field_hint_gap"), "alignSelf" to "stretch"))

internal fun A2UIComponentProjection.choiceIconThemeProps(selected: Boolean): Map<String, Any?> =
    withNormalizedColors(mapOf("__theme" to theme, "fontSize" to theme.shape("check_box_size"), "color" to theme.color(if (selected) "choice_selected_bg" else "choice_unselected_border"), "marginRight" to theme.shape("check_box_label_gap")))

internal fun A2UIComponentProjection.choiceSearchThemeProps(): Map<String, Any?> =
    withNormalizedColors(textThemeProps("input") + mapOf("__theme" to theme, "minHeight" to theme.shape("text_field_min_height"), "borderRadius" to theme.shape("text_field_corner_radius").toString(), "border" to themeBorder("input_border"), "backgroundColor" to theme.color("input_bg"), "placeholderColor" to theme.color("text_tertiary"), "paddingLeft" to theme.shape("text_field_padding_horizontal"), "paddingRight" to theme.shape("text_field_padding_horizontal"), "paddingTop" to theme.shape("text_field_padding_vertical"), "paddingBottom" to theme.shape("text_field_padding_vertical"), "marginBottom" to theme.shape("choice_chip_gap"), "alignSelf" to "stretch"))

internal fun A2UIComponentProjection.themeColorWithOpacity(token: String, opacity: Float): String {
    val hex = theme.color(token).removePrefix("#")
    val alpha = if (hex.length == 8) hex.take(2).toInt(16) else 255
    return "#" + (alpha * opacity).toInt().coerceIn(0, 255).toString(16).padStart(2, '0') + hex.takeLast(6)
}

internal fun A2UIComponentProjection.themeBorder(token: String, width: Float = 1f): String =
    "$width solid ${hexToKuiklyColor(theme.color(token))}"

internal fun A2UIComponentProjection.clearThemeDefaultsIfGradient(props: MutableMap<String, Any?>, source: Map<*, *>, definition: Map<String, Any?> = emptyMap()) {
    if (props["backgroundLinearGradient"] == null) return
    props["backgroundColor"] = null
    if (listOf("border", "borderColor", "borderWidth").none { source.containsKey(it) || definition.containsKey(it) }) props["border"] = null
    if (!source.containsKey("boxShadow") && !definition.containsKey("boxShadow")) props["boxShadow"] = null
    if (props["boxShadow"] == null) props["wrapperBoxShadowView"] = null
}

internal fun A2UIComponentProjection.finalizeThemeProps(props: MutableMap<String, Any?>) {
    val borderWidth = props.remove("borderWidth")
    val borderColor = props.remove("borderColor")
    if (borderWidth != null || borderColor != null) {
        val current = (props["border"] as? String)?.split(' ')
        props["border"] = "${borderWidth ?: current?.getOrNull(0) ?: 1} solid ${hexToKuiklyColor(borderColor?.toString() ?: theme.color("button_gray_border"))}"
    }
    for (key in listOf("backgroundLinearGradient", "boxShadow", "textShadow", "border", "transform")) {
        val value = props[key]
        if (value is Map<*, *>) {
            props[key] = A2UIComponentMapper.expandStyles("Text", mapOf(key to value)).firstOrNull()?.second
        }
    }
    val radius = props["borderRadius"]
    if (radius is Number) props["borderRadius"] = radius.toString()
    normalizeColorFieldsInPlace(props)
}

internal fun A2UIComponentProjection.textThemeRole(variant: String): String = when (variant.lowercase()) {
    "h1" -> "H1"
    "h2" -> "H2"
    "h3" -> "H3"
    "h4" -> "H4"
    "h5" -> "H5"
    "caption" -> "Caption"
    else -> "Body"
}

private fun inputRemovesDefaultStretch(componentType: String, definition: Map<String, Any?>, parentType: String): Boolean {
    val crossSize = if (parentType == "Column") "width" else "height"
    val explicitSize = definition.containsKey(crossSize) || (definition["styles"] as? Map<*, *>)?.containsKey(crossSize) == true
    return explicitSize || componentType == "TextField" && parentType == "Row" && definition["variant"] != "longText"
}

internal fun A2UIComponentProjection.buttonOpacity(definition: Map<String, Any?>, disabled: Boolean, componentId: String?): Float {
    val value = (definition["styles"] as? Map<*, *>)?.get("opacity") ?: definition["opacity"]
    val base = (resolveValue(value, componentId) as? Number)?.toFloat() ?: 1f
    return base * if (disabled) theme.shape("button_disabled_opacity") else 1f
}

internal fun A2UIComponentProjection.buttonTitleColor(variant: String): String = theme.color(when (variant) {
    "primary" -> "button_primary_title"
    "borderless" -> "button_borderless_title"
    else -> "button_gray_title"
})

internal fun A2UIComponentProjection.applyThemeDefaults(
    componentType: String,
    props: MutableMap<String, Any?>,
    definition: Map<String, Any?>,
    renderedId: String?,
) {
    definition.keys.firstOrNull { it.equals("color", true) || it.endsWith("Color", true) }?.let { key ->
        throw IllegalArgumentException("Component '${renderedId ?: definition["id"] ?: "unknown"}' property '$key': theme colors are only allowed in styles")
    }
    props["__theme"] = theme
    props["__themeRevision"] = theme.revision
    props["__explicitStyleKeys"] = definition.keys.filter { isThemeVisualProperty(it) && !it.startsWith("__") }.toSet() + (definition["styles"] as? Map<*, *>)?.keys.orEmpty().map { it.toString() }
    val parentId = renderedId?.let { childToParentCache[it] ?: getOriginalParentId(it) }
    val parent = parentId?.let { idToOriginalDef[it] ?: idToOriginalDef[getOriginalComponentId(it)] }
    val parentType = parent?.get("component") as? String
    props["backgroundColor"] = if (parentType == "Button") "#00000000" else theme.color("bg_primary")
    if (componentType !in setOf("Row", "Column", "List", "Tabs", "Modal")) {
        props["margin"] = if (parentType == "Card" || parentType == "Button") 0f else theme.shape("leaf_margin")
    }
    when (componentType) {
        "Row", "Column", "List" -> {
            props["gap"] = theme.shape(if (componentType == "List") "list_item_gap" else "${componentType.lowercase()}_gap")
            props["padding"] = theme.shape("${componentType.lowercase()}_padding")
        }
        "Card" -> {
            props["flexDirection"] = "column"
            props["alignSelf"] = "stretch"
            props["borderRadius"] = theme.shape("card_corner_radius").toString()
            props["padding"] = theme.shape("card_padding")
            props["gap"] = theme.shape("card_content_spacing")
            props["backgroundColor"] = theme.color("bg_primary")
            props["border"] = themeBorder("card_border", theme.shape("card_border_width"))
            val opacity = theme.shape(if (com.tencent.kuikly.a2ui.theme.A2UITheme.mode == "dark") "card_shadow_opacity_dark" else "card_shadow_opacity_light")
            props["boxShadow"] = if (opacity == 0f) null else "${theme.shape("card_shadow_offset_x")} ${theme.shape("card_shadow_offset_y")} ${theme.shape("card_shadow_radius")} ${hexToKuiklyColor(themeColorWithOpacity("card_shadow", opacity))} 0"
            props["wrapperBoxShadowView"] = if (opacity == 0f) null else 1
            if (renderedId != null && !childToParentCache.containsKey(renderedId) && !instanceScopePath.containsKey(renderedId)) props["margin"] = 0f
        }
        "Text" -> {
            val role = textThemeRole(definition["variant"] as? String ?: "body")
            props.putAll(textThemeProps(role))
            if (parentType == "Button") {
                props["fontSize"] = theme.shape("button_title_size")
                props["lineHeight"] = theme.shape("button_title_line_height")
                props["fontWeight"] = theme.shape("button_title_weight").toInt().toString()
                props["color"] = buttonTitleColor(parent?.get("variant") as? String ?: "default")
            }
        }
        "Button" -> {
            val variant = definition["variant"] as? String ?: "default"
            props["borderRadius"] = theme.shape("button_corner_radius").toString()
            props["paddingTop"] = theme.shape("button_padding_vertical")
            props["paddingBottom"] = theme.shape("button_padding_vertical")
            props["paddingLeft"] = theme.shape("button_padding_horizontal")
            props["paddingRight"] = theme.shape("button_padding_horizontal")
            props.remove("minHeight")
            props["backgroundColor"] = theme.color(when (variant) {
                "primary" -> "button_primary"
                "borderless" -> "transparent"
                else -> "button_gray"
            })
            props.remove("borderWidth")
            props.remove("borderColor")
            props["border"] = themeBorder(if (variant == "default") "button_gray_border" else "transparent", if (variant == "default") theme.shape("button_border_width") else 0f)
        }
        "Divider" -> {
            props["backgroundColor"] = theme.color("divider_default")
            props["margin"] = 0f
            if ((definition["axis"] as? String ?: "horizontal") == "horizontal") {
                props["height"] = theme.shape("divider_thickness")
                props["marginTop"] = theme.shape("divider_margin")
                props["marginBottom"] = theme.shape("divider_margin")
            } else {
                props["width"] = theme.shape("divider_thickness")
                props["height"] = theme.shape("divider_vertical_fallback_height")
                props["marginLeft"] = theme.shape("divider_margin")
                props["marginRight"] = theme.shape("divider_margin")
            }
        }
        "TextField" -> {
            props.putAll(textThemeProps("input"))
            props["placeholderColor"] = theme.color("text_tertiary")
            props["backgroundColor"] = theme.color("input_bg")
            props["border"] = themeBorder("input_border", theme.shape("text_field_border_width"))
            if (definition["variant"] == "longText") {
                props["borderRadius"] = theme.shape("text_field_long_corner_radius").toString()
                props["minHeight"] = theme.shape("text_field_long_min_height")
                props["height"] = theme.shape("text_field_long_height")
                props["padding"] = theme.shape("text_field_long_padding")
            } else {
                props["borderRadius"] = theme.shape("text_field_corner_radius").toString()
                props["minHeight"] = theme.shape("text_field_min_height")
                props["paddingLeft"] = theme.shape("text_field_padding_horizontal")
                props["paddingRight"] = theme.shape("text_field_padding_horizontal")
                props["paddingTop"] = theme.shape("text_field_padding_vertical")
                props["paddingBottom"] = theme.shape("text_field_padding_vertical")
            }
        }
        "DateTimeInput" -> {
            props.putAll(textThemeProps("input"))
            props["backgroundColor"] = theme.color("input_bg")
            props["border"] = themeBorder("input_border", theme.shape("text_field_border_width"))
            props["borderRadius"] = theme.shape("text_field_corner_radius").toString()
            props["height"] = theme.shape("text_field_min_height")
            props["paddingLeft"] = theme.shape("text_field_padding_horizontal")
            props["paddingRight"] = theme.shape("text_field_padding_horizontal")
            props["paddingTop"] = theme.shape("text_field_padding_vertical")
            props["paddingBottom"] = theme.shape("text_field_padding_vertical")
        }
        "CheckBox" -> {
            props["width"] = theme.shape("check_box_size")
            props["height"] = theme.shape("check_box_size")
            props["checkedColor"] = theme.color("brand_primary")
            props["uncheckedColor"] = theme.color("checkbox_off")
            props["checkMarkColor"] = theme.color("button_primary_title")
            props["checkBoxSize"] = theme.shape("check_box_size")
            props["checkBoxCornerRadius"] = theme.shape("check_box_corner_radius")
            props["checkBoxBorderWidth"] = theme.shape("check_box_border_width")
        }
        "Icon" -> {
            props["width"] = theme.shape("icon_size")
            if (A2UIComponentMapper.isIconRenderedAsImage() || (supportsA2UIWebHostProperties && (definition["name"] as? Map<*, *>)?.containsKey("svgPath") == true)) {
                props["height"] = theme.shape("icon_size")
            }
            if (!A2UIComponentMapper.isIconRenderedAsImage()) props["fontSize"] = theme.shape("icon_glyph_size")
            props["color"] = if (parentType == "Button") buttonTitleColor(parent?.get("variant") as? String ?: "default") else theme.color("text_secondary")
        }
        "Image" -> {
            val variant = definition["variant"] as? String ?: "mediumFeature"
            props["borderRadius"] = theme.shape(if (variant == "avatar") "image_avatar_corner_radius" else "image_corner_radius").toString()
            when {
                variant == "avatar" || variant == "icon" -> {
                    val size = theme.shape(if (variant == "avatar") "image_avatar_size" else "icon_size")
                    props["width"] = size
                    props["height"] = size
                    if (variant == "icon") props["margin"] = 0f
                }
                parentType == "Row" -> {
                    val size = theme.shape(if (variant == "largeFeature") "image_large_row_size" else "image_row_size")
                    props["width"] = size
                    props["height"] = size
                }
                variant == "smallFeature" -> {
                    props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_small_max_width")
                    props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_small_max_height")
                }
                variant == "largeFeature" -> props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_large_max_height")
                variant == "header" -> props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_header_max_height")
                else -> {
                    props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_medium_max_width")
                    props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_medium_max_height")
                }
            }
        }
        "Slider" -> {
            props["height"] = theme.shape("slider_height")
            props["progressColor"] = theme.color("brand_primary")
            props["trackColor"] = theme.color("slider_track")
            props["thumbColor"] = theme.color("slider_thumb")
        }
        "Chart" -> props["height"] = theme.shape("chart_height")
        "Video" -> {
            props["height"] = theme.shape("video_height")
            props["backgroundColor"] = theme.color("bg_primary")
        }
        "AudioPlayer" -> {
            props["height"] = theme.shape("audio_height")
            props["backgroundColor"] = theme.color("bg_primary")
            props["color"] = theme.color("text_primary")
        }
    }
}

internal fun A2UIComponentProjection.checkErrorTextProps(errorMessage: String?): Map<String, Any?> {
        return if (errorMessage != null) {
            mapOf("text" to errorMessage, "height" to Float.NaN, "opacity" to 1f)
        } else {
            mapOf("text" to "", "height" to 0f, "opacity" to 0f)
        }
    }
internal fun A2UIComponentProjection.resolveCustomProperty(
    expression: Any?,
    instanceId: String?,
    item: Map<String, Any?>? = null,
    scopePath: String = "",
): Any? {
    val resolved = if (item == null) resolveValue(expression, instanceId) else resolveValueWithScope(expression, item, instanceId)
    val path = when (expression) {
        is Map<*, *> -> readPathKey(expression)
        is A2UIValue.PathBinding -> expression.path
        else -> null
    }
    if (path != null) return model.read(A2UIDataPath.resolveScopedPath(path, scopePath))
    return resolved
}

internal fun A2UIComponentProjection.computeExtensionProperties(
    extension: com.tencent.kuikly.a2ui.extensions.A2UIComponentExtension,
    definition: Map<String, Any?>,
    instanceId: String?,
    item: Map<String, Any?>?,
    scopePath: String,
): Map<String, Any?> {
    val id = instanceId ?: definition["id"] as? String
    val props = extension.defaultProps.toMutableMap()
    props["__theme"] = theme
    props["__themeRevision"] = theme.revision
    val skipKeys = bindingSkipKeys()
    for ((key, value) in definition) {
        if (key in skipKeys) continue
        if (key == "styles" && value is Map<*, *>) {
            for ((style, resolved) in expandThemeStyles(extension.name, value, id, item)) {
                props[style] = resolved
            }
            clearThemeDefaultsIfGradient(props, value, definition)
        } else {
            props[key] = resolveCustomProperty(value, id, item, scopePath)
        }
    }
    if (id != null) {
        planDefinition(id, definition)
        if (definition["action"] != null) {
            idToTag[id]?.let { planAction(it, definition["action"]) }
            props["touchEnable"] = 1
        }
    }
    injectAccessibilityProps(definition, props)
    finalizeThemeProps(props)
    return props
}

internal fun A2UIComponentProjection.computeProperties(componentType: String, compMap: Map<String, Any?>): Map<String, Any?> {
        val props = mutableMapOf<String, Any?>()
        val nativeCustom = resolveComponentCatalogId(compMap)?.let {
            com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry.usesNativeCustomView(it, componentType)
        } == true

        // Determine if this is the root component (no parent in childToParent)
        val id = compMap["id"] as? String
        val isRoot = id != null && !childToParentCache.containsKey(id)
        val extension = resolveComponentCatalogId(compMap)?.let {
            com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(it, componentType)
        }
        extension?.defaultProps?.let(props::putAll)

        // Apply component-specific default layout props per implementation guide
        when (componentType) {
            "Row" -> {
                // Row: horizontal flex container, fills available width
                // Per guide: Row/Column have ZERO internal padding and ZERO external margins
                props["flexDirection"] = "row"
                // Per catalog: default align is "stretch"
                // Renderer layout fills parent width and measures content height.
                props["alignSelf"] = "stretch"
                // Auto-wrap children onto new lines when they don't fit on one line.
                // The engine has no flex-shrink, so without wrapping a row whose children
                // exceed its width simply overflows the parent. Wrapping keeps the content
                // inside the parent's bounds (note: a single child that is itself wider than
                // the whole row still can't be split by the engine and stays on its own line).
                props["flexWrap"] = "wrap"
                // Stack wrapped lines cleanly from the top so they don't overlap on the
                // cross axis (same fix applied to ChoicePicker's chip row).
                props["alignContent"] = "flex-start"
            }
            "Column" -> {
                // Column: vertical flex container
                // Per guide: Row/Column have ZERO internal padding and ZERO external margins
                props["flexDirection"] = "column"
                // Per catalog: default align is "stretch" — make it explicit so that the
                // engine default cannot silently drift away from the protocol contract.
                // If the source JSON provides an `align`, the mapProp loop later overwrites
                // this with mapAlign(compMap["align"]).
                if (compMap["align"] == null) {
                    props["alignItems"] = "stretch"
                }
                // Renderer layout fills parent width and measures content height.
                props["alignSelf"] = "stretch"
                // When Column is inside a Row and has no explicit weight, it should
                // flex to fill remaining space. Without this, Column's width is determined
                // by content (e.g. text natural width), causing text overflow without wrapping.
                if (id != null && compMap["weight"] == null) {
                    val parentId = childToParentCache[id]
                    if (parentId != null) {
                        val parentComp = idToTag[parentId]?.let { tagToComponentName[it] }
                        if (parentComp == "Row") {
                            props["flex"] = 1
                        }
                    }
                }
            }
            "Card" -> {
                props["flexDirection"] = "column"
                props["alignSelf"] = "stretch"
            }
            "Divider" -> {
                // Per A2UI catalog: 1dp line spanning 100% of the parent's cross axis,
                // with a subtle border color. Divider is a leaf, carries 8dp margin.
                //
                // Height/width strategy:
                //   - horizontal: fixed height=1, alignSelf=stretch to fill parent width.
                //   - vertical:   fixed width=1 + explicit visible height fallback.
                //
                // Why vertical Divider does NOT rely on alignSelf=stretch alone:
                // The Kuikly flex engine cannot stretch a node whose intrinsic cross-axis
                // size is undefined when the parent's cross-axis is content-driven (Row
                // height derived from siblings). In that scenario the Divider's undefined
                // layoutDim propagates through max()/boundAxis() as NaN, which makes both
                // the Row's height AND the divider's stretched height collapse to 0.
                //
                // Solution: give the vertical divider a concrete fallback height so the
                // rule is always visible AND does not poison the Row's cross-axis
                // measurement. The value 40 matches the natural height of a body Text
                // (~24 line-height + 8+8 margin), which is the most common sibling in a
                // Row that uses a vertical divider ("Left | Right"). The applier layer
                // can further stretch this to the actual Row height after layout via the
                // __verticalDividerFollowParent hook.
                val axis = compMap["axis"] as? String ?: "horizontal"
                props["backgroundColor"] = theme.color("divider_default")
                if (axis == "horizontal") {
                    props["height"] = theme.shape("divider_thickness")
                    props["alignSelf"] = "stretch"
                    props["marginTop"] = theme.shape("divider_margin")
                    props["marginBottom"] = theme.shape("divider_margin")
                } else {
                    props["width"] = theme.shape("divider_thickness")
                    props["height"] = theme.shape("divider_vertical_fallback_height")
                    props["marginLeft"] = theme.shape("divider_margin")
                    props["marginRight"] = theme.shape("divider_margin")
                    // Marker consumed by A2UIApplier: after the initial layout, resize the
                    // divider's height to match the parent Row's actual height so it truly
                    // "spans the height of the container" for tall siblings (images, etc.).
                    props["__verticalDividerFollowParent"] = true
                }
            }
            "Button" -> {
                props["flexDirection"] = "row"
                props["alignItems"] = "center"
                props["justifyContent"] = "center"
            }
            "List" -> {
                // List is rendered as a scrollable, invisible container with
                // ZERO spacing. It fills the cross axis of its parent; the main-axis size
                // is bounded by the parent, and content exceeding the main axis MUST be
                // scrollable (not clipped).
                //
                // The DSL side (A2UIApplier.createDSLView) maps "KRScrollView" to
                // A2UIScrollerView, which extends ScrollerView with cross-axis size
                // backfill. This guarantees:
                //   * A KRScrollContentView is auto-inserted so iOS KRScrollView.contentSize
                //     stays in sync with children;
                //   * ScrollerAttr.flexDirection override auto-emits `directionRow` prop;
                //   * ScrollerView.willInit defaults overflow=true — do NOT forward
                //     `overflow` here (applyCommonProps maps non-"hidden" to overflow(false),
                //     which would disable scrolling);
                //   * A2UIScrollerView.backfillCrossAxisSize() sets ScrollerView's height
                //     after contentView layout, so parent Card can correctly size itself.
                val direction = compMap["direction"] as? String ?: "vertical"
                val isHorizontal = direction == "horizontal"
                props["flexDirection"] = if (isHorizontal) "row" else "column"
                // Fill the cross-axis of the parent
                props["alignSelf"] = "stretch"
            }
            "Image" -> {
                // Per guide: Image is a leaf component, carries 8dp margin
                // Per guide: defaults to flexible width to fill container
                val variant = compMap["variant"] as? String ?: "mediumFeature"

                // Check if parent is a Row (horizontal layout) to adjust sizing strategy
                val parentId = if (id != null) childToParentCache[id] else null
                val parentDef = if (parentId != null) idToOriginalDef[parentId] else null
                val parentIsRow = parentDef?.get("component") == "Row"

                when (variant) {
                    "icon" -> {
                                props["height"] = theme.shape("icon_size")
                        props["margin"] = 0 // Icon-sized images don't need margin
                    }
                    "avatar" -> {
                        props["width"] = theme.shape("image_avatar_size")
                        props["height"] = theme.shape("image_avatar_size")
                        props["borderRadius"] = theme.shape("image_avatar_corner_radius").toString() // Fully rounded
                    }
                    "smallFeature" -> {
                        if (parentIsRow) {
                            // In a Row, keep the legacy fixed 100×100 slot: inside a horizontal
                            // layout cross-axis is height, main-axis is width, so alignSelf=stretch
                            // can't be used to let the parent dictate the image's width.
                            props["width"] = theme.shape("image_row_size")
                            props["height"] = theme.shape("image_row_size")
                        } else {
                            // Spec: "Render as a small rectangle (e.g., 100x100dp)."
                            // Streaming-friendly placeholder: near-zero footprint until the
                            // real resolution arrives. We can't use 0×0 because the native
                            // ImageView skips decoding on empty bounds, so loadResolution
                            // would never fire and the image would stay invisible. Use a 1dp
                            // seed to guarantee the decoder runs; the applier then rewrites
                            // width/height from loadResolution via __featureAutoSizeMax*Dp.
                            props["width"] = 1
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_small_max_width")
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_small_max_height")
                        }
                    }
                    "mediumFeature" -> {
                        if (parentIsRow) {
                            // In a Row, use fixed width since alignSelf=stretch only affects cross-axis
                            props["width"] = theme.shape("image_row_size")
                            props["height"] = theme.shape("image_row_size")
                        } else {
                            // Sizing rule (spec):
                            //   width  = min(image.intrinsicWidth, 300dp)  — fixed cap
                            //   height = width * (imgH / imgW), but capped at 200dp
                            //            (excess is CROPPED via cover, not letter-boxed).
                            //   The image is centered horizontally in the parent when the
                            //   parent's content width is greater than the image width.
                            //
                            // Streaming-friendly placeholder: height=1dp means the image
                            // reserves almost NO vertical space until its real resolution
                            // arrives, avoiding the "big placeholder → smaller real image"
                            // upward collapse. We MUST keep height > 0 because the native
                            // ImageView skips image decoding when its bounds have zero
                            // height, which would prevent loadResolution from ever firing.
                            // The applier wires a loadResolution callback via the
                            // __featureAutoSizeMax(Width|Height)Dp markers that rewrites
                            // width/height/alignSelf once the intrinsic size is known.
                            props["alignSelf"] = "stretch"
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_medium_max_width")
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_medium_max_height")
                        }
                    }
                    "largeFeature" -> {
                        if (parentIsRow) {
                            props["width"] = theme.shape("image_large_row_size")
                            props["height"] = theme.shape("image_large_row_size")
                        } else {
                            // Same auto-size mechanism as mediumFeature but with:
                            //   - NO width cap: image renders at its intrinsic width.
                            //   - Taller max height (400dp).
                            //   - No horizontal centering (alignSelf=AUTO after load),
                            //     since without a width cap the image just occupies its
                            //     own natural width at the leading edge.
                            // We intentionally do NOT emit __featureAutoSizeMaxWidthDp
                            // here; the applier treats its absence as "no width cap +
                            // no centering".
                            // Streaming-friendly placeholder: height=1dp so almost no
                            // vertical space is reserved before the real resolution lands
                            // (prevents the "placeholder 400dp → real ~210dp" upward
                            // collapse). height MUST be > 0 — a 0-height ImageView won't
                            // decode the image and loadResolution will never fire.
                            props["alignSelf"] = "stretch"
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_large_max_height")
                        }
                    }
                    "header" -> {
                        // Banner style (spec): 100% width (respecting margins), max height
                        // 200dp, cover. alignSelf=stretch lets the image fill parent's
                        // available width (parent content width minus this image's own
                        // margins).
                        //
                        // Streaming-friendly placeholder: height=1dp (not 0 — see other
                        // variants for why 0 breaks image decoding), grown by a
                        // loadResolution callback that keeps alignSelf=stretch (banner
                        // stays full-width) and sets height = min(availableWidth *
                        // imgH/imgW, 200dp). The marker __featureAutoSizeHeader=true
                        // tells the applier to use the header sizing rule
                        // (stretch-preserving) instead of the default
                        // mediumFeature/largeFeature rule.
                        props["alignSelf"] = "stretch"
                        props["height"] = 1
                        props["resizeMode"] = "cover"
                        props["__featureAutoSizeHeader"] = true
                        props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_header_max_height")
                    }
                    else -> {
                        if (parentIsRow) {
                            props["width"] = theme.shape("image_row_size")
                            props["height"] = theme.shape("image_row_size")
                        } else {
                            // Same behavior as mediumFeature (the default variant).
                            props["alignSelf"] = "stretch"
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_medium_max_width")
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_medium_max_height")
                        }
                    }
                }
            }
            "Icon" -> {
                // All Icons share the same 24dp x 24dp footprint plus an 8dp margin.
                // Which prop family we emit here depends on the global routing decided by
                // A2UIComponentMapper.isIconRenderedAsImage() (backed by A2UIIconRegistry):
                // - image mode  → KRImageView layout props (size + resizeMode)
                // - text mode   → KRRichTextView typography props (fontSize + textAlign)
                // The `src` / `text` prop itself is produced by mapIconProp in the
                // generic prop loop; here we only supply layout defaults.
                props["a2uiSvgPath"] = null
                if (A2UIComponentMapper.isIconRenderedAsImage()) {
                    // Match the default Icon footprint (24dp x 24dp) so registered images
                    // occupy the same slot as the unicode glyph they replace.
                    props["height"] = theme.shape("icon_size")
                    props["resizeMode"] = "contain"
                } else {
                    // Per guide: Icon is a leaf component, 24dp width, no fixed height
                    // so text naturally sizes vertically for proper centering in Button
                    props["fontSize"] = theme.shape("icon_glyph_size")
                    props["textAlign"] = "center"
                }
            }
            "Text" -> {
                // Per guide: Text is a leaf component, carries 8dp margin
                // Text.variant defaults to "body" (16dp base font,
                // normal weight, standard foreground color). When the JSON omits the
                // `variant` field we must still apply body's visual defaults, otherwise
                // the native Text falls back to platform default sizing which does not
                // match the protocol contract. If a variant IS provided, the __variant
                // expansion further below (mapProp result) will overwrite these values.
                // If parent is a Button, inherit button's text color
                if (id != null) {
                    val parentId = childToParentCache[id]
                    if (parentId != null) {
                        val parentComp = idToTag[parentId]?.let { tagToComponentName[it] }
                        if (parentComp == "Button") {
                            // Per guide section 4: text inside primary button should contrast
                            val buttonVariant = getParentButtonVariant(parentId)
                            if (buttonVariant == "primary") {
                                props["color"] = buttonTitleColor(buttonVariant)
                            }
                            // Text inside button doesn't need its own margin
                            props["margin"] = 0
                        } else if (parentComp == "Row") {
                            // Inside a horizontal container, Text has no width constraint
                            // from the engine (parentMaxWidth is undefined for Row children).
                            // When flexWrap=wrap causes the Text to move to a new line, its
                            // natural width may exceed the Row's width, causing clipping.
                            // Mark for post-layout correction: set maxWidth = Row's width
                            // so the text wraps within bounds.
                            //
                            // Pre-set alignSelf=stretch here so that the applier's post-
                            // layout callback can flip it STRETCH → AUTO together with the
                            // maxWidth update. That alignSelf change is the shape-change
                            // trigger that actually forces the RichTextView to re-measure
                            // with the new maxWidth — otherwise the Kuikly engine would
                            // keep the previously measured (over-wide) natural width and
                            // the text would still clip at the Row's right edge. Row's
                            // crossAxis is vertical, so alignSelf=stretch on a Text inside
                            // a Row has no visual side effect (Row height is driven by its
                            // children, so there is nothing to stretch *to*).
                            props["__textInRowPostLayout"] = "true"
                            props["alignSelf"] = "stretch"
                        } else if (parentComp == "Column" || parentComp == "Card") {
                            // Inside a vertical container, stretch the text so the Flexbox
                            // engine's Loop A pre-fill provides a width constraint via
                            // node.getLayoutDimension(crossAxis) — this is critical when
                            // parentMaxWidth is undefined (Row → flex Column chain).
                            //
                            // NOTE: For parent Column with align=center/end, the end-of-
                            // function logic keeps this stretch but adds a
                            // __textAlignPostLayout hint. The applier uses a post-layout
                            // callback to set maxWidth and remove stretch, enabling
                            // alignItems to position the text correctly on re-layout.
                            props["alignSelf"] = "stretch"
                        }
                    }
                }
            }
            "Video" -> {
                // Per guide: Video is a leaf, spans full width, carries 8dp margin
                props["alignSelf"] = "stretch"
                props["height"] = theme.shape("video_height")
            }
            "AudioPlayer" -> {
                // Per guide: AudioPlayer is a leaf, spans full width, carries 8dp margin.
                // Height accommodates the native transport bar (play/pause + scrubber + time).
                props["alignSelf"] = "stretch"
                props["height"] = theme.shape("audio_height")
            }
            "TextField" -> {
                // Per guide: TextField is a visually outlined container, carries 8dp margin
                props["alignSelf"] = "stretch"
                // Extract binding path for two-way binding support
                props[when (componentType) {
                    "TextField" -> "__textFieldBindingPath"
                    "CheckBox" -> "__checkBoxBindingPath"
                    "Slider" -> "__sliderBindingPath"
                    else -> "__dateTimeBindingPath"
                }] = null
                val valueSpec = compMap["value"]
                if (valueSpec is Map<*, *>) {
                    val path = readPathKey(valueSpec)
                    if (path != null) {
                        props["__textFieldBindingPath"] = path.removePrefix("/")
                    }
                } else if (compMap["validationRegexp"] != null && id != null) {
                    // validationRegexp requires a binding path to trigger re-validation
                    // on text change. Create an internal binding path if none exists.
                    val internalPath = "__vr_$id"
                    props["__textFieldBindingPath"] = internalPath
                    // Initialize the internal data model entry
                    planInitialValue(internalPath, valueSpec?.toString() ?: "")
                }
            }
            "CheckBox" -> {
                // Per A2UI protocol: CheckBox is a leaf interactive component
                // CheckBoxView requires explicit width and height (checked in didInit())
                // Extract binding path for two-way binding support
                props[when (componentType) {
                    "TextField" -> "__textFieldBindingPath"
                    "CheckBox" -> "__checkBoxBindingPath"
                    "Slider" -> "__sliderBindingPath"
                    else -> "__dateTimeBindingPath"
                }] = null
                val valueSpec = compMap["value"]
                if (valueSpec is Map<*, *>) {
                    val path = readPathKey(valueSpec)
                    if (path != null) {
                        props["__checkBoxBindingPath"] = path.removePrefix("/")
                    }
                }
            }
            "ChoicePicker" -> {
                // Per guide: ChoicePicker is a visually outlined container, carries 8dp margin
                val displayStyle = compMap["displayStyle"] as? String ?: "checkbox"
                // Fill the available width so the container has a defined main-axis size.
                props["alignSelf"] = "stretch"

                if (displayStyle == "checkbox") {
                    // Checkbox display: vertical list of rows, each row has icon + label
                    props["flexDirection"] = "column"
                    props["alignItems"] = "stretch"
                } else {
                    // Chips display (default): wrapping Row of pill-shaped chips
                    props["flexDirection"] = "row"
                    props["flexWrap"] = "wrap"
                    // Use flex-start (not center) on the cross axis. With flexWrap the row's
                    // cross size (height) is content-driven/undefined while lines are laid out,
                    // and the center calculation depends on that height; it mis-positions the
                    // wrapped lines so they overlap. flex-start stacks the lines cleanly.
                    props["alignItems"] = "flex-start"
                    props["alignContent"] = "flex-start"
                }

                // Extract binding path for two-way binding, or direct initial selection
                val valueSpec = compMap["value"]
                if (valueSpec is Map<*, *>) {
                    val path = readPathKey(valueSpec)
                    if (path != null) {
                        props["__choicePickerBindingPath"] = path.removePrefix("/")
                    }
                } else if (valueSpec is List<*>) {
                    // Direct array value: pass as initial selection
                    props["__choicePickerDirectValue"] = valueSpec
                } else if (valueSpec is String) {
                    props["__choicePickerDirectValue"] = listOf(valueSpec)
                }

                // Store options, variant, displayStyle, filterable for chip/checkbox generation
                val options = compMap["options"] as? List<*>
                val variant = compMap["variant"] as? String ?: "mutuallyExclusive"
                props["__choicePickerOptions"] = options
                props["__choicePickerVariant"] = variant
                props["__choicePickerDisplayStyle"] = displayStyle
                props["__choicePickerFilterable"] = compMap["filterable"] == true
                // Top-level `label` is rendered as a persistent Text ABOVE the options
                // (resolved + rendered during expansion in buildComponentTree).
                applyChoiceProperties(compMap, props, id)
            }
            "Slider" -> {
                // Per guide: Slider is a leaf component, carries 8dp margin
                // Per A2UI protocol: Slider should span full width of parent (like Video/AudioPlayer)
                // No explicit width - alignSelf=stretch handles it in Column context.
                // The a2ui [A2UISliderView] wrapper observes its own laid-out size via
                // layoutFrameDidChanged and only mounts the inner kuikly SliderView once the
                // real width/height are known, so no bootstrap width is needed here.
                props["alignSelf"] = "stretch"
                props["height"] = theme.shape("slider_height")
                // Set default progressColor to theme primary color (overridable by explicit prop)
                if (!compMap.containsKey("progressColor")) {
                    props["progressColor"] = primaryColor
                }
                // Extract binding path for two-way binding support
                props[when (componentType) {
                    "TextField" -> "__textFieldBindingPath"
                    "CheckBox" -> "__checkBoxBindingPath"
                    "Slider" -> "__sliderBindingPath"
                    else -> "__dateTimeBindingPath"
                }] = null
                val valueSpec = compMap["value"]
                if (valueSpec is Map<*, *>) {
                    val path = readPathKey(valueSpec)
                    if (path != null) {
                        props["__sliderBindingPath"] = path.removePrefix("/")
                    }
                }
                // Note: A2UIValue.PathBinding is handled via resolveValue in the generic prop loop
                // Pass min/max directly for normalization
                props["max"] = resolveValue(compMap["max"], id)
                props["min"] = resolveValue(compMap["min"], id)
                props["steps"] = resolveValue(compMap["steps"], id)
            }
            "DateTimeInput" -> {
                // Per guide: DateTimeInput is a visually outlined container, carries 8dp margin
                // DateTimeInputView is a VirtualView that handles its own rendering
                props["alignSelf"] = "stretch"
                // Pass enableDate/enableTime/label to the view
                compMap["enableDate"]?.let { props["enableDate"] = it }
                compMap["enableTime"]?.let { props["enableTime"] = it }
                compMap["label"]?.let { props["label"] = it }
                // Pass min/max constraints to the view
                props["min"] = resolveValue(compMap["min"], id)
                props["max"] = resolveValue(compMap["max"], id)
                // Extract binding path for two-way binding support
                props[when (componentType) {
                    "TextField" -> "__textFieldBindingPath"
                    "CheckBox" -> "__checkBoxBindingPath"
                    "Slider" -> "__sliderBindingPath"
                    else -> "__dateTimeBindingPath"
                }] = null
                val valueSpec = compMap["value"]
                if (valueSpec is Map<*, *>) {
                    val path = readPathKey(valueSpec)
                    if (path != null) {
                        props["__dateTimeBindingPath"] = path.removePrefix("/")
                    }
                }
            }
            "Tabs" -> {
                // Tabs: invisible container with tab headers
                props["flexDirection"] = "column"
                // Renderer layout fills parent width and measures content height.
                props["alignSelf"] = "stretch"
            }
            "Modal" -> {
                // Modal: acts as a trigger entry point
                props["flexDirection"] = "column"
            }
        }

        applyThemeDefaults(componentType, props, compMap, id)

        // Process component-specific properties
            val skipKeys = bindingSkipKeys()
        for ((key, value) in compMap) {
            if (key in skipKeys) continue

            // Kuikly `styles` extension:
            // expand the styles map into individual whitelisted Kuikly props.
            // Placed after semantic defaults (applyDefaultLayoutProps and the
            // per-component blocks above) so that user-specified styles win.
            if (key == "styles" && value is Map<*, *>) {
                for ((sk, sv) in expandThemeStyles(componentType, value, id)) {
                    props[sk] = sv
                }
                clearThemeDefaultsIfGradient(props, value, compMap)
                continue
            }

            val mapped = if (nativeCustom) key to value else A2UIComponentMapper.mapProp(componentType, key, value)
            if (mapped != null) {
                val (propKey, propValue) = mapped
                if (propKey == "__variant") continue
                if (propKey.isNotEmpty()) {
                    val resolved = if (nativeCustom) resolveCustomProperty(propValue, id)
                        else resolveThemeProperty(propKey, propValue, id)
                    // For Icon component with data-bound name (PathBinding),
                    // map the resolved name to unicode char.
                    // Static icon names are already mapped by mapIconProp (wrapped in Literal).
                    if (!nativeCustom && componentType == "Icon" && propKey == "text" && propValue is A2UIValue.PathBinding && resolved is String && resolved.isNotEmpty()) {
                        props[propKey] = A2UIComponentMapper.resolveIconNameToChar(resolved)
                    } else {
                        props[propKey] = if (!nativeCustom && propKey == "text") resolved?.toString().orEmpty() else resolved
                    }
                }
            }
        }

        // Store original definition for re-evaluation on data model updates
        if (id != null) {
            planDefinition(id, compMap)
        }

        // Extract and store action definition, set touchEnable for clickable components
        val action = compMap["action"]
        if (action != null && id != null) {
            val tag = idToTag[id]
            if (tag != null) {
                // Store the raw action object; path references inside the action's
                // context (e.g. {"data": {"path": "/formData"}}) are resolved against
                // the live data model at dispatch time in getActionForTag().
                planAction(tag, action)
                props["touchEnable"] = 1
            }
        }

        // Register and evaluate checks for this component
        val checks = readChecksKey(compMap)
        if (checks != null && id != null) {
            registerChecks(id, checks)
            // PR-5: ValidationResult -> String? for downstream prop storage.
            val errorMessage = evaluateChecksForComponent(id).errorMessage
            if (componentType == "Button") {
                // Button: disabled when any check fails. We make the disabled state
                // effective on every render path: (1) tagToActionDisabled guards the
                // dispatch, (2) touchEnable=0 makes the native view truly inert (no
                // tap/ripple), (3) opacity dims it. The message is stashed so
                // buildComponentTree can render an inline hint below the button.
                val disabled = errorMessage != null
                idToTag[id]?.let { planDisabled(it, disabled) }
                props["opacity"] = buttonOpacity(compMap, disabled, id)
                props["__disabled"] = disabled
                props["touchEnable"] = if (disabled) 0 else 1
                props["__checkError"] = errorMessage
            } else {
                // TextField/CheckBox: store error for wrapper error text component
                // (handled by buildComponentTree which creates a separate error text view)
                props["__checkError"] = errorMessage
                // Set border color based on check result
                if (errorMessage != null) {
                    props["border"] = themeBorder("function_red")
                }
            }
        }

        // Handle validationRegexp for TextField (legacy validation, converted to checks)
        val validationRegexp = compMap["validationRegexp"] as? String
        if (validationRegexp != null && id != null && componentType == "TextField" && checks == null) {
            // Determine the binding path for the regex check's value reference
            val valueSpec = compMap["value"]
            val bindingPath = if (valueSpec is Map<*, *>) {
                (readPathKey(valueSpec) ?: "/__vr_$id")
            } else {
                "/__vr_$id"
            }
            // Convert validationRegexp to an equivalent regex check
            val syntheticChecks = listOf(
                mapOf(
                    "condition" to mapOf(
                        "call" to "regex",
                        "args" to mapOf(
                            "value" to mapOf("path" to bindingPath),
                            "pattern" to validationRegexp
                        ),
                        "returnType" to "boolean"
                    ),
                    "message" to "Input does not match the required format"
                )
            )
            registerChecks(id, syntheticChecks)
            // PR-5: ValidationResult -> String? for downstream prop storage.
            val errorMessage = evaluateChecksForComponent(id).errorMessage
            // TextField: store error for wrapper error text component
            props["__checkError"] = errorMessage
            // Set border color based on check result
            if (errorMessage != null) {
                props["border"] = themeBorder("function_red")
            }
        }

        // Handle "weight" property (flex-grow in Row/Column children)
        val weight = compMap["weight"]
        if (weight != null) {
            props["flex"] = weight
        }

        // Parent-align-aware alignSelf override.
        //
        // Many leaf/container branches above set `alignSelf=stretch` so the child fills
        // the parent's cross axis (needed for Text re-measure/wrap, Image banner width,
        // Divider full-width, TextField/Slider/etc. full-width look).
        //
        // However, A2UI's Row/Column `align` (start/center/end) is expressed on the
        // parent as `alignItems`, and in Flexbox a child's `alignSelf` OVERRIDES the
        // parent's `alignItems`. So an unconditional `alignSelf=stretch` on the child
        // silently defeats `align:center/end/start` — every case renders as a stretched
        // block anchored at the cross-axis start, regardless of the parent's align.
        //
        // Fix: when the parent has an explicit non-stretch `align`, DROP the child's
        // `alignSelf=stretch` so the parent's `alignItems` can position the child's box
        // by its content size on the cross axis. The `stretch` semantics are preserved
        // when the parent's align is absent or explicitly "stretch" (the protocol
        // default), which is where the wrap/full-cross-axis behaviors matter.
        //
        // Cross-axis mapping (Yoga):
        //  - Parent Column (main=vertical)  → cross axis is horizontal → `width`  is the explicit cross-axis size
        //  - Parent Row    (main=horizontal) → cross axis is vertical   → `height` is the explicit cross-axis size
        //
        // Text handling asymmetry:
        //  - In a Column parent with center/end align, Text needs first-pass stretch so
        //    it can wrap correctly (parentMaxWidth is often undefined), then a
        //    post-layout correction (`__textAlignPostLayout`) fixes horizontal alignment.
        //  - In a Row parent, cross-axis alignment (vertical) is handled directly by
        //    Yoga's alignItems on a content-sized cross axis. No post-layout hint
        //    is needed; simply keep stretch (Row Text alignSelf=stretch is compatible
        //    with alignItems=center because Text height is content-driven).
        if (id != null) {
            val parentId = childToParentCache[id]
            val parentDef = if (parentId != null) idToOriginalDef[parentId] else null
            val parentComp = parentDef?.get("component") as? String
            if (parentComp == "Column" || parentComp == "Row") {
                val parentAlign = parentDef["align"] as? String
                if (parentAlign == "start" || parentAlign == "center" || parentAlign == "end") {
                    // Explicit cross-axis size key differs by parent orientation.
                    val explicitCrossSizeKey = if (parentComp == "Column") "width" else "height"
                    val removeStretch = when {
                        // Text is special-cased FIRST: even though a Text may carry an
                        // explicit width (unusual but legal), the Column-parent case
                        // needs the post-layout hint. Handling Text here avoids the
                        // explicit-size branch below stealing this case.
                        componentType == "Text" -> {
                            // Only Column parent needs post-layout correction for horizontal
                            // alignment. In a Row parent, Text keeps stretch and Yoga's
                            // alignItems handles vertical positioning cleanly.
                            if (parentComp == "Column" &&
                                (parentAlign == "center" || parentAlign == "end")
                            ) {
                                props["__textAlignPostLayout"] = parentAlign
                            }
                            false  // keep stretch
                        }
                        // Explicit cross-axis size present → user pinned the cross-axis
                        // dimension, stretch is redundant and would defeat alignItems.
                        // This branch INTENTIONALLY precedes the Row/Column container
                        // branch below so that decorative Row/Column nodes with explicit
                        // cross-axis size (e.g. an 8×8 dot Column, a fixed-height Row
                        // badge) get their stretch removed and the parent's alignItems
                        // can position them.
                        componentType == "TextField" || componentType == "DateTimeInput" ->
                            inputRemovesDefaultStretch(componentType, compMap, parentComp)
                        props.containsKey(explicitCrossSizeKey) -> true
                        // Row/Column containers WITHOUT explicit cross-axis size are
                        // content-driven nested layouts and need stretch for internal
                        // re-measure / child stretch propagation.
                        componentType == "Row" || componentType == "Column" -> false
                        // Button/Icon are content-sized on both axes; safe to remove.
                        componentType == "Button" || componentType == "Icon" -> true
                        // Slider/Image/Video/etc. depend on stretch for their main-axis
                        // width in Column context. In Row context this branch rarely
                        // fires (those components aren't typical Row siblings), but
                        // keeping stretch is the conservative default either way.
                        else -> false
                    }
                    if (removeStretch && props["alignSelf"] == "stretch") {
                        props.remove("alignSelf")
                    }
                }
            }
        }

        // PR-9: resolve `@accessibility` sub-map and expose its fields as
        // __accessibility* props for the Applier to forward to native.
        // No-op when the component has no accessibility metadata.
        injectAccessibilityProps(compMap, props)

        finalizeThemeProps(props)
        return props
    }

    /**
     * Resolve a component's `label` (DynamicString) into a display string.
     * Supports literal strings and data-binding maps ({"path": "/key"}).
     */
internal fun A2UIComponentProjection.resolveLabelString(labelSpec: Any?, componentId: String? = null): String {
        return when (labelSpec) {
            null -> ""
            is String -> labelSpec
            is Map<*, *> -> resolveValue(A2UIComponentMapper.resolveTextValue(labelSpec), componentId)?.toString() ?: ""
            else -> labelSpec.toString()
        }
    }
internal fun A2UIComponentProjection.computeScopedProperties(
        componentType: String,
        compMap: Map<String, Any?>,
        instanceId: String,
        itemData: Map<String, Any?>,
        scopePath: String
    ): Map<String, Any?> {
        val props = mutableMapOf<String, Any?>()
        val nativeCustom = resolveComponentCatalogId(compMap)?.let {
            com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry.usesNativeCustomView(it, componentType)
        } == true
        val id = compMap["id"] as? String
        resolveComponentCatalogId(compMap)?.let {
            com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(it, componentType)
        }?.defaultProps?.let(props::putAll)

        // Apply component-specific default layout props (same as buildProps)
        applyDefaultLayoutProps(componentType, props, instanceId)
        applyThemeDefaults(componentType, props, compMap, instanceId)
        if (componentType == "Icon") props["a2uiSvgPath"] = null

        // Process component-specific properties with scope-aware resolution
            val skipKeys = bindingSkipKeys()
        for ((key, value) in compMap) {
            if (key in skipKeys) continue

            // Kuikly `styles` extension: expand per-scope so binding values inside
            // styles (e.g. {"color": {"path": "textColor"}}) resolve against itemData.
            // We walk the original styles map (`value`) directly, filter via the
            // catalog whitelist, and hand each raw sub-value to resolveValueWithScope
            // so both absolute `/…` paths and relative item-scoped paths work.
            if (key == "styles" && value is Map<*, *>) {
                for ((sk, sv) in expandThemeStyles(componentType, value, instanceId, itemData)) {
                    props[sk] = sv
                }
                clearThemeDefaultsIfGradient(props, value, compMap)
                continue
            }

            val mapped = if (nativeCustom) key to value else A2UIComponentMapper.mapProp(componentType, key, value)
            if (mapped != null) {
                val (propKey, propValue) = mapped
                if (propKey == "__variant") continue
                if (propKey.isNotEmpty()) {
                    // For data bindings, resolve using the ORIGINAL value (before mapProp processing)
                    // because mapProp's resolveTextValue may have extracted the path string,
                    // losing the Map structure needed for scope-aware resolution.
                    val sourceValue = when {
                        componentType == "Icon" && propKey == "a2uiSvgPath" -> (value as? Map<*, *>)?.get("svgPath")
                        componentType == "Icon" && (value as? Map<*, *>)?.containsKey("svgPath") == true && !supportsA2UIWebHostProperties -> propValue
                        else -> value
                    }
                    val resolved = if (nativeCustom) resolveCustomProperty(value, instanceId, itemData, scopePath)
                        else resolveThemeProperty(propKey, sourceValue, instanceId, itemData)
                    // For Icon component, map resolved name to unicode char
                    if (!nativeCustom && componentType == "Icon" && propKey == "text" && resolved is String && resolved.isNotEmpty()) {
                        props[propKey] = A2UIComponentMapper.resolveIconNameToChar(resolved)
                    } else {
                        props[propKey] = if (!nativeCustom && propKey == "text") resolved?.toString().orEmpty() else resolved
                    }
                }
            }
        }

        val bindingMarker = when (componentType) {
            "TextField" -> "__textFieldBindingPath"
            "CheckBox" -> "__checkBoxBindingPath"
            "Slider" -> "__sliderBindingPath"
            "DateTimeInput" -> "__dateTimeBindingPath"
            else -> null
        }
        if (bindingMarker != null) {
            val valueSpec = compMap["value"]
            val bindingPath = (valueSpec as? Map<*, *>)?.let(::readPathKey)
            props[bindingMarker] = bindingPath?.let { A2UIDataPath.resolveScopedPath(it, scopePath).removePrefix("/") }
        }
        if (componentType == "Slider" || componentType == "DateTimeInput") {
            props["min"] = resolveValueWithScope(compMap["min"], itemData, instanceId)
            props["max"] = resolveValueWithScope(compMap["max"], itemData, instanceId)
        }
        if (componentType == "Slider") props["steps"] = resolveValueWithScope(compMap["steps"], itemData, instanceId)
        if (componentType == "ChoicePicker") applyChoiceProperties(compMap, props, instanceId)
        if (componentType == "Tabs") {
            props["flexDirection"] = "column"
            props["alignSelf"] = "stretch"
            (compMap["tabs"] as? List<*>)?.forEach { raw ->
                (raw as? Map<*, *>)?.get("title")?.let { resolveLabelString(it, instanceId) }
            }
        }

        // Handle action
        val action = compMap["action"]
        if (action != null) {
            val tag = idToTag[instanceId]
            if (tag != null) {
                // Store the raw action object; path references inside the action's
                // context (e.g. {"data": {"path": "/formData"}}) are resolved against
                // the live data model at dispatch time in getActionForTag().
                planAction(tag, action)
                props["touchEnable"] = 1
            }
        }

        // Handle weight
        val weight = compMap["weight"]
        if (weight != null) {
            props["flex"] = weight
        }

        // Parent-align-aware alignSelf override (template path). See the matching block
        // in buildProps for the rationale and cross-axis mapping. Handles both Column
        // (cross=width) and Row (cross=height) parents symmetrically.
        val parentIdForAlign = getOriginalParentId(instanceId)
        val parentDefForAlign = if (parentIdForAlign != null) idToOriginalDef[parentIdForAlign] else null
        val parentCompForAlign = parentDefForAlign?.get("component") as? String
        if (parentCompForAlign == "Column" || parentCompForAlign == "Row") {
            val parentAlign = parentDefForAlign["align"] as? String
            if (parentAlign == "start" || parentAlign == "center" || parentAlign == "end") {
                val originalId = getOriginalComponentId(instanceId)
                val originalComp = originalId?.let { idToOriginalDef[it]?.get("component") as? String }
                val explicitCrossSizeKey = if (parentCompForAlign == "Column") "width" else "height"
                val removeStretch = when {
                    // Text special-cased first (see buildProps for rationale).
                    originalComp == "Text" -> {
                        if (parentCompForAlign == "Column" &&
                            (parentAlign == "center" || parentAlign == "end")
                        ) {
                            props["__textAlignPostLayout"] = parentAlign
                        }
                        false  // keep stretch
                    }
                    // Explicit cross-axis size wins over Row/Column container heuristic
                    // (see buildProps for the decorative-Row/Column rationale).
                    originalComp == "TextField" || originalComp == "DateTimeInput" ->
                        inputRemovesDefaultStretch(originalComp, compMap, parentCompForAlign)
                    props.containsKey(explicitCrossSizeKey) -> true
                    originalComp == "Row" || originalComp == "Column" -> false
                    originalComp == "Button" || originalComp == "Icon" -> true
                    else -> false
                }
                if (removeStretch && props["alignSelf"] == "stretch") {
                    props.remove("alignSelf")
                }
            }
        }

        finalizeThemeProps(props)
        return props
    }
internal fun A2UIComponentProjection.applyDefaultLayoutProps(componentType: String, props: MutableMap<String, Any?>, instanceId: String) {
        when (componentType) {
            "Row" -> {
                props["flexDirection"] = "row"
                props["alignSelf"] = "stretch"
                // Mirror buildProps: auto-wrap overflowing children onto new lines.
                props["flexWrap"] = "wrap"
                props["alignContent"] = "flex-start"
            }
            "Column" -> {
                props["flexDirection"] = "column"
                props["alignSelf"] = "stretch"
                // Per catalog: default align is \"stretch\" — explicit for template path too.
                // The subsequent mapProp loop in buildPropsWithScope will overwrite this if
                // the original definition declares `align`.
                val originalId = getOriginalComponentId(instanceId)
                val originalHasAlign = idToOriginalDef[originalId]?.containsKey("align") == true
                if (!originalHasAlign) {
                    props["alignItems"] = "stretch"
                }                // When Column is inside a Row, flex to fill remaining space
                val parentIsRow = isParentRow(instanceId)
                if (parentIsRow) {
                    props["flex"] = 1
                }
            }
            "Icon" -> {
                // Mirror buildProps("Icon"): leaf component, 24dp width, 8dp margin.
                // The image-vs-text branch is a global routing decision that never changes
                // once the host app has finished registering icons, so we consult the same
                // helper the initial-create path uses — no per-instance state needed.
                if (A2UIComponentMapper.isIconRenderedAsImage()) {
                    props["height"] = theme.shape("icon_size")
                    props["resizeMode"] = "contain"
                } else {
                    props["fontSize"] = theme.shape("icon_glyph_size")
                    props["textAlign"] = "center"
                }
            }
            "Text" -> {
                // Mirror buildProps: apply body-variant defaults when the source JSON
                // did not specify a variant, so template-instantiated Text nodes match
                // the A2UI catalog spec (variant="body" is the documented default).
                val originalId = getOriginalComponentId(instanceId)

                // Check if parent is a Button
                val parentComp = getParentComponentType(instanceId)
                if (parentComp == "Button") {
                    val parentId = childToParentCache[instanceId] ?: getOriginalParentId(instanceId)
                    if (parentId != null) {
                        val buttonVariant = getParentButtonVariant(parentId)
                        if (buttonVariant == "primary") {
                            props["color"] = buttonTitleColor(buttonVariant)
                        }
                    }
                    props["margin"] = 0
                } else if (parentComp == "Row") {
                    // Mirror buildProps: Text in Row needs post-layout maxWidth fix.
                    // See adapter line ~2536 for why alignSelf=stretch is pre-set
                    // alongside __textInRowPostLayout (needed as a shape-change
                    // trigger so the applier's STRETCH → AUTO flip forces the
                    // RichTextView to re-measure with the new maxWidth).
                    props["__textInRowPostLayout"] = "true"
                    props["alignSelf"] = "stretch"
                } else if (parentComp == "Column" || parentComp == "Card") {
                    // Mirror buildProps: stretch text so the engine's Loop A pre-fill
                    // provides a width constraint via node.getLayoutDimension(crossAxis).
                    // For parent Column with align=center/end, the end-of-function logic
                    // adds __textAlignPostLayout hint; the applier fixes alignment post-layout.
                    props["alignSelf"] = "stretch"
                }
            }
            "Image" -> {
                // Look up variant from original component definition
                val originalId = getOriginalComponentId(instanceId)
                val originalDef = idToOriginalDef[originalId]
                val variant = originalDef?.get("variant") as? String ?: "mediumFeature"
                val parentIsRow = isParentRow(instanceId)

                when (variant) {
                    "icon" -> {
                                props["height"] = theme.shape("icon_size")
                        props["margin"] = 0
                    }
                    "avatar" -> {
                        props["width"] = theme.shape("image_avatar_size")
                        props["height"] = theme.shape("image_avatar_size")
                        props["borderRadius"] = theme.shape("image_avatar_corner_radius").toString()
                    }
                    "smallFeature" -> {
                        if (parentIsRow) {
                            // In a Row, keep the legacy fixed 100×100 slot.
                            props["width"] = theme.shape("image_row_size")
                            props["height"] = theme.shape("image_row_size")
                        } else {
                            // Mirror buildProps("Image", smallFeature, non-Row):
                            // 1dp seed placeholder (not 0 — 0 bounds suppresses image
                            // decoding, loadResolution would never fire). Applier grows
                            // into a 100×100dp box via __featureAutoSizeMax(Width|Height)Dp.
                            props["width"] = 1
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_small_max_width")
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_small_max_height")
                        }
                    }
                    "mediumFeature" -> {
                        if (parentIsRow) {
                            props["width"] = theme.shape("image_row_size")
                            props["height"] = theme.shape("image_row_size")
                        } else {
                            // Mirror buildProps("Image", mediumFeature, non-Row):
                            // 1dp-height placeholder (not 0 — 0 bounds suppresses image
                            // decoding, loadResolution would never fire); A2UIApplier
                            // refines via loadResolution (see __featureAutoSizeMax*Dp).
                            // 1dp avoids the "big placeholder → smaller real image"
                            // layout collapse.
                            props["alignSelf"] = "stretch"
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_medium_max_width")
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_medium_max_height")
                        }
                    }
                    "largeFeature" -> {
                        if (parentIsRow) {
                            props["width"] = theme.shape("image_large_row_size")
                            props["height"] = theme.shape("image_large_row_size")
                        } else {
                            // Mirror buildProps("Image", largeFeature, non-Row):
                            // no width cap (image renders at intrinsic width, leading-
                            // aligned), max height 400dp. 1dp-height placeholder (not 0 —
                            // 0 bounds suppresses image decoding) avoids the
                            // "placeholder 400dp → real ~210dp" collapse.
                            props["alignSelf"] = "stretch"
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_large_max_height")
                        }
                    }
                    "header" -> {
                        // Banner style: 100% width (respecting margins), max height 200dp,
                        // cover. 1dp-height placeholder (not 0 — 0 bounds suppresses
                        // image decoding); applier grows height via the header-specific
                        // loadResolution path (keeps alignSelf=stretch).
                        props["alignSelf"] = "stretch"
                        props["height"] = 1
                        props["resizeMode"] = "cover"
                        props["__featureAutoSizeHeader"] = true
                        props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_header_max_height")
                    }
                    else -> {
                        if (parentIsRow) {
                            props["width"] = theme.shape("image_row_size")
                            props["height"] = theme.shape("image_row_size")
                        } else {
                            // Same as mediumFeature (default variant).
                            props["alignSelf"] = "stretch"
                            props["height"] = 1
                            props["resizeMode"] = "cover"
                            props["__featureAutoSizeMaxWidthDp"] = theme.shape("image_medium_max_width")
                            props["__featureAutoSizeMaxHeightDp"] = theme.shape("image_medium_max_height")
                        }
                    }
                }
            }
            "Divider" -> {
                // Mirror buildProps("Divider"): vertical divider uses an explicit height
                // fallback (40dp) rather than alignSelf=stretch, because Kuikly's flex
                // engine cannot stretch a NaN cross-axis dim when the parent Row's height
                // is content-driven. The applier layer will resize this divider to match
                // the parent Row's actual height after layout via the marker prop.
                val originalId = getOriginalComponentId(instanceId)
                val axis = idToOriginalDef[originalId]?.get("axis") as? String ?: "horizontal"
                props["backgroundColor"] = theme.color("divider_default")
                if (axis == "horizontal") {
                    props["height"] = theme.shape("divider_thickness")
                    props["alignSelf"] = "stretch"
                    props["marginTop"] = theme.shape("divider_margin")
                    props["marginBottom"] = theme.shape("divider_margin")
                } else {
                    props["width"] = theme.shape("divider_thickness")
                    props["height"] = theme.shape("divider_vertical_fallback_height")
                    props["marginLeft"] = theme.shape("divider_margin")
                    props["marginRight"] = theme.shape("divider_margin")
                    props["__verticalDividerFollowParent"] = true
                }
            }
            "CheckBox" -> {
                // Mirror buildProps("CheckBox"): Kuikly's CheckBoxView.didInit() throws a
                // fatal RuntimeException when width/height are unset, so template instances
                // need the same fixed 24x24 size as directly declared CheckBoxes.

            }
            "Slider" -> {
                // Mirror buildProps("Slider"): the A2UISliderView wrapper needs a height
                // (and alignSelf=stretch for full-width) to lay out correctly before it
                // mounts the inner kuikly SliderView.
                props["alignSelf"] = "stretch"
                props["height"] = theme.shape("slider_height")
                props["progressColor"] = primaryColor
            }
        }
    }
