package com.tencent.kuikly.a2ui.web

import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager
import com.tencent.kuikly.a2ui.bridge.A2UIKotlinMethod
import com.tencent.kuikly.core.setIsIgnoreRenderViewForFlatLayer
import com.tencent.kuikly.core.manager.BridgeManager
import com.tencent.kuikly.core.nvi.registerCallNative
import com.tencent.kuikly.core.render.web.IKuiklyRenderExport
import com.tencent.kuikly.core.render.web.context.KuiklyRenderCoreExecuteMode
import com.tencent.kuikly.core.render.web.exception.ErrorReason
import com.tencent.kuikly.core.render.web.expand.KuiklyRenderViewDelegatorDelegate
import com.tencent.kuikly.core.render.web.ktx.SizeI
import com.tencent.kuikly.core.render.web.runtime.web.expand.KuiklyRenderViewDelegator
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import kotlin.js.JsExport

private var installed = false
private var nextId = 0

private fun installBridge() {
    if (installed) return
    val host = window.asDynamic()
    require(host.callKotlinMethod == null) { "A different Kuikly runtime already owns callKotlinMethod" }
    var namespace = host
    for (name in arrayOf("com", "tencent", "kuikly", "core", "nvi")) {
        if (namespace[name] == null) namespace[name] = js("({})")
        namespace = namespace[name]
    }
    require(namespace.registerCallNative == null) { "A different Kuikly runtime already owns registerCallNative" }
    namespace.registerCallNative = ::registerCallNative
    host.callKotlinMethod = { methodId: Int, arg0: Any?, arg1: Any?, arg2: Any?, arg3: Any?, arg4: Any?, arg5: Any? ->
        BridgeManager.callKotlinMethod(methodId, arg0, arg1, arg2, arg3, arg4, arg5)
    }
    setIsIgnoreRenderViewForFlatLayer(true)
    if (!BridgeManager.isDidInit()) BridgeManager.init(true)
    BridgeManager.registerPageRouter(WEB_PAGE) { A2UIWebPage() }
    installed = true
}

@JsExport
class A2UIWebSurface internal constructor(
    private val container: HTMLElement,
    width: Int,
    height: Int,
    onEvent: (String, String) -> Unit,
    onRequest: (String, String) -> String?,
) {
    private val id = "a2ui_web_${nextId++}"
    private val state = WebState({ event, payload ->
        if (!isDestroyed()) onEvent(event, payload)
    }, onRequest)
    private val delegate = KuiklyRenderViewDelegator(object : KuiklyRenderViewDelegatorDelegate {
        override fun registerExternalModule(kuiklyRenderExport: IKuiklyRenderExport) {
            kuiklyRenderExport.moduleExport("A2UIBridgeModule") { A2UIWebBridgeModule(state) }
        }

        override fun onUnhandledException(throwable: Throwable, errorReason: ErrorReason, executeMode: KuiklyRenderCoreExecuteMode) {
            state.emit("error", "$errorReason: ${throwable.message}")
        }

        override fun onPageLoadComplete(isSuccess: Boolean, errorReason: ErrorReason?, executeMode: KuiklyRenderCoreExecuteMode) {
            if (isSuccess) state.emit("ready", "") else state.emit("error", errorReason.toString())
        }
    })

    init {
        installBridge()
        container.style.width = "${width}px"
        container.style.height = "${height}px"
        webStates[id] = state
        try {
            delegate.onAttach(container, WEB_PAGE, mapOf(
                "statusBarHeight" to 0,
                "activityWidth" to width,
                "activityHeight" to height,
                "param" to mapOf("is_H5" to "1", "a2uiWebId" to id),
            ), SizeI(width, height))
            delegate.onResume()
        } catch (error: Throwable) {
            destroy()
            throw error
        }
    }

    private fun isDestroyed(): Boolean = state.destroyed

    private fun send(name: String, data: String = "") {
        check(!state.destroyed) { "A2UI surface has been destroyed" }
        delegate.sendEvent(name, mapOf("data" to data))
    }

    fun writeStream(chunk: String) = send("a2ui_web_write", chunk)
    fun finishStream() = send("a2ui_web_finish")
    fun reset() = send("a2ui_web_reset")
    fun setTheme(tokensJson: String) = send("a2ui_web_theme", tokensJson)
    fun clearTheme() = send("a2ui_web_clearTheme")
    fun setColorMode(mode: String) = send("a2ui_web_colorMode", mode)
    fun pause() { check(!state.destroyed); delegate.onPause() }
    fun resume() { check(!state.destroyed); delegate.onResume() }
    fun resize(width: Int, height: Int) {
        check(!state.destroyed)
        require(width > 0 && height > 0)
        container.style.width = "${width}px"
        container.style.height = "${height}px"
        delegate.updateRootViewSize(width, height)
    }
    fun pickerResult(tag: Int, value: String) {
        check(!state.destroyed)
        val instanceId = state.surface?.instanceId ?: return
        A2UIBridgeManager.callKotlinMethod(A2UIKotlinMethod.PICKER_RESULT, instanceId, "$tag|$value", null)
    }
    fun destroy() {
        if (state.destroyed) return
        state.destroyed = true
        try { delegate.onDetach() } finally {
            state.surface = null
            webStates.remove(id)
        }
    }
}

@JsExport
fun mountA2UI(
    container: HTMLElement,
    width: Int,
    height: Int,
    onEvent: (String, String) -> Unit,
    onRequest: (String, String) -> String?,
): A2UIWebSurface {
    require(width > 0 && height > 0) { "Container dimensions must be positive" }
    return A2UIWebSurface(container, width, height, onEvent, onRequest)
}
