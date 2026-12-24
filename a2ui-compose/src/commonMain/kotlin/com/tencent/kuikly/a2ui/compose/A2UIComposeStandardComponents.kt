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
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.ui.Alignment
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
import com.tencent.kuikly.compose.ui.text.input.KeyboardType
import com.tencent.kuikly.compose.ui.text.input.PasswordVisualTransformation
import com.tencent.kuikly.compose.ui.text.input.VisualTransformation
import com.tencent.kuikly.compose.ui.text.input.TextFieldValue
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp

internal object A2UIComposeStandardComponents {
    private val editorKey = A2UIComposeStateKey<TextFieldValue>()
    val names = setOf("Text", "Row", "Column", "Card", "Button", "Divider", "Image", "TextField", "CheckBox", "Slider", "List") + A2UIComposeExtendedComponents.names

    @Composable
    fun Render(scope: A2UIComposeComponentScope) {
        val props = scope.properties
        val theme = scope.theme
        val editable = scope.node.component in setOf("TextField", "CheckBox", "Slider")
        val enabled = scope.interactionEnabled(editable || scope.node.validation.valid)
        when (scope.node.component) {
            "Text" -> ComposeText(scope)
            "Column", "Card" -> ComposeLinear(scope, horizontal = false)
            "Row" -> ComposeLinear(scope, horizontal = true)
            "Button" -> ComposeButton(scope, enabled)
            "Divider" -> if (props["axis"] == "vertical") com.tencent.kuikly.compose.material3.VerticalDivider(scope.modifier, thickness = theme.shape("divider_thickness").dp, color = color("divider_default", theme))
                else HorizontalDivider(scope.modifier, thickness = theme.shape("divider_thickness").dp, color = color("divider_default", theme))
            "Image" -> androidx.compose.runtime.key(scope.node.handle, props["url"]) {
                Image(
                    painter = rememberAsyncImagePainter(props["url"] as? String),
                    contentDescription = props["description"] as? String, modifier = scope.modifier,
                    contentScale = when (props["fit"]) { "cover" -> ContentScale.Crop; "fill" -> ContentScale.FillBounds; else -> ContentScale.Fit },
                )
            }
            "TextField" -> Input(scope, enabled)
            "CheckBox" -> Row(scope.modifier, verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = props["value"] == true, enabled = enabled, onCheckedChange = { scope.writeProperty("value", it); scope.dispatchAction() },
                    colors = com.tencent.kuikly.compose.material3.CheckboxDefaults.colors(checkedColor = color("brand_primary", theme), uncheckedColor = color("checkbox_off", theme), checkmarkColor = color("button_primary_title", theme)))
                (props["label"] as? String)?.let { FieldLabel(it, scope) }
            }
            "Slider" -> {
                val min = number(props["min"]) ?: 0f
                val max = (number(props["max"]) ?: 100f).coerceAtLeast(min)
                Column(scope.modifier) {
                    (props["label"] as? String)?.let { Text(it) }
                    Slider(value = (number(props["value"]) ?: min).coerceIn(min, max), onValueChange = { scope.writeProperty("value", it) },
                        onValueChangeFinished = { scope.dispatchAction() }, enabled = enabled && max > min,
                        valueRange = min..max, steps = ((number(props["steps"])?.toInt() ?: 0) - 1).coerceAtLeast(0),
                        colors = com.tencent.kuikly.compose.material3.SliderDefaults.colors(thumbColor = color("brand_primary", theme),
                            activeTrackColor = color("brand_primary", theme), inactiveTrackColor = color("input_border", theme)))
                }
            }
            "List" -> ComposeList(scope)
            in A2UIComposeExtendedComponents.names -> A2UIComposeExtendedComponents.Render(scope)
            else -> error("Unsupported standard Compose component '${scope.node.component}'")
        }
    }

    @Composable
    private fun Input(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val props = scope.properties
        val text = props["value"] as? String ?: ""
        val editor = scope.retainedEditor(editorKey, initial = text)
        val value = if (editor.value.text == text) editor.value else editor.value.copy(text = text, composition = null)
        androidx.compose.runtime.SideEffect { if (editor.value != value) editor.value = value }
        Column(scope.modifier) {
            (props["label"] as? String)?.let { FieldLabel(it, scope) }
            TextField(
                value = value, colors = fieldColors(scope),
                textStyle = com.tencent.kuikly.compose.ui.text.TextStyle(color = color("text_primary", scope.theme),
                    fontFamily = fontFamily(scope.theme.typography("input")["fontFamily"], LocalA2UIFontResolver.current)),
                onValueChange = { next -> editor.value = next; scope.writeProperty("value", next.text) },
                modifier = Modifier.fillMaxWidth(), enabled = enabled, readOnly = "value" !in scope.node.writableTokens,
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
    private val tabKey = A2UIComposeStateKey<A2UIComposeControlValues.TabIdentity?>()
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
        val enabled = scope.interactionEnabled()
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
        val query = scope.retainedEditor(queryKey, initial = "")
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
        val draft = scope.retainedEditor(dateKey, current, current)
        val attempted = scope.retainedState(attemptedKey, current) { false }
        val date = props["enableDate"] == true
        val time = props["enableTime"] == true
        val accepted = A2UIComposeDateTimeValues.accept(draft.value.text, date, time,
            props["min"] as? String ?: "", props["max"] as? String ?: "")
        Column(scope.modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (props["label"] as? String)?.let { Text(it) }
            TextField(draft.value, { draft.value = it; attempted.value = false }, modifier = Modifier.fillMaxWidth(), colors = fieldColors(scope),
                enabled = enabled && (date || time), readOnly = "value" !in scope.node.writableTokens, isError = !scope.node.validation.valid || attempted.value && accepted == null,
                placeholder = { Text(when { date && time -> "YYYY-MM-DDTHH:mm"; date -> "YYYY-MM-DD"; time -> "HH:mm"; else -> "Date and time selection disabled" }) })
            Button(onClick = {
                attempted.value = true
                if (accepted != null && scope.writeProperty("value", accepted) != null) scope.dispatchAction()
            }, enabled = enabled && (date || time) && "value" in scope.node.writableTokens) { Text("Apply") }
            if (attempted.value && accepted == null) Text("Invalid or out-of-range ISO date/time", color = color("function_red", scope.theme))
            Errors(scope)
        }
    }

    @Composable
    private fun Tabs(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val tabs = A2UIComposeControlValues.tabs(scope.properties["tabs"])
        val selected = scope.retainedState(tabKey) { tabs.firstOrNull()?.identity }
        val index = A2UIComposeControlValues.selectedTabIndex(tabs, selected.value)
        androidx.compose.runtime.SideEffect { selected.value = tabs.getOrNull(index)?.identity }
        BoxWithConstraints(scope.modifier, propagateMinConstraints = true) {
            val bounded = constraints.hasBoundedHeight
            Column {
                if (tabs.isNotEmpty()) {
                    ScrollableTabRow(selectedTabIndex = index, containerColor = color("tabs_track", scope.theme)) {
                        tabs.forEachIndexed { position, tab ->
                            Tab(selected = position == index, onClick = { selected.value = tab.identity; scope.dispatchAction() },
                                enabled = enabled, selectedContentColor = color("tabs_selected_title", scope.theme),
                                unselectedContentColor = color("tabs_unselected_title", scope.theme), text = { Text(tab.title) })
                        }
                    }
                    com.tencent.kuikly.compose.foundation.layout.Box(if (bounded) Modifier.weight(1f) else Modifier) { scope.Slot(tabs[index].child) }
                }
            }
        }
    }

    @Composable
    private fun Modal(scope: A2UIComposeComponentScope, enabled: Boolean) {
        val trigger = scope.properties["trigger"] as? String ?: return
        val content = scope.properties["content"] as? String ?: return
        val open = remember(scope.node.handle, trigger, content) { mutableStateOf(false) }
        scope.ObserveActivation(trigger) { if (enabled) open.value = true }
        com.tencent.kuikly.compose.foundation.layout.Box(scope.modifier) { if (scope.hasChild(trigger)) scope.Slot(trigger) }
        if (open.value && enabled) com.tencent.kuikly.compose.ui.window.Dialog(onDismissRequest = { open.value = false }) {
            androidx.compose.runtime.CompositionLocalProvider(LocalA2UITheme provides scope.theme) {
                Column(Modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    data class TabIdentity(val title: String, val child: String, val occurrence: Int)
    data class TabItem(val title: String, val child: String, val occurrence: Int = 0) {
        val identity get() = TabIdentity(title, child, occurrence)
    }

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

    fun tabs(raw: Any?): List<TabItem> {
        val occurrences = mutableMapOf<Pair<String, String>, Int>()
        return (raw as? List<*>).orEmpty().mapNotNull {
            val tab = it as? Map<*, *> ?: return@mapNotNull null
            val child = (tab["child"] as? String)?.takeIf { id -> id.isNotBlank() } ?: return@mapNotNull null
            val title = tab["title"] as? String ?: ""
            val key = title to child
            val occurrence = occurrences[key] ?: 0
            occurrences[key] = occurrence + 1
            TabItem(title, child, occurrence)
        }
    }

    fun selectedIndex(tabs: List<TabItem>, selected: String?): Int = tabs.indexOfFirst { it.child == selected }.coerceAtLeast(0)
    fun selectedTabIndex(tabs: List<TabItem>, selected: TabIdentity?): Int = tabs.indexOfFirst { it.identity == selected }.coerceAtLeast(0)
}

internal object A2UIComposeDateTimeValues {
    fun parse(raw: String) = com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.parse(raw)
    fun normalize(raw: String, date: Boolean, time: Boolean) =
        com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.normalize(raw, date, time)
    fun accept(raw: String, date: Boolean, time: Boolean, min: String, max: String) =
        com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.pickerValue(raw, date, time, min, max)
}
