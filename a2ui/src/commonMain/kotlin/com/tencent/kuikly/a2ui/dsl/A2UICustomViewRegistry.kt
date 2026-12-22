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

package com.tencent.kuikly.a2ui.dsl

/**
 * Global registry that tracks which viewNames the host app has declared as
 * A2UI custom render views. The actual UIView/View factory closure lives on
 * the native (platform) side; this Kotlin side only needs to know *whether*
 * a given viewName is a registered custom component so the DSL applier can
 * decide between:
 *
 *   - route to [com.tencent.kuikly.a2ui.views.A2UICustomComponentView]
 *     (viewName is a registered custom component)
 *   - fall back to a plain [com.tencent.kuikly.core.views.DivView]
 *     (viewName is not registered — treat as unknown / placeholder to avoid
 *     hitting the native `KRClassFromString` / `createRenderShadow` assert
 *     paths that would crash)
 *
 * Population happens automatically from the native layer: when the host
 * calls `A2UISurfaceView.registerCustomRenderView(viewName, creator)`, the
 * platform bridge forwards the viewName here via
 * [com.tencent.kuikly.a2ui.bridge.A2UIKotlinMethod.REGISTER_CUSTOM_VIEW].
 *
 * The registry is process-global to mirror the platform-side global creator
 * table, so a single surface view can render any registered custom component
 * regardless of which surface's init triggered the registration.
 */
object A2UICustomViewRegistry {

    /**
     * Set of currently-registered custom viewNames. Uses a plain [MutableSet]
     * without extra locking; the surface-view register/unregister calls are
     * serialised through the Kuikly Context Thread when they hit
     * [com.tencent.kuikly.a2ui.bridge.A2UIBridgeManager.callKotlinMethod].
     */
    private val viewNames: MutableSet<String> = mutableSetOf()
    private val catalogBindings = mutableMapOf<Pair<String, String>, String>()
    private val propertyBindings = mutableMapOf<Pair<String, String>, Map<String, String>>()

    fun registerCatalog(
        catalogId: String,
        componentType: String,
        viewName: String,
        writableProperties: Map<String, String> = emptyMap(),
    ) {
        require(catalogId.isNotBlank() && componentType.isNotBlank() && viewName.isNotBlank())
        require(writableProperties.all { (name, type) -> name.isNotBlank() && !name.startsWith("@") &&
            !name.startsWith("__") && type in com.tencent.kuikly.a2ui.adapter.A2UICustomPropertyBindings.types })
        val key = catalogId to componentType
        val extensions = com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry
        if (extensions.lookup(catalogId, componentType) != null || extensions.hasView(viewName) ||
            (catalogBindings[key] != null && catalogBindings[key] != viewName)) {
            println("[A2UI] error: native catalog registration rejected: $catalogId/$componentType -> $viewName")
            return
        }
        catalogBindings[key] = viewName
        propertyBindings[key] = writableProperties.toMap()
        viewNames.add(viewName)
    }

    fun lookupCatalog(catalogId: String, componentType: String): String? =
        catalogBindings[catalogId to componentType]

    fun usesNativeCustomView(catalogId: String, componentType: String): Boolean =
        lookupCatalog(catalogId, componentType)?.let(A2UIViewFactory::usesNativeCustomView) == true

    fun writableProperties(catalogId: String, componentType: String): Map<String, String> =
        propertyBindings[catalogId to componentType].orEmpty()

    fun catalogIds(): Set<String> = catalogBindings.keys.mapTo(linkedSetOf()) { it.first }

    fun hasCatalog(catalogId: String): Boolean = catalogBindings.keys.any { it.first == catalogId }

    fun registeredComponents(catalogId: String): Set<String> =
        catalogBindings.keys.filter { it.first == catalogId }.mapTo(linkedSetOf()) { it.second }

    fun unregisterCatalog(catalogId: String, componentType: String) {
        val key = catalogId to componentType
        val viewName = catalogBindings.remove(key) ?: return
        propertyBindings.remove(key)
        if (viewName !in catalogBindings.values) viewNames.remove(viewName)
    }

    /**
     * Register a custom viewName. No-op if [viewName] is blank.
     */
    fun register(viewName: String) {
        if (viewName.isBlank()) return
        if (com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry.hasView(viewName) ||
            A2UIViewFactory.isReservedViewName(viewName)) {
            println("[A2UI] error: native view registration rejected: reserved or duplicate view name: $viewName")
            return
        }
        viewNames.add(viewName)
    }

    /**
     * Remove a previously registered viewName. No-op if it was never registered.
     */
    fun unregister(viewName: String) {
        if (viewName.isEmpty()) return
        viewNames.remove(viewName)
    }

    /**
     * Test whether [viewName] has been registered as a custom render view by
     * the host app.
     */
    fun isRegistered(viewName: String): Boolean {
        if (viewName.isEmpty()) return false
        return viewName in viewNames
    }

    /**
     * Snapshot of all currently registered viewNames. Mainly for diagnostics.
     */
    fun registeredNames(): Set<String> = viewNames.toSet()

    /**
     * Clear the registry. Primarily used by tests.
     */
    fun clearAll() {
        viewNames.clear()
        catalogBindings.clear()
        propertyBindings.clear()
    }
}
