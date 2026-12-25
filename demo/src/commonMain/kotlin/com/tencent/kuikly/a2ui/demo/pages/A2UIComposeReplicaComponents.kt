package com.tencent.kuikly.a2ui.demo.pages

import androidx.compose.runtime.*
import com.tencent.kuikly.a2ui.compose.A2UIComposeComponentScope
import com.tencent.kuikly.a2ui.compose.A2UIComposeRegistry
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.clickable
import com.tencent.kuikly.compose.foundation.layout.*
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.shape.RoundedCornerShape
import com.tencent.kuikly.compose.foundation.text.BasicTextField
import com.tencent.kuikly.compose.material3.Checkbox
import com.tencent.kuikly.compose.material3.Switch
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.ui.Alignment
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.draw.clip
import com.tencent.kuikly.compose.ui.graphics.Color
import com.tencent.kuikly.compose.ui.text.TextStyle
import com.tencent.kuikly.compose.ui.text.font.FontFamily
import com.tencent.kuikly.compose.ui.text.font.FontWeight
import com.tencent.kuikly.compose.ui.unit.dp
import com.tencent.kuikly.compose.ui.unit.sp
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray

internal val composeReplicaWritableProperties = mapOf("name" to "string", "count" to "number", "enabled" to "boolean", "labels" to "stringList", "payload" to "json")

fun installComposeReplicaComponents(builder: A2UIComposeRegistry.Builder) {
    builder.register(A2UICustomDSLDemo.CATALOG_ID, A2UICustomDSLDemo.COMPONENT, composeReplicaWritableProperties) { ComposeCustomDslEditor(it) }
    builder.register("demo_custom_catalog_v1_0.json", "MyA2UIView", composeReplicaWritableProperties - "name" + ("text" to "string")) { ComposeCustomView(it) }
}

internal fun composeReplicaJson(value: Any?): String = when (value) {
    null -> "null"
    is String -> JSONArray().put(value).toString().let { it.substring(1, it.length - 1) }
    is Boolean, is Number -> value.toString()
    is Map<*, *> -> value.entries.joinToString(",", "{", "}") { composeReplicaJson(it.key.toString()) + ":" + composeReplicaJson(it.value) }
    is List<*> -> value.joinToString(",", "[", "]") { composeReplicaJson(it) }
    else -> composeReplicaJson(value.toString())
}

private fun editable(scope: A2UIComposeComponentScope): Boolean = scope.properties["mode"] != "mirror" && scope.properties["disabled"] != true &&
    scope.properties["readOnly"] != true && scope.properties["hidden"] != true && scope.properties["touchEnable"] !in listOf(false, 0, "0")

@Composable
private fun Caption(text: String, size: Int = 12, modifier: Modifier = Modifier) {
    Text(text, modifier, color = Color(0xFF334155), fontSize = size.sp, maxLines = 8)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun EditorInput(value: String, hint: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    BasicTextField(value, onValueChange = onChange, enabled = enabled, singleLine = true, modifier = modifier,
        textStyle = TextStyle(color = Color(0xFF111827), fontSize = 14.sp), decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(hint, color = Color(0xFF94A3B8), fontSize = 14.sp)
                inner()
            }
        })
}

@Composable
private fun DslButtonRow(buttons: List<Pair<String, () -> Unit>>, enabled: Boolean) {
    Row(Modifier.fillMaxWidth().height(34.dp)) {
        buttons.forEach { (label, handler) ->
            Box(Modifier.weight(1f).fillMaxHeight().padding(end = 5.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFF4F46E5))
                .clickable(enabled = enabled, onClick = handler), contentAlignment = Alignment.Center) {
                Text(label, color = Color.White, fontSize = 11.sp)
            }
        }
    }
    Spacer(Modifier.height(5.dp))
}

