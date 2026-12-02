package com.tencent.kuikly.a2ui.catalog

import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion

class A2UICatalogRegistry {
    private val catalogs = linkedMapOf<String, A2UICatalogDefinition>()
    fun register(documentJson: String): A2UICatalogDefinition {
        val document = parseCatalogJson(documentJson)
        val definition = A2UICatalogDefinition(document) { catalogs[it] }
        val existing = catalogs[definition.catalogId]
        if (existing != null) {
            if (!jsonEqual(existing.document, document)) throw A2UICatalogException("Catalog ID '${definition.catalogId}' is already registered with different content")
            return existing
        }
        definition.check()
        catalogs[definition.catalogId] = definition
        return definition
    }
    fun contains(id: String): Boolean = catalogs.containsKey(id)
    fun catalog(id: String): A2UICatalogDefinition? = catalogs[id]
    fun definitions(): List<A2UICatalogDefinition> = catalogs.values.toList()
    fun unregister(catalogId: String): Boolean {
        if (catalogId == "kuikly_a2ui_catalog_v1_0.json" || catalogId == "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json") return false
        return catalogs.remove(catalogId) != null
    }
    fun resolve(explicitId: String?, defaultId: String?, version: A2UIProtocolVersion): A2UICatalogDefinition {
        if (version != A2UIProtocolVersion.V1_0) throw A2UICatalogException("Catalogs require protocol 1.0")
        val id = explicitId ?: defaultId ?: throw A2UICatalogException("Missing catalog ID")
        if (id.isBlank()) throw A2UICatalogException("Catalog ID must not be blank")
        return catalogs[id] ?: throw A2UICatalogException("Unknown catalog '$id'")
    }
    fun resolveFunction(name: String, catalogId: String, version: A2UIProtocolVersion = A2UIProtocolVersion.V1_0): A2UICatalogFunctionDefinition =
        resolve(catalogId, null, version).function(name) ?: throw A2UICatalogException("Unknown function '$name' in catalog '$catalogId'")
    fun validateComponent(raw: Map<String, Any?>, catalogId: String, defaultFunctionCatalogId: String? = null): String? =
        resolve(catalogId, null, A2UIProtocolVersion.V1_0).validateComponent(raw, defaultFunctionCatalogId)
    fun validateFunction(rawCall: Map<String, Any?>, catalogId: String, caller: String = "renderer", userActivated: Boolean = false, defaultFunctionCatalogId: String? = catalogId): A2UICatalogFunctionDefinition =
        resolve(catalogId, null, A2UIProtocolVersion.V1_0).validateFunction(rawCall, caller, userActivated, defaultFunctionCatalogId)
    fun validateResolvedFunction(rawCall: Map<String, Any?>, catalogId: String, caller: String = "renderer", userActivated: Boolean = false): A2UICatalogFunctionDefinition =
        resolve(catalogId, null, A2UIProtocolVersion.V1_0).validateFunction(rawCall, caller, userActivated, resolved = true)
    fun capabilities(includeInline: Boolean = false, predicateComponent: ((String, String) -> Boolean)? = null): Map<String, Any?> {
        val supported = catalogs.values.filter { catalog -> predicateComponent == null || catalog.components.keys.all { predicateComponent(catalog.catalogId, it) } }
        val version = linkedMapOf<String, Any?>("supportedCatalogIds" to supported.map { it.catalogId })
        if (includeInline) version["inlineCatalogs"] = supported.map { it.document }
        return snapshotMap(mapOf("1.0" to version))
    }
    companion object {
        fun bundled(includeExtensions: Boolean = false): A2UICatalogRegistry {
            val registry = A2UICatalogRegistry()
            val documents = if (includeExtensions) A2UIBundledCatalogs.documents else A2UIBundledCatalogs.basicDocuments
            for (json in documents) registry.register(json)
            return registry
        }
    }
}
