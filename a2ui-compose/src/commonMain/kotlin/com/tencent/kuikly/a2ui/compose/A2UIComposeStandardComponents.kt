package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.tencent.kuikly.a2ui.adapter.A2UIComponentMapper
import com.tencent.kuikly.a2ui.adapter.A2UIIconRegistry
import com.tencent.kuikly.a2ui.components.A2UIComponentSpecs
import com.tencent.kuikly.compose.material3.ScrollableTabRow
import com.tencent.kuikly.compose.material3.Tab
import com.tencent.kuikly.compose.coil3.rememberAsyncImagePainter
import com.tencent.kuikly.compose.foundation.Image
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.lazy.LazyRow
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.text.style.TextAlign
import com.tencent.kuikly.compose.ui.text.style.TextOverflow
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
import com.tencent.kuikly.compose.foundation.text.KeyboardOptions
import com.tencent.kuikly.compose.ui.text.font.FontFamily
import com.tencent.kuikly.compose.ui.text.font.FontStyle
import com.tencent.kuikly.compose.ui.text.style.TextDecoration
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.text.input.PasswordVisualTransformation
import com.tencent.kuikly.compose.ui.text.input.VisualTransformation
import com.tencent.kuikly.compose.ui.text.input.TextFieldValue
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

internal object A2UIComposeStandardComponents {
    private val editorKey = A2UIComposeStateKey<TextFieldValue>()
    private val horizontalScrollKey = A2UIComposeStateKey<A2UIComposeScrollPosition>()
    private val verticalScrollKey = A2UIComposeStateKey<A2UIComposeScrollPosition>()
    val names = setOf("Text", "Row", "Column", "Card", "Button", "Divider", "Image", "TextField", "CheckBox", "Slider", "List") + A2UIComposeExtendedComponents.names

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
                    fontFamily = when (style["fontFamily"]?.toString()?.lowercase()) {
                        "serif" -> FontFamily.Serif
                        "sans-serif", "sansserif" -> FontFamily.SansSerif
                        "monospace" -> FontFamily.Monospace
                        else -> FontFamily.Default
                    },
                    fontStyle = if (style["fontStyle"] == "italic") FontStyle.Italic else FontStyle.Normal,
                    textDecoration = when (style["textDecoration"]) {
                        "underline" -> TextDecoration.Underline
                        "line-through", "strikethrough" -> TextDecoration.LineThrough
                        else -> TextDecoration.None
                    },
                    maxLines = (number(style["numberOfLines"])?.toInt() ?: Int.MAX_VALUE).coerceAtLeast(1),
                    overflow = TextOverflow.Ellipsis,
                    textAlign = when (style["textAlign"]) { "center" -> TextAlign.Center; "end", "right" -> TextAlign.End; else -> TextAlign.Start },
                )
            }
            "Column", "Card" -> Column(scope.modifier,
                verticalArrangement = when (props["justify"]) { "center" -> Arrangement.Center; "end" -> Arrangement.Bottom; "spaceBetween" -> Arrangement.SpaceBetween; "spaceAround" -> Arrangement.SpaceAround; "spaceEvenly" -> Arrangement.SpaceEvenly; else -> Arrangement.spacedBy((number(props["gap"]) ?: 0f).dp) },
                horizontalAlignment = when (props["align"]) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }) {
                scope.node.children.indices.forEach { index ->
                    val child = scope.childProperties(index)
                    val styles = A2UIComponentSpecs.styles("Column", child)
                    val weight = number(child["weight"]) ?: number(styles["flex"]) ?: 0f
                    scope.ChildAt(index, if (weight > 0) Modifier.weight(weight) else if (props["align"] == "stretch") Modifier.fillMaxWidth() else Modifier)
                }
            }
            "Row" -> Row(scope.modifier,
                horizontalArrangement = when (props["justify"]) { "center" -> Arrangement.Center; "end" -> Arrangement.End; "spaceBetween" -> Arrangement.SpaceBetween; "spaceAround" -> Arrangement.SpaceAround; "spaceEvenly" -> Arrangement.SpaceEvenly; else -> Arrangement.spacedBy((number(props["gap"]) ?: 0f).dp) },
                verticalAlignment = when (props["align"]) { "center" -> Alignment.CenterVertically; "end" -> Alignment.Bottom; else -> Alignment.Top }) {
                scope.node.children.indices.forEach { index ->
                    val child = scope.childProperties(index)
                    val weight = number(child["weight"]) ?: number(A2UIComponentSpecs.styles("Row", child)["flex"]) ?: 0f
                    scope.ChildAt(index, if (weight > 0) Modifier.weight(weight) else Modifier)
                }
            }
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
                val gap = (number(props["gap"]) ?: 0f).dp
                if (props["direction"] == "horizontal") {
                    if (constraints.hasBoundedWidth) LazyRow(state = scope.rememberScrollState(horizontalScrollKey, scope.node.children), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        items(scope.node.children.size, key = { index -> scope.node.children[index] }) { index -> scope.ChildAt(index) }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(gap)) { scope.Children() }
                } else if (constraints.hasBoundedHeight) {
                    LazyColumn(state = scope.rememberScrollState(verticalScrollKey, scope.node.children), verticalArrangement = Arrangement.spacedBy(gap)) {
                        items(scope.node.children.size, key = { index -> scope.node.children[index] }) { index -> scope.ChildAt(index) }
                    }
                } else Column(verticalArrangement = Arrangement.spacedBy(gap)) { scope.Children() }
            }
            in A2UIComposeExtendedComponents.names -> A2UIComposeExtendedComponents.Render(scope)
            else -> error("Unsupported standard Compose component '${scope.node.component}'")
        }
    }

    @Composable
    private fun Input(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val props = scope.properties
        val text = props["value"] as? String ?: ""
        val editor = scope.retainedState(editorKey) { TextFieldValue(text) }
        val value = if (editor.value.text == text) editor.value else editor.value.copy(text = text, composition = null)
        androidx.compose.runtime.SideEffect { if (editor.value != value) editor.value = value }
        androidx.compose.runtime.DisposableEffect(scope.node.handle) {
            onDispose { editor.value = editor.value.copy(composition = null) }
        }
        Column(scope.modifier) {
            (props["label"] as? String)?.let { Text(it) }
            TextField(
                value = value,
                onValueChange = { next -> editor.value = next; scope.writeProperty("value", next.text) },
                modifier = Modifier.fillMaxWidth(), enabled = enabled,
                placeholder = { Text(props["placeholder"] as? String ?: "") },
                isError = !scope.node.validation.valid,
                singleLine = props["variant"] != "longText",
                keyboardOptions = KeyboardOptions(keyboardType = A2UIComposeInputMode.keyboardType(props["variant"])),
                visualTransformation = if (props["variant"] == "obscured") PasswordVisualTransformation() else VisualTransformation.None,
            )
            scope.node.validation.messages.forEach { Text(it, color = color("function_red", scope.theme)) }
        }
    }
}

