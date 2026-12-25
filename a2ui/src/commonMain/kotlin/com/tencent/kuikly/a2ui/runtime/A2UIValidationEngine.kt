package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.protocol.ValidationResult

internal data class A2UIValidationResults(val rules: List<ValidationResult>) {
    val failures get() = rules.filterNot { it.isValid }
    fun legacy(): ValidationResult = failures.firstOrNull() ?: ValidationResult.VALID
    fun semantic(): A2UISemanticValidation = A2UISemanticValidation(failures.isEmpty(), failures.map { it.errorMessage.orEmpty() })
}

/** The same per-rule evaluator, with explicit backend presentation/short-circuit policies. */
internal object A2UIValidationEngine {
    fun evaluate(
        checks: List<*>,
        firstFailureOnly: Boolean,
        fallback: (Map<*, *>) -> String,
        evaluate: (Any?, () -> String) -> ValidationResult,
    ): A2UIValidationResults {
        val results = mutableListOf<ValidationResult>()
        for (rule in checks.filterIsInstance<Map<*, *>>()) {
            val result = evaluate(rule["condition"]) { fallback(rule) }
            results.add(result)
            if (!result.isValid && firstFailureOnly) break
        }
        return A2UIValidationResults(results)
    }
}
