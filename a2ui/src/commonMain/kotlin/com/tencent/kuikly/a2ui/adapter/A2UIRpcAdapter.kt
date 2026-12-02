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

import com.tencent.kuikly.a2ui.catalog.A2UICatalogFunctionDefinition
import com.tencent.kuikly.a2ui.catalog.A2UICatalogRegistry
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion
import com.tencent.kuikly.a2ui.rpc.A2UIRpcDispatcher
import com.tencent.kuikly.a2ui.rpc.A2UIRpcError
import com.tencent.kuikly.a2ui.rpc.A2UIRpcRequest
import com.tencent.kuikly.a2ui.rpc.A2UIRpcResponse

/** Wire adaptation only; the parent adapter retains dispatcher and stream lifecycle ownership. */
internal class A2UIRpcAdapter(
    private val rpcDispatcher: A2UIRpcDispatcher,
    private val getSurfaceId: () -> String,
    private val getProtocolVersion: () -> A2UIProtocolVersion,
    private val getStrictV10: () -> Boolean,
    private val getIncomingAgentCall: () -> ((A2UIRpcRequest) -> Unit)?,
    private val getEmitWireMessage: () -> ((String) -> Unit)?,
    private val serializeToJson: (Any?) -> String?,
    private val getCatalogId: () -> String? = { null },
    private val catalogs: A2UICatalogRegistry,
    private val evaluateArguments: ((args: Map<String, Any?>, surfaceId: String, defaultCatalogId: String?) -> Map<String, Any?>)? = null,
    private val getDataModelValue: ((path: String, surfaceId: String) -> Any?)? = null,
    private val evaluateRendererFunction: ((request: A2UIRpcRequest) -> Any?)? = null,
    private val hasRendererFunction: ((catalogId: String, name: String) -> Boolean)? = null,
) {
    private val currentSurfaceId: String get() = getSurfaceId()
    private val _protocolVersion: A2UIProtocolVersion get() = getProtocolVersion()
    private val isV10: Boolean get() = _protocolVersion == A2UIProtocolVersion.V1_0
    private val onIncomingAgentCall: ((A2UIRpcRequest) -> Unit)? get() = getIncomingAgentCall()
    private val emitWireMessage: ((String) -> Unit)? get() = getEmitWireMessage()
    private val closedSurfaceIds = mutableSetOf<String>()
    private val rendererCallSurfaces = mutableMapOf<String, String>()
    private val incomingFunctions = mutableMapOf<String, A2UICatalogFunctionDefinition>()
    private val rendererFunctions = mutableMapOf<String, A2UICatalogFunctionDefinition>()

    fun markSurfaceClosed(surfaceId: String) { closedSurfaceIds += surfaceId }
    fun markSurfaceOpen(surfaceId: String) { closedSurfaceIds -= surfaceId }

    init {
        rpcDispatcher.onAgentCallTerminated = ::emitRendererFunctionResponse
    }

    /** Handle an incoming `callRendererFunction` envelope (agent → renderer). */
    fun handleCallRendererFunction(payload: Map<String, Any?>?) {
        val parsed = parseRpcRequest(
            payload = payload,
            direction = A2UIRpcRequest.Direction.AGENT_TO_RENDERER,
            envelopeKey = "callRendererFunction",
        ) ?: return
        if (parsed.surfaceId in closedSurfaceIds) {
            emitRendererFunctionResponse(A2UIRpcResponse.failure(
                parsed.direction, parsed.surfaceId, parsed.requestId, A2UIRpcError.surfaceClosed(),
            ))
            return
        }

        if (!rpcDispatcher.registerIncomingAgentCall(parsed)) return
        if (isV10) {
            executeCatalogRendererCall(parsed)
            return
        }
        val handler = onIncomingAgentCall
        if (handler == null) {
            // No host handler attached → immediately fail back so the
            // agent isn't left waiting. Log once, loudly.
            println(
                "[A2UI] warn: callRendererFunction '${parsed.name}' received " +
                    "but no host handler is installed. Replying with " +
                    "UNKNOWN_FUNCTION. Call " +
                    "A2UIBridgeManager.setRendererFunctionHandler to opt in."
            )
            val resp = rpcDispatcher.failAgentCall(
                surfaceId = parsed.surfaceId,
                requestId = parsed.requestId,
                error = A2UIRpcError.unknownFunction(parsed.name),
            )
            if (resp != null) emitRendererFunctionResponse(resp)
            return
        }
        // Invoke the host asynchronously from the adapter's POV — the
        // host will call `respondToAgent` / `failAgentRequest` when
        // ready. We swallow handler exceptions here so a buggy host
        // can't take the whole stream down; the pending entry still
        // exists and will eventually time out if the host never
        // responds.
        try {
            handler(parsed)
        } catch (t: Throwable) {
            println(
                "[A2UI] error: rendererFunctionHandler for '${parsed.name}' " +
                    "threw: ${t.message}. Failing RPC with INTERNAL_ERROR."
            )
            val resp = rpcDispatcher.failAgentCall(
                surfaceId = parsed.surfaceId,
                requestId = parsed.requestId,
                error = A2UIRpcError.internalError(t.message ?: "handler threw"),
            )
            if (resp != null) emitRendererFunctionResponse(resp)
        }
    }

    /** Handle an incoming `agentFunctionResponse` envelope (reply to renderer-originated call). */
    fun handleAgentFunctionResponse(payload: Map<String, Any?>?) {
        var resp = parseRpcResponse(
            payload = payload,
            direction = A2UIRpcRequest.Direction.RENDERER_TO_AGENT,
            envelopeKey = "agentFunctionResponse",
        ) ?: return
        if (resp.isSuccess) {
            val function = rendererFunctions[resp.requestId]
            val error = try { function?.validateReturn(resp.result) } catch (t: Throwable) {
                t.message ?: "RPC return validation failed"
            }
            if (error != null) {
                resp = A2UIRpcResponse.failure(resp.direction, resp.surfaceId, resp.requestId, invalidFunctionCall(error))
            }
        }
        val entry = rpcDispatcher.onIncomingAgentResponse(resp) ?: return
        try {
            entry.onComplete?.invoke(resp)
        } catch (t: Throwable) {
            println(
                "[A2UI] error: onComplete for requestId='${resp.requestId}' " +
                    "threw: ${t.message}"
            )
        }
    }

    /** Ignore outbound-only envelope keys received on the inbound path. */
    fun handleRendererFunctionResponse(payload: Map<String, Any?>?) {
        if (payload == null) return
        println(
            "[A2UI] warn: envelope key 'rendererFunctionResponse' is an " +
                "outbound-only message from the renderer side; ignoring " +
                "it on the inbound path."
        )
    }

    fun handleCallAgentFunctionIncoming(payload: Map<String, Any?>?) {
        if (payload == null) return
        println(
            "[A2UI] warn: envelope key 'callAgentFunction' is an " +
                "outbound-only message from the renderer side; ignoring " +
                "it on the inbound path."
        )
    }

    /** Emit a host result for an earlier request; no-op after timeout. */
    fun respondToAgent(surfaceId: String, requestId: String, result: Any?) {
        val function = incomingFunctions[requestId]
        val error = function?.validateReturn(result)
        if (error != null) {
            failAgentRequest(surfaceId, requestId, invalidFunctionCall(error))
            return
        }
        val normalizedResult = if (function?.returnType == "void" && result == Unit) null else result
        val resp = rpcDispatcher.completeAgentCall(surfaceId, requestId, normalizedResult) ?: return
        emitRendererFunctionResponse(resp)
    }

    /** Failure variant of [respondToAgent]. */
    fun failAgentRequest(
        surfaceId: String,
        requestId: String,
        error: A2UIRpcError,
    ) {
        val resp = rpcDispatcher.failAgentCall(surfaceId, requestId, error) ?: return
        emitRendererFunctionResponse(resp)
    }

    /** Initiate a renderer-originated call and return its opaque requestId. */
    fun invokeAgentFunction(
        surfaceId: String,
        name: String,
        args: Map<String, Any?>,
        timeoutMs: Long?,
        onComplete: (A2UIRpcResponse) -> Unit,
        catalogId: String? = null,
        trustedUserActivation: Boolean = false,
    ): String {
        var req = rpcDispatcher.beginRendererCall(
            surfaceId = surfaceId,
            name = name,
            args = args,
            timeoutMs = timeoutMs,
            onComplete = { response ->
                rendererCallSurfaces.remove(response.requestId)
                rendererFunctions.remove(response.requestId)
                onComplete(response)
            },
        ).copy(catalogId = catalogId ?: if (surfaceId.isEmpty()) null else getCatalogId())
        rendererCallSurfaces[req.requestId] = surfaceId
        if (isV10) {
            val error = when {
                name == "@index" || name.startsWith("system@") || req.catalogId?.startsWith("system@") == true ->
                    invalidFunctionCall("System functions cannot be routed to the agent")
                surfaceId.isEmpty() || currentSurfaceId.isEmpty() || surfaceId != currentSurfaceId ||
                    surfaceId in closedSurfaceIds -> invalidFunctionCall("RPC surfaceId must identify the active surface")
                else -> validateCatalogCall(name, req.catalogId, args, A2UIRpcRequest.Direction.RENDERER_TO_AGENT,
                    trustedUserActivation = trustedUserActivation)
            }
            if (error != null) {
                completeRejectedRendererCall(req, error)
                return req.requestId
            }
            try {
                val function = catalogs.resolveFunction(name, req.catalogId!!, _protocolVersion)
                if (hasRendererFunction?.invoke(function.catalogId, name) == true) {
                    completeRejectedRendererCall(req, invalidFunctionCall("Locally implemented functions must execute on the renderer"))
                    return req.requestId
                }
                req = req.copy(args = function.prepareArguments(args))
                rendererFunctions[req.requestId] = function
            } catch (t: Throwable) {
                completeRejectedRendererCall(req, invalidFunctionCall(t.message ?: "Invalid RPC arguments"))
                return req.requestId
            }
        }
        emitCallAgentFunction(req)?.let { completeRejectedRendererCall(req, it) }
        return req.requestId
    }

    private fun completeRejectedRendererCall(request: A2UIRpcRequest, error: A2UIRpcError) {
        val response = A2UIRpcResponse.failure(request.direction, request.surfaceId, request.requestId, error)
        val callback = rpcDispatcher.onIncomingAgentResponse(response)?.onComplete
        try {
            callback?.invoke(response)
        } catch (t: Throwable) {
            println("[A2UI] error: rejected RPC callback threw: ${t.message}")
        }
    }

    /** Validate a request; malformed envelopes are diagnosed and dropped. */
    private fun parseRpcRequest(
        payload: Map<String, Any?>?,
        direction: A2UIRpcRequest.Direction,
        envelopeKey: String,
    ): A2UIRpcRequest? {
        if (payload == null) {
            rejectMalformedRequest(payload, direction, envelopeKey, "payload is not an object")
            return null
        }
        if (isV10 || payload.containsKey("functionCallId") || payload.containsKey("callFunction")) {
            val requestId = payload["functionCallId"] as? String
            val call = payload["callFunction"] as? Map<*, *>
            val name = call?.get("@call") as? String
            val catalogId = call?.get("catalogId") as? String
            val surfaceId = payload["surfaceId"] as? String ?: ""
            val args = call?.get("args")
            val detail = when {
                requestId.isNullOrEmpty() -> "functionCallId must be a non-empty string"
                payload.keys.any { it !in setOf("surfaceId", "functionCallId", "callFunction") } ->
                    "unsupported request properties"
                payload.containsKey("surfaceId") && payload["surfaceId"] !is String ->
                    "surfaceId must be a string when present"
                call == null -> "callFunction must be an object"
                name.isNullOrBlank() -> "callFunction.@call must be a non-empty string"
                catalogId.isNullOrBlank() -> "callFunction.catalogId must be explicitly provided"
                call.keys.any { it !in setOf("@call", "catalogId", "args") } ->
                    "unsupported callFunction properties"
                call.containsKey("args") && (args !is Map<*, *> || args.keys.any { it !is String }) ->
                    "callFunction.args must be an object with string keys"
                payload.containsKey("surfaceId") && (surfaceId.isEmpty() ||
                    currentSurfaceId.isEmpty() || surfaceId != currentSurfaceId || surfaceId in closedSurfaceIds) ->
                    "surfaceId must identify the active surface"
                else -> null
            }
            if (detail != null) {
                rejectMalformedRequest(payload, direction, envelopeKey, detail)
                return null
            }
            @Suppress("UNCHECKED_CAST")
            val arguments = (args as? Map<String, Any?>) ?: emptyMap()
            return A2UIRpcRequest(direction, surfaceId, requestId!!, name!!, arguments, null, catalogId)
        }
        val surfaceId = payload["surfaceId"] as? String
        if (surfaceId.isNullOrEmpty()) {
            rpcWireError(envelopeKey, "missing or non-string 'surfaceId'")
            return null
        }
        // Cross-check against adapter's current surface. Mismatch is a
        // strict-mode reject because the dispatcher's pending table is
        // keyed by requestId only; accepting mismatched surfaceIds would
        // make cancel-by-surface unreliable.
        if (currentSurfaceId.isNotEmpty() && surfaceId != currentSurfaceId) {
            rpcWireError(
                envelopeKey,
                "surfaceId '$surfaceId' does not match current '$currentSurfaceId'",
            )
            return null
        }
        val requestId = payload["requestId"] as? String
        if (requestId.isNullOrEmpty()) {
            rpcWireError(envelopeKey, "missing or non-string 'requestId'")
            return null
        }
        val name = payload["name"] as? String
        if (name.isNullOrEmpty()) {
            rpcWireError(envelopeKey, "missing or non-string 'name'")
            return null
        }
        val argsRaw = payload["args"]
        val args: Map<String, Any?> = when (argsRaw) {
            null -> emptyMap()
            is Map<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                argsRaw as Map<String, Any?>
            }
            else -> {
                rpcWireError(envelopeKey, "'args' must be a Map when present")
                return null
            }
        }
        val timeoutMs = when (val t = payload["timeoutMs"]) {
            null -> null
            is Number -> {
                val v = t.toLong()
                if (v < 0L) {
                    rpcWireError(envelopeKey, "'timeoutMs' must be non-negative")
                    return null
                }
                v
            }
            else -> {
                rpcWireError(envelopeKey, "'timeoutMs' must be a Number")
                return null
            }
        }
        return A2UIRpcRequest(
            direction = direction,
            surfaceId = surfaceId,
            requestId = requestId,
            name = name,
            args = args,
            timeoutMs = timeoutMs,
        )
    }

    /** Malformed result/error combinations complete the call with WIRE_FORMAT_ERROR. */
    private fun parseRpcResponse(
        payload: Map<String, Any?>?,
        direction: A2UIRpcRequest.Direction,
        envelopeKey: String,
    ): A2UIRpcResponse? {
        if (payload == null) {
            rpcWireError(envelopeKey, "payload is not a Map")
            return null
        }
        val official = payload.containsKey("functionCallId")
        if (isV10 && !official) {
            rpcWireError(envelopeKey, "official functionCallId/value response required")
            return null
        }
        val requestId = payload[if (official) "functionCallId" else "requestId"] as? String
        if (requestId.isNullOrEmpty()) {
            rpcWireError(envelopeKey, "missing or non-string 'requestId'")
            return null
        }
        val surfaceId = if (official) rendererCallSurfaces[requestId] else payload["surfaceId"] as? String
        if (surfaceId == null || (!official && surfaceId.isEmpty())) {
            rpcWireError(envelopeKey, "unknown call or missing surfaceId")
            return null
        }
        val hasResult = payload.containsKey(if (official) "value" else "result")
        val errorRaw = payload["error"]
        val errorMap = errorRaw as? Map<*, *>
        val unsupported = isV10 && (payload.keys.any { it !in setOf("functionCallId", "value", "error") } ||
            (errorRaw != null && (errorMap == null || errorMap["code"] !is String ||
                errorMap["message"] !is String || errorMap.keys.any { it !in setOf("code", "message") })))
        if (unsupported || hasResult == payload.containsKey("error")) {
            // Both present or both absent → wire-format violation.
            rpcWireError(
                envelopeKey,
                "exactly one of 'result' / 'error' must be present",
            )
            return A2UIRpcResponse.failure(
                direction = direction,
                surfaceId = surfaceId,
                requestId = requestId,
                error = A2UIRpcError.wireFormat(
                    "$envelopeKey envelope had both or neither of result/error",
                ),
            )
        }
        return if (errorRaw != null) {
            val errMap = errorRaw as? Map<*, *>
            if (errMap == null) {
                rpcWireError(envelopeKey, "'error' must be a Map")
                return A2UIRpcResponse.failure(
                    direction = direction,
                    surfaceId = surfaceId,
                    requestId = requestId,
                    error = A2UIRpcError.wireFormat("error field was not a Map"),
                )
            }
            val code = (errMap["code"] as? String)?.takeIf { it.isNotEmpty() }
                ?: A2UIRpcError.Codes.INTERNAL_ERROR
            val message = errMap["message"] as? String
            @Suppress("UNCHECKED_CAST")
            val details = errMap["details"] as? Map<String, Any?>
            A2UIRpcResponse.failure(
                direction = direction,
                surfaceId = surfaceId,
                requestId = requestId,
                error = A2UIRpcError(code, message, details),
            )
        } else {
            A2UIRpcResponse.success(
                direction = direction,
                surfaceId = surfaceId,
                requestId = requestId,
                result = payload[if (official) "value" else "result"],
            )
        }
    }

    private fun executeCatalogRendererCall(request: A2UIRpcRequest) {
        try {
            executeValidatedRendererCall(request)
        } catch (t: Throwable) {
            failAgentRequest(request.surfaceId, request.requestId,
                invalidFunctionCall(t.message ?: "RPC preflight failed"))
        }
    }

    private fun executeValidatedRendererCall(request: A2UIRpcRequest) {
        val defaultCatalogId = if (request.surfaceId.isEmpty()) null else getCatalogId()
        val permissionError = validateCatalogCall(request.name, request.catalogId, request.args, request.direction,
            validateArguments = false)
        if (permissionError != null) {
            failAgentRequest(request.surfaceId, request.requestId, permissionError)
            return
        }
        val rawArgs = prepareStaticArguments(request.name, request.catalogId!!, request.args, defaultCatalogId, 0)
        val preflightError = validateRawFunctionArguments(request.name, request.catalogId,
            rawArgs, defaultCatalogId) ?: preflightNestedArguments(rawArgs, defaultCatalogId, 0) ?:
            preflightFormatString(request.name, request.catalogId, rawArgs, 0)
        if (preflightError != null) {
            failAgentRequest(request.surfaceId, request.requestId, preflightError)
            return
        }
        val handler = onIncomingAgentCall
        val hasTypedImplementation = hasRendererFunction?.invoke(request.catalogId!!, request.name) == true
        if (!hasTypedImplementation && handler == null) {
            failAgentRequest(request.surfaceId, request.requestId,
                invalidFunctionCall("No local handler is installed for '${request.name}'"))
            return
        }
        try {
            val resolvedArgs = evaluateArguments?.invoke(rawArgs, request.surfaceId, defaultCatalogId)
                ?: if (containsDynamicValue(rawArgs)) {
                    throw IllegalArgumentException("Typed RPC argument evaluator is not installed")
                } else rawArgs
            val function = catalogs.resolveFunction(request.name, request.catalogId!!, _protocolVersion)
            val preparedArgs = function.prepareArguments(resolvedArgs)
            incomingFunctions[request.requestId] = function
            val resolvedRequest = request.copy(args = preparedArgs)
            if (hasTypedImplementation && evaluateRendererFunction != null) {
                respondToAgent(request.surfaceId, request.requestId, evaluateRendererFunction.invoke(resolvedRequest))
            } else if (handler != null) {
                handler(resolvedRequest)
            } else {
                failAgentRequest(request.surfaceId, request.requestId,
                    invalidFunctionCall("No typed handler is installed for '${request.name}'"))
            }
        } catch (t: Throwable) {
            failAgentRequest(request.surfaceId, request.requestId,
                invalidFunctionCall(t.message ?: "RPC function evaluation failed"))
        }
    }

    private fun prepareStaticArguments(
        name: String,
        catalogId: String,
        args: Map<String, Any?>,
        defaultCatalogId: String?,
        depth: Int,
    ): Map<String, Any?> {
        if (depth > 64) throw IllegalArgumentException("RPC argument nesting exceeds maximum depth 64")
        val catalog = catalogs.resolve(catalogId, null, _protocolVersion)
        val function = catalogs.resolveFunction(name, catalogId, _protocolVersion)
        @Suppress("UNCHECKED_CAST")
        val defaults = catalog.engine.arguments(function.argsSchema, args) as? Map<String, Any?>
            ?: throw IllegalArgumentException("RPC arguments must be an object")
        @Suppress("UNCHECKED_CAST")
        return prepareStaticValue(defaults, defaultCatalogId, depth + 1) as Map<String, Any?>
    }

    private fun prepareStaticValue(value: Any?, defaultCatalogId: String?, depth: Int): Any? {
        if (depth > 64) throw IllegalArgumentException("RPC argument nesting exceeds maximum depth 64")
        return when (value) {
            is Map<*, *> -> {
                if (value.keys.any { it !is String }) throw IllegalArgumentException("RPC object keys must be strings")
                @Suppress("UNCHECKED_CAST")
                val raw = value as Map<String, Any?>
                if (raw.containsKey("@call")) {
                    val name = raw["@call"] as? String ?: throw IllegalArgumentException("Nested @call must be a string")
                    val catalogId = if (raw.containsKey("catalogId")) raw["catalogId"] as? String else defaultCatalogId
                    if (catalogId.isNullOrBlank()) throw IllegalArgumentException("Nested function catalogId is required")
                    if (raw.containsKey("args") && raw["args"] !is Map<*, *>) {
                        throw IllegalArgumentException("Nested function args must be an object")
                    }
                    @Suppress("UNCHECKED_CAST")
                    val args = raw["args"] as? Map<String, Any?> ?: emptyMap()
                    raw + ("args" to prepareStaticArguments(name, catalogId, args, defaultCatalogId, depth + 1))
                } else raw.mapValues { prepareStaticValue(it.value, defaultCatalogId, depth + 1) }
            }
            is List<*> -> value.map { prepareStaticValue(it, defaultCatalogId, depth + 1) }
            else -> value
        }
    }

    private fun containsDynamicValue(value: Any?): Boolean = when (value) {
        is Map<*, *> -> value.containsKey("@call") || value.containsKey("@path") ||
            value.values.any(::containsDynamicValue)
        is List<*> -> value.any(::containsDynamicValue)
        else -> false
    }

    private fun preflightNestedArguments(value: Any?, defaultCatalogId: String?, depth: Int): A2UIRpcError? {
        if (depth > 64) return invalidFunctionCall("RPC argument nesting exceeds maximum depth 64")
        return when (value) {
            is Map<*, *> -> {
                if (value.keys.any { it !is String }) return invalidFunctionCall("RPC object keys must be strings")
                if (value.containsKey("@path") &&
                    (value["@path"] !is String || value.keys.any { it != "@path" })) {
                    return invalidFunctionCall("RPC data binding must contain only a string @path")
                }
                if (value.containsKey("@call")) {
                    val name = value["@call"] as? String
                        ?: return invalidFunctionCall("Nested @call must be a string")
                    if (name == "@index" || name.startsWith("system@")) {
                        return invalidFunctionCall("System function '$name' is not available in RPC arguments")
                    }
                    if (value.containsKey("catalogId") && value["catalogId"] !is String) {
                        return invalidFunctionCall("Nested catalogId must be a string")
                    }
                    val catalogId = if (value.containsKey("catalogId")) value["catalogId"] as? String else defaultCatalogId
                    if (value.keys.any { it !in setOf("@call", "catalogId", "args") }) {
                        return invalidFunctionCall("Unsupported nested function properties")
                    }
                    val rawArgs = value["args"]
                    if (value.containsKey("args") && rawArgs !is Map<*, *>) {
                        return invalidFunctionCall("Nested function args must be an object")
                    }
                    @Suppress("UNCHECKED_CAST")
                    val args = rawArgs as? Map<String, Any?> ?: emptyMap()
                    validateCatalogCall(name, catalogId, args, A2UIRpcRequest.Direction.AGENT_TO_RENDERER,
                        validateArguments = false)?.let { return it }
                    val function = catalogs.resolveFunction(name, catalogId!!, _protocolVersion)
                    if (function.returnType == "void") return invalidFunctionCall("Void function '$name' cannot be an RPC argument")
                    validateRawFunctionArguments(name, catalogId, args, defaultCatalogId)?.let { return it }
                    preflightFormatString(name, catalogId, args, depth + 1)?.let { return it }
                    if (hasRendererFunction?.invoke(catalogId, name) != true) {
                        return invalidFunctionCall("No synchronous local handler for nested function '$name'")
                    }
                }
                for (child in value.values) {
                    preflightNestedArguments(child, defaultCatalogId, depth + 1)?.let { return it }
                }
                null
            }
            is List<*> -> {
                for (child in value) {
                    preflightNestedArguments(child, defaultCatalogId, depth + 1)?.let { return it }
                }
                null
            }
            else -> null
        }
    }

    private fun validateRawFunctionArguments(
        name: String,
        catalogId: String,
        args: Map<String, Any?>,
        defaultCatalogId: String?,
    ): A2UIRpcError? {
        val catalog = catalogs.resolve(catalogId, null, _protocolVersion)
        val function = catalogs.resolveFunction(name, catalogId, _protocolVersion)
        val schema = mapOf(
            "allOf" to listOf(mapOf("\$ref" to "common_types.json#/\$defs/FunctionCommon"), function.schema),
            "unevaluatedProperties" to false,
        )
        val call = mapOf("@call" to name, "catalogId" to catalogId, "args" to args)
        return catalog.engine.error(schema, call, caller = "agent", userActivated = false,
            defaultFunctionCatalogId = defaultCatalogId)?.let(::invalidFunctionCall)
    }

    private fun preflightFormatString(
        name: String,
        catalogId: String,
        args: Map<String, Any?>,
        depth: Int,
    ): A2UIRpcError? {
        if (name != "formatString") return null
        if (depth > 64) return invalidFunctionCall("RPC interpolation nesting exceeds maximum depth 64")
        val template = args["value"] as? String ?: return null
        var index = 0
        while (index < template.length - 1) {
            if (template[index] == '\\' && template[index + 1] == '$') {
                index += 2
                continue
            }
            if (template[index] != '$' || template[index + 1] != '{') {
                index++
                continue
            }
            val end = A2UIValueFormatting.findMatchingBrace(template, index + 2)
            if (end < 0) {
                index++
                continue
            }
            val expression = template.substring(index + 2, end)
            val value = prepareStaticValue(parseStaticInterpolation(expression, catalogId, depth + 1),
                catalogId, depth + 1)
            preflightNestedArguments(value, catalogId, depth + 1)?.let { return it }
            index = end + 1
        }
        return null
    }

    private fun parseStaticInterpolation(expression: String, catalogId: String, depth: Int): Any? {
        if (depth > 64) throw IllegalArgumentException("RPC interpolation nesting exceeds maximum depth 64")
        val match = Regex("(?s)^([a-zA-Z_][a-zA-Z0-9_]*)\\((.*)\\)$").find(expression)
            ?: return mapOf("@path" to expression)
        val arguments = linkedMapOf<String, Any?>()
        for (pair in A2UIValueFormatting.splitArguments(match.groupValues[2])) {
            val colon = pair.indexOf(':')
            if (colon < 0) continue
            val key = pair.substring(0, colon).trim()
            val raw = pair.substring(colon + 1).trim()
            arguments[key] = when {
                (raw.startsWith("'") && raw.endsWith("'")) ||
                    (raw.startsWith("\"") && raw.endsWith("\"")) -> raw.substring(1, raw.length - 1)
                raw.startsWith("\${") && raw.endsWith("}") ->
                    parseStaticInterpolation(raw.substring(2, raw.length - 1), catalogId, depth + 1)
                else -> raw.toDoubleOrNull() ?: raw
            }
        }
        return mapOf("@call" to match.groupValues[1], "catalogId" to catalogId, "args" to arguments)
    }

    private fun validateCatalogCall(
        name: String,
        catalogId: String?,
        args: Map<String, Any?>,
        direction: A2UIRpcRequest.Direction,
        validateArguments: Boolean = true,
        trustedUserActivation: Boolean = false,
    ): A2UIRpcError? {
        if (catalogId.isNullOrBlank()) return invalidFunctionCall("RPC catalogId is required")
        return try {
            val descriptor = catalogs.resolveFunction(name, catalogId, _protocolVersion)
            val allowed = when (direction) {
                A2UIRpcRequest.Direction.AGENT_TO_RENDERER -> descriptor.allowedCallers in setOf("agentOnly", "rendererOrAgent")
                A2UIRpcRequest.Direction.RENDERER_TO_AGENT -> descriptor.allowedCallers in setOf("rendererOnly", "rendererOrAgent")
            }
            when {
                !allowed -> invalidFunctionCall("Function '$name' is not allowed for this RPC caller")
                descriptor.requiresUserActivation && (direction == A2UIRpcRequest.Direction.AGENT_TO_RENDERER ||
                    !trustedUserActivation) -> invalidFunctionCall("Function '$name' requires trusted user activation")
                validateArguments -> descriptor.validateArguments(args)?.let(::invalidFunctionCall)
                else -> null
            }
        } catch (t: IllegalArgumentException) {
            invalidFunctionCall(t.message ?: "Invalid RPC catalog or function")
        }
    }

    private fun invalidFunctionCall(detail: String): A2UIRpcError =
        A2UIRpcError("INVALID_FUNCTION_CALL", detail)

    private fun rejectMalformedRequest(
        payload: Map<String, Any?>?,
        direction: A2UIRpcRequest.Direction,
        envelopeKey: String,
        detail: String,
    ) {
        rpcWireError(envelopeKey, detail)
        if (!isV10) return
        val requestId = (payload?.get("functionCallId") as? String)?.takeIf { it.isNotEmpty() }
        val surfaceId = payload?.get("surfaceId") as? String ?: ""
        if (requestId != null) {
            emitRendererFunctionResponse(A2UIRpcResponse.failure(
                direction, surfaceId, requestId, invalidFunctionCall(detail),
            ))
        } else {
            val json = serializeToJson(mapOf(
                "version" to A2UIProtocolVersion.V1_0.wireValue,
                "error" to mapOf(
                    "code" to "MALFORMED_MESSAGE",
                    "message" to detail,
                    "surfaceId" to surfaceId,
                ),
            )) ?: return
            emitWireMessage?.invoke(json)
        }
    }

    private fun rpcWireError(envelopeKey: String, detail: String) {
        val prefix = if (isV10 && _protocolVersion == A2UIProtocolVersion.V1_0) {
            "[A2UI] error"
        } else {
            "[A2UI] warn"
        }
        println("$prefix: v1.0 RPC '$envelopeKey' envelope invalid — $detail")
    }

    private fun emitRendererFunctionResponse(resp: A2UIRpcResponse) {
        if (!rpcDispatcher.hasPending(resp.requestId)) incomingFunctions.remove(resp.requestId)
        val json = serializeToJson(mapOf(
            "version" to A2UIProtocolVersion.V1_0.wireValue,
            "rendererFunctionResponse" to buildResponsePayload(resp),
        )) ?: return
        (emitWireMessage ?: return).invoke(json)
    }

    private fun emitCallAgentFunction(req: A2UIRpcRequest): A2UIRpcError? {
        val payload = mutableMapOf<String, Any?>(
            "surfaceId" to req.surfaceId,
            "requestId" to req.requestId,
            "name" to req.name,
            "args" to req.args,
        )
        req.timeoutMs?.let { payload["timeoutMs"] = it }
        req.catalogId?.let { payload["catalogId"] = it }
        if (isV10) {
            payload.clear()
            payload["surfaceId"] = req.surfaceId
            payload["functionCallId"] = req.requestId
            val call = mutableMapOf<String, Any?>("@call" to req.name, "args" to req.args)
            req.catalogId?.let { call["catalogId"] = it }
            payload["callFunction"] = call
        }
        return try {
            val emitter = emitWireMessage ?: return A2UIRpcError.internalError("RPC transport is not installed")
            val json = serializeToJson(mapOf(
                "version" to A2UIProtocolVersion.V1_0.wireValue,
                "callAgentFunction" to payload,
            )) ?: return A2UIRpcError.internalError("RPC arguments could not be serialized")
            emitter(json)
            null
        } catch (t: Throwable) {
            A2UIRpcError.internalError(t.message ?: "RPC transport failed")
        }
    }

    private fun buildResponsePayload(resp: A2UIRpcResponse): Map<String, Any?> {
        val base = mutableMapOf<String, Any?>(
            "surfaceId" to resp.surfaceId,
            "requestId" to resp.requestId,
        )
        if (isV10) {
            base.clear()
            base["functionCallId"] = resp.requestId
        }
        if (resp.isSuccess) {
            base[if (isV10) "value" else "result"] = resp.result
        } else {
            val err = resp.error!!
            val errMap = mutableMapOf<String, Any?>("code" to err.code)
            if (isV10) {
                errMap["message"] = err.message ?: err.code
            } else {
                err.message?.let { errMap["message"] = it }
                err.details?.let { errMap["details"] = it }
            }
            base["error"] = errMap
        }
        return base
    }
}
