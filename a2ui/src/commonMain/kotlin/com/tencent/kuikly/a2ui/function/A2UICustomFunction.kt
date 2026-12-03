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

package com.tencent.kuikly.a2ui.function

import com.tencent.kuikly.core.nvi.serialization.json.JSONObject

/**
 * Return type of a custom A2UI function.
 *
 * Per A2UI v0.9 catalog semantics, functions used as expressions must be
 * synchronous and return one of: STRING, BOOLEAN, NUMBER, ARRAY. Functions
 * used as actions (functionCall inside `action`) return VOID.
 */
enum class A2UIFunctionReturnType {
    STRING,
    BOOLEAN,
    NUMBER,
    ARRAY,
    OBJECT,
    ANY,
    VALIDATION_RESULT,
    VOID;

    fun toWire(): String = if (this == VALIDATION_RESULT) "validationResult" else name.lowercase()

    companion object {
        fun fromWire(s: String?): A2UIFunctionReturnType? = when (s?.lowercase()) {
            "string" -> STRING
            "boolean", "bool" -> BOOLEAN
            "number", "int", "float", "double" -> NUMBER
            "array", "list" -> ARRAY
            "object" -> OBJECT
            "any" -> ANY
            "validationresult", "validation_result" -> VALIDATION_RESULT
            "void", "unit", "null", "none" -> VOID
            else -> null
        }
    }
}

/**
 * Invocation mode for a custom function.
 *
 * Only applies to VOID functions:
 *   - [SYNC]: Handler is executed on the calling thread (Kuikly Context Thread).
 *             Callers must return quickly to avoid stalling render/parse. See
 *             the A2UI custom function integration docs for details.
 *   - [ASYNC]: Handler is dispatched to the platform's main thread and fires
 *              without blocking the caller.
 *
 * For non-VOID return types (STRING/BOOLEAN/NUMBER/ARRAY), the mode is
 * silently coerced to [SYNC] because expression evaluation requires an
 * immediate value.
 */
enum class A2UIFunctionInvokeMode {
    SYNC,
    ASYNC;

    fun toWire(): String = name.lowercase()

    companion object {
        fun fromWire(s: String?): A2UIFunctionInvokeMode = when (s?.lowercase()) {
            "async" -> ASYNC
            else -> SYNC
        }
    }
}

/**
 * Metadata describing a custom A2UI function. The actual implementation
 * (the handler closure) lives on the native (platform) side; this Kotlin
 * side only knows the signature so it can (a) accept/route the call and
 * (b) coerce the returned value into the expected type.
 */
