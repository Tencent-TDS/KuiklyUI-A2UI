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

import com.tencent.kuikly.a2ui.extensions.A2UIExtensionView
import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.layout.FlexDirection
import com.tencent.kuikly.core.layout.FlexPositionType
import com.tencent.kuikly.core.layout.FlexWrap
import com.tencent.kuikly.core.layout.StyleSpace

internal fun mergeComponentProps(previous: Map<String, Any?>, updates: Map<String, Any?>): Map<String, Any?> {
    // Binding removal is an explicit null marker from a structural projection, not an omitted field in a value update.
    return previous + updates
}

/** Public DSL execution facade; Core owns Flex, native render and view lifecycle. */
class A2UIApplier(private val host: A2UIHost) {
    private val callbacks = A2UIEventCallbacks()
    private val layout = A2UILayoutEffects(host)
    private val runtime = A2UIViewRuntime(host, layout)
    private val bindings = A2UIEventBindings(host, callbacks)
    private val text = A2UITextRenderer(host.registry, layout, callbacks)
    private val controls = A2UIControlRenderer(host.registry, bindings)
    private val media = A2UIMediaRenderer(host.registry, layout)
    private val properties = A2UIPropertyPipeline(text, controls, media)
    private val componentProps = mutableMapOf<Int, Map<String, Any?>>()
    private val componentParents = mutableMapOf<Int, Int>()
    private var destroyed = false
    private val applyingExtensions = mutableSetOf<A2UIExtensionView>()
    private data class GapMargin(val base: Float, val added: Float)
    private val gapMargins = mutableMapOf<DeclarativeBaseView<*, *>, MutableMap<StyleSpace.Type, GapMargin>>()

    private fun restoreGap(view: DeclarativeBaseView<*, *>) {
        gapMargins.remove(view)?.forEach { (side, margin) ->
            val current = view.flexNode.getMargin(side)
            if (current == margin.base + margin.added) view.flexNode.setMargin(side, margin.base)
        }
    }

