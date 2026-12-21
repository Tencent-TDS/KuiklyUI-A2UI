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
import com.tencent.kuikly.core.render.web.expand.components.KRVideoView
import com.tencent.kuikly.core.render.web.expand.components.KRView
import com.tencent.kuikly.core.render.web.export.IKuiklyRenderViewExport
import com.tencent.kuikly.core.render.web.export.IKuiklyRenderViewPropExternalHandler
import com.tencent.kuikly.core.render.web.ktx.SizeI
import com.tencent.kuikly.core.render.web.runtime.web.expand.KuiklyRenderViewDelegator
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLMediaElement
import org.w3c.dom.HTMLVideoElement
import org.w3c.dom.events.Event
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
    rpcSpecs: String,
) {
    private val id = "a2ui_web_${nextId++}"
    private val state = WebState({ event, payload ->
        if (!isDestroyed()) onEvent(event, payload)
    }, onRequest, rpcCatalogs(rpcSpecs))
    private var rpcTimer: Int? = null
    private val mediaViews = mutableSetOf<A2UIWebMediaView>()
    private val modalViews = mutableSetOf<A2UIWebModalView>()
    private val initialOverflow = container.style.getPropertyValue("overflow")
    private val initialOverflowPriority = container.style.getPropertyPriority("overflow")
    private val initialZIndex = container.style.getPropertyValue("z-index")
    private val delegate = KuiklyRenderViewDelegator(object : KuiklyRenderViewDelegatorDelegate {
        override fun registerExternalRenderView(kuiklyRenderExport: IKuiklyRenderExport) {
            kuiklyRenderExport.renderViewExport("KRAudioView", renderViewExportCreator = { createMedia(false) })
            kuiklyRenderExport.renderViewExport("KRVideoView", renderViewExportCreator = { createMedia(true) })
            kuiklyRenderExport.renderViewExport("KRModalView", renderViewExportCreator = {
                A2UIWebModalView(container, { view ->
                    modalViews.remove(view)
                    if (modalViews.isEmpty()) {
                        container.style.setProperty("overflow", initialOverflow, initialOverflowPriority)
                        container.style.setProperty("z-index", initialZIndex)
                    }
                }).also { modalViews.add(it) }
            })
        }

        override fun registerViewExternalPropHandler(kuiklyRenderExport: IKuiklyRenderExport) {
            kuiklyRenderExport.viewPropExternalHandlerExport(A2UIWebImageProps)
        }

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
                "nativeBuild" to 2,
                "activityWidth" to window.innerWidth,
                "activityHeight" to window.innerHeight,
                "param" to mapOf("is_H5" to "1", "a2uiWebId" to id),
            ), SizeI(width, height))
            delegate.onResume()
            if (rpcSpecs != "[]") rpcTimer = window.setInterval({
                if (!state.destroyed) send("a2ui_web_rpcTick")
            }, 100)
        } catch (error: Throwable) {
            destroy()
            throw error
        }
    }

    private fun createMedia(video: Boolean): A2UIWebMediaView {
        return A2UIWebMediaView(video, { message -> state.emit("error", message) }, { mediaViews.remove(it) }).also { mediaViews.add(it) }
    }

    private fun releaseMedia() {
        mediaViews.toList().forEach { it.onDestroy() }
        modalViews.toList().forEach { it.onDestroy() }
    }

    private fun isDestroyed(): Boolean = state.destroyed

    private fun send(name: String, data: String = "") {
        check(!state.destroyed) { "A2UI surface has been destroyed" }
        delegate.sendEvent(name, mapOf("data" to data))
    }

    fun writeStream(chunk: String) = send("a2ui_web_write", chunk)
    fun finishStream() = send("a2ui_web_finish")
    fun reset() { check(!state.destroyed); releaseMedia(); send("a2ui_web_reset") }
    fun setTheme(tokensJson: String) = send("a2ui_web_theme", tokensJson)
    fun clearTheme() = send("a2ui_web_clearTheme")
    fun setColorMode(mode: String) = send("a2ui_web_colorMode", mode)
    fun pause() { check(!state.destroyed); mediaViews.forEach { it.pause() }; delegate.onPause() }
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
    private fun <T> withRpc(action: (String) -> T): T {
        check(!state.destroyed) { "A2UI surface has been destroyed" }
        val instanceId = requireNotNull(state.surface?.instanceId) { "Surface is not ready" }
        val previous = BridgeManager.currentPageId
        try {
            BridgeManager.currentPageId = A2UIBridgeManager.getHostPagerIdForDsl(instanceId) ?: previous
            state.bindRpc()
            return action(instanceId)
        } finally { BridgeManager.currentPageId = previous }
    }

    fun invokeAgentFunction(surfaceId: String, name: String, argsJson: String, timeoutMs: Int, catalogId: String, completion: (String) -> Unit): String? = withRpc { instanceId ->
        val descriptor = state.catalogs.resolveFunction(name, catalogId)
        state.catalogs.registerFunction(descriptor.copy(hasLocalImplementation = false))
        try {
            A2UIBridgeManager.invokeAgentFunctionJson(instanceId, surfaceId, name, argsJson,
                timeoutMs.toLong(), completion, catalogId)
        } finally { state.catalogs.registerFunction(descriptor) }
    }

    fun respondRendererFunction(surfaceId: String, requestId: String, resultJson: String) = withRpc { instanceId ->
        A2UIBridgeManager.respondToAgentJson(instanceId, surfaceId, requestId, resultJson)
    }

    fun failRendererFunction(surfaceId: String, requestId: String, code: String, message: String) = withRpc { instanceId ->
        A2UIBridgeManager.failAgentRequestJson(instanceId, surfaceId, requestId, code, message, null)
    }

    fun destroy() {
        if (state.destroyed) return
        rpcTimer?.let(window::clearInterval)
        rpcTimer = null
        state.destroyed = true
        try { releaseMedia(); delegate.onDetach() } finally {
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
    rpcSpecs: String = "[]",
): A2UIWebSurface {
    require(width > 0 && height > 0) { "Container dimensions must be positive" }
    return A2UIWebSurface(container, width, height, onEvent, onRequest, rpcSpecs)
}

private class A2UIWebMediaView(
    private val video: Boolean,
    private val report: (String) -> Unit,
    private val removed: (A2UIWebMediaView) -> Unit,
    private val backing: IKuiklyRenderViewExport = if (video) KRVideoView() else KRView(),
) : IKuiklyRenderViewExport by backing {
    private val media = if (video) backing.ele as HTMLMediaElement else document.createElement("audio") as HTMLMediaElement
    private var destroyed = false
    private var source = ""
    private var generation = 0
    private val errorListener: (Event) -> Unit = {
        if (!destroyed) fail("Media could not be loaded (code ${media.error?.code ?: 0})")
    }
    private val loadedListener: (Event) -> Unit = {
        if (!destroyed) {
            backing.ele.removeAttribute("data-a2ui-media-error")
            if (video) media.title = ""
        }
    }

    init {
        media.controls = true
        media.autoplay = false
        media.preload = "metadata"
        media.style.setProperty("pointer-events", "auto")
        media.setAttribute("data-a2ui-media", if (video) "video" else "audio")
        if (video) {
            media.setAttribute("playsinline", "")
        } else {
            media.style.width = "100%"
            media.style.height = "100%"
            backing.ele.appendChild(media)
        }
        media.addEventListener("error", errorListener)
        media.addEventListener("loadedmetadata", loadedListener)
    }

    override fun setProp(propKey: String, propValue: Any): Boolean {
        if (destroyed) return true
        when (propKey) {
            "src" -> {
                val next = propValue.toString()
                if (next != source) {
                    generation++
                    media.pause()
                    backing.ele.removeAttribute("data-a2ui-media-error")
                    source = next
                    if (next.isEmpty()) media.removeAttribute("src") else media.src = next
                    media.load()
                }
            }
            "posterUrl" -> if (video) {
                val poster = propValue.toString()
                if (poster.isEmpty()) media.removeAttribute("poster") else (media as HTMLVideoElement).poster = poster
            }
            "a2uiMediaDescription" -> {
                media.setAttribute("aria-label", propValue.toString())
                media.title = propValue.toString()
            }
            "playControl" -> {
                val value = (propValue as? Number)?.toInt() ?: 0
                when {
                    value == if (video) 2 else 1 -> play()
                    value == if (video) 3 else 2 -> pause()
                    value == if (video) 4 else 3 -> { pause(); media.currentTime = 0.0 }
                }
            }
            else -> return backing.setProp(propKey, propValue)
        }
        return true
    }

    override fun resetProp(propKey: String): Boolean = when (propKey) {
        "src", "posterUrl", "a2uiMediaDescription" -> setProp(propKey, "")
        "playControl" -> { pause(); true }
        else -> backing.resetProp(propKey)
    }

    private fun play() {
        val current = generation
        val promise = media.asDynamic().play()
        if (promise != null) promise.catch { error: dynamic ->
            if (!destroyed && current == generation && error?.name != "AbortError") {
                fail("Playback failed: ${error?.message ?: "browser rejected playback"}")
            }
        }
    }

    fun pause() { generation++; media.pause() }

    private fun fail(message: String) {
        val kind = if (video) "Video" else "AudioPlayer"
        backing.ele.setAttribute("data-a2ui-media-error", message)
        media.title = message
        report("$kind: $message ($source)")
    }

    override fun onDestroy() {
        if (destroyed) return
        destroyed = true
        generation++
        media.removeEventListener("error", errorListener)
        media.removeEventListener("loadedmetadata", loadedListener)
        media.pause()
        media.removeAttribute("src")
        if (video) media.removeAttribute("poster")
        media.load()
        backing.onDestroy()
        removed(this)
    }
}

private object A2UIWebImageProps : IKuiklyRenderViewPropExternalHandler {
    override fun setViewExternalProp(renderViewExport: IKuiklyRenderViewExport, propKey: String, propValue: Any): Boolean {
        if (propKey == "a2uiHidden") {
            val hidden = propValue == true || propValue == 1 || propValue == "true" || propValue == "1"
            val element = renderViewExport.ele
            if (hidden) {
                element.setAttribute("inert", "")
                element.setAttribute("aria-hidden", "true")
                (element as? HTMLElement)?.style?.setProperty("visibility", "hidden")
                val active = document.activeElement
                if (active != null && element.contains(active)) (active as? HTMLElement)?.blur()
            } else {
                element.removeAttribute("inert")
                element.removeAttribute("aria-hidden")
                (element as? HTMLElement)?.style?.removeProperty("visibility")
            }
            return true
        }
        if (propKey == "a2uiSvgPath") {
            val element = renderViewExport.ele
            if (propValue.toString().isEmpty()) {
                element.querySelector("svg[data-a2ui-icon]")?.let { it.parentNode?.removeChild(it) }
                return true
            }
            val namespace = "http://www.w3.org/2000/svg"
            val svg = element.querySelector("svg[data-a2ui-icon]") ?: document.createElementNS(namespace, "svg").also {
                it.setAttribute("data-a2ui-icon", "")
                it.setAttribute("viewBox", "0 0 24 24")
                it.setAttribute("width", "100%")
                it.setAttribute("height", "100%")
                it.setAttribute("aria-hidden", "true")
                element.appendChild(it)
            }
            val path = svg.querySelector("path") ?: document.createElementNS(namespace, "path").also {
                it.setAttribute("fill", "currentColor")
                svg.appendChild(it)
            }
            path.setAttribute("d", propValue.toString())
            return true
        }
        if (propKey != "a2uiObjectFit" && propKey != "a2uiImageDescription") return false
        val image = renderViewExport.ele.querySelector("img") as? HTMLElement ?: return false
        if (propKey == "a2uiImageDescription") {
            image.setAttribute("alt", propValue.toString())
        } else {
            val fit = propValue.toString()
            if (fit !in setOf("contain", "cover", "fill", "none", "scale-down")) return false
            image.style.setProperty("object-fit", fit)
            image.style.setProperty("object-position", "50% 50%")
        }
        return true
    }

    override fun resetViewExternalProp(renderViewExport: IKuiklyRenderViewExport, propKey: String): Boolean {
        if (propKey == "a2uiHidden") return setViewExternalProp(renderViewExport, propKey, false)
        if (propKey == "a2uiSvgPath") {
            renderViewExport.ele.querySelector("svg[data-a2ui-icon]")?.let { it.parentNode?.removeChild(it) }
            return true
        }
        if (propKey != "a2uiObjectFit" && propKey != "a2uiImageDescription") return false
        val image = renderViewExport.ele.querySelector("img") as? HTMLElement ?: return false
        if (propKey == "a2uiImageDescription") image.removeAttribute("alt")
        else image.style.removeProperty("object-fit")
        return true
    }
}
