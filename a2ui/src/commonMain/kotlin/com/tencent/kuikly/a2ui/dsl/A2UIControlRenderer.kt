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

import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.views.View
import com.tencent.kuikly.core.base.Size
import com.tencent.kuikly.core.views.CheckBoxView
import com.tencent.kuikly.core.views.InputView
import com.tencent.kuikly.core.views.TextAreaView
import com.tencent.kuikly.core.views.Canvas
import com.tencent.kuikly.core.views.CanvasView
import com.tencent.kuikly.core.views.DivView
import com.tencent.kuikly.a2ui.views.A2UISliderView
import com.tencent.kuikly.a2ui.views.DateTimeInputView

import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.toFloat
import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.toColor
import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.snapSliderValue

@Suppress("DEPRECATION")
internal class A2UIControlRenderer(private val registry: A2UIViewRegistry, private val bindings: A2UIEventBindings) {
    private data class CheckBoxVisual(val size: Float, val radius: Float, val borderWidth: Float, val primary: Color, val outline: Color, val mark: Color, val background: Color)
    private class CheckBoxState(visual: CheckBoxVisual) {
        var visual by observable(visual)
        var checkedBox: DivView? = null
        var defaultBox: DivView? = null
        var canvas: CanvasView? = null

        fun refresh() {
            val current = visual
            checkedBox?.attr {
                size(current.size, current.size)
                borderRadius(current.radius)
                backgroundColor(current.primary)
                border(Border(current.borderWidth, BorderStyle.SOLID, current.primary))
            }
            defaultBox?.attr {
                size(current.size, current.size)
                borderRadius(current.radius)
                backgroundColor(current.background)
                border(Border(current.borderWidth, BorderStyle.SOLID, current.outline))
            }
            canvas?.let { node ->
                node.attr { size(current.size, current.size) }
                node.setFrameToRenderView(node.flexNode.layoutFrame)
            }
        }
    }
    private val checkBoxStates = mutableMapOf<Int, CheckBoxState>()
    fun remove(tag: Int) { checkBoxStates.remove(tag) }
    /**
     * Apply text-field-specific properties to an InputView.
     * Handles value/placeholder/variant and two-way binding.
     */
    fun applyTextFieldProps(view: InputView, props: Map<String, Any?>) {
        view.attr {
            props["text"]?.let { text(it.toString()) }
            props["placeholder"]?.let { placeholder(it.toString()) }
            props["placeholderColor"]?.let { placeholderColor(A2UIRenderValues.themedColor(it, props)) }
            props["fontSize"]?.let { fontSize(toFloat(it)) }
            props["color"]?.let { color(A2UIRenderValues.themedColor(it, props)) }
            "fontWeight" with A2UIRenderValues.fontWeight(props["fontWeight"] ?: A2UIRenderValues.theme(props).typography("input")["fontWeight"])
            "fontFamily" with ((props["fontFamily"] ?: A2UIRenderValues.theme(props).typography("input")["fontFamily"])?.toString() ?: "")
            "lineHeight" with toFloat(props["lineHeight"] ?: A2UIRenderValues.theme(props).typography("input")["lineHeight"])
            "letterSpacing" with toFloat(props["letterSpacing"] ?: A2UIRenderValues.theme(props).typography("input")["letterSpacing"])
            props["textAlign"]?.let {
                when (it.toString().lowercase()) {
                    "center" -> textAlignCenter()
                    "right" -> textAlignRight()
                    else -> textAlignLeft()
                }
            }
            props["editable"]?.let {
                val editableValue = when (it) {
                    is Boolean -> it
                    is Number -> it.toInt() != 0
                    is String -> it == "true" || it == "1"
                    else -> true
                }
                editable(editableValue)
            }
            props["keyboardType"]?.let {
                when (it.toString().lowercase()) {
                    "password" -> keyboardTypePassword()
                    "number", "numeric" -> keyboardTypeNumber()
                    "email" -> keyboardTypeEmail()
                }
            }
            props["variant"]?.let {
                when (it.toString().lowercase()) {
                    "obscured", "password" -> keyboardTypePassword()
                    "email" -> keyboardTypeEmail()
                    "number", "numeric" -> keyboardTypeNumber()
                }
            }
            props["returnKeyType"]?.let { "returnKeyType" with it.toString() }
            props["maxTextLength"]?.let { maxTextLength(toFloat(it).toInt()) }
            props["autofocus"]?.let {
                val autoFocus = when (it) {
                    is Boolean -> it
                    is Number -> it.toInt() != 0
                    is String -> it == "true" || it == "1"
                    else -> false
                }
                if (autoFocus) autofocus(true)
            }
            props["tintColor"]?.let { tintColor(A2UIRenderValues.themedColor(it, props)) }
        }

        // Register two-way binding: store binding path and register event
        bindings.bindTextField(view, props)
    }