data class A2UICustomFunctionDescriptor(
    val name: String,
    val returnType: A2UIFunctionReturnType,
    val invokeMode: A2UIFunctionInvokeMode,
    /**
     * v1.0: Optional catalog qualifier used to disambiguate same-named
     * functions coming from different catalogs (see PR-8 of the v1.0
     * upgrade). `null` means "global / no catalog" — the pre-PR-8 behaviour.
     *
     * Legacy v0.9 [A2UICustomFunctionRegistry.lookup] first tries an exact
     * `(catalogId, name)` descriptor, then falls back to the global name.
     * Protocol v1.0 uses [A2UICustomFunctionRegistry.lookupExact] only and
     * never falls back across catalog identities.
     */
    val catalogId: String? = null,
    val allowedCallers: String? = null,
    val requiresUserActivation: Boolean = false,
    val hasLocalImplementation: Boolean = true,
) {
    fun permissionError(caller: String, userActivated: Boolean): String? {
        if (caller !in setOf("renderer", "agent")) return "Unknown caller '$caller'"
        val allowed = allowedCallers ?: "rendererOnly"
        if (allowed !in setOf("rendererOnly", "agentOnly", "rendererOrAgent")) return "Unknown caller policy '$allowed'"
        if (allowed == "rendererOnly" && caller != "renderer" || allowed == "agentOnly" && caller != "agent") {
            return "Caller '$caller' is not allowed for '$name'"
        }
        if (requiresUserActivation && !userActivated) return "Function '$name' requires user activation"
        return null
    }

    /** Catalog-qualified specs retain exact identity across the native boundary. */
    fun toSpec(): String {
        if (catalogId.isNullOrEmpty()) return "${returnType.toWire()}|${invokeMode.toWire()}"
        return JSONObject().put("name", name).put("catalogId", catalogId)
            .put("returnType", returnType.toWire()).put("invokeMode", invokeMode.toWire())
            .put("allowedCallers", allowedCallers ?: "rendererOnly")
            .put("requiresUserActivation", requiresUserActivation)
            .put("hasLocalImplementation", hasLocalImplementation).toString()
    }

    companion object {
        /**
         * Parse a wire-format spec back into a descriptor. Unknown/absent tokens
         * fall back to sensible defaults (`SYNC` for mode). Returns `null` if
         * the return type token is invalid.
         */
        fun parseSpec(name: String, spec: String): A2UICustomFunctionDescriptor? {
            if (spec.trimStart().startsWith("{")) {
                return try {
                    val json = JSONObject(spec)
                    val rt = A2UIFunctionReturnType.fromWire(json.optString("returnType")) ?: return null
                    val catalog = json.optString("catalogId").takeIf { it.isNotBlank() }
                    val callers = json.optString("allowedCallers", "rendererOnly").takeIf {
                        it in setOf("rendererOnly", "agentOnly", "rendererOrAgent")
                    } ?: return null
                    val mode = if (rt == A2UIFunctionReturnType.VOID) A2UIFunctionInvokeMode.fromWire(json.optString("invokeMode"))
                        else A2UIFunctionInvokeMode.SYNC
                    val functionName = json.optString("name", name)
                    if (functionName.isBlank() || name != functionName && (catalog == null || name != "$catalog::$functionName")) return null
                    A2UICustomFunctionDescriptor(functionName, rt, mode, catalog, callers,
                        json.optBoolean("requiresUserActivation", false),
                        json.optBoolean("hasLocalImplementation", true))
                } catch (_: Throwable) {
                    null
                }
            }
            val parts = spec.split("|", limit = 2)
            val rt = A2UIFunctionReturnType.fromWire(parts.getOrNull(0)) ?: return null
            var mode = A2UIFunctionInvokeMode.fromWire(parts.getOrNull(1))
            // Non-void functions must be synchronous (expression evaluation is
            // synchronous). We silently coerce here — no assertion required.
            if (rt != A2UIFunctionReturnType.VOID) {
                mode = A2UIFunctionInvokeMode.SYNC
            }
            return A2UICustomFunctionDescriptor(name, rt, mode)
        }
    }
}

/**
 * Global registry of custom A2UI function metadata.
 *
 * Global scope means: once a function is registered from any native surface
 * view, it is available to every A2UI instance in the process. This mirrors
 * the platform's expectation that a "product-level" function library is
 * shared across all A2UI cards the app renders.
 *
 * The registry only stores the [A2UICustomFunctionDescriptor] metadata.
 * The actual handler (which knows how to execute the function on the
 * platform side) is held by the native layer registry — see the platform
 * implementations of `A2UISurfaceView`. When a function is invoked, the
 * Kotlin layer looks up the descriptor here (to know the return type and
 * invoke mode) and then calls back into native via
 * [com.tencent.kuikly.a2ui.bridge.A2UINativeMethod.INVOKE_CUSTOM_FUNCTION].
 *
 * Names of the 14 built-in A2UI v0.9 functions are reserved and cannot be
 * overridden here; the framework's built-in evaluators take precedence for
 * those names.
 */
object A2UICustomFunctionRegistry {

    /**
     * Names of A2UI v0.9 built-in functions that are handled directly by the
     * framework (see [com.tencent.kuikly.a2ui.adapter.A2UIProtocolAdapter]).
     * These names are reserved: attempts to register/override them are ignored.
     */
    private val RESERVED_NAMES: Set<String> = setOf(
        // Check functions
        "required", "regex", "length", "numeric", "email",
        "and", "or", "not",
        // Format functions
        "formatString", "formatNumber", "formatCurrency", "formatDate",
        "pluralize",
        // Action functions
        "openUrl"
    )

