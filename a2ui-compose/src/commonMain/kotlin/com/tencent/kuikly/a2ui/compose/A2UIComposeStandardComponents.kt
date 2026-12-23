package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.compose.coil3.rememberAsyncImagePainter
import com.tencent.kuikly.compose.foundation.Image
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.material3.Button
import com.tencent.kuikly.compose.material3.ButtonDefaults
import com.tencent.kuikly.compose.material3.Checkbox
import com.tencent.kuikly.compose.material3.HorizontalDivider
import com.tencent.kuikly.compose.material3.Slider
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.material3.TextField
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.layout.ContentScale
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.text.input.TextFieldValue
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

internal object A2UIComposeStandardComponents {
    val names = setOf("Text", "Row", "Column", "Card", "Button", "Divider", "Image", "TextField", "CheckBox", "Slider", "List")

    @Composable
    fun Render(scope: A2UIComposeComponentScope) {
        val props = scope.properties
        val theme = scope.theme
        val editable = scope.node.component in setOf("TextField", "CheckBox", "Slider")
        val enabled = A2UIComponentSpecs.enabled(props, editable || scope.node.validation.valid)
        when (scope.node.component) {
            "Text" -> {
                val style = A2UIComponentSpecs.textStyle(props, theme)
                Text(
                    text = props["text"]?.toString().orEmpty(), modifier = scope.modifier,
                    color = color(style["color"] as String, theme),
                    fontSize = (number(style["fontSize"]) ?: 16f).sp,
                    lineHeight = (number(style["lineHeight"]) ?: 26f).sp,
                    fontWeight = FontWeight((style["fontWeight"]?.toString()?.toIntOrNull() ?: 400).coerceIn(1, 1000)),
                    letterSpacing = (number(style["letterSpacing"]) ?: 0f).sp,
                    maxLines = (number(style["numberOfLines"])?.toInt() ?: Int.MAX_VALUE).coerceAtLeast(1),
                )
            }
            "Column", "Card" -> Column(scope.modifier, verticalArrangement = Arrangement.spacedBy((number(props["gap"]) ?: 0f).dp)) { scope.Children() }
            "Row" -> Row(scope.modifier, horizontalArrangement = Arrangement.spacedBy((number(props["gap"]) ?: 0f).dp)) { scope.Children() }
            "Button" -> Button(
                onClick = { scope.dispatchAction() }, modifier = scope.modifier, enabled = enabled,
                shape = RoundedCornerShape(theme.shape("button_corner_radius").dp),
                colors = ButtonDefaults.buttonColors(containerColor = color("button_primary", theme), contentColor = color("button_primary_title", theme)),
                contentPadding = PaddingValues(horizontal = theme.shape("button_padding_horizontal").dp, vertical = theme.shape("button_padding_vertical").dp),
            ) { scope.Children() }
            "Divider" -> HorizontalDivider(scope.modifier, color = color("divider_default", theme))
            "Image" -> Image(
                painter = rememberAsyncImagePainter(props["url"] as? String),
                contentDescription = props["description"] as? String, modifier = scope.modifier,
                contentScale = when (props["fit"]) { "cover" -> ContentScale.Crop; "fill" -> ContentScale.FillBounds; else -> ContentScale.Fit },
            )
            "TextField" -> Input(scope, enabled)
            "CheckBox" -> Row(scope.modifier) {
                Checkbox(checked = props["value"] == true, enabled = enabled, onCheckedChange = { scope.writeProperty("value", it); scope.dispatchAction() })
                (props["label"] as? String)?.let { Text(it) }
            }
            "Slider" -> {
                val min = number(props["min"]) ?: 0f
                val max = (number(props["max"]) ?: 100f).coerceAtLeast(min)
                Column(scope.modifier) {
                    (props["label"] as? String)?.let { Text(it) }
                    Slider(value = (number(props["value"]) ?: min).coerceIn(min, max), onValueChange = { scope.writeProperty("value", it) },
                        onValueChangeFinished = { scope.dispatchAction() }, enabled = enabled && max > min,
                        valueRange = min..max, steps = ((number(props["steps"])?.toInt() ?: 0) - 1).coerceAtLeast(0))
                }
            }
            "List" -> BoxWithConstraints(scope.modifier) {
                if (constraints.hasBoundedHeight) {
                    LazyColumn {
                        items(scope.node.children.size, key = { index -> scope.node.children[index] }) { index -> scope.ChildAt(index) }
                    }
                } else Column { scope.Children() }
            }
            else -> error("Unsupported standard Compose component '${scope.node.component}'")
        }
    }

    @Composable
    private fun Input(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val props = scope.properties
        val text = props["value"] as? String ?: ""
        val editor = androidx.compose.runtime.remember(scope.node.handle) { androidx.compose.runtime.mutableStateOf(TextFieldValue(text)) }
        val value = if (editor.value.text == text) editor.value else editor.value.copy(text = text)
        Column(scope.modifier) {
            (props["label"] as? String)?.let { Text(it) }
            TextField(
                value = value,
                onValueChange = { next -> editor.value = next; scope.writeProperty("value", next.text) },
                modifier = Modifier.fillMaxWidth(), enabled = enabled,
                placeholder = { Text(props["placeholder"] as? String ?: "") },
                isError = !scope.node.validation.valid,
            )
            scope.node.validation.messages.forEach { Text(it, color = color("function_red", scope.theme)) }
        }
    }
}