    /**
     * Apply text-area-specific properties to a TextAreaView (multi-line input).
     * Handles value/placeholder and two-way binding, similar to applyTextFieldProps
     * but for the multi-line variant (variant="longText").
     */
    fun applyTextAreaProps(view: TextAreaView, props: Map<String, Any?>) {
        view.attr {
            props["text"]?.let { text(it.toString()) }
            props["placeholder"]?.let { placeholder(it.toString()) }
            props["placeholderColor"]?.let { placeholderColor(A2UIRenderValues.themedColor(it, props)) }
            props["fontSize"]?.let { fontSize(toFloat(it)) }
            props["color"]?.let { color(A2UIRenderValues.themedColor(it, props)) }
            "fontWeight" with A2UIRenderValues.fontWeight(props["fontWeight"] ?: A2UIRenderValues.theme(props).typography("input")["fontWeight"])
            "fontFamily" with ((props["fontFamily"] ?: A2UIRenderValues.theme(props).typography("input")["fontFamily"])?.toString() ?: "")
            "lineHeight" with toFloat(props["lineHeight"] ?: A2UIRenderValues.theme(props).typography("input")["lineHeight"])
            "letterSpacing" with toFloat(props["letterSpacing"] ?: A2UIRenderValues.theme(props).typography("input")["letterSpacing"])
            props["textAlign"]?.let {
                when (it.toString().lowercase()) {
                    "center" -> textAlignCenter()
                    "right" -> textAlignRight()
                    else -> textAlignLeft()
                }
            }
            props["lineHeight"]?.let { lineHeight(toFloat(it)) }
            props["editable"]?.let {
                val editableValue = when (it) {
                    is Boolean -> it
                    is Number -> it.toInt() != 0
                    is String -> it == "true" || it == "1"
                    else -> true
                }
                editable(editableValue)
            }
            props["keyboardType"]?.let {
                when (it.toString().lowercase()) {
                    "password" -> keyboardTypePassword()
                    "number", "numeric" -> keyboardTypeNumber()
                    "email" -> keyboardTypeEmail()
                }
            }
            props["returnKeyType"]?.let { "returnKeyType" with it.toString() }
            props["maxTextLength"]?.let { maxTextLength(toFloat(it).toInt()) }
            props["autofocus"]?.let {
                val autoFocus = when (it) {
                    is Boolean -> it
                    is Number -> it.toInt() != 0
                    is String -> it == "true" || it == "1"
                    else -> false
                }
                if (autoFocus) autofocus(true)
            }
            props["tintColor"]?.let { tintColor(A2UIRenderValues.themedColor(it, props)) }
        }

        // Register two-way binding: store binding path and register event
        bindings.bindTextField(view, props)
    }

