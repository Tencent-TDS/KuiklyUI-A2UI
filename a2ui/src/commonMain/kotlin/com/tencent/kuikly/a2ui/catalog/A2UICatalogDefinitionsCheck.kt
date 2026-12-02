package com.tencent.kuikly.a2ui.catalog

internal fun catalogDiscriminators(schema: Map<String, Any?>, property: String): Set<String> {
    val result = mutableSetOf<String>()
    (schema["properties"] as? Map<*, *>)?.let { properties ->
        (properties[property] as? Map<*, *>)?.let { if (it["const"] is String) result += it["const"] as String }
    }
    (schema["allOf"] as? List<*>)?.forEach { if (it is Map<*, *>) result += catalogDiscriminators(it.catalogObject("allOf"), property) }
    return result
}
internal fun checkCatalogMetadata(metadata: Map<String, Any?>, engine: A2UICatalogSchema) {
    if (metadata.keys.any { it != "extensions" }) throw A2UICatalogException("Metadata may only contain extensions")
    metadata["extensions"]?.let { value -> engine.error(mapOf("\$ref" to "common_types.json#/\$defs/Extensions"), value)?.let { throw A2UICatalogException(it) } }
}
internal fun checkDefinitions(catalog: A2UICatalogDefinition) {
    val definitions = catalog.document["\$defs"].catalogObject("Catalog requires \$defs with anyComponent and anyFunction")
    for ((name, schema) in definitions) {
        if (name in setOf("anyComponent", "anyFunction")) {
            val members = if (name == "anyComponent") catalog.components.keys else catalog.functions.keys
            val kind = if (name == "anyComponent") "components" else "functions"
            val union = if (schema == false) emptyMap() else schema.catalogObject(name)
            if (members.isEmpty()) {
                if (schema != false && union != mapOf("not" to emptyMap<String, Any?>())) throw A2UICatalogException("Empty $name must reject all values")
            } else {
                val branches = union["oneOf"] as? List<*> ?: throw A2UICatalogException("$name requires oneOf")
                val references = branches.map { it.catalogObject(name)["\$ref"] }
                if (references.size != members.size || references.toSet() != members.map { "#/$kind/$it" }.toSet() || branches.any { it.catalogObject(name).keys != setOf("\$ref") }) throw A2UICatalogException("$name must exactly enumerate catalog $kind")
            }
            catalog.engine.check(schema, name, unionReferences = true)
        } else {
            if (!isCatalogIdentifier(name)) throw A2UICatalogException("Invalid leaf name '$name'")
            if (schema is Map<*, *> && catalogDiscriminators(schema.catalogObject(name), "component").isNotEmpty()) throw A2UICatalogException("Leaf '$name' may not define a component")
            catalog.engine.check(schema, "\$defs.$name")
        }
    }
    if (!definitions.containsKey("anyComponent") || !definitions.containsKey("anyFunction")) throw A2UICatalogException("Catalog must define anyComponent and anyFunction unions")
}
