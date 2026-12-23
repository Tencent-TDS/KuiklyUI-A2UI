package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.A2UIEvaluationContext
import com.tencent.kuikly.a2ui.adapter.A2UIValueEngine

internal class A2UISemanticProperties(private val values: A2UIValueEngine) {
    fun paths(value: Any?): Set<String> = when (value) {
        is Map<*, *> -> values.paths(value) + value.values.flatMap(::paths)
        is List<*> -> value.flatMap(::paths).toSet()
        else -> values.paths(value)
    }

    fun containsCall(value: Any?): Boolean = when (value) {
        is Map<*, *> -> value.containsKey("@call") || value.values.any(::containsCall)
        is List<*> -> value.any(::containsCall)
        else -> false
    }

    fun resolve(value: Any?, context: A2UIEvaluationContext, read: (String) -> Any?, scope: String, diagnostics: MutableList<String>): Any? = when (value) {
        is Map<*, *> -> when {
            value.containsKey("@path") -> {
                require(value.size == 1 && value["@path"] is String) { "DataBinding requires only a string @path" }
                copySemanticValue(read(A2UIDataPointer.resolve(value["@path"] as String, scope)))
            }
            value.containsKey("@call") -> {
                val result = values.evaluate(value, context, true)
                diagnostics.addAll(result.diagnostics)
                copySemanticValue(result.value)
            }
            else -> value.entries.associate { (key, child) ->
                require(key is String) { "Property keys must be strings" }
                key to resolve(child, context, read, scope, diagnostics)
            }
        }
        is List<*> -> value.map { resolve(it, context, read, scope, diagnostics) }
        else -> value
    }

    fun validation(checks: List<*>, context: A2UIEvaluationContext, read: (String) -> Any?, scope: String, diagnostics: MutableList<String>): A2UISemanticValidation {
        val errors = checks.filterIsInstance<Map<*, *>>().mapNotNull { rule ->
            val condition = resolve(rule["condition"], context, read, scope, diagnostics)
            val valid = if (condition is Map<*, *>) condition["valid"] == true else values.check(condition, context)
            if (valid) null else {
                val fallback = resolve(rule["message"], context, read, scope, diagnostics) as? String ?: "Validation failed"
                (condition as? Map<*, *>)?.get("message") as? String ?: fallback
            }
        }
        return A2UISemanticValidation(errors.isEmpty(), errors)
    }
}
