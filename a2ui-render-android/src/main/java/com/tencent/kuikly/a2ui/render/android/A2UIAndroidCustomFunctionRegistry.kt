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

package com.tencent.kuikly.a2ui.render.android

import android.os.Looper
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-global registry for user-supplied A2UI custom function handlers on Android.
 *
 * This registry is shared by:
 *   - [A2UISurfaceView] — the standalone native-page host.
 *   - [A2UIAndroidNativeMethodHandler] — the handler installed on the Kuikly
 *     render pipeline when A2UI is embedded inside a Kuikly page via
 *     `A2UISurfaceDSLView`.
 *
 * Registration is process-global and idempotent; both hosts see the same
 * function table so an app only needs to register a custom function once.
 *
 * Threading contract for [Handler.invoke]:
 *  - When `invokeMode = "sync"` the handler runs on the Kuikly Context Thread.
 *    Keep the work brief; do NOT block on network or disk I/O.
 *  - When `invokeMode = "async"` (VOID only) the handler runs on the Android
 *    main thread and its return value is ignored.
 */
object A2UIAndroidCustomFunctionRegistry {

    /**
     * Return type token for a custom A2UI function's handler.
     * Must match the wire tokens accepted by `A2UIFunctionReturnType.fromWire`
     * in commonMain.
     */
    const val RETURN_TYPE_STRING = "string"
    const val RETURN_TYPE_BOOLEAN = "boolean"
    const val RETURN_TYPE_NUMBER = "number"
    const val RETURN_TYPE_ARRAY = "array"
    const val RETURN_TYPE_OBJECT = "object"
    const val RETURN_TYPE_VALIDATION_RESULT = "validationResult"
    const val RETURN_TYPE_VOID = "void"

    const val INVOKE_MODE_SYNC = "sync"
    const val INVOKE_MODE_ASYNC = "async"

    /**
     * A user-supplied handler for a custom A2UI function.
     * See the class KDoc for threading semantics and accepted return types.
     */
    fun interface Handler {
        fun invoke(args: org.json.JSONObject): Any?
    }

    private data class FunctionKey(val catalogId: String?, val name: String)

    private val handlers: MutableMap<FunctionKey, Handler> = ConcurrentHashMap()
    private val descriptors: MutableMap<FunctionKey, String> = ConcurrentHashMap()

    /**
     * Listener notified when the process-global registry changes. Used by
     * [A2UISurfaceView] to forward the new function into every live surface's
     * Kotlin core so it can be resolved during rendering.
     */
    interface ChangeListener {
        fun onRegister(name: String, spec: String)
        fun onUnregister(name: String)
    }

    private val listeners: MutableSet<ChangeListener> =
        java.util.Collections.synchronizedSet(mutableSetOf())

    /** Snapshot of all currently-registered "name → spec" pairs. */
    fun snapshot(): List<Pair<String, String>> =
        descriptors.entries.map { it.key.name to it.value }

    fun addChangeListener(listener: ChangeListener) {
        listeners.add(listener)
    }

    fun removeChangeListener(listener: ChangeListener) {
        listeners.remove(listener)
    }

    /**
     * Register a custom A2UI function. See [A2UISurfaceView.registerCustomFunction]
     * for the full contract; this method is equivalent and shared across hosts.
     */
    fun register(name: String, returnType: String, invokeMode: String, handler: Handler) {
        if (name.isEmpty()) return
        val spec = "$returnType|$invokeMode"
        val key = FunctionKey(null, name)
        handlers[key] = handler
        descriptors[key] = spec
        val snapshot = synchronized(listeners) { listeners.toList() }
        for (l in snapshot) l.onRegister(name, spec)
    }

    fun registerCatalogFunction(
        catalogId: String,
        name: String,
        returnType: String,
        invokeMode: String = INVOKE_MODE_SYNC,
        allowedCallers: String? = null,
        requiresUserActivation: Boolean = false,
        hasLocalImplementation: Boolean = false,
        handler: Handler? = null
    ) {
        require(name.isNotBlank() && catalogId.isNotBlank())
        require(returnType in setOf(RETURN_TYPE_STRING, RETURN_TYPE_BOOLEAN, RETURN_TYPE_NUMBER,
            RETURN_TYPE_ARRAY, RETURN_TYPE_OBJECT, RETURN_TYPE_VALIDATION_RESULT, RETURN_TYPE_VOID))
        require(invokeMode == INVOKE_MODE_SYNC || invokeMode == INVOKE_MODE_ASYNC)
        require(handler == null || invokeMode == INVOKE_MODE_SYNC) {
            "Catalog async local functions require a completion/error protocol; register sync instead"
        }
        val descriptor = org.json.JSONObject().put("catalogId", catalogId).put("name", name)
            .put("returnType", returnType).put("invokeMode", invokeMode)
            .put("requiresUserActivation", requiresUserActivation).put("hasLocalImplementation", hasLocalImplementation || handler != null)
        require(allowedCallers == null || allowedCallers in setOf("rendererOnly", "agentOnly", "rendererOrAgent"))
        if (allowedCallers != null) descriptor.put("allowedCallers", allowedCallers)
        val key = FunctionKey(catalogId, name)
        if (handler != null) handlers[key] = handler else handlers.remove(key)
        val spec = descriptor.toString()
        descriptors[key] = spec
        val snapshot = synchronized(listeners) { listeners.toList() }
        for (listener in snapshot) listener.onRegister(name, spec)
    }

