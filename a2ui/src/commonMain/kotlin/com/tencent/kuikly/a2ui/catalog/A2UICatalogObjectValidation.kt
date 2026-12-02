package com.tencent.kuikly.a2ui.catalog

internal fun validateCatalogObject(validator: CatalogSchemaValidation, rules: Map<String, Any?>, value: Map<*, *>, path: String, common: Boolean, depth: Int, previouslyEvaluated: Set<String>): CatalogValidationResult {
    val evaluated = previouslyEvaluated.toMutableSet()
    fun run(schema: Any?, item: Any?, key: String) = validator.evaluate(schema, item, "$path.$key", common, depth + 1)
    val required = rules["required"] as? List<*> ?: emptyList<Any?>()
    required.firstOrNull { !value.containsKey(it) }?.let { return CatalogValidationResult("$path: missing required property '$it'") }
    val properties = rules["properties"] as? Map<*, *> ?: emptyMap<Any?, Any?>()
    val patterns = rules["patternProperties"] as? Map<*, *> ?: emptyMap<Any?, Any?>()
    for ((key, item) in value) {
        if (key !is String) return CatalogValidationResult("$path: keys must be strings")
        if (rules.containsKey("propertyNames")) run(rules["propertyNames"], key, key).error?.let { return CatalogValidationResult(it) }
        var matched = false
        if (properties.containsKey(key)) {
            run(properties[key], item, key).error?.let { return CatalogValidationResult(it) }
            evaluated += key
            matched = true
        }
        for ((pattern, child) in patterns) if (catalogPatternMatches(pattern as String, key)) {
            run(child, item, key).error?.let { return CatalogValidationResult(it) }
            evaluated += key
            matched = true
        }
        if (!matched && rules.containsKey("additionalProperties")) {
            run(rules["additionalProperties"], item, key).error?.let { return CatalogValidationResult(it) }
            evaluated += key
        }
    }
    if (rules.containsKey("unevaluatedProperties")) for ((key, item) in value) if (key !in evaluated) {
        run(rules["unevaluatedProperties"], item, key as String).error?.let { return CatalogValidationResult(it) }
        evaluated += key
    }
    if (!catalogWithin(value.size, rules, "minProperties", "maxProperties")) return CatalogValidationResult("$path: object size outside bounds")
    return CatalogValidationResult(evaluated = evaluated)
}
internal fun validateCatalogFunctionReference(validator: CatalogSchemaValidation, value: Any?, path: String, depth: Int): CatalogValidationResult {
    val call = value as? Map<*, *> ?: return CatalogValidationResult("$path: function call must be an object")
    val name = call["@call"] as? String ?: return CatalogValidationResult("$path: missing @call")
    if (name == "@index") return validator.evaluate(validator.engine.commonDefinitions["IndexSystemFunction"], value, path, true, depth)
    val id = if (call.containsKey("catalogId")) call["catalogId"] as? String ?: return CatalogValidationResult("$path: catalogId must be a string") else validator.defaultFunctionCatalogId ?: return CatalogValidationResult("$path: missing default function catalog")
    val catalog = validator.engine.lookup(id) ?: return CatalogValidationResult("$path: unknown function catalog '$id'")
    val function = catalog.function(name) ?: return CatalogValidationResult("$path: unknown function '$name'")
    function.permissionError(validator.caller, validator.userActivated)?.let { return CatalogValidationResult("$path: $it") }
    val schema = mapOf("allOf" to listOf(mapOf("\$ref" to "common_types.json#/\$defs/FunctionCommon"), function.schema), "unevaluatedProperties" to false)
    return CatalogSchemaValidation(catalog.engine, validator.resolved, validator.caller, validator.userActivated, validator.defaultFunctionCatalogId).evaluate(schema, value, path, false, depth)
}
internal fun catalogWithin(size: Int, rules: Map<String, Any?>, min: String, max: String): Boolean = size >= ((rules[min] as? Number)?.toDouble() ?: 0.0) && size <= ((rules[max] as? Number)?.toDouble() ?: Double.POSITIVE_INFINITY)
