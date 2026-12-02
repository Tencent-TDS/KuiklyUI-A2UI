package com.tencent.kuikly.a2ui.catalog

class A2UICatalogFunctionDefinition internal constructor(
    val name: String,
    val catalogId: String,
    val schema: Map<String, Any?>,
    private val engine: A2UICatalogSchema,
) {
    val returnType: String = schema["returnType"] as? String ?: throw A2UICatalogException("Function '$name' requires returnType")
    val allowedCallers: String = if (schema.containsKey("allowedCallers")) schema["allowedCallers"] as? String ?: throw A2UICatalogException("allowedCallers must be a string") else "rendererOnly"
    val requiresUserActivation: Boolean = if (schema.containsKey("requiresUserActivation")) schema["requiresUserActivation"] as? Boolean ?: throw A2UICatalogException("requiresUserActivation must be boolean") else false
    val argsSchema: Map<String, Any?> = (schema["properties"].catalogObject("function properties")["args"] ?: mapOf("type" to "object", "additionalProperties" to false)).catalogObject("args schema")
    val metadata: Map<String, Any?> get() = snapshotMap(mapOf("name" to name, "catalogId" to catalogId, "returnType" to returnType, "allowedCallers" to allowedCallers, "requiresUserActivation" to requiresUserActivation, "args" to argsSchema))
    fun permissionError(caller: String, userActivated: Boolean): String? {
        if (caller !in setOf("renderer", "agent")) return "Unknown caller '$caller'"
        if (allowedCallers == "rendererOnly" && caller != "renderer" || allowedCallers == "agentOnly" && caller != "agent") return "Caller '$caller' is not allowed for '$name'"
        if (requiresUserActivation && !userActivated) return "Function '$name' requires user activation"
        return null
    }
    fun prepareArguments(resolvedArgs: Map<String, Any?>): Map<String, Any?> {
        val arguments = engine.arguments(argsSchema, resolvedArgs).catalogObject("resolved arguments")
        engine.error(argsSchema, arguments, resolved = true)?.let { throw A2UICatalogException(it) }
        return arguments
    }
    fun validateArguments(resolvedArgs: Map<String, Any?>): String? = try { prepareArguments(resolvedArgs); null } catch (error: A2UICatalogException) { error.message }
    fun validateReturn(value: Any?): String? {
        if (returnType == "any") return try { snapshot(value); null } catch (error: A2UICatalogException) { error.message }
        if (returnType == "void") return if (value == null || value == Unit) null else "Function '$name' must return void"
        if (returnType == "validationResult") return engine.error(mapOf("type" to "object", "properties" to mapOf("valid" to mapOf("type" to "boolean"), "code" to mapOf("type" to "string"), "message" to mapOf("type" to "string"), "severity" to mapOf("enum" to listOf("error", "warning", "info"))), "required" to listOf("valid"), "additionalProperties" to false), value, resolved = true)
        return engine.error(mapOf("type" to returnType), value, resolved = true)
    }
}
