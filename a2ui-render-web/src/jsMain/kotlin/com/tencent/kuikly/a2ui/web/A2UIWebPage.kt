package com.tencent.kuikly.a2ui.web

import com.tencent.kuikly.a2ui.dsl.embed.A2UISurface
import com.tencent.kuikly.a2ui.dsl.embed.A2UISurfaceDSLView
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.nvi.serialization.json.JSONObject
import com.tencent.kuikly.core.pager.IPagerLayoutEventObserver
import com.tencent.kuikly.core.pager.Pager

internal const val WEB_PAGE = "a2ui_web_surface"
internal val webStates = mutableMapOf<String, WebState>()

internal class WebState(
    val emit: (String, String) -> Unit,
    val request: (String, String) -> String?,
    val catalogs: com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry,
) {
    var surface: A2UISurfaceDSLView? = null
    var destroyed = false
    var contentHeight = -1f
}

internal class A2UIWebPage : Pager(), IPagerLayoutEventObserver {
    private lateinit var state: WebState

    override fun didInit() {
        state = requireNotNull(webStates[pageData.params.optString("a2uiWebId")])
        super.didInit()
        addPagerLayoutEventObserver(this)
    }

    override fun body(): ViewBuilder = {
        val host = this@A2UIWebPage.state
        A2UISurface {
            host.surface = this
            attr {
                width(this@A2UIWebPage.pageData.pageViewWidth)
                catalogs(host.catalogs)
            }
            event {
                onError { host.emit("error", it) }
                action { surfaceId, tag, actionJson ->
                    host.emit("action", JSONObject().apply {
                        put("surfaceId", surfaceId)
                        put("tag", tag)
                        put("action", JSONObject(actionJson))
                    }.toString())
                }
                openUrl { host.emit("openUrl", it) }
                dataModelChanged { snapshot, changedKey ->
                    host.emit("dataModelChanged", JSONObject().apply {
                        put("snapshot", JSONObject(snapshot))
                        put("changedKey", changedKey)
                    }.toString())
                }
            }
        }
    }

    override fun onReceivePagerEvent(pagerEvent: String, eventData: JSONObject) {
        if (state.destroyed) return
        super.onReceivePagerEvent(pagerEvent, eventData)
        val surface = state.surface ?: return
        val data = eventData.optString("data")
        state.bindRpc()
        when (pagerEvent) {
            "a2ui_web_write" -> surface.writeStream(data)
            "a2ui_web_finish" -> surface.finishStream()
            "a2ui_web_rpcTick" -> com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.expireRpcRequests(surface.instanceId)
            "a2ui_web_reset" -> {
                surface.resetStream()
                state.bindRpc()
            }
            "a2ui_web_theme" -> surface.setTheme(data)
            "a2ui_web_clearTheme" -> surface.clearTheme()
            "a2ui_web_colorMode" -> surface.setColorMode(data)
            PAGER_EVENT_ROOT_VIEW_SIZE_CHANGED -> surface.attr { width(this@A2UIWebPage.pageData.pageViewWidth) }
        }
    }

    override fun onPagerWillCalculateLayoutFinish() {}
    override fun onPagerCalculateLayoutFinish() {}
    override fun onPagerDidLayout() {
        val host = state
        if (host.destroyed) return
        val height = host.surface?.flexNode?.layoutFrame?.height ?: return
        if (height.isFinite() && height >= 0f && height != host.contentHeight) {
            host.contentHeight = height
            host.emit("contentHeightChanged", height.toString())
        }
    }
}
