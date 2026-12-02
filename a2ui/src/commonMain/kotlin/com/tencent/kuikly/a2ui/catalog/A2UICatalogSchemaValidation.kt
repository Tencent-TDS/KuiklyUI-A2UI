package com.tencent.kuikly.a2ui.catalog

internal data class CatalogValidationResult(val error: String? = null, val evaluated: Set<String> = emptySet())
internal class CatalogSchemaValidation(val engine: A2UICatalogSchema, val resolved: Boolean, val caller: String, val userActivated: Boolean, val defaultFunctionCatalogId: String? = engine.document["catalogId"] as? String) {
    fun evaluate(schema: Any?, value: Any?, path: String = "$", common: Boolean = false, depth: Int = 0): CatalogValidationResult {
        if (depth > 128) return CatalogValidationResult("$path: validation depth exceeds 128")
        if (schema is Boolean) return if (schema) CatalogValidationResult() else CatalogValidationResult("$path: schema rejects value")
        val rules = schema.catalogObject("schema")
        val evaluated = mutableSetOf<String>()
        fun run(child: Any?) = evaluate(child, value, path, common, depth + 1)
        fun fail(message: String) = CatalogValidationResult("$path: $message")
        (rules["\$ref"] as? String)?.let {
            val result = reference(it, value, path, common, depth + 1)
            if (result.error != null) return result
            evaluated += result.evaluated
        }
        rules["type"]?.let {
            val types = if (it is String) listOf(it) else it as List<*>
            if (types.none { name -> matchesCatalogType(name as String, value) }) return fail("expected $it")
        }
        if (rules.containsKey("const") && !jsonEqual(rules["const"], value)) return fail("does not match const")
        (rules["enum"] as? List<*>)?.let { if (it.none { choice -> jsonEqual(choice, value) }) return fail("not in enum") }
        for (key in listOf("allOf", "anyOf", "oneOf")) (rules[key] as? List<*>)?.let { branches ->
            val results = branches.map { run(it) }
            val valid = results.filter { it.error == null }
            if (key == "allOf" && valid.size != branches.size) return results.first { it.error != null }
            if (key == "anyOf" && valid.isEmpty()) return fail("no anyOf branch matches")
            if (key == "oneOf" && valid.size != 1) return fail("oneOf matched ${valid.size} branches")
            valid.forEach { evaluated += it.evaluated }
        }
        if (rules.containsKey("not") && run(rules["not"]).error == null) return fail("matches forbidden schema")
        if (rules.containsKey("if")) {
            val condition = run(rules["if"])
            val branch = if (condition.error == null) "then" else "else"
            if (condition.error == null) evaluated += condition.evaluated
            if (rules.containsKey(branch)) {
                val result = run(rules[branch])
                if (result.error != null) return result
                evaluated += result.evaluated
            }
        }
        if (value is Map<*, *>) {
            val result = validateCatalogObject(this, rules, value, path, common, depth, evaluated)
            if (result.error != null) return result
            evaluated += result.evaluated
        }
        validateCatalogScalar(this, rules, value, path, common, depth)?.let { return fail(it) }
        return CatalogValidationResult(evaluated = evaluated)
    }
    private fun reference(reference: String, value: Any?, path: String, common: Boolean, depth: Int): CatalogValidationResult {
        val name = catalogCommonReference(reference) ?: if (common && reference.startsWith("#/\$defs/")) reference.removePrefix("#/\$defs/") else null
        if (name == null) return evaluate(catalogPointer(if (common && !reference.startsWith("catalog.json#")) engine.common else engine.document, reference.removePrefix("catalog.json")), value, path, common && !reference.startsWith("catalog.json#"), depth)
        if (name.startsWith("Dynamic") && resolved) {
            val schema = when (name) {
                "DynamicString" -> mapOf("type" to "string")
                "DynamicNumber" -> mapOf("type" to "number")
                "DynamicBoolean" -> mapOf("type" to "boolean")
                "DynamicStringList" -> mapOf("type" to "array", "items" to mapOf("type" to "string"))
                else -> mapOf("type" to listOf("string", "number", "boolean", "array", "object"), "propertyNames" to mapOf("not" to mapOf("pattern" to "^@([^@]|$)")))
            }
            return evaluate(schema, value, path, false, depth)
        }
        if (name == "Action" && !userActivated) return CatalogSchemaValidation(engine, resolved, caller, true, defaultFunctionCatalogId).evaluate(engine.commonDefinitions[name], value, path, true, depth)
        if (name == "FunctionCall") return validateCatalogFunctionReference(this, value, path, depth)
        return evaluate(engine.commonDefinitions[name], value, path, true, depth)
    }
}
