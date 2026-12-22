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

import com.tencent.kuikly.core.base.DeclarativeBaseView
import com.tencent.kuikly.core.views.CheckBoxView
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.core.views.InputView
import com.tencent.kuikly.core.views.TextAreaView
import com.tencent.kuikly.core.views.ModalView
import com.tencent.kuikly.core.views.willDismiss
import com.tencent.kuikly.a2ui.views.A2UISliderView
import com.tencent.kuikly.a2ui.views.DateTimeInputView

import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.snapSliderValue
import com.tencent.kuikly.core.timer.clearTimeout
import com.tencent.kuikly.core.timer.setTimeout

@Suppress("DEPRECATION")
internal class A2UIEventBindings(private val host: A2UIHost, private val callbacks: A2UIEventCallbacks) {
    /** Map from slider view tag to its bound data key (for two-way binding) */
    private val sliderBindingPaths = mutableMapOf<Int, SliderBindingInfo>()
    private class SliderDragUpdate {
        var value: Float? = null
        var callbackRef: String? = null
    }
    private val sliderDragUpdates = mutableMapOf<Int, SliderDragUpdate>()

    /** Map from checkbox view tag to its bound data key (for two-way binding) */
    private val checkBoxBindingPaths = mutableMapOf<Int, String>()
    /** Map from textField view tag to its bound data key (for two-way binding) */
    private val textFieldBindingPaths = mutableMapOf<Int, String>()
    private val textFieldRegistered = mutableSetOf<Int>()
    private val checkBoxRegistered = mutableSetOf<Int>()
    private val sliderRegistered = mutableSetOf<Int>()

    /** Map from dateTimeInput view tag to its bound data key (for two-way binding) */
    private val dateTimeBindingPaths = mutableMapOf<Int, String>()

    /** Set of static (non-bound) DateTimeInput tags that have registered click handlers */
    private val dateTimeStaticTags = mutableSetOf<Int>()

    private class ViewEvents(val view: DeclarativeBaseView<*, *>) {
        var onClick: (() -> Unit)? = null
        var filterId: String? = null
        var modalId: String? = null
        var clickRegistered = false
        var filterRegistered = false
        var dismissRegistered = false
    }

    private val viewEvents = mutableMapOf<Int, ViewEvents>()

    fun sliderInfo(tag: Int): SliderBindingInfo? = sliderBindingPaths[tag]
    fun remove(tag: Int) {
        checkBoxBindingPaths.remove(tag)
        cancelPendingSliderUpdate(tag)
        sliderDragUpdates.remove(tag)
        sliderBindingPaths.remove(tag)
        textFieldBindingPaths.remove(tag)
        dateTimeBindingPaths.remove(tag)
        dateTimeStaticTags.remove(tag)
        textFieldRegistered.remove(tag)
        checkBoxRegistered.remove(tag)
        sliderRegistered.remove(tag)
        viewEvents.remove(tag)?.let { events ->
            events.onClick = null
            events.filterId = null
            events.modalId = null
        }
    }
    /**
     * Get the binding path for a DateTimeInput component.
     */
    fun getDateTimeBindingPath(tag: Int): String? {
        return dateTimeBindingPaths[tag]
    }

