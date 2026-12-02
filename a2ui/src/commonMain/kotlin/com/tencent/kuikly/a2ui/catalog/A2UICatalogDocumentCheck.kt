package com.tencent.kuikly.a2ui.catalog

internal fun checkCatalogDocument(catalog: A2UICatalogDefinition) {
    val document = catalog.document
    val permitted = setOf("\$schema", "\$id", "protocolVersion", "title", "description", "catalogId", "instructions", "components", "functions", "\$defs", "metadata")
    document.keys.firstOrNull { it !in permitted }?.let { throw A2UICatalogException("Unknown catalog property '$it'") }
    if (catalog.catalogId.isBlank()) throw A2UICatalogException("catalogId must not be blank")
    if (catalog.protocolVersion != "1.0") throw A2UICatalogException("Unsupported catalog protocolVersion '${catalog.protocolVersion}'")
    for (key in listOf("\$id", "title", "description", "instructions")) if (document.containsKey(key) && document[key] !is String) throw A2UICatalogException("$key must be a string")
    if (document.containsKey("\$schema") && document["\$schema"] != "https://json-schema.org/draft/2020-12/schema") throw A2UICatalogException("Only Draft 2020-12 catalogs are supported")
    for ((name, component) in catalog.components) {
        if (name == "Surface" || !isCatalogIdentifier(name)) throw A2UICatalogException("Invalid or reserved component name '$name'")
        if (component.schema["type"] != "object" || component.schema.containsKey("anyOf") || component.schema.containsKey("oneOf")) throw A2UICatalogException("Component '$name' must be an object, not a union")
        if (catalogDiscriminators(component.schema, "component") != setOf(name)) throw A2UICatalogException("Component '$name' must declare matching component const")
        catalog.engine.check(component.schema, "components.$name")
        for (constraint in listOf(component.allowedParents, component.allowedChildren)) constraint?.forEach { if (it != "Surface" && !isCatalogIdentifier(it)) throw A2UICatalogException("Invalid composition type '$it'") }
        if (component.allowedChildren?.contains("Surface") == true) throw A2UICatalogException("Surface cannot be a child")
        checkCatalogMetadata(component.metadata, catalog.engine)
    }
    for ((name, function) in catalog.functions) {
        if (!isCatalogIdentifier(name)) throw A2UICatalogException("Invalid or reserved function name '$name'")
        if (function.schema["type"] != "object" || catalogDiscriminators(function.schema, "@call") != setOf(name)) throw A2UICatalogException("Function '$name' must declare matching @call const")
        if ("@call" !in (function.schema["required"] as? List<*> ?: emptyList<Any?>())) throw A2UICatalogException("Function '$name' must require @call")
        if (function.returnType !in setOf("string", "number", "boolean", "array", "object", "validationResult", "any", "void")) throw A2UICatalogException("Unknown returnType")
        if (function.allowedCallers !in setOf("rendererOnly", "agentOnly", "rendererOrAgent") || function.requiresUserActivation && function.allowedCallers != "rendererOnly") throw A2UICatalogException("Invalid function permissions")
        val properties = function.schema["properties"].catalogObject("function properties")
        if (properties.keys.any { it !in setOf("@call", "args") }) throw A2UICatalogException("Function properties may only declare @call and args")
        catalog.engine.check(function.schema, "functions.$name")
    }
    checkDefinitions(catalog)
    if (document.containsKey("metadata")) checkCatalogMetadata(document["metadata"].catalogObject("catalog metadata"), catalog.engine)
}
