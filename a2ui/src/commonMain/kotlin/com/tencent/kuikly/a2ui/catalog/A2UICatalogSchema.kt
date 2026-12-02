package com.tencent.kuikly.a2ui.catalog

internal class A2UICatalogSchema(
    val document: Map<String, Any?>,
    val lookup: (String) -> A2UICatalogDefinition?,
) {
    val common: Map<String, Any?> by lazy { parseCatalogJson(A2UIBundledCommonTypes.document) }
    val commonDefinitions get() = common["\$defs"].catalogObject("common \$defs")
    fun check(schema: Any?, label: String, unionReferences: Boolean = false) = CatalogSchemaCheck(this).check(schema, label, unionReferences)
    fun error(schema: Any?, value: Any?, resolved: Boolean = false, caller: String = "renderer", userActivated: Boolean = false, defaultFunctionCatalogId: String? = document["catalogId"] as? String): String? =
        CatalogSchemaValidation(this, resolved, caller, userActivated, defaultFunctionCatalogId).evaluate(schema, value).error
    fun arguments(schema: Any?, value: Any?): Any? = CatalogSchemaArguments(this).apply(schema, value)
}

internal class CatalogSchemaArguments(private val engine: A2UICatalogSchema) {
    fun apply(schema: Any?, value: Any?, depth: Int = 0, inCommon: Boolean = false): Any? {
        if (depth > 128) throw A2UICatalogException("Argument nesting exceeds 128")
        if (schema is Boolean) return snapshot(value)
        val rules = schema.catalogObject("args schema")
        var result = value
        (rules["\$ref"] as? String)?.let { ref ->
            val name = catalogCommonReference(ref) ?: if (inCommon && ref.startsWith("#/\$defs/")) ref.removePrefix("#/\$defs/") else null
            if (name == "DynamicBoolean" && result is Map<*, *> && (result as Map<*, *>)["valid"] is Boolean) {
                val validation = result as Map<*, *>
                if (validation.keys.any { it !in setOf("valid", "code", "message", "severity") } || validation["code"]?.let { it !is String } == true || validation["message"]?.let { it !is String } == true || validation["severity"]?.let { it !in setOf("error", "warning", "info") } == true) throw A2UICatalogException("Malformed validationResult")
                result = validation["valid"]
            } else if (name == null) result = apply(catalogPointer(if (inCommon) engine.common else engine.document, ref), result, depth + 1, inCommon)
            else if (!name.startsWith("Dynamic")) result = apply(engine.commonDefinitions[name], result, depth + 1, true)
        }
        (rules["allOf"] as? List<*>)?.forEach { result = apply(it, result, depth + 1, inCommon) }
        if (result is Map<*, *>) {
            @Suppress("UNCHECKED_CAST")
            val copy = (result as Map<String, Any?>).toMutableMap()
            (rules["properties"] as? Map<*, *>)?.forEach { (key, child) ->
                val name = key as String
                if (!copy.containsKey(name) && child is Map<*, *> && child.containsKey("default")) copy[name] = snapshot(child["default"])
                if (copy.containsKey(name)) copy[name] = apply(child, copy[name], depth + 1, inCommon)
            }
            result = copy
        }
        if (result is List<*> && rules.containsKey("items")) result = (result as List<*>).map { apply(rules["items"], it, depth + 1, inCommon) }
        return snapshot(result)
    }
}