@Composable
private fun ComposeCustomDslEditor(scope: A2UIComposeComponentScope) {
    val props = scope.properties
    val enabled = editable(scope)
    var recorded by remember(scope.node.handle) { mutableStateOf<((String, Any?) -> Unit)?>(null) }
    var status by remember(scope.node.handle) { mutableStateOf("用户事件调用 writer；applyExtensionProps 仅渲染模型，不反向写入。") }
    fun write(key: String, value: Any?) { if (enabled) scope.writeProperty(key, value) }
    fun number() = (props["count"] as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: 0.0
    val labels = (props["labels"] as? List<*>)?.filterIsInstance<String>().orEmpty()
    Column(scope.modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFEEF2FF)).padding(12.dp)) {
        Caption(props["title"]?.toString() ?: "DSL 自定义组件", 15)
        Caption("模型预览：" + composeReplicaJson(props.filterKeys { it in setOf("name", "namePreview", "count", "enabled", "labels", "payload") }))
        if (props["mode"] != "mirror") {
            EditorInput(props["name"] as? String ?: "", "name · String", enabled && "name" in scope.node.writableTokens,
                Modifier.fillMaxWidth().height(40.dp)) { write("name", it) }
            Spacer(Modifier.height(6.dp))
            DslButtonRow(listOf("count −" to { write("count", number() - 1) }, "count +" to { write("count", number() + 1) },
                "enabled 切换" to { write("enabled", props["enabled"] != true) }), enabled)
            DslButtonRow(listOf("Kotlin" to { write("labels", if ("Kotlin" in labels) labels - "Kotlin" else labels + "Kotlin") },
                "A2UI" to { write("labels", if ("A2UI" in labels) labels - "A2UI" else labels + "A2UI") },
                "清空 labels" to { write("labels", emptyList<String>()) }), enabled)
            DslButtonRow(listOf("JSON 对象" to { write("payload", mapOf("name" to props["name"], "items" to listOf(number(), true, mapOf("nested" to false)))) },
                "JSON 数组" to { write("payload", listOf("DSL", number(), false, mapOf("ok" to true))) }, "JSON null" to { write("payload", null) }), enabled)
            DslButtonRow(listOf("记录 writer" to {
                recorded = { key, value -> scope.writeProperty(key, value); Unit }
                status = "已记录当前 writer；切换 @path 后再重放"
            }, "重放旧 writer" to { recorded?.invoke("count", 99); status = "尝试旧 writer 写 count=99；以模型回调为准" },
                "提交 action" to { if (scope.node.action == null) status = "当前 definition 无 action" else scope.dispatchAction() }), enabled)
            Caption(status, 10)
        }
    }
}

