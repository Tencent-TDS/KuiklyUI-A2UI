package com.tencent.kuikly.a2ui.catalog

internal fun jsonEqual(a: Any?, b: Any?): Boolean = when {
    a is Number && b is Number -> a.toDouble() == b.toDouble()
    a is Map<*, *> && b is Map<*, *> -> a.keys == b.keys && a.all { (key, value) -> jsonEqual(value, b[key]) }
    a is List<*> && b is List<*> -> a.size == b.size && a.indices.all { jsonEqual(a[it], b[it]) }
    else -> a == b
}
internal fun matchesCatalogType(type: String, value: Any?): Boolean = when (type) {
    "null" -> value == null
    "string" -> value is String
    "boolean" -> value is Boolean
    "object" -> value is Map<*, *>
    "array" -> value is List<*>
    "number" -> value is Number && value.toDouble().isFinite()
    "integer" -> value is Number && value.toDouble().isFinite() && value.toDouble() % 1.0 == 0.0
    else -> false
}
internal fun catalogPointer(root: Map<String, Any?>, reference: String): Any? {
    if (!reference.startsWith("#/")) throw A2UICatalogException("Unsupported JSON pointer '$reference'")
    var current: Any? = root
    for (part in reference.removePrefix("#/").split('/')) {
        if (Regex("~(?![01])").containsMatchIn(part)) throw A2UICatalogException("Malformed JSON pointer '$reference'")
        val key = part.replace("~1", "/").replace("~0", "~")
        val map = current as? Map<*, *> ?: throw A2UICatalogException("Unresolved reference '$reference'")
        if (!map.containsKey(key)) throw A2UICatalogException("Unresolved reference '$reference'")
        current = map[key]
    }
    return current
}
internal fun catalogCommonReference(reference: String): String? {
    for (prefix in listOf("common_types.json#/\$defs/", "https://a2ui.org/specification/v1_0/common_types.json#/\$defs/")) if (reference.startsWith(prefix)) {
        val name = reference.removePrefix(prefix)
        return if ('/' !in name && name.isNotEmpty()) name else null
    }
    return null
}