    fun bindTextField(view: InputView, props: Map<String, Any?>) {
        val bindingPath = props["__textFieldBindingPath"] as? String
        val tag = host.registry.getTag(view) ?: return
        if (bindingPath == null) {
            if ("__textFieldBindingPath" in props) textFieldBindingPaths.remove(tag)
            return
        }
        if (textFieldRegistered.add(tag)) {
            view.event {
                textDidChange { params ->
                    if (host.registry.getView(tag) !== view) return@textDidChange
                    val dataKey = textFieldBindingPaths[tag] ?: return@textDidChange
                    callbacks.onTextFieldValueChanged?.invoke(tag, dataKey, params.text)
                }
            }
        }
        textFieldBindingPaths[tag] = bindingPath
    }
    fun bindTextField(view: TextAreaView, props: Map<String, Any?>) {
        val bindingPath = props["__textFieldBindingPath"] as? String
        val tag = host.registry.getTag(view) ?: return
        if (bindingPath == null) {
            if ("__textFieldBindingPath" in props) textFieldBindingPaths.remove(tag)
            return
        }
        if (textFieldRegistered.add(tag)) {
            view.event {
                textDidChange { params ->
                    if (host.registry.getView(tag) !== view) return@textDidChange
                    val dataKey = textFieldBindingPaths[tag] ?: return@textDidChange
                    callbacks.onTextFieldValueChanged?.invoke(tag, dataKey, params.text)
                }
            }
        }
        textFieldBindingPaths[tag] = bindingPath
    }
    fun bindSlider(view: A2UISliderView, tag: Int?, props: Map<String, Any?>, min: Float, max: Float, steps: Int?) {
        val effectiveTag = tag ?: (host.registry.getTag(view) ?: return)
        val previous = sliderBindingPaths[effectiveTag]
        if ("__sliderBindingPath" in props && props["__sliderBindingPath"] !is String) {
            cancelPendingSliderUpdate(effectiveTag)
            sliderDragUpdates.remove(effectiveTag)
            sliderBindingPaths.remove(effectiveTag)
            return
        }
        val bindingPath = props["__sliderBindingPath"] as? String ?: previous?.dataKey ?: return
        val bindingInfo = SliderBindingInfo(dataKey = bindingPath, min = min, max = max, steps = steps)
        if (sliderRegistered.add(effectiveTag)) {
            view.event {
                progressDidChanged { progress ->
                    if (host.registry.getView(effectiveTag) !== view) return@progressDidChanged
                    val info = sliderBindingPaths[effectiveTag] ?: return@progressDidChanged
                    val denormalized = info.min + progress * (info.max - info.min)
                    val snapped = snapSliderValue(denormalized, info.min, info.max, info.steps)
                    val drag = sliderDragUpdates[effectiveTag]
                    if (drag == null) {
                        callbacks.onSliderValueChanged?.invoke(effectiveTag, info.dataKey, snapped)
                    } else {
                        drag.value = snapped
                        if (drag.callbackRef == null) {
                            drag.callbackRef = setTimeout(host.hostPagerId, 100) {
                                if (sliderDragUpdates[effectiveTag] === drag) flushSliderUpdate(effectiveTag)
                            }
                        }
                    }
                }
                beginDragSlider {
                    if (host.registry.getView(effectiveTag) !== view || effectiveTag !in sliderBindingPaths) return@beginDragSlider
                    cancelPendingSliderUpdate(effectiveTag)
                    sliderDragUpdates[effectiveTag] = SliderDragUpdate()
                }
                endDragSlider {
                    if (host.registry.getView(effectiveTag) !== view) return@endDragSlider
                    flushSliderUpdate(effectiveTag)
                    sliderDragUpdates.remove(effectiveTag)
                }
            }
        }
        if (sliderBindingPaths[effectiveTag] != bindingInfo) cancelPendingSliderUpdate(effectiveTag)
        sliderBindingPaths[effectiveTag] = bindingInfo
    }

    fun cancelPendingSliderUpdate(tag: Int) {
        val drag = sliderDragUpdates[tag] ?: return
        drag.callbackRef?.let { host.rootContainer.clearTimeout(it) }
        drag.callbackRef = null
        drag.value = null
    }

    private fun flushSliderUpdate(tag: Int) {
        val value = sliderDragUpdates[tag]?.value ?: return
        cancelPendingSliderUpdate(tag)
        val info = sliderBindingPaths[tag] ?: return
        callbacks.onSliderValueChanged?.invoke(tag, info.dataKey, value)
    }

