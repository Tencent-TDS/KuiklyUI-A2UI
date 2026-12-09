package com.tencent.kuikly.a2ui.agent.ui

import android.content.Context
import android.graphics.Color
import android.util.Log
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.EditText
import android.widget.Button
import android.widget.LinearLayout
import com.tencent.kuikly.a2ui.agent.BuildConfig
import com.tencent.kuikly.a2ui.agent.ChatViewModel
import com.tencent.kuikly.a2ui.agent.data.RendererBinding
import com.tencent.kuikly.a2ui.agent.data.RpcCall
import com.tencent.kuikly.a2ui.agent.data.RpcDelivery
import org.json.JSONObject
import java.util.UUID
import com.tencent.kuikly.a2ui.agent.data.CardDocument
import com.tencent.kuikly.a2ui.agent.data.RendererCardAction
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceViewListener
import com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager

class A2UICardHostView(context: Context) : FrameLayout(context) {
    private var document: CardDocument? = null
    private var surface: A2UISurfaceView? = null
    private var renderedIdentity: Triple<String, String, Int>? = null
    private var generation = 0
    var retainSurfaceOnDetach: Boolean = false
    var renderingDeferred: Boolean = false
    private var retainable = false
    private var waitingForRender = false
    val hasRenderedContent: Boolean get() = (surface?.childCount ?: 0) > 0 && height > minimumHeight
    var cachedContentHeight: ((Int) -> Int)? = null
    var onContentMeasured: ((Int, Int) -> Unit)? = null
    var onContentResize: (() -> Unit)? = null
    var onAction: ((RendererCardAction) -> Unit)? = null
    var onOpenLink: ((String) -> Unit)? = null
    private var rpcModel: ChatViewModel? = null
    private var rpcSessionId = ""
    var rpcBinding: RendererBinding? = null
        private set
    var rpcReady: Boolean = false
        private set
    var onRpcCompletion: ((String) -> Unit)? = null
    var onRpcEnvelopeOutbound: ((String) -> Unit)? = null
    var onRpcInvocationStarted: ((String?) -> Unit)? = null
    var onRendererRpcHandled: ((String) -> Unit)? = null
    var deferRendererRpcResponses: Boolean = false
    private var rpcStatus: TextView? = null
    private var rpcDebugControls: LinearLayout? = null
    var rpcDebugEnabled: Boolean = false
        set(value) {
            field = value
            rpcDebugControls?.visibility = if (value) VISIBLE else GONE
        }
    private var rpcButtons = emptyList<Button>()
    private val deferredRpcResponses = linkedMapOf<String, () -> Unit>()

    private inline fun trace(event: () -> String) {
        if (BuildConfig.DEBUG && Log.isLoggable("A2UIChatTrace", Log.DEBUG)) Log.d("A2UIChatTrace", "host=${System.identityHashCode(this)} " +
            "card=${document?.id} revision=${document?.revision} status=${document?.status} " +
            "generation=$generation rendered=$renderedIdentity sdk=${surface?.instanceId} " +
            "attached=$isAttachedToWindow size=${width}x$height bounds=$top..$bottom " +
            "surfaceChildren=${surface?.childCount ?: 0} ${event()}")
    }

    fun connectRpc(model: ChatViewModel?, sessionId: String) {
        if (rpcModel === model && rpcSessionId == sessionId) return
        trace { "rpc.connect.changed modelChanged=${rpcModel !== model} sessionChanged=${rpcSessionId != sessionId}" }
        releaseSurface()
        rpcModel = model
        rpcSessionId = sessionId
    }

    fun rpcRegistered(binding: RendererBinding) {
        if (rpcBinding != binding || surface == null || !binding.matches(document)) return
        rpcReady = true
        trace { "rpc.registered" }
        rpcButtons.forEach { it.isEnabled = true }
        rpcStatus?.text = "RPC 已就绪 · getGreeting(name)"
    }

    fun rpcUnavailable(message: String) { rpcStatus?.text = message }

    fun rpcDiagnostics(): JSONObject = JSONObject().put("rendererId", rpcBinding?.rendererId)
        .put("sessionId", rpcBinding?.sessionId).put("cardId", rpcBinding?.cardId)
        .put("surfaceId", rpcBinding?.surfaceId).put("baseCardRevision", rpcBinding?.baseCardRevision)
        .put("sdkInstanceId", surface?.instanceId).put("registered", rpcReady)
        .put("attached", isAttachedToWindow).put("statusText", rpcStatus?.text?.toString())
        .put("nativeChildCount", surface?.childCount ?: 0).put("renderedIdentity", renderedIdentity?.toString())

