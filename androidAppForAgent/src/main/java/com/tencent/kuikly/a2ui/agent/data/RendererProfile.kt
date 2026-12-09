package com.tencent.kuikly.a2ui.agent.data

import com.tencent.kuikly.a2ui.capability.A2UICapabilityRegistry
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import org.json.JSONArray
import org.json.JSONObject

enum class RendererProfile(val id: String, val catalogId: String, val styles: Boolean) {
    BASIC("basic-v1", OFFICIAL_BASIC_CATALOG_ID, false),
    KUIKLY("kuikly-v1", KUIKLY_BASIC_CATALOG_ID, true);

    internal fun requireCatalog(id: String) {
        if (id != catalogId || id !in supportedUiCatalogIds()) throw SyncRequired()
    }

    internal fun supportsComponent(name: String): Boolean = registry.supportsComponent(catalogId, name)

    internal fun supportsFunction(name: String): Boolean = name == "@index" ||
        runCatching { registry.resolveFunction(name, catalogId) }.isSuccess

    fun capabilities(): JSONObject {
        requireCatalog(catalogId)
        return JSONObject().put("1.0", JSONObject().put("supportedCatalogIds",
            JSONArray(supportedUiCatalogIds().toList() + RpcCall.CATALOG_ID)))
    }

    companion object {
        private val registry by lazy { A2UICapabilityRegistry.bundled() }

        private fun supportedUiCatalogIds(): Set<String> {
            val capabilities = registry.capabilities()["1.0"] as? Map<*, *> ?: return emptySet()
            val ids = capabilities["supportedCatalogIds"] as? List<*> ?: return emptySet()
            return ids.filterIsInstance<String>().filter { id -> entries.any { it.catalogId == id } }.toSet()
        }

        fun fromId(id: String): RendererProfile = entries.singleOrNull { it.id == id } ?: throw SyncRequired()

        fun parse(capabilities: JSONObject): RendererProfile {
            val profile = fromId(capabilities.getString("id"))
            if (capabilities.getString("protocolVersion") != "1.0" ||
                capabilities.getString("catalogId") != profile.catalogId ||
                (capabilities.has("styles") && capabilities.getBoolean("styles") != profile.styles)) throw SyncRequired()
            profile.requireCatalog(profile.catalogId)
            listOf("components", "functions").forEach { key ->
                capabilities.optJSONArray(key)?.let { names ->
                    (0 until names.length()).forEach { index ->
                        val name = names.getString(index)
                        if (if (key == "components") !profile.supportsComponent(name) else !profile.supportsFunction(name)) throw SyncRequired()
                    }
                }
            }
            return profile
        }
    }
}
