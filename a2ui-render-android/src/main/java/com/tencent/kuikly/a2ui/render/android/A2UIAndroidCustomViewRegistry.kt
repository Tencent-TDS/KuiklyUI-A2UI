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

import android.content.Context
import android.util.SizeF
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.export.IKuiklyRenderViewExport
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Process-global registry for user-supplied A2UI custom render views on Android.
 *
 * This registry is shared by:
 *  - [A2UISurfaceView] — the standalone native-page host. It registers its own
 *    per-surface [IKuiklyRenderExport] on init, replays existing entries, and
 *    listens for future changes.
 *  - [A2UIKuiklyBaseViewSupport] — the Kuikly-embedded-page host. It wraps
 *    the user-supplied `KuiklyRenderViewBaseDelegatorDelegate` and, when the
 *    core framework calls back with `registerExternalRenderView(export)`,
 *    installs every currently-registered entry onto that export **and** keeps
 *    a weak reference to the export so subsequent register / unregister events
 *    fan-out to it automatically.
 *  - [A2UIAndroidNativeMethodHandler] — bridges register / unregister events
 *    into the KMP-side [com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry] so
 *    that the DSL applier can distinguish custom components in both modes.
 *  - [A2UIBridgeModule] — resolves `measurer` by name when the KMP side asks
 *    for an intrinsic size via `calculateCustomViewSize`.
 *
 * Registration is process-global and idempotent; every host sees the same
 * table so an app only needs to register a custom view once during startup.
 *
 * Threading: this object is fully synchronised via `ConcurrentHashMap` /
 * `Collections.synchronizedSet`. Callers do not need to hold any external
 * lock, and change listeners may fire on the caller's thread.
 */
object A2UIAndroidCustomViewRegistry {

    /**
     * Intrinsic-size resolver attached to a custom render view at
     * registration time. Called synchronously on the Kuikly Context Thread
     * each time the Flex engine needs an intrinsic size for the registered
     * component — exactly the role an `IKuiklyRenderShadowExport` used to
     * fill before this project migrated custom-view measurement off the
     * Shadow mechanism onto the standard Kuikly Module channel.
     *
     * Return `null` on an axis (via `SizeF(0f, 0f)` or similar) and A2UI
     * will fall back to `width = parent cross-axis constraint`,
     * `height = 0`. JSON-side `width` / `height` always win over the
     * measurer result.
     *
     * Units: both inputs and outputs are in Kuikly's **logical unit (dp)**
     * — the same unit the KMP-side
     * `A2UICustomComponentView.measure` receives and writes back to
     * `measureOutput`. **Do NOT multiply by `displayMetrics.density` here**:
     * the Kuikly native render handler converts dp → px on its own when
     * laying the Android view out, so pre-scaling would make the component
     * render at `density` × its intended size (a very easy footgun).
     *
     * (Historical note: Kuikly's old `IKuiklyRenderShadowExport
     * .calculateRenderViewSize` worked in px because it sat on the native
     * side of the dp→px conversion. The A2UI measurer sits on the KMP
     * side, upstream of that conversion, so the convention is now dp.)
     *
     * Threading: runs inline on the Kuikly Context Thread; must not block
     * on UI work. Dynamic-size scenarios (content height arriving after
     * an async load) belong on the second-pass
     * `A2UIBridgeManager.notifyCustomViewResize` path.
     */
    fun interface A2UICustomViewMeasurer {
        fun measure(constraintWidthPx: Float, constraintHeightPx: Float): SizeF
    }

    /**
     * A single registration entry — the view factory plus an optional
     * intrinsic-size measurer.
     */
    data class Entry(
        val creator: (Context) -> IKuiklyRenderViewExport,
        val measurer: A2UICustomViewMeasurer?
    )

    /** viewName → entry. */
    private val entries: MutableMap<String, Entry> = ConcurrentHashMap()

