package com.tencent.kuikly.a2ui.catalog

class A2UICatalogDefinition internal constructor(val document: Map<String, Any?>, lookup: (String) -> A2UICatalogDefinition?) {
    val catalogId: String = document["catalogId"] as? String ?: throw A2UICatalogException("catalogId must be a string")
    val protocolVersion: String = document["protocolVersion"] as? String ?: throw A2UICatalogException("protocolVersion 1.0 must be declared")
    internal val engine = A2UICatalogSchema(document) { id -> if (id == catalogId) this else lookup(id) }
    private val componentValues = (document["components"] ?: emptyMap<String, Any?>()).catalogObject("components").mapValues { (name, schema) -> A2UICatalogComponentDefinition(name, schema.catalogObject("component $name"), engine) }
    private val functionValues = (document["functions"] ?: emptyMap<String, Any?>()).catalogObject("functions").mapValues { (name, schema) -> A2UICatalogFunctionDefinition(name, catalogId, schema.catalogObject("function $name"), engine) }
    val components: Map<String, A2UICatalogComponentDefinition> get() = componentValues.toMap()
    val functions: Map<String, A2UICatalogFunctionDefinition> get() = functionValues.toMap()
    fun component(name: String): A2UICatalogComponentDefinition? = componentValues[name]
    fun function(name: String): A2UICatalogFunctionDefinition? = functionValues[name]
    fun validateComponent(raw: Map<String, Any?>, defaultFunctionCatalogId: String? = null): String? {
        val name = raw["component"] as? String ?: return "Component must use root-flat component type"
        val component = component(name) ?: return "Unknown component '$name' in catalog '$catalogId'"
        if (raw.containsKey("@catalogId") && raw["@catalogId"] != catalogId) return "Component catalog does not match '$catalogId'"
        return component.validate(raw, defaultFunctionCatalogId)
    }
    fun validateFunction(raw: Map<String, Any?>, caller: String = "renderer", userActivated: Boolean = false, defaultFunctionCatalogId: String? = catalogId, resolved: Boolean = false): A2UICatalogFunctionDefinition {
        val name = raw["@call"] as? String ?: throw A2UICatalogException("Function call requires @call")
        val function = function(name) ?: throw A2UICatalogException("Unknown function '$name' in catalog '$catalogId'")
        function.permissionError(caller, userActivated)?.let { throw A2UICatalogException(it) }
        validateFunctionSchema(raw, function, caller, userActivated, defaultFunctionCatalogId, resolved)?.let { throw A2UICatalogException(it) }
        return function
    }
    internal fun validateFunctionSchema(raw: Map<String, Any?>, function: A2UICatalogFunctionDefinition, caller: String, userActivated: Boolean, defaultFunctionCatalogId: String? = catalogId, resolved: Boolean = false): String? {
        if (raw.containsKey("catalogId") && raw["catalogId"] != catalogId) return "Function catalog mismatch"
        val common = mapOf("\$ref" to "common_types.json#/\$defs/FunctionCommon")
        return engine.error(mapOf("allOf" to listOf(common, function.schema), "unevaluatedProperties" to false), raw, caller = caller, userActivated = userActivated, defaultFunctionCatalogId = defaultFunctionCatalogId, resolved = resolved)
    }
    internal fun check() {
        checkCatalogDocument(this)
    }
}
