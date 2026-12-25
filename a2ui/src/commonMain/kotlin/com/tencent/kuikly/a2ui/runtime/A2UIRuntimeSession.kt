package com.tencent.kuikly.a2ui.runtime

import com.tencent.kuikly.a2ui.adapter.A2UIEvaluationContext
import com.tencent.kuikly.a2ui.adapter.A2UIJsonValue
import com.tencent.kuikly.a2ui.adapter.A2UIProtocolDecoder
import com.tencent.kuikly.a2ui.adapter.A2UIReactiveEngine
import com.tencent.kuikly.a2ui.adapter.A2UIRpcAdapter
import com.tencent.kuikly.a2ui.adapter.A2UISurfaceModel
import com.tencent.kuikly.a2ui.adapter.A2UIValueEngine
import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.rpc.*

/** Single owner of protocol facts, evaluation, transactions and RPC for either backend. */
internal class A2UIRuntimeSession(
    val catalogs: A2UICapabilityRegistry,
    clock: () -> Long,
    private val dispatch: (() -> Unit) -> Unit,
    isCustomComponent: ((String, String) -> Boolean)? = null,
) {
    val model = A2UISurfaceModel()
    val decoder = A2UIProtocolDecoder(getCatalogId = { model.catalogId }, isCustomComponent = isCustomComponent ?: { id, type ->
        id !in com.tencent.kuikly.a2ui.capability.A2UIStandardCatalog.ids && catalogs.hasComponentImplementation(id, type)
    }, getSurfaceId = { model.surfaceId })
    val values = A2UIValueEngine(decoder, catalogs)
    var reactive = A2UIReactiveEngine()
    val effects = A2UICommitEffects()
    val instances = A2UIInstanceLifecycle()
    val templates = A2UITemplateMaterializations()
    val rpcDispatcher = A2UIRpcDispatcher(clock = clock)
    var onIncomingAgentCall: ((A2UIRpcRequest) -> Unit)? = null
    var emitWireMessage: ((String) -> Unit)? = null
    var preferHostRpcHandler = false
    private var generation = 0L
    val rpc = A2UIRpcAdapter(rpcDispatcher, { model.surfaceId }, { decoder.protocolVersion }, { decoder.strictV10 },
        { onIncomingAgentCall }, { emitWireMessage?.let { emit -> { message -> effects.submit { emit(message) } } } },
        A2UIJsonValue::serializeToJson, { model.catalogId }, catalogs,
        evaluateArguments = { args, id, _ -> args.mapValues { (_, value) ->
            val resolved = values.dispatchActionValue(value, context(id).copy(caller = "agent"))
            require(resolved != null || value !is Map<*, *> || !value.containsKey("@call")) { "RPC argument expression failed" }
            resolved
        } },
        getDataModelValue = { path, id -> if (id == model.surfaceId) model.read(path) else null },
        evaluateRendererFunction = { request -> values.evaluateRpcFunction(
            mapOf("@call" to request.name, "catalogId" to request.catalogId, "args" to request.args),
            context(request.surfaceId).copy(caller = "agent", argsResolved = true)) },
        hasRendererFunction = { id, name -> values.hasLocalFunction(name, id) },
        preferHostHandler = { preferHostRpcHandler })

    init {
        values.agentFunctionInvoker = { name, args, catalog, activated, complete ->
            val id = model.surfaceId
            val epoch = generation
            effects.submit {
                if (emitWireMessage == null) complete(Result.failure(IllegalStateException("Agent transport is not installed")))
                else rpc.invokeAgentFunction(id, name, args, null, { response -> dispatch {
                    if (epoch == generation && id == model.surfaceId) {
                        if (response.error != null) complete(Result.failure(IllegalStateException(response.error.message)))
                        else complete(Result.success(response.result))
                    }
                } }, catalog, activated)
            }
        }
    }

    fun context(id: String) = A2UIEvaluationContext(if (id == model.surfaceId) model.data else emptyMap(),
        catalogId = if (id == model.surfaceId) model.catalogId else null, surfaceId = id)

    fun <T> atomic(restoreBackend: () -> Unit = {}, block: () -> T): T {
        val restoreModel = model.checkpoint()
        val restoreValues = values.checkpoint()
        val restoreReactive = reactive.checkpoint()
        val restoreInstances = instances.checkpoint(); val restoreTemplates = templates.checkpoint()
        return effects.atomic({ restoreBackend(); restoreTemplates(); restoreInstances(); restoreReactive(); restoreValues(); restoreModel() }, block)
    }

    fun openSurface(id: String) = effects.submit { rpc.markSurfaceOpen(id) }
    fun endSurface(id: String? = model.surfaceId) {
        val active = id ?: model.surfaceId
        values.clearAsyncValues(id?.takeIf { it.isNotEmpty() })
        instances.clear(); templates.clear()
        effects.submit {
            generation++
            if (active.isNotEmpty()) rpc.markSurfaceClosed(active)
            rpcDispatcher.cancelAll(id?.takeIf { it.isNotEmpty() })
        }
    }

    fun expireRpcRequests(nowMs: Long? = null): Int = (if (nowMs == null) rpcDispatcher.tick() else rpcDispatcher.tick(nowMs)).size
}
