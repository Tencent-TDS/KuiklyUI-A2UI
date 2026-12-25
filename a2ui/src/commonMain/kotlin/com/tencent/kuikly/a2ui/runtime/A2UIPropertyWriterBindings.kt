package com.tencent.kuikly.a2ui.runtime

internal data class A2UIPropertyBindingSpec(val path: String, val type: String)
internal data class A2UIPropertyBinding(val instanceId: String, val path: String, val type: String, val token: String)

internal class A2UIPropertyWriterBindings<K> {
    private val bindings = mutableMapOf<K, Map<String, A2UIPropertyBinding>>()

    fun replace(key: K, instanceId: String, specs: Map<String, A2UIPropertyBindingSpec>) {
        val previous = bindings[key].orEmpty()
        val next = specs.mapValues { (property, spec) ->
            previous[property]?.takeIf { it.instanceId == instanceId && it.path == spec.path && it.type == spec.type }
                ?: A2UIPropertyBinding(instanceId, spec.path, spec.type, "${nextToken++}")
        }
        if (next.isEmpty()) bindings.remove(key) else bindings[key] = next
    }

    fun tokens(key: K): Map<String, String> = bindings[key].orEmpty().mapValues { it.value.token }
    fun resolve(key: K, property: String, token: String, value: Any?): A2UIPropertyBinding? =
        bindings[key]?.get(property)?.takeIf { it.token == token && accepts(it.type, value) }

    fun renew(key: K): Map<String, String> {
        bindings[key]?.let { current -> bindings[key] = current.mapValues { (_, binding) -> binding.copy(token = "${nextToken++}") } }
        return tokens(key)
    }

    fun checkpoint(): () -> Unit {
        val saved = bindings.toMap()
        return { bindings.clear(); bindings.putAll(saved) }
    }

    fun release(key: K) { bindings.remove(key) }
    fun reset() { bindings.clear() }

    companion object {
        private var nextToken = 1L
        val types = setOf("string", "number", "boolean", "stringList", "json")
        fun sameJsonValue(previous: Any?, next: Any?): Boolean = when {
            previous is Number && next is Number -> previous.toDouble() == next.toDouble()
            previous is List<*> && next is List<*> -> previous.size == next.size && previous.indices.all { sameJsonValue(previous[it], next[it]) }
            previous is Map<*, *> && next is Map<*, *> -> previous.keys == next.keys && previous.keys.all { sameJsonValue(previous[it], next[it]) }
            else -> previous == next
        }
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
