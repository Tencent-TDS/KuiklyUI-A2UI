package com.tencent.kuikly.a2ui.web

import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.core.nvi.serialization.json.JSONArray

internal fun rpcCatalogs(specs: String): A2UICapabilityRegistry {
    val registry = A2UICapabilityRegistry.bundled()
    val array = JSONArray(specs)
    for (index in 0 until array.length()) {
        val json = array.optJSONObject(index) ?: error("Invalid RPC function descriptor")
        val descriptor = A2UICustomFunctionDescriptor.parseSpec(json.optString("name"), json.toString())
            ?: error("Invalid RPC function descriptor")
        registry.registerFunction(descriptor)
    }
    return registry
}

internal fun WebState.bindRpc() {
    val instanceId = surface?.instanceId ?: return
    A2UIBridgeManager.preferHostRpcHandler(instanceId, true)
    A2UIBridgeManager.setRendererFunctionJsonHandler(instanceId) { json ->
        if (!destroyed) emit("rendererFunctionCall", json)
    }
}