internal object A2UIComposeInputMode {
    fun keyboardType(variant: Any?): KeyboardType = when (variant) {
        "number" -> KeyboardType.Number
        "email" -> KeyboardType.Email
        "phone" -> KeyboardType.Phone
        "obscured" -> KeyboardType.Password
        else -> KeyboardType.Text
    }
}

internal object A2UIComposeExtendedComponents {
    private val choiceKey = A2UIComposeStateKey<List<String>>()
    private val queryKey = A2UIComposeStateKey<TextFieldValue>()
    private val dateKey = A2UIComposeStateKey<TextFieldValue>()
    private val attemptedKey = A2UIComposeStateKey<Boolean>()
    private val tabKey = A2UIComposeStateKey<String?>()
    val names = setOf("Icon", "ChoicePicker", "DateTimeInput", "Tabs", "Modal")
    val unsupported = mapOf(
        "Video" to "Published Kuikly Compose has no video player API",
        "AudioPlayer" to "Published Kuikly Compose has no audio player API",
        "Icon.svgPath" to "Published Kuikly Compose has no SVG path parser",
        "DateTimeInput.nativePicker" to "ISO text editing is supported; no published native picker API",
    )

    fun writableProperties(component: String): Map<String, String> = when (component) {
        "ChoicePicker" -> mapOf("value" to "stringList")
        "DateTimeInput" -> mapOf("value" to "string")
        else -> emptyMap()
    }