    fun unregister(name: String) {
        if (name.isEmpty()) return
        handlers.remove(FunctionKey(null, name))
        descriptors.remove(FunctionKey(null, name))
        val snapshot = synchronized(listeners) { listeners.toList() }
        for (l in snapshot) l.onUnregister(name)
    }

    fun unregisterCatalogFunction(name: String, catalogId: String) {
        require(name.isNotBlank() && catalogId.isNotBlank())
        val key = FunctionKey(catalogId, name)
        handlers.remove(key)
        descriptors.remove(key)
        val payload = org.json.JSONObject().put("catalogId", catalogId).put("name", name).toString()
        val snapshot = synchronized(listeners) { listeners.toList() }
        for (listener in snapshot) listener.onUnregister(payload)
    }

    fun unregisterCatalog(catalogId: String) {
        descriptors.keys.filter { it.catalogId == catalogId }.forEach {
            unregisterCatalogFunction(it.name, catalogId)
        }
    }

    /**
     * Look up and execute the handler registered for [name].
     *
     * On the SYNC path (or VOID|SYNC) this method runs the handler inline on
     * the current (Kuikly Context) thread and returns the coerced value.
     *
     * On the ASYNC path (VOID|ASYNC) this method posts to the Android main
     * thread and returns `null` immediately.
     *
     * @return coerced return value for SYNC; `null` for ASYNC / missing / VOID.
     */
    fun invokeLocally(name: String, argsJson: String, spec: String): Any? {
        val definition = if (spec.trimStart().startsWith("{")) {
            try { org.json.JSONObject(spec) } catch (_: Exception) { return errorResult("Invalid native function spec") }
        } else null
        if (definition?.has("name") == true && definition.optString("name") != name) return errorResult("Native function name mismatch")
        val catalogId = if (definition?.has("catalogId") == true) {
            (definition.opt("catalogId") as? String)?.takeIf { it.isNotBlank() } ?: return errorResult("Invalid native function catalogId")
        } else null
        val handler = handlers[FunctionKey(catalogId, name)] ?: return errorResult("No native implementation for '$name'")
        val args = try {
            org.json.JSONObject(argsJson)
        } catch (e: Exception) {
            org.json.JSONObject()
        }
        val parts = spec.split("|")
        val returnType = (definition?.optString("returnType", RETURN_TYPE_STRING)
            ?: parts.getOrNull(0) ?: RETURN_TYPE_STRING).lowercase()
        val invokeMode = (definition?.optString("invokeMode", INVOKE_MODE_SYNC)
            ?: parts.getOrNull(1) ?: INVOKE_MODE_SYNC).lowercase()

        if (returnType == RETURN_TYPE_VOID && invokeMode == INVOKE_MODE_ASYNC) {
            mainHandler.post {
                try {
                    explicitError(handler.invoke(args))?.let { reportAsyncError(catalogId, name, it) }
                } catch (e: Exception) {
                    reportAsyncError(catalogId, name, e.message ?: e.javaClass.simpleName)
                }
            }
            return null
        }

        return try {
            when (val raw = handler.invoke(args)) {
                null -> null
                is Unit -> null
                is String -> raw
                is Boolean -> raw
                is Number -> raw
                is org.json.JSONObject -> raw.toString()
                is org.json.JSONArray -> raw.toString()
                is Map<*, *> -> org.json.JSONObject(raw).toString()
                is List<*> -> org.json.JSONArray(raw).toString()
                is Array<*> -> org.json.JSONArray(raw.toList()).toString()
                else -> if (raw === org.json.JSONObject.NULL) null else raw.toString()
            }
        } catch (e: Exception) {
            Log.e(TAG, "custom function '$name' threw", e)
            errorResult(e.message ?: e.javaClass.simpleName)
        }
    }

    @Volatile
    var functionErrorHandler: ((catalogId: String?, name: String, message: String) -> Unit)? = null

    private fun errorResult(message: String): String =
        org.json.JSONObject().put("__a2uiFunctionError", message).toString()

    private fun reportAsyncError(catalogId: String?, name: String, message: String) {
        Log.e(TAG, "custom function '$name' failed: $message")
        try { functionErrorHandler?.invoke(catalogId, name, message) } catch (error: Exception) {
            Log.e(TAG, "custom function error listener threw", error)
        }
    }

    private fun explicitError(raw: Any?): String? = when (raw) {
        is Map<*, *> -> raw["__a2uiFunctionError"] as? String
        is org.json.JSONObject -> raw.opt("__a2uiFunctionError") as? String
        is String -> try { org.json.JSONObject(raw).opt("__a2uiFunctionError") as? String } catch (_: Exception) { null }
        else -> null
    }

    private val mainHandler = android.os.Handler(Looper.getMainLooper())
    private const val TAG = "A2UICustomFn"
}
