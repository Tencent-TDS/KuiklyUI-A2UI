package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.catalog.A2UIBundledCatalogs
import com.tencent.kuikly.a2ui.catalog.A2UICatalogRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.parser.SimpleJsonParser

internal object A2UICatalogTestFixtures {
    fun withFunctions(catalogId: String, functions: Map<String, String>): A2UICatalogRegistry {
        val document = SimpleJsonParser.parse(A2UIBundledCatalogs.officialBasicDocument)!!.toMutableMap()
        document["catalogId"] = catalogId
        document["\$id"] = catalogId
        @Suppress("UNCHECKED_CAST")
        val definitions = (document["functions"] as Map<String, Any?>).toMutableMap()
        functions.forEach { (name, returnType) ->
            definitions[name] = mapOf(
                "type" to "object", "returnType" to returnType, "allowedCallers" to "rendererOrAgent",
                "properties" to mapOf("@call" to mapOf("const" to name), "args" to mapOf("type" to "object")),
                "required" to listOf("@call", "args"),
            )
        }
        document["functions"] = definitions
        @Suppress("UNCHECKED_CAST")
        val defs = (document["\$defs"] as Map<String, Any?>).toMutableMap()
        defs["anyFunction"] = mapOf("oneOf" to definitions.keys.map { mapOf("\$ref" to "#/functions/$it") })
        document["\$defs"] = defs
        return A2UICatalogRegistry.bundled().apply { register(A2UIJsonValue.buildJsonString(document)) }
    }

    fun bindLocal(catalogId: String, name: String, spec: String) {
        val descriptor = requireNotNull(A2UICustomFunctionDescriptor.parseSpec(name, spec))
        A2UICustomFunctionRegistry.register(descriptor.copy(catalogId = catalogId, hasLocalImplementation = true))
    }
}
