package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.tencent.kuikly.compose.foundation.BorderStroke
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Button
import com.tencent.kuikly.compose.material3.ButtonDefaults
import com.tencent.kuikly.compose.material3.TextFieldDefaults
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

internal fun buttonTokens(variant: Any?): Pair<String, String> = when (variant) {
    "primary" -> "button_primary" to "button_primary_title"
    "borderless" -> "transparent" to "button_borderless_title"
    else -> "button_gray" to "button_gray_title"
}

@Composable
internal fun ComposeButton(scope: A2UIComposeComponentScope, enabled: Boolean) {
    val theme = scope.theme
    val tokens = buttonTokens(scope.properties["variant"])
    val title = tokens.second
    val defaults = mapOf("color" to title, "fontSize" to theme.shape("button_title_size"),
        "fontWeight" to theme.shape("button_title_weight"), "lineHeight" to theme.shape("button_title_line_height"))
    Button(onClick = { scope.dispatchAction() }, modifier = scope.modifier, enabled = enabled,
        shape = RoundedCornerShape(theme.shape("button_corner_radius").dp),
        border = if (scope.properties["variant"] == null || scope.properties["variant"] == "default")
            BorderStroke(theme.shape("button_border_width").dp, color("button_gray_border", theme)) else null,
        colors = ButtonDefaults.buttonColors(containerColor = color(tokens.first, theme), contentColor = color(title, theme),
            disabledContainerColor = color(tokens.first, theme).copy(alpha = theme.shape("button_disabled_opacity")),
            disabledContentColor = color(title, theme).copy(alpha = theme.shape("button_disabled_opacity"))),
        contentPadding = PaddingValues(horizontal = theme.shape("button_padding_horizontal").dp, vertical = theme.shape("button_padding_vertical").dp)) {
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