    /**
     * Live [IKuiklyRenderExport]s the wrap-delegate has seen. Weak so we don't
     * hold Kuikly page instances alive. Set-of-map-keys pattern (à la
     * `Collections.newSetFromMap`) so removal semantics match a regular Set.
     */
    private val attachedExports: MutableSet<IKuiklyRenderExport> =
        Collections.newSetFromMap(WeakHashMap<IKuiklyRenderExport, Boolean>())

    /**
     * Listener notified when the process-global registry changes. Used by
     * [A2UISurfaceView] (native-page mode) to fan-out to every live surface's
     * Kotlin core, and by [A2UIAndroidNativeMethodHandler] (Kuikly-embedded
     * mode) to bridge register events into the KMP-side registry.
     */
    interface ChangeListener {
        fun onRegister(viewName: String, entry: Entry)
        fun onUnregister(viewName: String)
    }

    private val listeners: MutableSet<ChangeListener> =
        Collections.synchronizedSet(mutableSetOf())

    // region public API

    const val BINDING_TOKENS_PROP = "__a2uiBindingTokens"

    /** Read the token delivered by setProp; cache it with the corresponding user interaction. */
    @JvmStatic
    fun bindingToken(tokensJson: String, property: String): String? = try {
        (org.json.JSONObject(tokensJson).opt(property) as? String)?.takeIf { it.isNotEmpty() }
    } catch (_: org.json.JSONException) {
        null
    }

    /**
     * Report a user-originated change only, never from programmatic setProp.
     * value accepts null, String, Boolean, finite Number, List and string-keyed Map.
     * Both standalone and embedded hosts use the owning Kuikly pager id/nativeRef.
     * Missing/stale tokens are rejected by Kotlin; native never chooses a model path.
     */
    @JvmStatic
    fun notifyCustomPropertyChanged(
        pagerId: String,
        nativeRef: Int,
        property: String,
        value: Any?,
        token: String
    ): Boolean {
        if (pagerId.isEmpty() || nativeRef <= 0 || property.isEmpty() || token.isEmpty()) return false
        val payload = try {
            org.json.JSONObject().put("nativeRef", nativeRef).put("property", property)
                .put("value", jsonValue(value)).put("token", token).toString()
        } catch (_: IllegalArgumentException) {
            return false
        } catch (_: org.json.JSONException) {
            return false
        }
        com.tencent.kuikly.core.render.android.scheduler.KuiklyRenderCoreContextScheduler.scheduleTask {
            com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.callKotlinMethod(
                com.tencent.kuikly.a2ui.bridge.A2UIKotlinMethod.CUSTOM_PROPERTY_CHANGED,
                pagerId, payload, null
            )
        }
        return true
    }

    private fun jsonValue(value: Any?): Any = when (value) {
        null -> org.json.JSONObject.NULL
        is String, is Boolean -> value
        is Number -> {
            require(value.toDouble().isFinite()) { "Custom property numbers must be finite" }
            value
        }
        is List<*> -> org.json.JSONArray().also { array -> value.forEach { array.put(jsonValue(it)) } }
        is Map<*, *> -> org.json.JSONObject().also { obj ->
            value.forEach { (key, item) ->
                require(key is String) { "Custom property object keys must be strings" }
                obj.put(key, jsonValue(item))
            }
        }
        else -> throw IllegalArgumentException("Custom property value is not a JSON value")
    }

