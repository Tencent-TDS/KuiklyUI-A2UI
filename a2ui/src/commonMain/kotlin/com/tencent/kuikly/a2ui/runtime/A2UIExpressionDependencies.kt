package com.tencent.kuikly.a2ui.runtime

internal data class A2UIExpressionInput(val value: Any?, val literal: Boolean = false, val call: Boolean = false)

internal data class A2UIExpressionDependencies(val paths: Set<String>, val containsCall: Boolean) {
    companion object {
        fun scan(
            value: Any?,
            templatePaths: (String, MutableSet<String>) -> Unit = { _, _ -> },
            readPath: (Map<*, *>) -> String? = { it["@path"] as? String },
            readCall: (Map<*, *>) -> String? = { it["@call"] as? String },
            typedInput: (Any?) -> A2UIExpressionInput? = { null },
        ): A2UIExpressionDependencies {
            val paths = linkedSetOf<String>()
            var containsCall = false
            fun visit(expression: Any?) {
                val typed = typedInput(expression)
                if (typed != null) {
                    if (typed.call) containsCall = true
                    if (!typed.literal) visit(typed.value)
                    return
                }
                when (expression) {
                    is String -> templatePaths(expression, paths)
                    is Map<*, *> -> {
                        readPath(expression)?.let(paths::add)
                        if (readCall(expression) != null) containsCall = true
                        expression.values.forEach(::visit)
                    }
                    is List<*> -> expression.forEach(::visit)
                }
            }
            visit(value)
            return A2UIExpressionDependencies(paths.toSet(), containsCall)
        }

        fun scoped(value: Any?, scope: String, typedInput: (Any?) -> A2UIExpressionInput? = { null }): Any? {
            val typed = typedInput(value)
            if (typed != null && !typed.literal) return scoped(typed.value, scope, typedInput)
            return when (value) {
                is Map<*, *> -> value.mapValues { (key, child) ->
                    if (key == "@path" && child is String) A2UIDataPointer.resolve(child, scope) else scoped(child, scope, typedInput)
                }
                is List<*> -> value.map { scoped(it, scope, typedInput) }
                else -> value
            }
        }
    }
}
