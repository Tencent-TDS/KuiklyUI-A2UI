package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.A2UIEvaluationContext
import com.tencent.kuikly.a2ui.adapter.A2UIValueEngine

internal class A2UISemanticProperties(private val values: A2UIValueEngine) {
    fun paths(value: Any?): Set<String> = values.paths(value)

    fun containsCall(value: Any?): Boolean = values.dependencies(value).containsCall

    fun resolve(value: Any?, context: A2UIEvaluationContext, read: (String) -> Any?, scope: String, diagnostics: MutableList<String>): Any? = when (value) {
        is Map<*, *> -> when {
            value.containsKey("@path") -> {
                require(value.size == 1 && value["@path"] is String) { "DataBinding requires only a string @path" }
                copySemanticValue(read(A2UIDataPointer.resolve(value["@path"] as String, scope)))
            }
            value.containsKey("@call") -> {
                val result = values.evaluate(A2UIExpressionDependencies.scoped(value, scope), context, true)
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
        return A2UIValidationEngine.evaluate(checks, false,
            { resolve(it["message"], context, read, scope, diagnostics) as? String ?: "Validation failed" },
            { condition, fallback -> values.checkResult(values.scoped(condition, scope), context, fallback, diagnostics) }
        ).semantic()
    }
}