    /**
     * Register a custom render view **globally**. Existing hosts (both native-
     * page A2UISurfaceView and Kuikly-embedded A2UISurfaceDSLView) pick up the
     * new view immediately via the ChangeListener fan-out below.
     */
    fun register(
        viewName: String,
        creator: (Context) -> IKuiklyRenderViewExport,
        measurer: A2UICustomViewMeasurer? = null
    ) {
        if (viewName.isEmpty()) return
        if (viewName == A2UIScrollRenderView.VIEW_NAME || viewName == A2UINestedScrollHostView.VIEW_NAME) {
            android.util.Log.e("A2UI", "Custom render view registration rejected: reserved SDK name $viewName")
            return
        }
        val entry = Entry(creator, measurer)
        entries[viewName] = entry
        // Fan-out to every already-attached host [IKuiklyRenderExport]. Doing
        // this here (rather than only inside ChangeListener) means an
        // A2UIKuiklyBaseViewSupport host that has *already* completed
        // registerExternalRenderView still sees the new viewName without
        // requiring its own listener.
        val exportSnapshot = synchronized(attachedExports) { attachedExports.toList() }
        for (export in exportSnapshot) {
            installEntry(export, viewName, entry)
        }
        val listenerSnapshot = synchronized(listeners) { listeners.toList() }
        for (l in listenerSnapshot) l.onRegister(viewName, entry)
    }

    fun unregister(viewName: String) {
        if (viewName.isEmpty()) return
        entries.remove(viewName) ?: return
        // Installed factories resolve entries on each creation; removing the
        // entry disables the implementation without disrupting existing views.
        val listenerSnapshot = synchronized(listeners) { listeners.toList() }
        for (l in listenerSnapshot) l.onUnregister(viewName)
    }

    /** Snapshot of the current entries; safe to iterate on any thread. */
    fun snapshot(): List<Pair<String, Entry>> =
        entries.entries.map { it.key to it.value }

    /** Return the names currently registered. */
    fun viewNames(): List<String> = entries.keys.toList()

    fun get(viewName: String): Entry? = entries[viewName]

    fun isRegistered(viewName: String): Boolean = entries.containsKey(viewName)

    /** Look up the measurer registered for [viewName], or `null` when absent. */
    fun lookupMeasurer(viewName: String): A2UICustomViewMeasurer? =
        entries[viewName]?.measurer

    fun addChangeListener(listener: ChangeListener) {
        listeners.add(listener)
    }

    fun removeChangeListener(listener: ChangeListener) {
        listeners.remove(listener)
    }

    // endregion

    // region attached-exports (used by A2UIKuiklyBaseViewSupport)

    /**
     * Attach a host [IKuiklyRenderExport] to this registry so that:
     *   1. every entry currently in the table is installed on it immediately;
     *   2. any subsequent [register] call also fans out to it.
     *
     * Called by [A2UIKuiklyBaseViewSupport] from the wrap-delegate's
     * `registerExternalRenderView(export)` hook, i.e. once per Kuikly page
     * initialisation, before the KMP core issues any `createRenderView(name, …)`.
     *
     * Idempotent — attaching the same export twice is a no-op.
     */
    fun attachExport(export: IKuiklyRenderExport) {
        val added = synchronized(attachedExports) { attachedExports.add(export) }
        if (!added) return
        // Replay every existing entry onto the freshly-attached export.
        for ((name, entry) in snapshot()) {
            installEntry(export, name, entry)
        }
    }

    /**
     * Reverse of [attachExport]. Not strictly required — the WeakHashMap
     * cleans up on GC — but exposed for tests / explicit teardown.
     */
    fun detachExport(export: IKuiklyRenderExport) {
        synchronized(attachedExports) { attachedExports.remove(export) }
    }

    // endregion

    fun createRegisteredView(viewName: String, context: Context): IKuiklyRenderViewExport =
        entries[viewName]?.creator?.invoke(context)
            ?: com.tencent.kuikly.core.render.android.expand.component.KRView(context)

    private fun installEntry(export: IKuiklyRenderExport, name: String, entry: Entry) {
        // IKuiklyRenderExport is a plain map wrapper: put is safe to call at
        // any time and lookups by createRenderView are per-request.
        // Duplicated puts simply replace the previous factory. We no longer
        // forward any shadow creator — intrinsic size now flows through the
        // measurer / Module channel instead.
        export.renderViewExport(name, { context -> createRegisteredView(name, context) }, null)
    }
}
