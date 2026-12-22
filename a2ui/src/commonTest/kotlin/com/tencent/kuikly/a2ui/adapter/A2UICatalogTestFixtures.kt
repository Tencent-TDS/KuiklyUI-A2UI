package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType

internal object A2UICatalogTestFixtures {
    val basicComponents = setOf(
        "Text", "Image", "Icon", "Video", "AudioPlayer", "Row", "Column", "List", "Card",
        "Tabs", "Modal", "Divider", "Button", "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput",
    )

    fun withFunctions(catalogId: String, functions: Map<String, String>): A2UICapabilityRegistry =
        A2UICapabilityRegistry.bundled().apply {
            register(catalogId, components = basicComponents, functions = functions.keys)
            basicComponents.forEach { name ->
                A2UICustomViewRegistry.registerCatalog(catalogId, name, A2UIComponentMapper.mapComponentName(name))
            }
            functions.forEach { (name, type) ->
                registerFunction(A2UICustomFunctionDescriptor(
                    name, returnType(type), A2UIFunctionInvokeMode.SYNC, catalogId,
                    allowedCallers = "rendererOrAgent", hasLocalImplementation = false,
                ))
            }
        }

    fun returnType(type: String): A2UIFunctionReturnType = when (type) {
        "string" -> A2UIFunctionReturnType.STRING
        "number" -> A2UIFunctionReturnType.NUMBER
        "boolean" -> A2UIFunctionReturnType.BOOLEAN
        "object" -> A2UIFunctionReturnType.OBJECT
        "array" -> A2UIFunctionReturnType.ARRAY
        "validationResult" -> A2UIFunctionReturnType.VALIDATION_RESULT
        "void" -> A2UIFunctionReturnType.VOID
        else -> A2UIFunctionReturnType.ANY
    }

    fun registerFormalFunctions(registry: A2UICapabilityRegistry) {
        val catalogId = "demo_custom_catalog_v1_0.json"
        mapOf("getGreeting" to "string", "formatPhone" to "string", "isVip" to "boolean",
            "calculateDiscount" to "number", "logEvent" to "void", "buildSummary" to "string").forEach { (name, type) ->
            registry.registerFunction(A2UICustomFunctionDescriptor(name, returnType(type), A2UIFunctionInvokeMode.SYNC,
                catalogId, allowedCallers = if (name == "logEvent") "rendererOnly" else "rendererOrAgent",
                requiresUserActivation = name == "logEvent", hasLocalImplementation = false))
        }
    }

    fun bindLocal(catalogId: String, name: String, spec: String) {
        val descriptor = requireNotNull(A2UICustomFunctionDescriptor.parseSpec(name, spec))
        A2UICustomFunctionRegistry.register(descriptor.copy(catalogId = catalogId, hasLocalImplementation = true))
    }
}
