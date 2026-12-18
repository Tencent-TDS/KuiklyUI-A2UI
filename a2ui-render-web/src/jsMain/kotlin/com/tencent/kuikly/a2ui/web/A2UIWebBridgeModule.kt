package com.tencent.kuikly.a2ui.web

import com.tencent.kuikly.core.render.web.export.KuiklyRenderBaseModule
import com.tencent.kuikly.core.render.web.ktx.KuiklyRenderCallback

internal class A2UIWebBridgeModule(private val state: WebState) : KuiklyRenderBaseModule() {
    override fun call(method: String, params: Any?, callback: KuiklyRenderCallback?): Any? {
        if (state.destroyed) return null
        val payload = params?.toString() ?: ""
        return when (method) {
            "rpcEnvelope" -> { state.emit("rpcEnvelope", payload); null }
            "contentHeightChanged" -> { state.emit("contentHeightChanged", payload); null }
            "actionCallback" -> null
            "openUrl" -> { state.emit("openUrl", payload); null }
            "executeFunctionCall" -> {
                val name = payload.substringBefore('\n')
                val args = payload.substringAfter('\n', "{}")
                if (name == "openUrl") {
                    val data = com.tencent.kuikly.core.nvi.serialization.json.JSONObject(args)
                    state.emit("openUrl", data.optString("url"))
                    null
                } else state.request(method, payload)
            }
            else -> state.request(method, payload)
        }
    }
}
