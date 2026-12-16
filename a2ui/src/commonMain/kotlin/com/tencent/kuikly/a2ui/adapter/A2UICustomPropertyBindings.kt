package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.protocol.A2UIMessage

internal data class A2UICustomPropertyBindingSpec(val path: String, val type: String)

internal data class A2UICustomPropertyBinding(
    val instanceId: String,
    val path: String,
    val type: String,
    val token: String,
)

data class A2UICustomPropertyUpdate(val path: String, val messages: List<A2UIMessage>)

internal class A2UICustomPropertyBindings {
    private val bindings = mutableMapOf<Int, Map<String, A2UICustomPropertyBinding>>()

    fun replace(tag: Int, instanceId: String, specs: Map<String, A2UICustomPropertyBindingSpec>) {
        val previous = bindings[tag].orEmpty()
        val next = specs.mapValues { (property, spec) ->
            previous[property]?.takeIf {
                it.instanceId == instanceId && it.path == spec.path && it.type == spec.type
            } ?: A2UICustomPropertyBinding(instanceId, spec.path, spec.type, "${nextToken++}")
        }
        if (next.isEmpty()) bindings.remove(tag) else bindings[tag] = next
    }

    fun tokens(tag: Int): Map<String, String> = bindings[tag].orEmpty().mapValues { it.value.token }

    fun resolve(tag: Int, property: String, token: String, value: Any?): A2UICustomPropertyBinding? =
        bindings[tag]?.get(property)?.takeIf { it.token == token && accepts(it.type, value) }

    fun renew(tag: Int): Map<String, String> {
        bindings[tag]?.let { current ->
            bindings[tag] = current.mapValues { (_, binding) -> binding.copy(token = "${nextToken++}") }
        }
        return tokens(tag)
    }

    fun release(tag: Int) { bindings.remove(tag) }
    fun reset() { bindings.clear() }

    companion object {
        private var nextToken = 1L
        val types = setOf("string", "number", "boolean", "stringList", "json")

        fun accepts(type: String, value: Any?): Boolean {
            if (value == null) return type in types
            return when (type) {
                "string" -> value is String
                "number" -> value is Number && value.toDouble().isFinite()
                "boolean" -> value is Boolean
                "stringList" -> value is List<*> && value.all { it is String }
                "json" -> isJson(value)
                else -> false
            }
        }

        private fun isJson(value: Any?): Boolean = when (value) {
            null, is String, is Boolean -> true
            is Number -> value.toDouble().isFinite()
            is List<*> -> value.all(::isJson)
            is Map<*, *> -> value.all { (key, item) -> key is String && isJson(item) }
            else -> false
        }
    }
}
