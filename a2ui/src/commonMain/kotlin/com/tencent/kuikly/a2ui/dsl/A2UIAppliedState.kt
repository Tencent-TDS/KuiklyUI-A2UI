package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.a2ui.views.A2UICustomComponentView
import com.tencent.kuikly.core.base.DeclarativeBaseView

internal fun mergeComponentProps(previous: Map<String, Any?>, updates: Map<String, Any?>): Map<String, Any?> =
    com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.merge(previous, updates)

internal class A2UIAppliedState(private val host: A2UIHost, private val callbacks: A2UIEventCallbacks) {
    private val componentProps = mutableMapOf<Int, Map<String, Any?>>()
    val props: Map<Int, Map<String, Any?>> get() = componentProps
    fun create(tag: Int, initial: Map<String, Any?>) { componentProps[tag] = initial }
    private val parents = mutableMapOf<Int, Int>()
    private val applyingExtensions = mutableSetOf<A2UIExtensionView>()

    fun mount(tag: Int, parent: DeclarativeBaseView<*, *>) { parents[tag] = host.registry.getTag(parent) ?: 0 }
    fun parent(tag: Int, fallback: Int) = parents[tag] ?: fallback
    fun merge(tag: Int, updates: Map<String, Any?>): Map<String, Any?> =
        mergeComponentProps(componentProps[tag].orEmpty(), updates).also { componentProps[tag] = it }

    fun bind(view: DeclarativeBaseView<*, *>, tag: Int, updates: Map<String, Any?>) {
        if (view is A2UICustomComponentView) {
            view.onPropertyChanged = { property, value, token -> callbacks.onCustomPropertyChanged?.invoke(tag, property, value, token) }
        }
        if (view !is A2UIExtensionView) return
        if ("__a2uiBindingTokens" !in updates) return
        val tokens = (updates["__a2uiBindingTokens"] as? Map<*, *>)?.toMap().orEmpty()
        if (tokens.isEmpty()) return view.bindPropertyWriter(null)
        view.bindPropertyWriter { property, value ->
            withA2UIPageContext(host.hostPagerId) {
                val token = tokens[property] as? String
                val current = props[tag]?.get("__a2uiBindingTokens") as? Map<*, *>
                if (view !in applyingExtensions && token != null && current?.get(property) == token && host.registry.getView(tag) === view) {
                    callbacks.onCustomPropertyChanged?.invoke(tag, property, value, token)
                }
            }
        }
    }

    fun applying(view: DeclarativeBaseView<*, *>, block: () -> Unit) {
        val extension = view as? A2UIExtensionView
        val added = extension != null && applyingExtensions.add(extension)
        try { block() } finally { if (added) applyingExtensions.remove(extension) }
    }

    fun remove(tag: Int, view: DeclarativeBaseView<*, *>?) {
        if (view is A2UIExtensionView) {
            view.bindPropertyWriter(null)
            view.bindExtensionAction(null)
        }
        if (view is A2UICustomComponentView) view.onPropertyChanged = null
        componentProps.remove(tag)
        parents.remove(tag)
    }
}
