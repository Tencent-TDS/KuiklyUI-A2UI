package com.tencent.kuikly.a2ui.catalog

internal class CatalogSchemaCheck(private val engine: A2UICatalogSchema) {
    private val keywords = setOf("\$schema", "\$id", "\$defs", "\$ref", "title", "description", "default", "examples", "deprecated", "readOnly", "writeOnly", "type", "const", "enum", "properties", "patternProperties", "propertyNames", "required", "additionalProperties", "unevaluatedProperties", "items", "prefixItems", "contains", "minContains", "maxContains", "minItems", "maxItems", "uniqueItems", "minProperties", "maxProperties", "minLength", "maxLength", "pattern", "format", "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf", "allOf", "anyOf", "oneOf", "not", "if", "then", "else", "discriminator", "allowedParents", "allowedChildren", "metadata", "returnType", "allowedCallers", "requiresUserActivation")
    fun check(schema: Any?, label: String, union: Boolean = false, trail: Set<String> = emptySet(), depth: Int = 0) {
        if (depth > 128) throw A2UICatalogException("Schema nesting exceeds 128 at $label")
        if (schema is Boolean) return
        val rules = schema.catalogObject(label)
        for ((key, value) in rules) if (value == null && key !in setOf("const", "default", "examples")) throw A2UICatalogException("Null schema keyword '$key' at $label")
        rules.keys.firstOrNull { it !in keywords }?.let { throw A2UICatalogException("Unsupported schema keyword '$it' at $label") }
        rules["type"]?.let {
            val types = if (it is String) listOf(it) else it.catalogStrings("$label.type")
            if (types.isEmpty() || types.any { name -> name !in setOf("null", "boolean", "object", "array", "number", "integer", "string") }) throw A2UICatalogException("Invalid schema type at $label")
        }
        for (key in listOf("title", "description", "\$id", "\$schema")) if (rules.containsKey(key) && rules[key] !is String) throw A2UICatalogException("$label.$key must be a string")
        for (key in listOf("deprecated", "readOnly", "writeOnly", "uniqueItems", "requiresUserActivation")) if (rules.containsKey(key) && rules[key] !is Boolean) throw A2UICatalogException("$label.$key must be boolean")
        for (key in listOf("required", "allowedParents", "allowedChildren")) if (rules.containsKey(key)) rules[key].catalogStrings("$label.$key")
        if (rules.containsKey("enum")) {
            val choices = rules["enum"] as? List<*> ?: throw A2UICatalogException("$label.enum must be an array")
            if (choices.isEmpty() || choices.indices.any { i -> choices.take(i).any { jsonEqual(it, choices[i]) } }) throw A2UICatalogException("$label.enum must be nonempty and unique")
        }
        checkChildren(rules, label, union, trail, depth)
        checkBounds(rules, label)
    }
    private fun checkChildren(rules: Map<String, Any?>, label: String, union: Boolean, trail: Set<String>, depth: Int) {
        rules["\$ref"]?.let {
            val reference = it as? String ?: throw A2UICatalogException("$label.\$ref must be a string")
            if (reference.startsWith("#")) {
                if (!reference.startsWith("#/\$defs/") && !(union && (reference.startsWith("#/components/") || reference.startsWith("#/functions/")))) throw A2UICatalogException("Unsupported local reference '$reference'")
                if (reference in trail) throw A2UICatalogException("Recursive local leaf '$reference'")
                check(catalogPointer(engine.document, reference), reference, union, trail + reference, depth + 1)
            } else {
                val name = catalogCommonReference(reference) ?: throw A2UICatalogException("Unsupported external reference '$reference'")
                if (!engine.commonDefinitions.containsKey(name)) throw A2UICatalogException("Unknown official common reference '$reference'")
            }
        }
        for (key in listOf("properties", "patternProperties", "\$defs")) if (rules.containsKey(key)) for ((name, child) in rules[key].catalogObject("$label.$key")) {
            if (key == "patternProperties") compileCatalogPattern(name, "$label.$key")
            check(child, "$label.$key.$name", union, trail, depth + 1)
        }
        for (key in listOf("items", "contains", "propertyNames", "additionalProperties", "unevaluatedProperties", "not", "if", "then", "else")) if (rules.containsKey(key)) check(rules[key], "$label.$key", union, trail, depth + 1)
        for (key in listOf("allOf", "anyOf", "oneOf", "prefixItems")) if (rules.containsKey(key)) {
            val branches = rules[key] as? List<*> ?: throw A2UICatalogException("$label.$key must be an array")
            if (branches.isEmpty() && key != "prefixItems") throw A2UICatalogException("$label.$key must not be empty")
            branches.forEachIndexed { index, child -> check(child, "$label.$key[$index]", union, trail, depth + 1) }
        }
        if (rules.containsKey("discriminator")) {
            val discriminator = rules["discriminator"].catalogObject("$label.discriminator")
            if (discriminator.keys != setOf("propertyName") || discriminator["propertyName"] !is String) throw A2UICatalogException("Unsupported discriminator")
        }
    }
    private fun checkBounds(rules: Map<String, Any?>, label: String) {
        for (key in listOf("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf")) if (rules.containsKey(key)) {
            val number = rules[key] as? Number ?: throw A2UICatalogException("$label.$key must be numeric")
            if (!number.toDouble().isFinite() || key == "multipleOf" && number.toDouble() <= 0) throw A2UICatalogException("Invalid $label.$key")
        }
        for (key in listOf("minLength", "maxLength", "minItems", "maxItems", "minContains", "maxContains", "minProperties", "maxProperties")) if (rules.containsKey(key)) {
            val number = rules[key] as? Number ?: throw A2UICatalogException("$label.$key must be an integer")
            if (number.toDouble() < 0 || number.toDouble() % 1.0 != 0.0) throw A2UICatalogException("Invalid $label.$key")
        }
        if (rules.containsKey("format") && rules["format"] !in setOf("date", "time", "date-time", "uri", "uri-reference", "email", "regex")) throw A2UICatalogException("Unsupported schema format")
        if (rules.containsKey("pattern")) compileCatalogPattern(rules["pattern"], "$label.pattern")
    }
}