    @Composable
    fun Render(scope: A2UIComposeComponentScope) {
        val enabled = A2UIComponentSpecs.enabled(scope.properties, true) &&
            scope.properties["touchEnable"] != false && (scope.properties["touchEnable"] as? Number)?.toDouble() != 0.0
        when (scope.node.component) {
            "Icon" -> Icon(scope)
            "ChoicePicker" -> Choice(scope, enabled)
            "DateTimeInput" -> DateTime(scope, enabled)
            "Tabs" -> Tabs(scope, enabled && scope.node.validation.valid)
            "Modal" -> Modal(scope, enabled && scope.node.validation.valid)
            else -> error("Unsupported extended Compose component '${scope.node.component}'")
        }
    }

    @Composable
    private fun Icon(scope: A2UIComposeComponentScope) {
        val name = scope.properties["name"]
        require(name !is Map<*, *> || !name.containsKey("svgPath")) {
            "Icon.svgPath is not supported by this Compose renderer; use a named icon or registered image"
        }
        val value = name as? String ?: ""
        if (A2UIIconRegistry.isEmpty()) {
            Text(A2UIComponentMapper.resolveIconNameToChar(value), modifier = scope.modifier,
                color = color("text_primary", scope.theme), fontSize = 24.sp)
        } else {
            val uri = A2UIIconRegistry.resolveIconUriOrFallback(value)
            if (uri.isEmpty()) Text("Unregistered icon: $value", modifier = scope.modifier)
            else Image(rememberAsyncImagePainter(uri), contentDescription = value, modifier = scope.modifier)
        }
    }

    @Composable
    private fun Choice(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val props = scope.properties
        val options = A2UIComposeControlValues.options(props["options"])
        val initial = (props["value"] as? List<*>)?.filterIsInstance<String>().orEmpty()
        val local = scope.retainedState(choiceKey, initial) { initial }
        val query = scope.retainedState(queryKey) { TextFieldValue("") }
        val bound = "value" in scope.node.writableTokens
        val selected = if (bound) initial else local.value
        val variant = props["variant"] as? String ?: "mutuallyExclusive"
        Column(scope.modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (props["label"] as? String)?.let { Text(it) }
            if (props["filterable"] == true) TextField(query.value, { query.value = it },
                modifier = Modifier.fillMaxWidth(), enabled = enabled, placeholder = { Text("Filter options") })
            A2UIComposeControlValues.filtered(options, if (props["filterable"] == true) query.value.text else "").forEach { option ->
                val change = {
                    val next = A2UIComposeControlValues.selection(selected, option.value, variant, options)
                    if (!bound) local.value = next
                    scope.writeProperty("value", next)
                    scope.dispatchAction()
                    Unit
                }
                if (props["displayStyle"] == "chips") Button(
                    onClick = change, enabled = enabled, shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = color(if (option.value in selected) "button_primary" else "input_bg", scope.theme),
                        contentColor = color(if (option.value in selected) "button_primary_title" else "text_primary", scope.theme)),
                ) { Text(option.label) }
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = option.value in selected, onCheckedChange = { change() }, enabled = enabled)
                    Text(option.label)
                }
            }
            Errors(scope)
        }
    }

    @Composable
    private fun DateTime(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val props = scope.properties
        val current = props["value"] as? String ?: ""
        val draft = scope.retainedState(dateKey, current) { TextFieldValue(current) }
        val attempted = scope.retainedState(attemptedKey, current) { false }
        val date = props["enableDate"] == true
        val time = props["enableTime"] == true
        val accepted = A2UIComposeDateTimeValues.accept(draft.value.text, date, time,
            props["min"] as? String ?: "", props["max"] as? String ?: "")
        Column(scope.modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (props["label"] as? String)?.let { Text(it) }
            TextField(draft.value, { draft.value = it; attempted.value = false }, modifier = Modifier.fillMaxWidth(),
                enabled = enabled && (date || time), isError = !scope.node.validation.valid || attempted.value && accepted == null,
                placeholder = { Text(when { date && time -> "YYYY-MM-DDTHH:mm"; date -> "YYYY-MM-DD"; time -> "HH:mm"; else -> "Date and time selection disabled" }) })
            Button(onClick = {
                attempted.value = true
                if (accepted != null) { scope.writeProperty("value", accepted); scope.dispatchAction() }
            }, enabled = enabled && (date || time)) { Text("Apply") }
            if (attempted.value && accepted == null) Text("Invalid or out-of-range ISO date/time", color = color("function_red", scope.theme))
            Errors(scope)
        }
    }

    @Composable
    private fun Tabs(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val tabs = A2UIComposeControlValues.tabs(scope.properties["tabs"])
        val selected = scope.retainedState(tabKey) { tabs.firstOrNull()?.child }
        val index = A2UIComposeControlValues.selectedIndex(tabs, selected.value)
        androidx.compose.runtime.SideEffect { selected.value = tabs.getOrNull(index)?.child }
        Column(scope.modifier) {
            if (tabs.isNotEmpty()) {
                ScrollableTabRow(selectedTabIndex = index) {
                    tabs.forEachIndexed { position, tab ->
                        Tab(selected = position == index, onClick = { selected.value = tab.child; scope.dispatchAction() },
                            enabled = enabled, text = { Text(tab.title) })
                    }
                }
                scope.Slot(tabs[index].child)
            }
        }
    }

    @Composable
    private fun Modal(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val trigger = scope.properties["trigger"] as? String ?: return
        val content = scope.properties["content"] as? String ?: return
        val open = remember(scope.node.handle, trigger, content) { mutableStateOf(false) }
        scope.ObserveActivation(trigger) { if (enabled) open.value = true }
        if (scope.hasChild(trigger)) scope.Slot(trigger)
        if (open.value && enabled) com.tencent.kuikly.compose.ui.window.Dialog(onDismissRequest = { open.value = false }) {
            androidx.compose.runtime.CompositionLocalProvider(LocalA2UITheme provides scope.theme) {
                Column(scope.modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { open.value = false }) { Text("Close") }
                    scope.Slot(content)
                }
            }
        }
        androidx.compose.runtime.SideEffect { if (!enabled) open.value = false }
    }

    @Composable
    private fun Errors(scope: A2UIComposeComponentScope) {
        scope.node.validation.messages.forEach { Text(it, color = color("function_red", scope.theme)) }
    }
}