    fun recoverRpcRuntime() {
        trace { "rpc.recover" }
        releaseSurface()
        if (isAttachedToWindow) render()
    }

    fun rpcUpdated(call: RpcCall) {
        val binding = rpcBinding ?: return
        if (!call.matches(binding)) return
        val response = call.response?.let(::JSONObject)
        val body = response?.optJSONObject(if (call.direction == "renderer_to_agent") "agentFunctionResponse" else "rendererFunctionResponse")
        rpcStatus?.text = if (body?.has("value") == true) "${call.status}: ${body.get("value")}" else
            "${call.status}${body?.optJSONObject("error")?.optString("code")?.let { ": $it" }.orEmpty()}"
        if (call.terminal) deferredRpcResponses.remove(call.functionCallId)
    }

    fun deliverRpc(delivery: RpcDelivery): Boolean {
        if (rpcBinding != delivery.binding || !delivery.binding.matches(document)) return false
        val view = surface ?: return false
        view.writeStream(delivery.envelope)
        return true
    }

    fun invokeAgentGreeting(name: String, timeoutMs: Long = 10000): Boolean {
        val binding = rpcBinding ?: return false
        val view = surface ?: return false
        if (!rpcReady || !isAttachedToWindow || !isShown || !binding.matches(document) || name.isBlank() || name.trim().length > 200) return false
        val args = JSONObject().put("name", name.trim()).toString()
        view.runOnContextThread {
            val requestId = A2UIBridgeManager.invokeAgentFunctionJson(instanceId = view.instanceId, surfaceId = binding.surfaceId,
                name = "getGreeting", argsJson = args, timeoutMs = timeoutMs, catalogId = RpcCall.CATALOG_ID,
                onCompleteJson = { response -> post {
                    if (rpcBinding == binding && surface === view && binding.matches(document)) {
                        val result = runCatching { JSONObject(response) }.getOrNull()
                        rpcStatus?.text = if (result?.has("result") == true) result.get("result").toString()
                            else "RPC ${result?.optJSONObject("error")?.optString("code") ?: "INVALID_RESPONSE"}"
                        onRpcCompletion?.invoke(response)
                    }
                } })
            post {
                if (rpcBinding == binding && surface === view && binding.matches(document)) {
                    if (requestId == null) rpcUnavailable("RPC SDK 实例尚未就绪，未发出调用")
                    onRpcInvocationStarted?.invoke(requestId)
                }
            }
        }
        return true
    }

    private fun installRpc(view: A2UISurfaceView, binding: RendererBinding) {
        view.rpcEnvelopeOutboundHandler = { envelope -> post {
            if (rpcBinding == binding && surface === view && binding.matches(document)) {
                onRpcEnvelopeOutbound?.invoke(envelope)
                rpcModel?.forwardRpc(binding, envelope)
            }
        } }
        view.runOnContextThread {
            A2UIBridgeManager.setRendererFunctionJsonHandler(view.instanceId) { requestJson ->
                val request = JSONObject(requestJson)
                val id = request.getString("requestId")
                val args = request.getJSONObject("args")
                val name = args.opt("name") as? String
                val valid = request.opt("surfaceId") == binding.surfaceId && request.opt("catalogId") == RpcCall.CATALOG_ID &&
                    request.opt("name") == "getGreeting" && args.length() == 1 && name != null &&
                    name.trim().isNotEmpty() && name.trim().length <= 200
                val respond = {
                    view.runOnContextThread {
                        if (valid) A2UIBridgeManager.respondToAgentJson(view.instanceId, binding.surfaceId, id,
                            JSONObject.quote("Hello, ${name!!.trim()}!"))
                        else A2UIBridgeManager.failAgentRequestJson(view.instanceId, binding.surfaceId, id,
                            "INVALID_ARGS", "Only getGreeting(name) with a literal name is allowed", null)
                    }
                }
                post {
                    if (rpcBinding == binding && surface === view && binding.matches(document)) {
                        onRendererRpcHandled?.invoke(requestJson)
                        if (deferRendererRpcResponses) deferredRpcResponses[id] = respond else respond()
                    }
                }
            }
        }
    }

