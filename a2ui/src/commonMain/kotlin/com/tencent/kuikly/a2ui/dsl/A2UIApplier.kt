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

package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.core.base.DeclarativeBaseView

/** Public DSL execution facade; Core owns Flex, native render and view lifecycle. */
class A2UIApplier(private val host: A2UIHost) {
    private val callbacks = A2UIEventCallbacks()
    private val layout = A2UILayoutEffects(host)
    private val runtime = A2UIViewRuntime(host, layout)
    private val bindings = A2UIEventBindings(host, callbacks)
    private val text = A2UITextRenderer(host.registry, layout, callbacks)
    private val controls = A2UIControlRenderer(host.registry, bindings)
    private val media = A2UIMediaRenderer(host.registry, layout)
    private val properties = A2UIPropertyPipeline(text, controls, media, bindings)
    private val state = A2UIAppliedState(host, callbacks)
    private var destroyed = false

    var onSliderValueChanged: ((Int, String, Float) -> Unit)?
        get() = callbacks.onSliderValueChanged
        set(value) { callbacks.onSliderValueChanged = pageCallback(host.hostPagerId, value) }
    var onCheckBoxValueChanged: ((Int, String, Boolean) -> Unit)?
        get() = callbacks.onCheckBoxValueChanged
        set(value) { callbacks.onCheckBoxValueChanged = pageCallback(host.hostPagerId, value) }
    var onTextFieldValueChanged: ((Int, String, String) -> Unit)?
        get() = callbacks.onTextFieldValueChanged
        set(value) { callbacks.onTextFieldValueChanged = pageCallback(host.hostPagerId, value) }
    var onShowDateTimePicker: ((Int, Boolean, Boolean, String, String, String, String) -> Unit)?
        get() = callbacks.onShowDateTimePicker
        set(value) { callbacks.onShowDateTimePicker = pageCallback(host.hostPagerId, value) }
    var onChoicePickerValueChanged: ((Int, String, String) -> Unit)?
        get() = callbacks.onChoicePickerValueChanged
        set(value) { callbacks.onChoicePickerValueChanged = pageCallback(host.hostPagerId, value) }
    var onChoicePickerFilter: ((String, String) -> Unit)?
        get() = callbacks.onChoicePickerFilter
        set(value) { callbacks.onChoicePickerFilter = pageCallback(host.hostPagerId, value) }
    var onTabSelected: ((String, Int) -> Unit)?
        get() = callbacks.onTabSelected
        set(value) { callbacks.onTabSelected = pageCallback(host.hostPagerId, value) }
    var onModalOpen: ((String) -> Unit)?
        get() = callbacks.onModalOpen
        set(value) { callbacks.onModalOpen = pageCallback(host.hostPagerId, value) }
    var onModalClose: ((String) -> Unit)?
        get() = callbacks.onModalClose
        set(value) { callbacks.onModalClose = pageCallback(host.hostPagerId, value) }
    var onMarkdownLinkClick: ((String) -> Unit)?
        get() = callbacks.onMarkdownLinkClick
        set(value) { callbacks.onMarkdownLinkClick = pageCallback(host.hostPagerId, value) }
    var onViewClick: ((Int) -> Unit)?
        get() = callbacks.onViewClick
        set(value) { callbacks.onViewClick = pageCallback(host.hostPagerId, value) }
    var onCustomPropertyChanged: ((Int, String, Any?, String) -> Unit)?
        get() = callbacks.onCustomPropertyChanged
        set(value) { callbacks.onCustomPropertyChanged = pageCallback(host.hostPagerId, value) }

    fun createComponent(tag: Int, viewName: String, parentTag: Int, index: Int, props: Map<String, Any?>? = null) =
        withA2UIPageContext(host.hostPagerId) { createInContext(tag, viewName, parentTag, index, props) }

    private fun createInContext(tag: Int, viewName: String, parentTag: Int, index: Int, props: Map<String, Any?>?) {
        if (destroyed) return
        state.create(tag, props.orEmpty())
        val mount = runtime.prepareMount(tag, viewName, parentTag, index, true) { view ->
            state.bind(view, tag, props.orEmpty())
            state.applying(view) { properties.apply(view, props.orEmpty()) }
        }
        state.mount(tag, mount.parent)
        runtime.commitNativeMount(mount, props)
    }

    fun updateComponent(tag: Int, viewName: String, props: Map<String, Any?>) =
        withA2UIPageContext(host.hostPagerId) { updateInContext(tag, viewName, props) }

    private fun updateInContext(tag: Int, viewName: String, props: Map<String, Any?>) {
        if (destroyed) return
        val view = runtime.viewForUpdate(tag) ?: return
        layout.restoreGap(view)
        val effective = state.merge(tag, props)
        val application = com.tencent.kuikly.a2ui.runtime.A2UIPropertyPatch.application(effective, props)
        state.bind(view, tag, application)
        state.applying(view) { properties.apply(view, properties.updateProps(view, application, props), application) }
    }

    fun removeComponent(tag: Int, parentTag: Int) =
        withA2UIPageContext(host.hostPagerId) { removeInContext(tag, parentTag) }

    private fun removeInContext(tag: Int, parentTag: Int) {
        val view = host.registry.getView(tag) ?: return
        val removed = runtime.collectSubtree(view)
        val mountedParent = state.parent(tag, parentTag)
        removed.forEach { (childTag, child) -> clearComponent(childTag, child) }
        runtime.remove(tag, mountedParent)
        removed.forEach { (childTag, child) ->
            if (host.registry.getView(childTag) === child) host.registry.unregister(childTag)
        }
    }

    private fun clearComponent(tag: Int, view: DeclarativeBaseView<*, *>?) {
        bindings.remove(tag)
        view?.let(layout::restoreGap)
        state.remove(tag, view)
        controls.remove(tag)
        text.remove(tag)
        media.remove(tag)
    }

    fun performLayout() = withA2UIPageContext(host.hostPagerId) { layoutInContext() }

    private fun layoutInContext() = layout.performLayout(state.props, runtime::performLayout)

    fun updateDateTimeInputValue(tag: Int, isoString: String) =
        withA2UIPageContext(host.hostPagerId) { controls.updateDateTimeInputValue(tag, isoString) }
    internal fun acceptDateTimePickerResult(tag: Int, isoString: String): String? =
        withA2UIPageContext(host.hostPagerId) { controls.acceptDateTimePickerResult(tag, isoString) }
    fun getDateTimeBindingPath(tag: Int): String? = bindings.getDateTimeBindingPath(tag)

    fun destroy() = withA2UIPageContext(host.hostPagerId) { destroyInContext() }

    private fun destroyInContext() {
        if (destroyed) return
        destroyed = true
        callbacks.clear()
        layout.clearGaps()
        state.props.keys.toList().forEach { tag -> clearComponent(tag, host.registry.getView(tag)) }
        // Pager cleanup remains owned by the host/bridge lifecycle.
    }
}