    private fun addGap(view: DeclarativeBaseView<*, *>, side: StyleSpace.Type, gap: Float) {
        if (gap <= 0f) return
        val base = view.flexNode.getMargin(side).takeIf { it.isFinite() } ?: 0f
        gapMargins.getOrPut(view) { mutableMapOf() }[side] = GapMargin(base, gap)
        view.flexNode.setMargin(side, base + gap)
    }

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
        componentProps[tag] = props.orEmpty()
        val mount = runtime.prepareMount(tag, viewName, parentTag, index, true) { view ->
            if (view is com.tencent.kuikly.a2ui.views.A2UICustomComponentView) {
                view.onPropertyChanged = { property, value, token -> callbacks.onCustomPropertyChanged?.invoke(tag, property, value, token) }
            }
            if (view is A2UIExtensionView) bindPropertyWriter(view, tag, props.orEmpty())
            applyProperties(view, props.orEmpty())
        }
        componentParents[tag] = host.registry.getTag(mount.parent) ?: 0
        runtime.commitNativeMount(mount, props)
    }

    private fun applyProperties(view: DeclarativeBaseView<*, *>, props: Map<String, Any?>, eventProps: Map<String, Any?> = props) {
        val extension = view as? A2UIExtensionView
        if (extension != null) applyingExtensions.add(extension)
        try {
            properties.apply(view, props)
            bindings.apply(view, eventProps)
        } finally {
            if (extension != null) applyingExtensions.remove(extension)
        }
    }

    private fun bindPropertyWriter(view: A2UIExtensionView, tag: Int, props: Map<String, Any?>) {
        val tokens = (props["__a2uiBindingTokens"] as? Map<*, *>)?.toMap() ?: return
        if (tokens.isEmpty()) return view.bindPropertyWriter(null)
        view.bindPropertyWriter { property, value ->
            val token = tokens[property] as? String
            val current = componentProps[tag]?.get("__a2uiBindingTokens") as? Map<*, *>
            if (view !in applyingExtensions && token != null && current?.get(property) == token &&
                host.registry.getView(tag) === view) {
                callbacks.onCustomPropertyChanged?.invoke(tag, property, value, token)
            }
        }
    }

    fun updateComponent(tag: Int, viewName: String, props: Map<String, Any?>) =
        withA2UIPageContext(host.hostPagerId) { updateInContext(tag, viewName, props) }

    private fun updateInContext(tag: Int, viewName: String, props: Map<String, Any?>) {
        if (destroyed) return
        val view = runtime.viewForUpdate(tag) ?: return
        restoreGap(view)
        val effective = mergeComponentProps(componentProps[tag].orEmpty(), props)
        componentProps[tag] = effective
        if (view is A2UIExtensionView) bindPropertyWriter(view, tag, props)
        val liveKeys = when (view) {
            is com.tencent.kuikly.core.views.InputView, is com.tencent.kuikly.core.views.TextAreaView -> setOf("text")
            is com.tencent.kuikly.core.views.CheckBoxView -> setOf("checked")
            is com.tencent.kuikly.a2ui.views.A2UISliderView -> setOf("value")
            is com.tencent.kuikly.a2ui.views.DateTimeInputView -> setOf("value")
            is com.tencent.kuikly.a2ui.views.A2UICustomComponentView -> effective.keys.filterNot { it.startsWith("__") }.toSet()
            else -> emptySet()
        }
        applyProperties(view, effective.filterKeys { it !in liveKeys || it in props }, effective)
    }

    fun removeComponent(tag: Int, parentTag: Int) =
        withA2UIPageContext(host.hostPagerId) { removeInContext(tag, parentTag) }

    private fun removeInContext(tag: Int, parentTag: Int) {
        val view = host.registry.getView(tag) ?: return
        val removed = collectSubtree(view)
        val mountedParent = componentParents[tag] ?: parentTag
        removed.forEach { (childTag, child) -> clearComponent(childTag, child) }
        runtime.remove(tag, mountedParent)
        removed.forEach { (childTag, child) ->
            if (host.registry.getView(childTag) === child) host.registry.unregister(childTag)
        }
    }

    private fun collectSubtree(root: DeclarativeBaseView<*, *>): List<Pair<Int, DeclarativeBaseView<*, *>>> {
        val visited = mutableSetOf<DeclarativeBaseView<*, *>>()
        val registered = mutableListOf<Pair<Int, DeclarativeBaseView<*, *>>>()
        fun visit(view: DeclarativeBaseView<*, *>) {
            if (!visited.add(view)) return
            if (view is ViewContainer<*, *>) {
                (view.getSubviews().toList() + view.realContainerView().getSubviews().toList()).forEach(::visit)
            }
            host.registry.getTag(view)?.let { registered.add(it to view) }
        }
        visit(root)
        return registered
    }

    private fun clearComponent(tag: Int, view: DeclarativeBaseView<*, *>?) {
        bindings.remove(tag)
        view?.let(::restoreGap)
        if (view is A2UIExtensionView) {
            view.bindPropertyWriter(null)
            view.bindExtensionAction(null)
        }
        if (view is com.tencent.kuikly.a2ui.views.A2UICustomComponentView) view.onPropertyChanged = null
        componentProps.remove(tag)
        componentParents.remove(tag)
        controls.remove(tag)
        text.remove(tag)
        media.remove(tag)
    }

    fun performLayout() = withA2UIPageContext(host.hostPagerId) { layoutInContext() }

    private fun layoutInContext() {
        val hadGaps = gapMargins.isNotEmpty()
        gapMargins.keys.toList().forEach(::restoreGap)
        val containers = componentProps.filterValues { props -> listOf("gap", "rowGap", "columnGap").any { A2UIRenderValues.toFloat(props[it]) > 0f } }
        runtime.performLayout()
        if (containers.isEmpty() && !hadGaps) return
        containers.forEach { (tag, props) ->
            val container = host.registry.getContainer(tag) ?: return@forEach
            val node = container.flexNode
            val row = node.flexDirection == FlexDirection.ROW || node.flexDirection == FlexDirection.ROW_REVERSE
            val reverse = node.flexDirection == FlexDirection.ROW_REVERSE || node.flexDirection == FlexDirection.COLUMN_REVERSE
            val mainSide = if (row) { if (reverse) StyleSpace.Type.RIGHT else StyleSpace.Type.LEFT } else { if (reverse) StyleSpace.Type.BOTTOM else StyleSpace.Type.TOP }
            val crossSide = if (row) StyleSpace.Type.TOP else StyleSpace.Type.LEFT
            val gap = A2UIRenderValues.toFloat(props["gap"]).coerceAtLeast(0f)
            val mainGap = A2UIRenderValues.toFloat(props[if (row) "columnGap" else "rowGap"] ?: gap).coerceAtLeast(0f)
            val crossGap = A2UIRenderValues.toFloat(props[if (row) "rowGap" else "columnGap"] ?: gap).coerceAtLeast(0f)
            val children = container.getSubviews().filter { it.flexNode.positionType != FlexPositionType.ABSOLUTE }
            val available = (if (row) node.layoutFrame.width else node.layoutFrame.height) -
                (if (row) listOf(StyleSpace.Type.LEFT, StyleSpace.Type.RIGHT) else listOf(StyleSpace.Type.TOP, StyleSpace.Type.BOTTOM)).sumOf { node.getPadding(it).takeIf { value -> value.isFinite() }?.toDouble() ?: 0.0 }.toFloat()
            val sizes = children.map { child ->
                val frame = child.flexNode.layoutFrame
                (if (row) frame.width else frame.height) +
                    (if (row) listOf(StyleSpace.Type.LEFT, StyleSpace.Type.RIGHT) else listOf(StyleSpace.Type.TOP, StyleSpace.Type.BOTTOM)).sumOf { child.flexNode.getMargin(it).takeIf { value -> value.isFinite() }?.toDouble() ?: 0.0 }.toFloat()
            }
            val lines = A2UIRenderValues.gapLines(sizes, available, mainGap, node.flexWrap != FlexWrap.NOWRAP)
            children.forEachIndexed { index, child ->
                if (index > 0 && lines[index] == lines[index - 1]) addGap(child, mainSide, mainGap)
                if (lines[index] > 0) addGap(child, crossSide, crossGap)
            }
        }
        if (gapMargins.isNotEmpty()) runtime.performLayout()
    }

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
        gapMargins.keys.toList().forEach(::restoreGap)
        componentProps.keys.toList().forEach { tag -> clearComponent(tag, host.registry.getView(tag)) }
        // Pager cleanup remains owned by the host/bridge lifecycle.
    }
}