    /**
     * Apply slider-specific properties to an [A2UISliderView] (which wraps kuikly's SliderView
     * and owns "stretch width + measured-size backfill" so kuikly's SliderView stays untouched).
     * Handles value normalization (protocol value range [min,max] → slider [0,1]).
     * Also registers two-way binding if a binding path is provided.
     */
    fun applySliderProps(view: A2UISliderView, props: Map<String, Any?>) {
        val tag = registry.getTag(view)
        if (tag != null && "value" in props) bindings.cancelPendingSliderUpdate(tag)

        // When called from updateDataModel re-evaluation, props may only contain "value"
        // without min/max. Fall back to stored binding info for correct normalization.
        val storedInfo = if (tag != null) bindings.sliderInfo(tag) else null
        val max = toFloat(props["max"] ?: storedInfo?.max ?: 1f)
        val min = toFloat(props["min"] ?: storedInfo?.min ?: 0f)
        val rawValue = toFloat(props["value"] ?: 0f)

        // PR-9: v1.0 `steps` support. We treat `steps` as the number of intervals
        // (same convention as HTML `<input type="range" step>` when combined with
        // min/max/value): `steps = N` produces `N + 1` legal stops evenly spaced
        // in [min, max]. Non-positive or absent -> continuous slider (pre-PR-9).
        // We parse once here, keep it on SliderBindingInfo so later data-driven
        // re-applies (updateDataModel path) and the drag-time progressDidChanged
        // handler can both snap against the same number.
        val steps: Int? = (props["steps"] ?: storedInfo?.steps)?.let { v ->
            when (v) {
                is Number -> v.toInt().takeIf { it > 0 }
                is String -> v.toIntOrNull()?.takeIf { it > 0 }
                else -> null
            }
        }
        val value = snapSliderValue(rawValue, min, max, steps)

        view.attr {
            // Normalize value from [min, max] to [0, 1]
            val normalizedProgress = if (max > min) (value - min) / (max - min) else 0f
            if ("value" in props) currentProgress(normalizedProgress.coerceIn(0f, 1f))
            val resolver = A2UIRenderValues.theme(props)
            progressColor(A2UIRenderValues.themedColor(props["progressColor"] ?: "brand_primary", props))
            trackColor(A2UIRenderValues.themedColor(props["trackColor"] ?: "slider_track", props))
            thumbColor(A2UIRenderValues.themedColor(props["thumbColor"] ?: "slider_thumb", props))
            trackThickness(toFloat(props["trackThickness"] ?: resolver.shape("slider_track_thickness")))
            val size = toFloat(props["thumbSize"] ?: resolver.shape("slider_thumb_size"))
            thumbSize(Size(size, size))
        }

        // Register two-way binding: store binding path and register event
        bindings.bindSlider(view, tag, props, min, max, steps)
    }
    /**
     * Apply checkbox-specific properties to a CheckBoxView.
     * Handles boolean value binding and checked state.
     * Also registers two-way binding if a binding path is provided.
     *
     * Since A2UI protocol doesn't provide image URLs for checkbox states,
     * state creators draw the box and check mark with theme-controlled geometry.
     */
    fun applyCheckBoxProps(view: CheckBoxView, props: Map<String, Any?>) {
        val checked = when (val v = props["checked"]) {
            is Boolean -> v
            is Number -> v.toInt() != 0
            is String -> v == "true" || v == "1"
            else -> false
        }

        val tag = registry.getTag(view)
        val resolver = A2UIRenderValues.theme(props)
        val visual = CheckBoxVisual(
            toFloat(props["checkBoxSize"] ?: resolver.shape("check_box_size")),
            toFloat(props["checkBoxCornerRadius"] ?: resolver.shape("check_box_corner_radius")),
            toFloat(props["checkBoxBorderWidth"] ?: resolver.shape("check_box_border_width")),
            A2UIRenderValues.themedColor(props["checkedColor"] ?: "brand_primary", props),
            A2UIRenderValues.themedColor(props["uncheckedColor"] ?: "checkbox_off", props),
            A2UIRenderValues.themedColor(props["checkMarkColor"] ?: "button_primary_title", props),
            A2UIRenderValues.themedColor(props["checkBoxBackgroundColor"] ?: "input_bg", props),
        )
        val previous = tag?.let { checkBoxStates[it] }
        val state = previous ?: CheckBoxState(visual)
        state.visual = visual
        if (tag != null) checkBoxStates[tag] = state
        view.attr {
            if ("checked" in props) checked(checked)
            if (previous == null) {
                checkedViewCreator {
                    View {
                        state.checkedBox = this
                        attr {
                            size(state.visual.size, state.visual.size)
                            allCenter()
                            borderRadius(state.visual.radius)
                            backgroundColor(state.visual.primary)
                            border(Border(state.visual.borderWidth, BorderStyle.SOLID, state.visual.primary))
                            touchEnable(false)
                        }
                        Canvas({ state.canvas = this; attr { size(state.visual.size, state.visual.size); touchEnable(false) } }) { context, width, height ->
                            context.beginPath()
                            context.strokeStyle(state.visual.mark)
                            context.lineWidth((state.visual.size * 0.12f).coerceAtLeast(state.visual.borderWidth))
                            context.lineCapRound()
                            context.moveTo(width * 0.22f, height * 0.51f)
                            context.lineTo(width * 0.43f, height * 0.72f)
                            context.lineTo(width * 0.78f, height * 0.28f)
                            context.stroke()
                        }
                    }
                }
                defaultViewCreator {
                    View {
                        state.defaultBox = this
                        attr {
                            size(state.visual.size, state.visual.size)
                            borderRadius(state.visual.radius)
                            backgroundColor(state.visual.background)
                            border(Border(state.visual.borderWidth, BorderStyle.SOLID, state.visual.outline))
                            touchEnable(false)
                        }
                    }
                }
            }
        }

        state.refresh()
        // Register two-way binding: store binding path and register event.
        // Reuse the `tag` captured above (may be null if the view hasn't been mounted yet;
        // in that case binding registration is skipped, matching the previous behavior).
        bindings.bindCheckBox(view, tag, props)
    }

    /**
     * Apply DateTimeInput-specific properties to a DateTimeInputView.
     * Handles ISO 8601 value parsing, enableDate/enableTime flags, and native picker trigger.
     */
    fun applyDateTimeInputProps(view: DateTimeInputView, props: Map<String, Any?>) {
        view.applyVisualProps(props)
        // Set enableDate/enableTime flags via public methods
        props["enableDate"]?.let {
            view.setEnableDate(when (it) {
                is Boolean -> it
                is String -> it == "true"
                else -> true
            })
        }
        props["enableTime"]?.let {
            view.setEnableTime(when (it) {
                is Boolean -> it
                is String -> it == "true"
                else -> false
            })
        }
        props["label"]?.let {
            view.setLabel(it.toString())
        }

        // Store min/max constraints
        props["min"]?.let { view.setMinValue(it.toString()) }
        props["max"]?.let { view.setMaxValue(it.toString()) }

        // Set the date/time value from ISO 8601 string
        props["value"]?.let {
            view.setDateTime(it.toString())
        }

        // Register click handler to trigger native picker (regardless of binding)
        bindings.bindDateTime(view, props)
    }

    /**
     * Update a DateTimeInputView's value from native picker result.
     * Called by A2UIDSLBridge when the native picker returns a result.
     */
    fun updateDateTimeInputValue(tag: Int, isoString: String) {
        val view = registry.getView(tag) as? DateTimeInputView ?: return
        view.setDateTime(isoString)
    }
}
