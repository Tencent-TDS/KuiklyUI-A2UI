/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.protocol.A2UIProtocolDefaults
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.protocol.ProtocolKeys

internal enum class A2UICommandKind { CREATE, DELETE, COMPONENTS, DATA, CALL_RENDERER, RENDERER_RESPONSE, CALL_AGENT, AGENT_RESPONSE }
internal data class A2UICommand(val kind: A2UICommandKind, val payload: Map<String, Any?>?)
internal data class A2UIDecodedEnvelope(val commands: List<A2UICommand>)

internal class A2UIProtocolDecoder(
    private val getCatalogId: () -> String? = { null },
    private val isCustomComponent: (String, String) -> Boolean = { id, type ->
        com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.lookup(id, type) != null
    },
    private val getSurfaceId: () -> String,
) {
    val protocolVersion = A2UIProtocolVersion.V1_0
    var strictV10 = A2UIProtocolDefaults.STRICT_V10_BY_DEFAULT
    private var expectedProtocolVersion: A2UIProtocolVersion? = null
    fun setExpectedProtocolVersion(version: A2UIProtocolVersion?) { expectedProtocolVersion = version }
    fun reset() { expectedProtocolVersion = null }
    internal fun readPathKey(map: Map<*, *>): String? {
        if (!map.containsKey("@path")) return null
        require(map.size == 1 && map["@path"] is String) { "DataBinding requires only a string @path" }
        return map["@path"] as String
    }

    internal fun readCallKey(map: Map<*, *>): String? = readMixinKey(map, "call")

    internal fun readAccessibilityKey(map: Map<*, *>): Map<String, Any?>? {
        @Suppress("UNCHECKED_CAST")
        return readMixinKeyRaw(map, "accessibility") as? Map<String, Any?>
    }

    internal fun readChecksKey(map: Map<*, *>): List<*>? =
        readMixinKeyRaw(map, "checks") as? List<*>

    internal fun readMixinKey(map: Map<*, *>, bareKey: String): String? =
        readMixinKeyRaw(map, bareKey) as? String

    internal fun readMixinKeyRaw(map: Map<*, *>, bareKey: String): Any? =
        map["@$bareKey"]

    internal fun bindingSkipKeys(extra: Set<String> = emptySet()): Set<String> =
        setOf("id", "component", "children", "child", "action", "tabs",
            "@accessibility", "@checks", "@catalogId", "@metadata") + extra

    /**
     * Apply the v1.0 `@@xxx` → `@xxx` key unescape rule to every nested
     * [Map] / [List] inside [value].
     *
     * Semantics:
     *   * On a [Map], each key is routed through [ProtocolKeys.unescapeAtKey]
     *     so that `"@@path"` is written to the Kuikly data model as the
     *     literal string `"@path"`.
     *   * Values are recursed into so nested dictionaries / arrays in
     *     user-authored JSON all get unescaped.
     *   * Non-collection values (primitives, strings) are returned as-is.
     *   * The input is NEVER mutated — a fresh Map/List is allocated
     *     when any key needs rewriting; otherwise the original is
     *     returned by reference.
     */
    internal fun unescapeAtKeysDeep(value: Any?): Any? {
        return when (value) {
            is Map<*, *> -> {
                var changed = false
                val out = LinkedHashMap<String, Any?>(value.size)
                for ((k, v) in value) {
                    val keyStr = k as? String ?: continue
                    val newKey = ProtocolKeys.unescapeAtKey(keyStr)
                    val newVal = unescapeAtKeysDeep(v)
                    if (newKey !== keyStr || newVal !== v) changed = true
                    out[newKey] = newVal
                }
                if (changed) out else {
                    @Suppress("UNCHECKED_CAST")
                    value as Map<String, Any?>
                }
            }
            is List<*> -> {
                var changed = false
                val out = ArrayList<Any?>(value.size)
                for (item in value) {
                    val v2 = unescapeAtKeysDeep(item)
                    if (v2 !== item) changed = true
                    out.add(v2)
                }
                if (changed) out else value
            }
            else -> value
        }
    }
    fun decode(rawMessage: Map<String, Any?>): A2UIDecodedEnvelope? {
        val detected = A2UIProtocolVersion.detectVersion(rawMessage)
        require(expectedProtocolVersion == null || expectedProtocolVersion == detected) {
            "A2UI envelope does not match the host protocol version"
        }
        return A2UIDecodedEnvelope(convertMessageV10(rawMessage))
    }

    private fun convertSurfaceCommands(raw: Map<String, Any?>): List<A2UICommand> {
        val commands = mutableListOf<A2UICommand>()
        for ((key, kind) in listOf(
            "createSurface" to A2UICommandKind.CREATE,
            "deleteSurface" to A2UICommandKind.DELETE,
            "updateComponents" to A2UICommandKind.COMPONENTS,
            "updateDataModel" to A2UICommandKind.DATA,
        )) {
            val payload = raw[key]
            if (payload is Map<*, *>) {
                @Suppress("UNCHECKED_CAST")
                commands += A2UICommand(kind, payload as Map<String, Any?>)
            }
        }
        return commands
    }

    private fun convertMessageV10(raw: Map<String, Any?>): List<A2UICommand> {
        val messageKeys = setOf("createSurface", "deleteSurface", "updateComponents", "updateDataModel",
            "callRendererFunction", "rendererFunctionResponse", "callAgentFunction", "agentFunctionResponse")
        require(raw.keys.count { it in messageKeys } == 1 && raw.keys.all { it == "version" || it in messageKeys }) {
            "A2UI envelope must contain exactly one supported message"
        }
        require((raw["createSurface"] as? Map<*, *>)?.containsKey("theme") != true) {
            "createSurface.theme is not supported; use the host theme API"
        }
        validateProtocolPositions(raw)
        if (strictV10) {
            val offendingKey = findUnknownAtKey(raw)
            if (offendingKey != null) {
                println("[A2UI] error: v1.0 strict: envelope contains unknown " +
                    "reserved key '$offendingKey'. Reject envelope. " +
                    "(Use '@@${offendingKey.removePrefix("@")}' if you " +
                    "meant a literal '$offendingKey' map key.)")
                return emptyList()
            }
            val create = raw["createSurface"] as? Map<*, *>
            if (create != null) {
                val components = create["components"]
                if (components != null && components !is List<*>) {
                    println("[A2UI] error: v1.0 strict: createSurface.components " +
                        "must be a List; got ${components::class.simpleName}. Reject envelope.")
                    return emptyList()
                }
                val data = create["dataModel"]
                if (data != null && data !is Map<*, *>) {
                    println("[A2UI] error: v1.0 strict: createSurface.dataModel " +
                        "must be a Map at the root; got ${data::class.simpleName}. Reject envelope.")
                    return emptyList()
                }
            }
        }
        val commands = mutableListOf<A2UICommand>()
        for ((key, kind) in listOf(
            "callRendererFunction" to A2UICommandKind.CALL_RENDERER,
            "rendererFunctionResponse" to A2UICommandKind.RENDERER_RESPONSE,
            "callAgentFunction" to A2UICommandKind.CALL_AGENT,
            "agentFunctionResponse" to A2UICommandKind.AGENT_RESPONSE,
        )) {
            raw[key]?.let {
                @Suppress("UNCHECKED_CAST")
                commands += A2UICommand(kind, it as? Map<String, Any?>)
            }
        }
        commands.addAll(convertSurfaceCommands(raw))
        return commands
    }

    private fun validateProtocolPositions(raw: Map<String, Any?>) {
        val create = raw["createSurface"] as? Map<*, *>
        if (create != null) {
            require(create.keys.all { it in setOf("surfaceId", "catalogId", "sendDataModel", "components", "dataModel", "metadata") }) {
                "createSurface contains unsupported properties"
            }
        }
        val components = create?.get("components") ?: (raw["updateComponents"] as? Map<*, *>)?.get("components")
        (components as? List<*>)?.forEach { component ->
            val definition = component as? Map<*, *> ?: return@forEach
            val location = "component '${definition["id"] ?: "unknown"}'"
            for (key in setOf("checks", "accessibility", "catalogId")) {
                require(!definition.containsKey(key)) { "$location requires @$key, not $key" }
            }
            val catalogId = definition["@catalogId"] as? String ?: create?.get("catalogId") as? String ?: getCatalogId()
            val componentName = definition["component"] as? String
            val customExtension = catalogId != null && catalogId != com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID &&
                componentName != null && isCustomComponent(catalogId, componentName)
            val basic = !customExtension && definition["component"] in setOf("Text", "Image", "Icon", "Video", "AudioPlayer", "Row", "Column",
                "List", "Card", "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput")
            val scalarFields = setOf("text", "url", "posterUrl", "description", "name", "label", "value", "placeholder",
                "min", "max", "minValue", "maxValue", "step", "enabled", "disabled", "weight")
            for ((key, value) in definition) {
                if (key in setOf("children", "child", "tabs", "options", "action", "@checks", "@accessibility", "@metadata", "styles")) continue
                validateDynamicValue(value, "$location.$key", basic && key in scalarFields)
            }
            (definition["@checks"] as? List<*>)?.forEach rule@{ rule ->
                val check = rule as? Map<*, *> ?: return@rule
                validateDynamicValue(check["condition"], "$location.@checks.condition", true)
                validateDynamicValue(check["message"], "$location.@checks.message", true)
            }
            (definition["@accessibility"] as? Map<*, *>)?.forEach { (key, value) ->
                validateDynamicValue(value, "$location.@accessibility.$key", true)
            }
            for (key in setOf("tabs", "options")) {
                (definition[key] as? List<*>)?.forEach entry@{ item ->
                    val entry = item as? Map<*, *> ?: return@entry
                    for (field in setOf("title", "label")) {
                        validateDynamicValue(entry[field], "$location.$key.$field", true)
                    }
                }
            }
            (definition["styles"] as? Map<*, *>)?.forEach { (key, value) ->
                validateDynamicValue(value, "$location.styles.$key", true)
            }
            val action = definition["action"] as? Map<*, *>
            action?.get("functionCall")?.let { validateDynamicValue(it, "$location.action.functionCall", true) }
            ((action?.get("event") as? Map<*, *>)?.get("context") as? Map<*, *>)?.forEach { (key, value) ->
                validateDynamicValue(value, "$location.action.event.context.$key")
            }
        }
        for (key in setOf("callRendererFunction", "callAgentFunction")) {
            (raw[key] as? Map<*, *>)?.get("callFunction")?.let { validateDynamicValue(it, "$key.callFunction", true) }
        }
    }

    private fun validateDynamicValue(value: Any?, location: String, scalar: Boolean = false) {
        when (value) {
            is Map<*, *> -> {
                if (scalar || value.containsKey("@call") || value.containsKey("@path")) {
                    for (key in setOf("path", "call")) {
                        require(!value.containsKey(key)) { "$location requires @$key, not $key" }
                    }
                }
                if (value.containsKey("@call")) {
                    (value["args"] as? Map<*, *>)?.forEach { (key, argument) ->
                        validateDynamicValue(argument, "$location.args.$key")
                    }
                } else if (!value.containsKey("@path")) {
                    for ((key, child) in value) {
                        validateDynamicValue(child, "$location.$key", scalar && key == "svgPath")
                    }
                }
            }
            is List<*> -> value.forEachIndexed { index, child -> validateDynamicValue(child, "$location[$index]") }
            else -> Unit
        }
    }

    private fun findUnknownAtKey(root: Map<String, Any?>): String? {
        val stack = ArrayDeque<Any?>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            when (val node = stack.removeLast()) {
                is Map<*, *> -> for ((key, value) in node) {
                    if (key is String && ProtocolKeys.isUnknownAtKey(key)) return key
                    if (value != null) stack.addLast(value)
                }
                is List<*> -> node.forEach { if (it != null) stack.addLast(it) }
                else -> Unit
            }
        }
        return null
    }
}