@Composable
private fun ComposeCustomView(scope: A2UIComposeComponentScope) {
    val props = scope.properties
    val mode = props["mode"] as? String ?: "display"
    val enabled = editable(scope)
    val rawColor = ((props["styles"] as? Map<*, *>)?.get("color") ?: "#333333").toString()
    val colorValue = if (rawColor.startsWith('#')) rawColor else scope.theme.color(rawColor)
    val textColor = Color(colorValue.removePrefix("#").toLong(16).let { if (colorValue.length == 7) it or 0xFF000000 else it })
    var countDraft by remember(scope.node.handle, props["count"], scope.node.writableTokens["count"]) { mutableStateOf(props["count"]?.toString().orEmpty()) }
    var payloadDraft by remember(scope.node.handle, props["payload"], scope.node.writableTokens["payload"]) { mutableStateOf(composeReplicaJson(props["payload"])) }
    var countWriter by remember(scope.node.handle) { mutableStateOf<((Any?) -> Unit)?>(null) }
    var payloadWriter by remember(scope.node.handle) { mutableStateOf<((Any?) -> Unit)?>(null) }
    var feedback by remember(scope.node.handle) { mutableStateOf("只将用户操作写回模型；模型预览等待同步。") }
    fun write(key: String, value: Any?) { if (enabled) scope.writeProperty(key, value) }
    if (mode == "display") {
        Box(scope.modifier.fillMaxWidth().heightIn(min = 44.dp).background(Color(0xFFE8F5E9)), contentAlignment = Alignment.Center) {
            Text(props["text"]?.toString().orEmpty(), color = textColor, fontSize = 16.sp)
        }
        return
    }
    val height = ((props["height"] as? Number)?.toInt() ?: if (mode == "editor") 480 else 160).coerceAtLeast(1)
    LazyColumn(scope.modifier.height(height.dp).background(Color(0xFFE8F5E9))) { item {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp)) {
        Text(props["title"]?.toString() ?: "A2UI 1.0", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color(0xFF334155), modifier = Modifier.padding(top = 5.dp, bottom = 3.dp))
        Caption("同源模型 · 多类型双向绑定", 11)
        Text(composeReplicaJson(props.filterKeys { it in setOf("text", "count", "enabled", "labels", "payload") }),
            Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFEEF2FF)).padding(horizontal = 10.dp, vertical = 8.dp),
            fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = Color(0xFF334155))
        Spacer(Modifier.height(6.dp))
        Caption(props["textPreview"]?.toString().orEmpty())
        if (mode == "editor") {
            Caption("text · String")
            EditorInput(props["text"] as? String ?: "", "输入 text", enabled && "text" in scope.node.writableTokens,
                Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF1F5F9)).padding(horizontal = 10.dp, vertical = 8.dp)) { write("text", it) }
            Caption("count · Number")
            EditorInput(countDraft, "有限数字，留空清除", enabled && "count" in scope.node.writableTokens,
                Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF1F5F9)).padding(horizontal = 10.dp, vertical = 8.dp)) {
                countDraft = it; countWriter = { value -> scope.writeProperty("count", value); Unit }
            }
            Row(Modifier.fillMaxWidth()) {
                listOf("−" to { write("count", ((props["count"] as? Number)?.toDouble() ?: 0.0) - 1) },
                    "+" to { write("count", ((props["count"] as? Number)?.toDouble() ?: 0.0) + 1) }, "应用数字" to {
                        val value = countDraft.toDoubleOrNull()?.takeIf { it.isFinite() }
                        if (countDraft.isBlank() || value != null) countWriter?.invoke(value) else feedback = "请输入有限数字。"
                    }).forEach { (label, action) -> ComposeReplicaButton(label, Modifier.weight(1f), height = 44, fontSize = 12, color = Color(0xFF4F46E5)) { if (enabled) action() } }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("enabled · Boolean", color = Color(0xFF334155))
                Switch(props["enabled"] == true, onCheckedChange = { write("enabled", it) }, enabled = enabled)
            }
            Caption("labels · StringList（可多选）")
            Row(Modifier.fillMaxWidth()) {
                val labels = (props["labels"] as? List<*>)?.filterIsInstance<String>().orEmpty()
                for (label in listOf("Kotlin", "Native", "A2UI")) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(label in labels, onCheckedChange = { write("labels", if (it) labels + label else labels - label) }, enabled = enabled)
                    Text(label, fontSize = 12.sp, color = Color(0xFF334155))
                }
            }
            Caption("payload · JSON（编辑后点击应用）")
            BasicTextField(payloadDraft, onValueChange = { value ->
                payloadDraft = value; payloadWriter = { result -> scope.writeProperty("payload", result); Unit }; feedback = "JSON 草稿未提交；点击“应用 JSON”写回。"
            }, enabled = enabled && "payload" in scope.node.writableTokens,
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF1F5F9)).padding(horizontal = 10.dp, vertical = 8.dp),
                textStyle = TextStyle(fontSize = 14.sp, color = Color(0xFF0F172A), fontFamily = FontFamily.Monospace))
            ComposeReplicaButton("应用 JSON", height = 44, fontSize = 12, color = Color(0xFF4F46E5)) {
                if (enabled) try { payloadWriter?.invoke(SimpleJsonParser.parse(payloadDraft)); feedback = "JSON 已提交。" } catch (_: Exception) { feedback = "JSON 格式无效。" }
            }
            Caption(feedback, 11)
        }
    }
    } }
}