    fun requestRendererGreeting(name: String, timeoutMs: Int = 10000): Boolean {
        val binding = rpcBinding ?: return false
        return rpcReady && rpcModel?.requestRendererGreeting(binding, name, timeoutMs) == true
    }

    fun flushDeferredRpcResponses() {
        deferredRpcResponses.values.toList().forEach { it() }
        deferredRpcResponses.clear()
    }

    private fun rpcControls(): LinearLayout = LinearLayout(context).apply {
        rpcDebugControls = this
        visibility = if (rpcDebugEnabled) VISIBLE else GONE
        orientation = LinearLayout.VERTICAL
        setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(12))
        val input = EditText(context).apply {
            hint = "RPC name"; setText("World"); isSingleLine = true
            contentDescription = "RPC name"
        }
        addView(input, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val outgoing = Button(context).apply {
            text = "Renderer → Agent"; contentDescription = "RPC Renderer to Agent"
            isEnabled = false; setOnClickListener { invokeAgentGreeting(input.text.toString()) }
        }
        val incoming = Button(context).apply {
            text = "Agent → Renderer"; contentDescription = "RPC Agent to Renderer"
            isEnabled = false; setOnClickListener { requestRendererGreeting(input.text.toString()) }
        }
        rpcButtons = listOf(outgoing, incoming)
        addView(outgoing); addView(incoming)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf("取消" to { rpcBinding?.let { rpcModel?.cancelRpc(it) } },
                "安全重试" to { rpcBinding?.let { rpcModel?.retryRpc(it) } },
                "查询" to { rpcBinding?.let { rpcModel?.queryRpc(it) } }).forEach { (label, action) ->
                addView(Button(context).apply { text = label; textSize = 11f; setOnClickListener { action() } },
                    LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
        })
        rpcStatus = TextView(context).apply {
            text = "RPC 实例注册中…"; textSize = 12f; setTextColor(muted)
            contentDescription = "RPC 状态与实例恢复"
            setOnClickListener { if (!rpcReady) { rpcModel?.resync(); recoverRpcRuntime() } }
        }
        addView(rpcStatus)
    }

    init {
        minimumHeight = context.dp(44)
        val contentInset = context.dp(0)
        setPadding(contentInset, contentInset, contentInset, contentInset)
        background = context.bubble(Color.WHITE, Color.rgb(230, 235, 232))
        addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            trace { "host.layout oldBounds=$oldTop..$oldBottom newBounds=$top..$bottom heightChanged=${bottom - top != oldBottom - oldTop}" }
            if ((surface?.childCount ?: 0) > 0) onContentMeasured?.invoke(width, height)
            if (bottom - top != oldBottom - oldTop && isAttachedToWindow) onContentResize?.invoke()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (document?.status == "ready" && (surface?.childCount ?: 0) == 0 &&
            MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY) {
            val cachedHeight = cachedContentHeight?.invoke(measuredWidth)?.takeIf { it > 0 }
                ?: if (retainSurfaceOnDetach) context.resources.displayMetrics.heightPixels / 2 else 0
            if (cachedHeight > measuredHeight) setMeasuredDimension(measuredWidth,
                resolveSize(cachedHeight, heightMeasureSpec))
        }
    }

    fun resumeRendering() {
        renderingDeferred = false
        if (waitingForRender && isAttachedToWindow) render()
    }

    fun bind(card: CardDocument) {
        trace { "host.bind nextCard=${card.id} nextRevision=${card.revision} documentEqual=${document == card}" }
        if (document?.id != card.id || document?.revision != card.revision || document?.replay != card.replay) {
            retainable = retainSurfaceOnDetach && ChatCardRetention.canRetain(card)
        }
        document = card
        surface?.destroyOnDetach = !retainable
        if (isAttachedToWindow) render()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        trace { "host.attached" }
        render()
    }

    override fun onDetachedFromWindow() {
        trace { "host.detached retained=$retainable" }
        if (!retainable) releaseSurface()
        super.onDetachedFromWindow()
    }

