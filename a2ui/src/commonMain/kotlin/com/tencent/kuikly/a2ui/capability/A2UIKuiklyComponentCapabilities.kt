package com.tencent.kuikly.a2ui.capability

import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.extensions.A2UIExtensionRegistry

internal object A2UIKuiklyComponentCapabilities {
    fun containsCatalog(id: String): Boolean = A2UICustomViewRegistry.hasCatalog(id) ||
        (id !in A2UIStandardCatalog.ids && A2UIExtensionRegistry.hasCatalog(id))

    fun supportsComponent(id: String, name: String): Boolean =
        A2UICustomViewRegistry.lookupCatalog(id, name) != null ||
            (id !in A2UIStandardCatalog.ids && A2UIExtensionRegistry.lookup(id, name) != null)

    fun hasImplementation(id: String, name: String): Boolean =
        id in A2UIStandardCatalog.ids && name in A2UIStandardCatalog.components ||
            A2UICustomViewRegistry.lookupCatalog(id, name) != null || A2UIExtensionRegistry.lookup(id, name) != null

    fun additionalCatalogIds(registeredIds: Set<String>): Set<String> = linkedSetOf<String>().apply {
        addAll(A2UICustomViewRegistry.catalogIds())
        A2UIExtensionRegistry.catalogIds().filterTo(this) { it !in A2UIStandardCatalog.ids && it !in registeredIds }
    }

    fun bundledExtensions(): Set<String> = A2UIExtensionRegistry.componentNames(KUIKLY_BASIC_CATALOG_ID)
}
