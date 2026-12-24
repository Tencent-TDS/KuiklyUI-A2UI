package com.tencent.kuikly.a2ui.demo.pages

import com.tencent.kuikly.a2ui.adapter.A2UIIconRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType

/** Called on the Kuikly context; UI callbacks must dispatch back to the main queue. */
object A2UIComposeIosHost {
    @Throws(Exception::class)
    fun setDefaultTheme(tokens: String) = A2UIComposeDemoHost.setDefaultTheme(tokens)

    @Throws(Exception::class)
    fun setColorMode(mode: String) = A2UIComposeDemoHost.setColorMode(mode)

    fun registerIcons(icons: Map<String, String>) {
        A2UIComposeDemoHost.iconUris = A2UIComposeDemoHost.iconUris + icons
        A2UIIconRegistry.registerIcons(icons)
    }

    fun unregisterIcons(names: List<String>) {
        A2UIComposeDemoHost.iconUris = A2UIComposeDemoHost.iconUris - names.toSet()
        names.forEach(A2UIIconRegistry::unregisterIcon)
    }

    fun installFunctions(handler: (String, String) -> Any?) {
        val types = mapOf("getGreeting" to A2UIFunctionReturnType.STRING, "formatPhone" to A2UIFunctionReturnType.STRING,
            "isVip" to A2UIFunctionReturnType.BOOLEAN, "calculateDiscount" to A2UIFunctionReturnType.NUMBER,
            "logEvent" to A2UIFunctionReturnType.VOID, "buildSummary" to A2UIFunctionReturnType.STRING)
        types.forEach { (name, type) ->
            A2UICustomFunctionRegistry.register(A2UICustomFunctionDescriptor(name, type, A2UIFunctionInvokeMode.SYNC,
                catalogId = "demo_custom_catalog_v1_0.json", requiresUserActivation = name == "logEvent",
                allowedCallers = if (name == "getGreeting") "rendererOrAgent" else "rendererOnly"))
        }
        A2UIComposeDemoHost.invokeFunction = { name, args, spec ->
            val descriptor = requireNotNull(A2UICustomFunctionDescriptor.parseSpec(name, spec))
            require(descriptor.catalogId == "demo_custom_catalog_v1_0.json" && name in types)
            handler(name, args)
        }
    }
}
