package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.Box
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.semantics.Role
import com.tencent.kuikly.compose.ui.draw.alpha
import com.tencent.kuikly.compose.material3.TextFieldDefaults
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

internal fun buttonTokens(variant: Any?): Pair<String, String> = when (variant) {
    "primary" -> "button_primary" to "button_primary_title"
    "borderless" -> "transparent" to "button_borderless_title"
    else -> "button_gray" to "button_gray_title"
}

internal fun composeButtonStyles(properties: Map<String, Any?>, theme: A2UIThemeResolver): Map<String, Any?> {
    val variant = properties["variant"] ?: "default"
    val explicit = A2UIComponentSpecs.styles("Button", properties)
    val allPadding = number(explicit["padding"])
    return mapOf("backgroundColor" to buttonTokens(variant).first,
        "borderRadius" to theme.shape("button_corner_radius"),
        "borderWidth" to if (variant == "default") theme.shape("button_border_width") else 0f,
        "borderColor" to "button_gray_border",
        "paddingLeft" to (allPadding ?: theme.shape("button_padding_horizontal")),
        "paddingRight" to (allPadding ?: theme.shape("button_padding_horizontal")),
        "paddingTop" to (allPadding ?: theme.shape("button_padding_vertical")),
        "paddingBottom" to (allPadding ?: theme.shape("button_padding_vertical"))) + explicit
}

@Composable
internal fun ComposeButton(scope: A2UIComposeComponentScope, enabled: Boolean) {
    val theme = scope.theme
    val tokens = buttonTokens(scope.properties["variant"])
    val title = tokens.second
    val defaults = mapOf("color" to title, "fontSize" to theme.shape("button_title_size"),
        "fontWeight" to theme.shape("button_title_weight"), "lineHeight" to theme.shape("button_title_line_height"))
    Box(scope.modifier.alpha(if (enabled) 1f else theme.shape("button_disabled_opacity"))
        .clickable(enabled = enabled, role = Role.Button) { scope.dispatchAction() }, contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalA2UITextDefaults provides defaults) { scope.Children() }
    }
}

@Composable
internal fun fieldColors(scope: A2UIComposeComponentScope) = TextFieldDefaults.colors(
    focusedTextColor = color("text_primary", scope.theme), unfocusedTextColor = color("text_primary", scope.theme),
    focusedContainerColor = color("input_bg", scope.theme), unfocusedContainerColor = color("input_bg", scope.theme),
    focusedIndicatorColor = color("input_border_focus", scope.theme), unfocusedIndicatorColor = color("input_border", scope.theme),
    cursorColor = color("input_border_focus", scope.theme), errorIndicatorColor = color("function_red", scope.theme),
    focusedPlaceholderColor = color("text_tertiary", scope.theme), unfocusedPlaceholderColor = color("text_tertiary", scope.theme))

@Composable
internal fun FieldLabel(text: String, scope: A2UIComposeComponentScope) {
    val style = scope.theme.typography("field_label")
    Text(text, color = color(style["color"] as? String ?: "text_primary", scope.theme),
        fontSize = (number(style["fontSize"]) ?: 14f).sp, fontWeight = fontWeight(style["fontWeight"]),
        fontFamily = fontFamily(style["fontFamily"], LocalA2UIFontResolver.current))
}