    /**
     * Global function table. Keyed by function name.
     *
     * Uses a plain [MutableMap]; access is expected to happen on the Kuikly
     * Context Thread or the Android/iOS main thread when the surface view
     * calls register/unregister. Both patterns end up serialized through the
     * same platform's UI thread in practice, so no extra locking is added
     * here — keeping this KMP-friendly (no `synchronized`).
     */
    private val functions: MutableMap<Pair<String?, String>, A2UICustomFunctionDescriptor> = mutableMapOf()

    /** Exact identity is independent of separators in either catalog ID or name. */
    private fun keyOf(catalogId: String?, name: String): Pair<String?, String> =
        catalogId?.takeIf { it.isNotEmpty() } to name

    /**
     * Register (or replace) a custom function's metadata. Reserved names are
     * silently ignored so servers cannot shadow built-ins by accident.
     *
     * v1.0: descriptors carrying a non-null [A2UICustomFunctionDescriptor.catalogId]
     * are stored under a catalog-qualified key so that the same function name
     * can be defined by multiple catalogs in the same process (resolved per
     * call-site `catalogId` at lookup time).
     */
    fun register(descriptor: A2UICustomFunctionDescriptor) {
        if (descriptor.name.startsWith("@") || (descriptor.catalogId == null && descriptor.name in RESERVED_NAMES)) return
        functions[keyOf(descriptor.catalogId, descriptor.name)] = descriptor
    }

    /**
     * Convenience overload: parse the wire format then register.
     * Returns `true` if the descriptor was accepted.
     *
     * v1.0 overload accepts an optional [catalogId] so the platform bridge
     * can forward the catalog qualifier from `registerCustomFunction`.
     */
    fun register(name: String, spec: String, catalogId: String? = null): Boolean {
        val base = A2UICustomFunctionDescriptor.parseSpec(name, spec) ?: return false
        val desc = if (catalogId.isNullOrEmpty()) base else base.copy(catalogId = catalogId)
        if (desc.name.startsWith("@") || (desc.catalogId == null && desc.name in RESERVED_NAMES)) return false
        functions[keyOf(desc.catalogId, desc.name)] = desc
        return true
    }

    /**
     * Remove a previously registered function. No-op if the name is not
     * registered or is reserved.
     *
     * v1.0: pass [catalogId] to remove a catalog-qualified descriptor only;
     * leave `null` to remove the global/name-only descriptor.
     */
    fun unregister(name: String, catalogId: String? = null) {
        if (name.startsWith("@") || (catalogId == null && name in RESERVED_NAMES)) return
        functions.remove(keyOf(catalogId, name))
    }

    /**
     * Look up a registered function by name. Returns `null` for unknown or
     * reserved names.
     *
     * Legacy v0.9 compatibility lookup: try a supplied [catalogId] first,
     * then fall back to the global name-only descriptor. Protocol v1.0
     * resolves functions exclusively through [lookupExact], without fallback.
     */
    fun lookup(name: String, catalogId: String? = null): A2UICustomFunctionDescriptor? {
        if (name in RESERVED_NAMES) {
            return null
        }
        // 1) Exact catalog-qualified match (if a catalogId was supplied).
        if (!catalogId.isNullOrEmpty()) {
            val exact = functions[keyOf(catalogId, name)]
            if (exact != null) return exact
        }
        // 2) Fall back to the global/name-only descriptor.
        return functions[keyOf(null, name)]
    }

    fun lookupExact(name: String, catalogId: String): A2UICustomFunctionDescriptor? =
        functions[keyOf(catalogId, name)]?.takeIf { it.catalogId == catalogId }

    fun hasCatalog(catalogId: String): Boolean = functions.values.any { it.catalogId == catalogId }

    fun descriptors(): List<A2UICustomFunctionDescriptor> = functions.values.toList()

    /**
     * Test whether the given name refers to a reserved (built-in) A2UI function.
     * Framework code uses this to short-circuit custom-function fallback for
     * built-ins.
     */
    fun isReserved(name: String): Boolean = name in RESERVED_NAMES

    /**
     * Snapshot of all registered function names — mainly for diagnostics.
     */
    fun registeredNames(): Set<String> = functions.keys.map { (catalogId, name) ->
        if (catalogId == null) name else "$catalogId::$name"
    }.toSet()

    /**
     * Clear all registered functions. Primarily used by tests.
     */
    fun clearAll() {
        functions.clear()
    }
}
