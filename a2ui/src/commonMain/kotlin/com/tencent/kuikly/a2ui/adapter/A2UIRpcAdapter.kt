/*
 * Tencent is pleased to support the open source community by making KuiklyUI-A2UI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.adapter

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType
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
    private val catalogs: A2UICapabilityRegistry,
    private val evaluateArguments: ((args: Map<String, Any?>, surfaceId: String, defaultCatalogId: String?) -> Map<String, Any?>)? = null,
    private val getDataModelValue: ((path: String, surfaceId: String) -> Any?)? = null,
    private val evaluateRendererFunction: ((request: A2UIRpcRequest) -> Any?)? = null,
    private val hasRendererFunction: ((catalogId: String, name: String) -> Boolean)? = null,
    private val preferHostHandler: () -> Boolean = { false },
) {
    private val currentSurfaceId: String get() = getSurfaceId()
    private val _protocolVersion: A2UIProtocolVersion get() = getProtocolVersion()
    private val onIncomingAgentCall: ((A2UIRpcRequest) -> Unit)? get() = getIncomingAgentCall()
    private val emitWireMessage: ((String) -> Unit)? get() = getEmitWireMessage()
    private val closedSurfaceIds = mutableSetOf<String>()
    private val rendererCallSurfaces = mutableMapOf<String, String>()
    private val incomingFunctions = mutableMapOf<String, A2UICustomFunctionDescriptor>()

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
        executeCatalogRendererCall(parsed)
    }

    /** Handle an incoming `agentFunctionResponse` envelope (reply to renderer-originated call). */
    fun handleAgentFunctionResponse(payload: Map<String, Any?>?) {
        val resp = parseRpcResponse(
            payload = payload,
            direction = A2UIRpcRequest.Direction.RENDERER_TO_AGENT,
            envelopeKey = "agentFunctionResponse",
        ) ?: return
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
        val normalizedResult = if (function?.returnType == A2UIFunctionReturnType.VOID && result == Unit) null else result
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
        val req = rpcDispatcher.beginRendererCall(
            surfaceId = surfaceId,
            name = name,
            args = args,
            timeoutMs = timeoutMs,
            onComplete = { response ->
                rendererCallSurfaces.remove(response.requestId)
                onComplete(response)
            },
        ).copy(catalogId = catalogId ?: if (surfaceId.isEmpty()) null else getCatalogId())
        rendererCallSurfaces[req.requestId] = surfaceId
        val error = when {
            name == "@index" || name.startsWith("system@") || req.catalogId?.startsWith("system@") == true ->
                invalidFunctionCall("System functions cannot be routed to the agent")
            surfaceId.isEmpty() || currentSurfaceId.isEmpty() || surfaceId != currentSurfaceId ||
                surfaceId in closedSurfaceIds -> invalidFunctionCall("RPC surfaceId must identify the active surface")
            else -> validateCatalogCall(name, req.catalogId, A2UIRpcRequest.Direction.RENDERER_TO_AGENT,
                trustedUserActivation = trustedUserActivation)
        }
        if (error != null) {
            completeRejectedRendererCall(req, error)
            return req.requestId
        }
        try {
            val function = catalogs.resolveFunction(name, req.catalogId!!, _protocolVersion)
            if (function.hasLocalImplementation || catalogs.isBuiltinFunction(req.catalogId!!, name)) {
                completeRejectedRendererCall(req, invalidFunctionCall("Locally implemented functions must execute on the renderer"))
                return req.requestId
            }
        } catch (t: Throwable) {
            completeRejectedRendererCall(req, invalidFunctionCall(t.message ?: "Invalid RPC arguments"))
            return req.requestId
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
        val requestId = payload["functionCallId"] as? String
        if (requestId.isNullOrEmpty()) {
            rpcWireError(envelopeKey, "missing or non-string 'functionCallId'")
            return null
        }
        val surfaceId = rendererCallSurfaces[requestId]
        if (surfaceId == null) {
            rpcWireError(envelopeKey, "unknown function call")
            return null
        }
        val hasResult = payload.containsKey("value")
        val errorRaw = payload["error"]
        val errorMap = errorRaw as? Map<*, *>
        val unsupported = payload.keys.any { it !in setOf("functionCallId", "value", "error") } ||
            (payload.containsKey("error") && (errorMap == null || errorMap["code"] !is String ||
                errorMap["message"] !is String || errorMap.keys.any { it !in setOf("code", "message") }))
        if (unsupported || hasResult == payload.containsKey("error")) {
            // Both present or both absent → wire-format violation.
            rpcWireError(
                envelopeKey,
                "exactly one of 'value' / 'error' must be present",
            )
            return A2UIRpcResponse.failure(
                direction = direction,
                surfaceId = surfaceId,
                requestId = requestId,
                error = A2UIRpcError.wireFormat(
                    "$envelopeKey envelope had both or neither of value/error",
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
            val code = errMap["code"] as String
            val message = errMap["message"] as String
            A2UIRpcResponse.failure(
                direction = direction,
                surfaceId = surfaceId,
                requestId = requestId,
                error = A2UIRpcError(code, message),
            )
        } else {
            A2UIRpcResponse.success(
                direction = direction,
                surfaceId = surfaceId,
                requestId = requestId,
                result = payload["value"],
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
        val permissionError = validateCatalogCall(request.name, request.catalogId, request.direction)
        if (permissionError != null) {
            failAgentRequest(request.surfaceId, request.requestId, permissionError)
            return
        }
        val descriptor = catalogs.resolveFunction(request.name, request.catalogId!!, _protocolVersion)
        if (!descriptor.hasLocalImplementation && !catalogs.isBuiltinFunction(request.catalogId!!, request.name)) {
            failAgentRequest(request.surfaceId, request.requestId,
                invalidFunctionCall("Function '${request.name}' is not implemented on the renderer"))
            return
        }
        val rawArgs = request.args
        val preflightError = preflightNestedArguments(rawArgs, defaultCatalogId, 0) ?:
            preflightFormatString(request.name, request.catalogId!!, rawArgs, 0)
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
            incomingFunctions[request.requestId] = function
            val resolvedRequest = request.copy(args = resolvedArgs)
            if (preferHostHandler() && handler != null) {
                handler(resolvedRequest)
            } else if (hasTypedImplementation && evaluateRendererFunction != null) {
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
                    validateCatalogCall(name, catalogId, A2UIRpcRequest.Direction.AGENT_TO_RENDERER)?.let { return it }
                    val function = catalogs.resolveFunction(name, catalogId!!, _protocolVersion)
                    if (function.returnType == A2UIFunctionReturnType.VOID) return invalidFunctionCall("Void function '$name' cannot be an RPC argument")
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

    private fun preflightFormatString(
        name: String,
        catalogId: String,
        args: Map<String, Any?>,
        depth: Int,
    ): A2UIRpcError? {
        if (name != "formatString" || !catalogs.isBuiltinFunction(catalogId, name)) return null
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
            val value = parseStaticInterpolation(expression, catalogId, depth + 1)
            preflightNestedArguments(value, catalogId, depth + 1)?.let { return it }
            index = end + 1
        }
        return null
    }

    private fun parseStaticInterpolation(expression: String, catalogId: String, depth: Int): Any? {
        if (depth > 64) throw IllegalArgumentException("RPC interpolation nesting exceeds maximum depth 64")
        val match = Regex("^([a-zA-Z_][a-zA-Z0-9_]*)\\(([\\s\\S]*)\\)$").find(expression)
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
        direction: A2UIRpcRequest.Direction,
        trustedUserActivation: Boolean = false,
    ): A2UIRpcError? {
        if (catalogId.isNullOrBlank()) return invalidFunctionCall("RPC catalogId is required")
        return try {
            val descriptor = catalogs.resolveFunction(name, catalogId, _protocolVersion)
            val caller = if (direction == A2UIRpcRequest.Direction.AGENT_TO_RENDERER) "agent" else "renderer"
            descriptor.permissionError(caller, caller == "renderer" && trustedUserActivation)?.let(::invalidFunctionCall)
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
        println("[A2UI] error: v1.0 RPC '$envelopeKey' envelope invalid — $detail")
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
        val call = mutableMapOf<String, Any?>("@call" to req.name, "args" to req.args)
        req.catalogId?.let { call["catalogId"] = it }
        val payload = mapOf<String, Any?>(
            "surfaceId" to req.surfaceId,
            "functionCallId" to req.requestId,
            "callFunction" to call,
        )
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
        val base = mutableMapOf<String, Any?>("functionCallId" to resp.requestId)
        if (resp.isSuccess) {
            base["value"] = resp.result
        } else {
            val err = resp.error!!
            base["error"] = mapOf("code" to err.code, "message" to (err.message ?: err.code))
        }
        return base
    }
}
