package com.tencent.kuikly.a2ui.catalog

class A2UICatalogComponentDefinition internal constructor(val name: String, val schema: Map<String, Any?>, private val engine: A2UICatalogSchema) {
    val allowedParents: Set<String>? = if (schema.containsKey("allowedParents")) CatalogSnapshotSet(schema["allowedParents"].catalogStrings("allowedParents")) else null
    val allowedChildren: Set<String>? = if (schema.containsKey("allowedChildren")) CatalogSnapshotSet(schema["allowedChildren"].catalogStrings("allowedChildren")) else null
    val metadata: Map<String, Any?> = if (schema.containsKey("metadata")) schema["metadata"].catalogObject("component metadata") else emptyMap()
    fun validate(raw: Map<String, Any?>, defaultFunctionCatalogId: String? = null): String? = engine.error(mapOf("allOf" to listOf(mapOf("\$ref" to "common_types.json#/\$defs/ComponentCommon"), schema), "unevaluatedProperties" to false), raw, defaultFunctionCatalogId = defaultFunctionCatalogId)
    fun childReferences(raw: Map<String, Any?>): List<String> {
        val result = mutableListOf<String>()
        fun walk(childSchema: Any?, value: Any?, depth: Int) {
            if (depth > 128 || childSchema !is Map<*, *>) return
            val reference = childSchema["\$ref"] as? String
            val common = reference?.let { catalogCommonReference(it) }
            when (common) {
                "Child", "ComponentId" -> if (value is String) result += value
                "ChildList" -> when (value) {
                    is List<*> -> result += value.filterIsInstance<String>()
                    is Map<*, *> -> (value["componentId"] as? String)?.let { result += it }
                }
                else -> {
                    if (reference?.startsWith("#/\$defs/") == true) walk(catalogPointer(engine.document, reference), value, depth + 1)
                    (childSchema["allOf"] as? List<*>)?.forEach { walk(it, value, depth + 1) }
                    if (value is Map<*, *>) (childSchema["properties"] as? Map<*, *>)?.forEach { (key, nested) -> if (value.containsKey(key)) walk(nested, value[key], depth + 1) }
                    if (value is List<*>) value.forEach { walk(childSchema["items"], it, depth + 1) }
                    for (keyword in listOf("oneOf", "anyOf")) (childSchema[keyword] as? List<*>)?.forEach { walk(it, value, depth + 1) }
                }
            }
        }
        walk(schema, raw, 0)
        return result.distinct()
    }
}