    private fun render() {
        val card = document ?: return
        val identity = Triple(card.id, card.surfaceId, card.revision)
        if (renderedIdentity == identity && surface != null) {
            trace { "surface.reuse" }
            return
        }
        if (renderingDeferred && card.replay.isNotEmpty()) {
            if (!waitingForRender) {
                releaseSurface()
                waitingForRender = true
            }
            trace { "surface.deferred" }
            return
        }
        val previous = renderedIdentity
        if (rpcModel == null && surface != null && previous?.first == card.id && previous.second == card.surfaceId && previous.third + 1 == card.revision && card.incrementalEnvelopes.isNotEmpty()) {
            trace { "surface.incremental count=${card.incrementalEnvelopes.size}" }
            card.incrementalEnvelopes.forEach { surface?.writeStream(it) }
            renderedIdentity = identity
            return
        }
        trace { "surface.rebuild identityChanged=${renderedIdentity != identity} surfaceMissing=${surface == null} " +
            "replayCount=${card.replay.size} rpcModelPresent=${rpcModel != null}" }
        releaseSurface()
        if (card.replay.isEmpty()) {
            trace { "surface.placeholder" }
            addView(TextView(context).apply {
                text = when (card.status) {
                    "failed" -> "卡片生成失败"
                    "cancelled" -> "已停止生成"
                    "ready" -> "Surface 已删除；已提交状态可恢复"
                    else -> "正在生成卡片…"
                }
                minimumHeight = this@A2UICardHostView.minimumHeight
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(8))
                setTextColor(muted)
                textSize = 14f
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL))
            return
        }
        val currentGeneration = generation
        val view = A2UISurfaceView(context).apply { destroyOnDetach = !retainable }
        surface = view
        renderedIdentity = identity
        trace { "surface.created" }
        val rpcEnabled = rpcModel != null && rpcSessionId.isNotEmpty() && card.status == "ready"
        if (rpcEnabled) rpcBinding = RendererBinding(UUID.randomUUID().toString(), rpcSessionId,
            card.id, card.surfaceId, card.revision)
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(view, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            if (rpcEnabled) addView(rpcControls())
        }
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        try {
            view.setListener(object : A2UISurfaceViewListener {
                override fun onError(message: String) {
                    post {
                        trace { "surface.error callbackGeneration=$currentGeneration accepted=${generation == currentGeneration && isAttachedToWindow}" }
                        if (generation == currentGeneration) {
                            releaseSurface()
                            addView(TextView(context).apply {
                                text = "卡片暂时无法显示，请重新连接恢复"
                                textSize = 14f
                                setTextColor(muted)
                            })
                        }
                    }
                }
                override fun onAction(surfaceId: String, tag: Int, action: String, params: String?) {
                    val clickedCard = document ?: return
                    val clickedIdentity = Triple(clickedCard.id, clickedCard.surfaceId, clickedCard.revision)
                    val event = RendererCardAction(clickedCard.id, clickedCard.revision, surfaceId, tag, action, params)
                    post {
                        if (generation == currentGeneration && isAttachedToWindow && isShown && renderedIdentity == clickedIdentity &&
                            document?.id == event.cardId && document?.revision == event.baseCardRevision) {
                            this@A2UICardHostView.onAction?.invoke(event)
                        }
                    }
                }
                override fun onOpenUrl(url: String) {
                    post { if (generation == currentGeneration && isAttachedToWindow && isShown) onOpenLink?.invoke(url) }
                }
            })
            if (rpcEnabled) A2UISurfaceView.registerCatalogFunction(
                catalogId = RpcCall.CATALOG_ID,
                name = "getGreeting",
                returnType = A2UISurfaceView.RETURN_TYPE_STRING,
                allowedCallers = "rendererOrAgent",
                hasLocalImplementation = true
            )
            trace { "surface.init.begin" }
            view.init("""{"protocolVersion":"1.0","strictV10":true}""")
            trace { "surface.replay.begin count=${card.replay.size}" }
            card.replay.forEach(view::writeStream)
            trace { "surface.replay.submitted count=${card.replay.size}" }
            rpcBinding?.let { binding ->
                installRpc(view, binding)
                rpcModel?.attachRpcHost(this, binding)
            }
        } catch (e: Exception) {
            trace { "surface.init.failed exception=${e.javaClass.simpleName}" }
            releaseSurface()
            addView(TextView(context).apply { text = "卡片初始化失败"; setTextColor(muted) })
        }
    }

    fun releaseSurface() {
        trace { "surface.release.begin" }
        generation++
        rpcBinding?.let { rpcModel?.releaseRpcHost(it) }
        rpcBinding = null
        rpcReady = false
        rpcStatus = null
        rpcDebugControls = null
        rpcButtons = emptyList()
        deferredRpcResponses.clear()
        surface?.rpcEnvelopeOutboundHandler = null
        surface?.destroy()
        surface = null
        renderedIdentity = null
        waitingForRender = false
        removeAllViews()
    }
}
