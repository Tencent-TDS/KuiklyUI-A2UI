package com.tencent.kuikly.a2ui.capability

import com.tencent.kuikly.a2ui.function.A2UICustomFunctionDescriptor
import com.tencent.kuikly.a2ui.function.A2UICustomFunctionRegistry
import com.tencent.kuikly.a2ui.function.A2UIFunctionInvokeMode
import com.tencent.kuikly.a2ui.function.A2UIFunctionReturnType
import com.tencent.kuikly.a2ui.protocol.A2UIProtocolVersion

const val OFFICIAL_BASIC_CATALOG_ID = "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
const val KUIKLY_BASIC_CATALOG_ID = "kuikly_a2ui_catalog_v1_0.json"

/** Legacy instances include Kuikly bindings; renderer-scoped instances use an exact component snapshot. */
class A2UICapabilityRegistry {
    private data class Names(val components: Set<String>, val functions: Set<String>)

    private var rendererComponents: Map<String, Set<String>>? = null
    internal val isRendererScoped: Boolean get() = rendererComponents != null
    private val catalogs = linkedMapOf<String, Names>()
    private val functionDescriptors = linkedMapOf<Pair<String, String>, A2UICustomFunctionDescriptor>()

    fun register(catalogId: String, components: Set<String> = emptySet(), functions: Set<String> = emptySet()) {
        require(catalogId.isNotBlank()) { "Catalog ID must not be blank" }
        require(components.all { it.isNotBlank() } && functions.all { it.isNotBlank() && !it.startsWith("@") }) {
            "Capability names must not be blank or system functions"
        }
        val existing = catalogs[catalogId]
        catalogs[catalogId] = Names(existing?.components.orEmpty() + components, existing?.functions.orEmpty() + functions)
    }

    fun registerFunction(descriptor: A2UICustomFunctionDescriptor) {
        val id = descriptor.catalogId
        require(!id.isNullOrBlank()) { "Function catalogId is required" }
        register(id, functions = setOf(descriptor.name))
        functionDescriptors[id to descriptor.name] = descriptor
    }

    fun contains(id: String): Boolean = id in catalogs ||
        (rendererComponents == null && (A2UICustomFunctionRegistry.hasCatalog(id) || A2UIKuiklyComponentCapabilities.containsCatalog(id)))

    fun resolve(explicitId: String?, defaultId: String?, version: A2UIProtocolVersion): String {
        val id = explicitId ?: defaultId ?: throw IllegalArgumentException("Missing catalog ID")
        require(id.isNotBlank()) { "Catalog ID must not be blank" }
        require(contains(id)) { "Unknown catalog '$id'" }
        return id
    }

    fun supportsComponent(id: String, name: String): Boolean =
        name in catalogs[id]?.components.orEmpty() ||
            (rendererComponents == null && A2UIKuiklyComponentCapabilities.supportsComponent(id, name))

    fun hasComponentImplementation(id: String, name: String): Boolean =
        rendererComponents?.let { name in it[id].orEmpty() && name in catalogs[id]?.components.orEmpty() }
            ?: A2UIKuiklyComponentCapabilities.hasImplementation(id, name)

    fun resolveFunction(
        name: String,
        catalogId: String,
        version: A2UIProtocolVersion = A2UIProtocolVersion.V1_0,
    ): A2UICustomFunctionDescriptor {
        resolve(catalogId, null, version)
        A2UICustomFunctionRegistry.lookupExact(name, catalogId)?.let { return it }
        functionDescriptors[catalogId to name]?.let { return it }
        if (isBuiltinFunction(catalogId, name)) return BASIC_DESCRIPTORS.getValue(catalogId).getValue(name)
        require(name in catalogs[catalogId]?.functions.orEmpty()) { "Unknown function '$name' in catalog '$catalogId'" }
        throw IllegalArgumentException("No implementation registered for function '$name' in catalog '$catalogId'")
    }

    fun isBuiltinFunction(id: String, name: String): Boolean = id in BASIC_IDS && name in BASIC_FUNCTIONS &&
        name in catalogs[id]?.functions.orEmpty() && A2UICustomFunctionRegistry.lookupExact(name, id) == null &&
        (id to name) !in functionDescriptors

    fun capabilities(): Map<String, Any?> {
        val ids = linkedSetOf<String>()
        for ((id, names) in catalogs) {
            val nonEmpty = names.components.isNotEmpty() || names.functions.isNotEmpty()
            val componentsImplemented = names.components.all { hasComponentImplementation(id, it) } &&
                (rendererComponents == null || id !in BASIC_IDS || BASIC_COMPONENTS.all { hasComponentImplementation(id, it) })
            val functionsImplemented = names.functions.all { name ->
                isBuiltinFunction(id, name) || (id to name) in functionDescriptors ||
                    A2UICustomFunctionRegistry.lookupExact(name, id) != null
            }
            if (nonEmpty && componentsImplemented && functionsImplemented) ids += id
        }
        if (rendererComponents == null) {
            ids.addAll(A2UIKuiklyComponentCapabilities.additionalCatalogIds(catalogs.keys))
            A2UICustomFunctionRegistry.descriptors().mapNotNullTo(ids) { it.catalogId }
        }
        return mapOf("1.0" to mapOf("supportedCatalogIds" to ids.toList()))
    }

    fun unregister(id: String): Boolean {
        if (id in BASIC_IDS) return false
        functionDescriptors.keys.filter { it.first == id }.forEach { functionDescriptors.remove(it) }
        return catalogs.remove(id) != null
    }

    companion object {
        private val BASIC_IDS = A2UIStandardCatalog.ids
        private val BASIC_COMPONENTS = A2UIStandardCatalog.components
        private val BASIC_FUNCTIONS = setOf(
            "required", "regex", "length", "numeric", "email", "and", "or", "not",
            "formatString", "formatNumber", "formatCurrency", "formatDate", "pluralize", "openUrl",
        )

        private val BASIC_NAMES = Names(BASIC_COMPONENTS, BASIC_FUNCTIONS)
        private val BASIC_DESCRIPTORS = BASIC_IDS.associateWith { catalogId ->
            BASIC_FUNCTIONS.associateWith { name ->
                val returnType = when (name) {
                    "required", "regex", "length", "numeric", "email" -> A2UIFunctionReturnType.VALIDATION_RESULT
                    "and", "or", "not" -> A2UIFunctionReturnType.BOOLEAN
                    "openUrl" -> A2UIFunctionReturnType.VOID
                    else -> A2UIFunctionReturnType.STRING
                }
                A2UICustomFunctionDescriptor(name, returnType, A2UIFunctionInvokeMode.SYNC, catalogId,
                    allowedCallers = "rendererOnly", requiresUserActivation = name == "openUrl")
            }
        }

        /** Component names are an immutable implementation snapshot supplied by the renderer. */
        fun forRenderer(components: Map<String, Set<String>>): A2UICapabilityRegistry = A2UICapabilityRegistry().apply {
            rendererComponents = components.mapValues { it.value.toSet() }.toMap()
            rendererComponents!!.forEach { (id, names) ->
                register(id, components = names, functions = if (id in BASIC_IDS) BASIC_FUNCTIONS else emptySet())
            }
        }

        fun bundled(): A2UICapabilityRegistry = A2UICapabilityRegistry().apply {
            BASIC_IDS.forEach { catalogs[it] = BASIC_NAMES }
            register(KUIKLY_BASIC_CATALOG_ID, components = A2UIKuiklyComponentCapabilities.bundledExtensions())
        }
    }
}
