package com.tencent.kuikly.a2ui.catalog

internal fun validateCatalogScalar(validator: CatalogSchemaValidation, rules: Map<String, Any?>, value: Any?, path: String, common: Boolean, depth: Int): String? {
    if (value is List<*>) {
        if (!catalogWithin(value.size, rules, "minItems", "maxItems")) return "array size outside bounds"
        if (rules["uniqueItems"] == true && value.indices.any { i -> value.take(i).any { jsonEqual(it, value[i]) } }) return "array items must be unique"
        val prefix = rules["prefixItems"] as? List<*> ?: emptyList<Any?>()
        value.forEachIndexed { i, item ->
            val child = if (i < prefix.size) prefix[i] else rules["items"]
            if (i < prefix.size || rules.containsKey("items")) validator.evaluate(child, item, "$path[$i]", common, depth + 1).error?.let { return it }
        }
        if (rules.containsKey("contains")) {
            val count = value.count { validator.evaluate(rules["contains"], it, path, common, depth + 1).error == null }
            if (count < ((rules["minContains"] as? Number)?.toDouble() ?: 1.0) || count > ((rules["maxContains"] as? Number)?.toDouble() ?: Double.POSITIVE_INFINITY)) return "contains count outside bounds"
        }
    }
    if (value is String) {
        if (!catalogWithin(catalogCodePoints(value).size, rules, "minLength", "maxLength")) return "string length outside bounds"
        (rules["pattern"] as? String)?.let { if (!catalogPatternMatches(it, value)) return "string does not match pattern" }
        (rules["format"] as? String)?.let { if (!catalogFormatMatches(it, value)) return "invalid $it format" }
    }
    if (value is Number) {
        val number = value.toDouble()
        if (!number.isFinite()) return "number must be finite"
        if ((rules["minimum"] as? Number)?.let { number < it.toDouble() } == true || (rules["maximum"] as? Number)?.let { number > it.toDouble() } == true || (rules["exclusiveMinimum"] as? Number)?.let { number <= it.toDouble() } == true || (rules["exclusiveMaximum"] as? Number)?.let { number >= it.toDouble() } == true) return "number outside bounds"
        (rules["multipleOf"] as? Number)?.let { val ratio = number / it.toDouble(); if (kotlin.math.abs(ratio - kotlin.math.round(ratio)) > 1e-9) return "number is not a multipleOf $it" }
    }
    return null
}
