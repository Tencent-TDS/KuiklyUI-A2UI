package com.tencent.kuikly.a2ui.extensions

import com.tencent.kuikly.core.base.DeclarativeBaseView

internal interface A2UIExtensionView {
    fun applyExtensionProps(props: Map<String, Any?>)
    fun bindExtensionAction(action: (() -> Unit)?)
}

internal data class A2UIComponentExtension(
    val catalogId: String,
    val name: String,
    val viewName: String,
    val defaultProps: Map<String, Any?>,
    val creator: () -> DeclarativeBaseView<*, *>,
    val writableProperties: Set<String> = emptySet(),
    val interactionNamespace: String? = null,
)

internal object A2UIExtensionRegistry {
    private val components by lazy {
        val installed = A2UIBuiltinExtensions.components
        require(installed.map { it.catalogId to it.name }.distinct().size == installed.size) { "Duplicate built-in component identity" }
        require(installed.map { it.viewName }.distinct().size == installed.size) { "Duplicate built-in view name" }
        installed.associateBy { it.catalogId to it.name }
    }

    fun lookup(catalogId: String, name: String): A2UIComponentExtension? = components[catalogId to name]

    fun componentNames(catalogId: String): Set<String> = components.keys
        .filter { it.first == catalogId }.mapTo(linkedSetOf()) { it.second }

    fun create(viewName: String): DeclarativeBaseView<*, *>? = components.values
        .firstOrNull { it.viewName == viewName }?.creator?.invoke()
}
