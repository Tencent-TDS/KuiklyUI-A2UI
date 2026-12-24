/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.protocol.A2UIMessage
import com.tencent.kuikly.a2ui.protocol.A2UIMessageType
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.protocol.ValidationResult
import com.tencent.kuikly.a2ui.rpc.A2UIRpcDispatcher
import com.tencent.kuikly.a2ui.rpc.A2UIRpcError
import com.tencent.kuikly.a2ui.rpc.A2UIRpcRequest
import com.tencent.kuikly.a2ui.rpc.A2UIRpcResponse

/** Public compatibility facade: composition, command ordering and stream lifecycle only. */
class A2UIProtocolAdapter(
    val catalogs: com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry = com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry.bundled(),
) {
    companion object {}

    private val model = A2UISurfaceModel()
    private val decoder = A2UIProtocolDecoder(getCatalogId = { model.catalogId }) { model.surfaceId }
    private val values = A2UIValueEngine(decoder, catalogs)
    private val reactive = A2UIReactiveEngine()
    private val interactionState = A2UIInteractionState()
    private val projection = A2UIComponentProjection(model, decoder, values, reactive, interactionState, catalogs)
    internal var actionClock: () -> Long = com.tencent.kuikly.core.datetime.DateTime::currentTimestamp
    private val interactions = A2UIInteractionController(model, decoder, values, projection, interactionState) { actionClock() }

    val protocolVersion: A2UIProtocolVersion get() = decoder.protocolVersion
    var strictV10: Boolean
        get() = decoder.strictV10
        set(value) { decoder.strictV10 = value }
    var sendDataModel: Boolean
        get() = model.sendDataModel
        private set(value) { model.sendDataModel = value }

    internal var customFunctionInvoker: ((name: String, argsJson: String, spec: String) -> Any?)? = null
        set(value) {
            field = value
            values.customFunctionInvoker = value?.let { invoker ->
                { name, args, spec -> projection.withoutPendingProperties { invoker(name, args, spec) } }
            }
        }
    internal val rpcDispatcher: A2UIRpcDispatcher = A2UIRpcDispatcher()
    internal var onIncomingAgentCall: ((A2UIRpcRequest) -> Unit)? = null
    internal var emitWireMessage: ((String) -> Unit)? = null
    internal var preferHostRpcHandler: Boolean = false
    private val rpcAdapter = A2UIRpcAdapter(
        rpcDispatcher = rpcDispatcher,
        getSurfaceId = { model.surfaceId },
        getProtocolVersion = { decoder.protocolVersion },
        getStrictV10 = { decoder.strictV10 },
        getIncomingAgentCall = { onIncomingAgentCall },
        getEmitWireMessage = { emitWireMessage },
        serializeToJson = A2UIJsonValue::serializeToJson,
        getCatalogId = { model.catalogId },
        catalogs = catalogs,
        getDataModelValue = { path, surfaceId -> if (surfaceId == model.surfaceId) model.read(path.removePrefix("/")) else null },
        evaluateArguments = { args, surfaceId, _ ->
            @Suppress("UNCHECKED_CAST")
            args.mapValues { (_, value) ->
                val resolved = values.dispatchActionValue(value, A2UIEvaluationContext(
                    if (surfaceId == model.surfaceId) model.data else emptyMap(),
                    catalogId = if (surfaceId == model.surfaceId) model.catalogId else null,
                    caller = "agent", surfaceId = surfaceId,
                ))
                if (resolved == null && value is Map<*, *> && value.containsKey("@call"))
                    throw IllegalArgumentException("RPC argument expression failed")
                resolved
            }
        },
        evaluateRendererFunction = { request ->
            values.evaluateRpcFunction(mapOf("@call" to request.name, "catalogId" to request.catalogId, "args" to request.args),
                A2UIEvaluationContext(if (request.surfaceId == model.surfaceId) model.data else emptyMap(),
                    catalogId = if (request.surfaceId == model.surfaceId) model.catalogId else null,
                    caller = "agent", surfaceId = request.surfaceId, argsResolved = true))
        },
        hasRendererFunction = { catalogId, name -> values.hasLocalFunction(name, catalogId) },
        preferHostHandler = { preferHostRpcHandler },
    )

    var onProtocolError: ((Map<String, Any?>) -> Unit)? = null
    var onAsyncMessages: ((List<A2UIMessage>) -> Unit)? = null
    private var converting = false
    private var pendingFunctionRefresh = false

    private fun refreshFunctionValues(): List<A2UIMessage> {
        if (model.surfaceId.isEmpty()) return emptyList()
        val change = A2UIDataChange(emptySet(), A2UIUpdateOrigin.FUNCTION)
        return projection.commitBatch(A2UIProjectionBatch(projection.refreshBindingValue(change)))
    }

    init {
        values.onAsyncValueChanged = {
            if (converting) pendingFunctionRefresh = true
            else onAsyncMessages?.invoke(refreshFunctionValues())
        }
        values.onFunctionError = { message -> reportProtocolError("EXPRESSION_ERROR", message) }
        values.agentFunctionInvoker = { name, args, catalogId, activated, complete ->
            if (emitWireMessage == null) complete(Result.failure(IllegalStateException("Agent transport is not installed")))
            else rpcAdapter.invokeAgentFunction(surfaceId = model.surfaceId, name = name, args = args, catalogId = catalogId,
                timeoutMs = null, trustedUserActivation = activated, onComplete = { response ->
                if (response.error != null) complete(Result.failure(IllegalStateException(response.error.message)))
                else complete(Result.success(response.result))
            })
        }
    }

    fun registerCatalog(catalogId: String, components: Set<String> = emptySet(), functions: Set<String> = emptySet()) {
        catalogs.register(catalogId, components, functions)
    }

    fun unregisterCatalog(catalogId: String) {
        require(model.surfaceId.isEmpty()) { "Catalogs cannot be unregistered while a surface is active" }
        catalogs.unregister(catalogId)
    }

    fun getRendererCapabilities(): Map<String, Any?> = catalogs.capabilities()

    internal fun reportProtocolError(code: String, message: String, errorSurfaceId: String? = model.surfaceId) {
        val payload = linkedMapOf<String, Any?>("code" to code, "message" to message)
        if (!errorSurfaceId.isNullOrEmpty()) payload["surfaceId"] = errorSurfaceId
        onProtocolError?.invoke(payload)
        emitWireMessage?.invoke(A2UIJsonValue.buildJsonString(mapOf("version" to "1.0", "error" to payload)))
    }

    fun setExpectedProtocolVersion(version: A2UIProtocolVersion?) = decoder.setExpectedProtocolVersion(version)

    val theme: com.tencent.kuikly.a2ui.theme.A2UIThemeResolver get() = model.theme

    fun setTheme(designTokensJson: String): List<A2UIMessage> {
        val revision = theme.revision
        theme.patch(designTokensJson)
        return if (revision == theme.revision) emptyList() else refreshTheme()
    }

    fun clearTheme(): List<A2UIMessage> {
        val revision = theme.revision
        theme.clear()
        return if (revision == theme.revision) emptyList() else refreshTheme()
    }

    fun refreshTheme(): List<A2UIMessage> {
        if (model.surfaceId.isEmpty()) return emptyList()
        return try {
            projection.commitBatch(A2UIProjectionBatch(projection.refreshTheme()))
        } catch (error: IllegalArgumentException) {
            reportProtocolError("THEME_ERROR", error.message ?: "Invalid theme token")
            emptyList()
        }
    }

    fun convertMessage(rawMessage: Map<String, Any?>): List<A2UIMessage> {
        val envelope = try {
            decoder.decode(rawMessage) ?: return emptyList()
        } catch (error: IllegalArgumentException) {
            reportProtocolError("VALIDATION_FAILED", error.message ?: "Invalid A2UI envelope")
            return emptyList()
        }
        check(!converting) { "Reentrant A2UI conversion is not supported" }
        converting = true
        val messages = mutableListOf<A2UIMessage>()
        try {
        for (command in envelope.commands) {
            try {
                if (strictV10 &&
                    command.kind in setOf(A2UICommandKind.COMPONENTS, A2UICommandKind.DATA)) {
                    require(model.surfaceId.isNotEmpty() && command.payload?.get("surfaceId") == model.surfaceId) {
                        "INTEGRITY_ERROR: update requires an active matching surface"
                    }
                }
                when (command.kind) {
                    A2UICommandKind.CREATE -> command.payload?.let {
                        messages.addAll(projection.handleCreateSurface(it))
                        if (model.surfaceId.isNotEmpty()) rpcAdapter.markSurfaceOpen(model.surfaceId)
                    }
                    A2UICommandKind.DELETE -> command.payload?.let { payload ->
                        val deletedId = payload["surfaceId"] as? String
                        if (!deletedId.isNullOrEmpty() && deletedId == model.surfaceId &&
                            (!strictV10 || payload.keys.all { it == "surfaceId" })) {
                            rpcAdapter.markSurfaceClosed(deletedId)
                            values.clearAsyncValues(deletedId)
                            rpcDispatcher.cancelAll(deletedId)
                            projection.reset()
                            interactions.reset()
                            model.reset()
                            reactive.reset()
                            messages += A2UIMessage(type = A2UIMessageType.DESTROY_SURFACE, surfaceId = deletedId)
                        }
                    }
                    A2UICommandKind.COMPONENTS -> command.payload?.let { messages.addAll(projection.handleUpdateComponents(it)) }
                    A2UICommandKind.DATA -> command.payload?.let { messages.addAll(projection.handleUpdateDataModel(it, messages)) }
                    A2UICommandKind.CALL_RENDERER -> rpcAdapter.handleCallRendererFunction(command.payload)
                    A2UICommandKind.RENDERER_RESPONSE -> rpcAdapter.handleRendererFunctionResponse(command.payload)
                    A2UICommandKind.CALL_AGENT -> rpcAdapter.handleCallAgentFunctionIncoming(command.payload)
                    A2UICommandKind.AGENT_RESPONSE -> rpcAdapter.handleAgentFunctionResponse(command.payload)
                }
            } catch (error: IllegalArgumentException) {
                val detail = error.message ?: "Unsupported A2UI capability"
                val code = if (detail.startsWith("INTEGRITY_ERROR")) "INTEGRITY_ERROR" else "VALIDATION_FAILED"
                reportProtocolError(code, detail, command.payload?.get("surfaceId") as? String)
            } catch (error: IllegalStateException) {
                reportProtocolError("VALIDATION_FAILED", error.message ?: "A2UI runtime error", command.payload?.get("surfaceId") as? String)
            }
        }
        rpcDispatcher.tick()
        } finally {
            converting = false
        }
        if (pendingFunctionRefresh) {
            pendingFunctionRefresh = false
            messages.addAll(refreshFunctionValues())
        }
        return projection.commitBatch(A2UIProjectionBatch(messages))
    }

    fun convertMessages(rawMessages: List<Map<String, Any?>>): List<A2UIMessage> {
        val messages = mutableListOf<A2UIMessage>()
        rawMessages.forEach { messages.addAll(convertMessage(it)) }
        if (model.surfaceId.isNotEmpty()) {
            messages.add(A2UIMessage(type = A2UIMessageType.STREAM_END, surfaceId = model.surfaceId))
        }
        return messages
    }

    fun reset() {
        if (model.surfaceId.isNotEmpty()) rpcAdapter.markSurfaceClosed(model.surfaceId)
        values.clearAsyncValues()
        pendingFunctionRefresh = false
        converting = false
        rpcDispatcher.cancelAll(surfaceId = null)
        projection.reset()
        interactions.reset()
        model.reset()
        reactive.reset()
        decoder.reset()
    }

    fun getActionForTag(tag: Int): String? = interactions.getActionForTag(tag)

    /** Current surface identity used by renderer callbacks. */
    val surfaceId: String get() = model.surfaceId

    /** Resolves live event values and returns the v1 callback envelope; functionCall stays top-level. */
    fun getDispatchActionForTag(tag: Int): String? = interactions.getDispatchActionForTag(tag)

    internal fun executeFunctionAction(actionJson: String): Boolean {
        val call = com.tencent.kuikly.a2ui.parser.SimpleJsonParser.parse(actionJson)?.get("functionCall") as? Map<*, *> ?: return false
        values.executeAction(call, A2UIEvaluationContext(model.data, catalogId = model.catalogId,
            caller = "renderer", userActivated = true, surfaceId = model.surfaceId, argsResolved = true))
        return true
    }

    fun getActionTags(): Set<Int> = interactions.getActionTags()
    fun getDataModelSnapshot(): String = A2UIJsonValue.buildJsonString(model.data)
    fun updateDataModelValue(key: String, value: Any?): List<A2UIMessage> = interactions.updateDataModelValue(key, value)
    fun updateCustomPropertyValue(tag: Int, property: String, value: Any?, token: String): A2UICustomPropertyUpdate? =
        interactions.updateCustomPropertyValue(tag, property, value, token)
    fun getCustomPropertyBindingTokens(tag: Int): Map<String, String> = interactions.getCustomPropertyBindingTokens(tag)
    fun resolveDataBindings(): List<A2UIMessage> = emptyList()
    fun evaluateChecksForComponent(componentId: String): ValidationResult = projection.evaluateChecksForComponent(componentId)
    fun filterChoicePickerOptions(componentId: String, filterText: String): List<A2UIMessage> =
        interactions.filterChoicePickerOptions(componentId, filterText)
    fun updateChoicePickerSelection(componentId: String, selectedValue: String): List<A2UIMessage> =
        interactions.updateChoicePickerSelection(componentId, selectedValue)
    fun getChoicePickerIdForChipTag(chipTag: Int): String? = interactions.getChoicePickerIdForChipTag(chipTag)
    fun getChoiceOptionValueForChipTag(chipTag: Int): String? = interactions.getChoiceOptionValueForChipTag(chipTag)
    fun getChoicePickerBindingPath(componentId: String): String? = interactions.getChoicePickerBindingPath(componentId)
    fun switchTab(tabsId: String, newIndex: Int): List<A2UIMessage> = interactions.switchTab(tabsId, newIndex)
    fun getTabsIdForHeaderTag(headerTag: Int): String? = interactions.getTabsIdForHeaderTag(headerTag)
    fun getTabIndexForHeaderTag(headerTag: Int): Int = interactions.getTabIndexForHeaderTag(headerTag)
    fun openModal(modalId: String): List<A2UIMessage> = interactions.openModal(modalId)
    fun closeModal(modalId: String): List<A2UIMessage> = interactions.closeModal(modalId)
    fun getModalIdForTriggerTag(triggerTag: Int): String? = interactions.getModalIdForTriggerTag(triggerTag)

    internal fun respondToAgent(surfaceId: String, requestId: String, result: Any?) =
        rpcAdapter.respondToAgent(surfaceId, requestId, result)
    internal fun failAgentRequest(surfaceId: String, requestId: String, error: A2UIRpcError) =
        rpcAdapter.failAgentRequest(surfaceId, requestId, error)
    internal fun invokeAgentFunction(
        surfaceId: String,
        name: String,
        args: Map<String, Any?>,
        timeoutMs: Long?,
        onComplete: (A2UIRpcResponse) -> Unit,
    ): String = invokeAgentFunction(surfaceId, name, args, timeoutMs, onComplete, null)

    internal fun invokeAgentFunction(
        surfaceId: String,
        name: String,
        args: Map<String, Any?>,
        timeoutMs: Long?,
        onComplete: (A2UIRpcResponse) -> Unit,
        catalogId: String? = null,
    ): String = rpcAdapter.invokeAgentFunction(surfaceId, name, args, timeoutMs, onComplete, catalogId)
}