internal object A2UIComposeControlValues {
    data class Option(val label: String, val value: String)
    data class TabItem(val title: String, val child: String)

    fun options(raw: Any?): List<Option> = (raw as? List<*>).orEmpty().mapNotNull {
        val option = it as? Map<*, *> ?: return@mapNotNull null
        val value = option["value"] as? String ?: return@mapNotNull null
        Option(option["label"] as? String ?: value, value)
    }.distinctBy { it.value }

    fun filtered(options: List<Option>, query: String): List<Option> = options.filter {
        it.label.contains(query.trim(), ignoreCase = true) || it.value.contains(query.trim(), ignoreCase = true)
    }

    fun selection(selected: List<String>, value: String, variant: String, options: List<Option>): List<String> {
        val allowed = options.map { it.value }.toSet()
        if (value !in allowed) return selected
        return com.tencent.kuikly.a2ui.components.A2UIChoiceValues.selection(selected, value, variant)
    }

    fun tabs(raw: Any?): List<TabItem> = (raw as? List<*>).orEmpty().mapNotNull {
        val tab = it as? Map<*, *> ?: return@mapNotNull null
        val child = (tab["child"] as? String)?.takeIf { id -> id.isNotBlank() } ?: return@mapNotNull null
        TabItem(tab["title"] as? String ?: "", child)
    }.distinctBy { it.child }

    fun selectedIndex(tabs: List<TabItem>, selected: String?): Int = tabs.indexOfFirst { it.child == selected }.coerceAtLeast(0)
}

internal object A2UIComposeDateTimeValues {
    fun parse(raw: String) = com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.parse(raw)
    fun normalize(raw: String, date: Boolean, time: Boolean) =
        com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.normalize(raw, date, time)
    fun accept(raw: String, date: Boolean, time: Boolean, min: String, max: String) =
        com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.pickerValue(raw, date, time, min, max)
}
