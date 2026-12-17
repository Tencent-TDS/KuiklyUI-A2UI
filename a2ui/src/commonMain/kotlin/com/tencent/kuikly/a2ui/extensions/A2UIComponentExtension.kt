package com.tencent.kuikly.a2ui.extensions

import com.tencent.kuikly.a2ui.adapter.A2UICustomPropertyBindings
import com.tencent.kuikly.a2ui.capability.KUIKLY_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.capability.OFFICIAL_BASIC_CATALOG_ID
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.a2ui.dsl.A2UIViewFactory
import com.tencent.kuikly.core.base.DeclarativeBaseView

/** A Kuikly DSL view rendered through the same extension pipeline as bundled Chart and Table. */
interface A2UIExtensionView {
    /** May run before didInit. Render the supplied state without writing it back. */
    fun applyExtensionProps(props: Map<String, Any?>)

    /** Invoke for a user action; null removes the current protocol action. */
    fun bindExtensionAction(action: (() -> Unit)?) = Unit

    /** SDK binding callback, not a wire field. Capture it at edit start; null removes the binding. */
    fun bindPropertyWriter(writer: ((String, Any?) -> Unit)?) = Unit
}

data class A2UIComponentExtension(
    val catalogId: String,
    val name: String,
    val viewName: String,
    val defaultProps: Map<String, Any?>,
    val writableProperties: Map<String, String> = emptyMap(),
    val creator: () -> DeclarativeBaseView<*, *>,
)

object A2UIExtensionRegistry {
    private val components by lazy {
        val installed = A2UIBuiltinExtensions.components
        require(installed.map { it.catalogId to it.name }.distinct().size == installed.size) { "Duplicate built-in component identity" }
        require(installed.map { it.viewName }.distinct().size == installed.size) { "Duplicate built-in view name" }
        installed.associateBy { it.catalogId to it.name }.toMutableMap()
    }

    /**
     * Register once on the Kuikly context thread, before creating surfaces.
     * Invalid or conflicting registrations are logged and rejected without changing the registry.
     */
    fun register(extension: A2UIComponentExtension): Boolean {
        val (id, name, viewName) = extension
        val error = when {
            id.isBlank() || name.isBlank() || viewName.isBlank() -> "Blank component identity or view name"
            id == OFFICIAL_BASIC_CATALOG_ID || id == KUIKLY_BASIC_CATALOG_ID -> "Reserved catalog: $id"
            lookup(id, name) != null || A2UICustomViewRegistry.lookupCatalog(id, name) != null ->
                "Duplicate component: $id/$name"
            A2UIViewFactory.isReservedViewName(viewName) || hasView(viewName) ||
                A2UICustomViewRegistry.isRegistered(viewName) -> "Reserved or duplicate view name: $viewName"
            !extension.writableProperties.all { (key, type) ->
                key.isNotBlank() && !key.startsWith("@") && !key.startsWith("__") && type in A2UICustomPropertyBindings.types
            } -> "Invalid writable properties: $id/$name"
            else -> null
        }
        if (error != null) {
            println("[A2UI] error: extension registration rejected: $error")
            return false
        }
        components[id to name] = extension.copy(defaultProps = extension.defaultProps.toMap(),
            writableProperties = extension.writableProperties.toMap())
        return true
    }

    /** Only unregister after the surfaces using the component have been destroyed. */
    fun unregister(catalogId: String, name: String) {
        if (catalogId == KUIKLY_BASIC_CATALOG_ID || catalogId == OFFICIAL_BASIC_CATALOG_ID) {
            println("[A2UI] error: cannot unregister a built-in extension: $catalogId/$name")
            return
        }
        components.remove(catalogId to name)
    }

    internal fun hasCatalog(id: String) = components.keys.any { it.first == id }
    internal fun catalogIds() = components.keys.mapTo(linkedSetOf()) { it.first }
    internal fun hasView(viewName: String) = components.values.any { it.viewName == viewName }

    internal fun lookup(catalogId: String, name: String): A2UIComponentExtension? = components[catalogId to name]

    internal fun componentNames(catalogId: String): Set<String> = components.keys
        .filter { it.first == catalogId }.mapTo(linkedSetOf()) { it.second }

    internal fun create(viewName: String): DeclarativeBaseView<*, *>? = components.values
        .firstOrNull { it.viewName == viewName }?.creator?.invoke()
}