    fun bindCheckBox(view: CheckBoxView, tag: Int?, props: Map<String, Any?>) {
        val bindingPath = props["__checkBoxBindingPath"] as? String
        val effectiveTag = tag ?: host.registry.getTag(view) ?: return
        if (bindingPath == null) {
            if ("__checkBoxBindingPath" in props) checkBoxBindingPaths.remove(effectiveTag)
            return
        }
        if (checkBoxRegistered.add(effectiveTag)) {
            view.event {
                checkedDidChanged { newChecked ->
                    if (host.registry.getView(effectiveTag) !== view) return@checkedDidChanged
                    val dataKey = checkBoxBindingPaths[effectiveTag] ?: return@checkedDidChanged
                    callbacks.onCheckBoxValueChanged?.invoke(effectiveTag, dataKey, newChecked)
                }
            }
        }
        checkBoxBindingPaths[effectiveTag] = bindingPath
    }
    fun bindDateTime(view: DateTimeInputView, props: Map<String, Any?>) {
        val bindingPath = props["__dateTimeBindingPath"] as? String
        val tag = host.registry.getTag(view) ?: return
        // Only register click handler once (first time)
        if (!dateTimeBindingPaths.containsKey(tag) && !dateTimeStaticTags.contains(tag)) {
            view.setOnClickListener {
                if (host.registry.getView(tag) !== view ||
                    (tag !in dateTimeBindingPaths && tag !in dateTimeStaticTags)) return@setOnClickListener
                // Request native picker dialog with min/max constraints
                callbacks.onShowDateTimePicker?.invoke(
                    tag,
                    view.getEnableDate(),
                    view.getEnableTime(),
                    view.getISOString(),
                    view.getLabel(),
                    view.getMinValue(),
                    view.getMaxValue()
                )
            }
        }
        if (bindingPath != null) {
            dateTimeBindingPaths[tag] = bindingPath
        } else {
            // Track static (non-bound) DateTimeInput tags to avoid re-registering
            if ("__dateTimeBindingPath" in props) dateTimeBindingPaths.remove(tag)
            dateTimeStaticTags.add(tag)
        }
    }
    fun apply(view: DeclarativeBaseView<*, *>, props: Map<String, Any?>) {
        val tag = host.registry.getTag(view) ?: return
        val previous = viewEvents[tag]
        if (previous != null && previous.view !== view) remove(tag)
        val events = viewEvents.getOrPut(tag) { ViewEvents(view) }
        events.onClick = resolveClick(view, tag, props)
        val dispatch: () -> Unit = {
            if (isCurrent(tag, events)) events.onClick?.invoke()
        }
        if (view is com.tencent.kuikly.a2ui.extensions.A2UIExtensionView) {
            view.bindExtensionAction(if (events.onClick != null) dispatch else null)
        } else if (events.onClick != null && !events.clickRegistered) {
            events.clickRegistered = true
            view.event { click { dispatch() } }
        }
        if (events.clickRegistered && (isEnabled(props["__disabled"]) ||
                ("touchEnable" in props && !isEnabled(props["touchEnable"])))) {
            view.attr { touchEnable(false) }
        }

        events.filterId = props["__choicePickerFilterId"] as? String
        if (view is InputView && events.filterId != null && !events.filterRegistered) {
            events.filterRegistered = true
            view.event {
                textDidChange { params ->
                    if (isCurrent(tag, events)) {
                        events.filterId?.let { callbacks.onChoicePickerFilter?.invoke(it, params.text) }
                    }
                }
            }
        }

        events.modalId = props["__modalId"] as? String
        if (view is ModalView && events.modalId != null) {
            val (modalWidth, modalHeight) = host.fullScreenModalSize()
            view.attr {
                width(modalWidth)
                height(modalHeight)
            }
        }
        if (view is ModalView && events.modalId != null && !events.dismissRegistered) {
            events.dismissRegistered = true
            view.event {
                willDismiss {
                    if (isCurrent(tag, events)) {
                        events.modalId?.let { callbacks.onModalClose?.invoke(it) }
                    }
                }
            }
        }
    }

    private fun isCurrent(tag: Int, events: ViewEvents): Boolean =
        viewEvents[tag] === events && host.registry.getView(tag) === events.view

    private fun isEnabled(value: Any?): Boolean = when (value) {
        is Number -> value.toInt() == 1
        is Boolean -> value
        is String -> value == "1" || value.equals("true", ignoreCase = true)
        else -> false
    }

    /** Modal consumption takes priority over selection; protocol actions are fallback only. */
    private fun resolveClick(view: DeclarativeBaseView<*, *>, tag: Int, props: Map<String, Any?>): (() -> Unit)? {
        if (isEnabled(props["__disabled"]) ||
            ("touchEnable" in props && !isEnabled(props["touchEnable"]))) return null
        if (isEnabled(props["__modalAbsorb"])) return {}
        (props["__modalClose"] as? String)?.let { id ->
            return { callbacks.onModalClose?.invoke(id); Unit }
        }
        (props["__modalTriggerId"] as? String)?.let { id ->
            return { callbacks.onModalOpen?.invoke(id); Unit }
        }
        if (view is DivView && view !is com.tencent.kuikly.a2ui.extensions.A2UIExtensionView) {
            val tabsId = props["__tabsParentId"] as? String
            val tabIndex = props["__tabIndex"] as? Int
            if (tabsId != null && tabIndex != null) return { callbacks.onTabSelected?.invoke(tabsId, tabIndex); Unit }
            val choiceId = props["__choicePickerParentId"] as? String
            val option = props["__choiceOptionValue"] as? String
            if (choiceId != null && option != null) {
                return { callbacks.onChoicePickerValueChanged?.invoke(tag, choiceId, option); Unit }
            }
        }
        return if (isEnabled(props["touchEnable"]) && props["__a2uiHasAction"] != false) {
            { callbacks.onViewClick?.invoke(tag); Unit }
        } else null
    }
}

    internal data class SliderBindingInfo(
        val dataKey: String,
        val min: Float,
        val max: Float,
        val steps: Int? = null
    )
