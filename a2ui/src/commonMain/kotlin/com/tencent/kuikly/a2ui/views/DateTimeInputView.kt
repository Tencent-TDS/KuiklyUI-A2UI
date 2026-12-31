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

package com.tencent.kuikly.a2ui.views

import com.tencent.kuikly.core.base.Border
import com.tencent.kuikly.core.base.BorderStyle
import com.tencent.kuikly.core.base.Color
import com.tencent.kuikly.core.base.ContainerAttr
import com.tencent.kuikly.core.base.ViewBuilder
import com.tencent.kuikly.core.base.ViewContainer
import com.tencent.kuikly.core.base.VirtualView
import com.tencent.kuikly.core.base.event.Event
import com.tencent.kuikly.core.layout.FlexAlign
import com.tencent.kuikly.core.layout.FlexJustifyContent
import com.tencent.kuikly.core.reactive.handler.observable
import com.tencent.kuikly.core.views.Text
import com.tencent.kuikly.core.views.View
import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues

/**
 * DateTimeInputView - A2UI DateTimeInput component implementation.
 *
 * Architecture (Method B - Native Picker):
 * - Inherits VirtualView (no render node itself)
 * - Display area: Shows formatted date/time text with a border
 * - On click: Delegates to native layer to show a full-screen picker dialog
 *   (BottomSheetDialog on Android, UIDatePicker sheet on iOS)
 * - Native picker result is received via A2UIKotlinMethod.PICKER_RESULT
 *   and routed back to update this view's displayed value
 *
 * This design ensures the picker popup is always displayed at the window level,
 * completely independent of the A2UI card's clipping boundaries.
 */
class DateTimeInputView : VirtualView<DateTimeInputAttr, DateTimeInputEvent>() {

    private var visualProps: Map<String, Any?> by observable(emptyMap())

    internal fun applyVisualProps(props: Map<String, Any?>) { visualProps = props }

    private fun shape(prop: String, token: String): Float = A2UIRenderValues.toFloat(visualProps[prop] ?: A2UIRenderValues.theme(visualProps).shape(token))
    private fun color(prop: String, token: String): Color = A2UIRenderValues.themedColor(visualProps[prop] ?: token, visualProps)
    private fun typography(key: String): Any? = visualProps[key] ?: A2UIRenderValues.theme(visualProps).typography("input")[key]
    private fun visualBorder(): Border {
        val shorthand = visualProps["border"]?.toString()?.trim()?.split(Regex("\\s+"))
        val width = visualProps["borderWidth"] ?: shorthand?.getOrNull(0) ?: A2UIRenderValues.theme(visualProps).shape("text_field_border_width")
        val color = visualProps["borderColor"] ?: shorthand?.getOrNull(2) ?: "input_border"
        return Border(A2UIRenderValues.toFloat(width), BorderStyle.SOLID, A2UIRenderValues.themedColor(color, visualProps))
    }

    // Whether a value has been set (false = show placeholder)
    internal var hasValue by observable(false)

    // Selected date/time values (observable for reactive UI updates)
    internal var selectedYear by observable(2025)
    internal var selectedMonth by observable(1)
    internal var selectedDay by observable(1)
    internal var selectedHour by observable(0)
    internal var selectedMinute by observable(0)
    internal var selectedSecond by observable(0)
    private var selectedISOValue by observable("")

    // Click listener set by A2UIApplier to trigger native picker
    private var clickListener: (() -> Unit)? = null

    // Min/max constraints (ISO 8601 strings)
    private var minValue: String = ""
    private var maxValue: String = ""

    override fun createAttr() = DateTimeInputAttr()
    override fun createEvent() = DateTimeInputEvent()

    /**
     * Configure whether date selection is enabled.
     */
    fun setEnableDate(enable: Boolean) {
        attr.enableDate = enable
    }

    /**
     * Configure whether time selection is enabled.
     */
    fun setEnableTime(enable: Boolean) {
        attr.enableTime = enable
    }

    /**
     * Set the display label.
     */
    fun setLabel(label: String) {
        attr.label = label
    }

    /**
     * Get whether date selection is enabled.
     */
    fun getEnableDate(): Boolean = attr.enableDate

    /**
     * Get whether time selection is enabled.
     */
    fun getEnableTime(): Boolean = attr.enableTime

    /**
     * Get the display label.
     */
    fun getLabel(): String = attr.label

    /**
     * Set the minimum allowed date/time (ISO 8601 string).
     */
    fun setMinValue(value: String) {
        minValue = value
    }

    /**
     * Set the maximum allowed date/time (ISO 8601 string).
     */
    fun setMaxValue(value: String) {
        maxValue = value
    }

    /**
     * Get the minimum allowed date/time (ISO 8601 string).
     */
    fun getMinValue(): String = minValue

    /**
     * Get the maximum allowed date/time (ISO 8601 string).
     */
    fun getMaxValue(): String = maxValue

    /**
     * Set a click listener that will be invoked when the display area is tapped.
     * Used by A2UIApplier to trigger the native picker dialog.
     */
    fun setOnClickListener(listener: () -> Unit) {
        clickListener = listener
    }

    override fun didInit() {
        super.didInit()
        body()()
    }

    /**
     * Set the date/time from an ISO 8601 string.
     * Format: "2025-12-15T17:00:00Z"
     * Empty/blank string means no value is set (show placeholder).
     */
    fun setDateTime(isoString: String) {
        val parsed = A2UIDateTimeValues.parse(isoString)
        selectedISOValue = parsed?.value ?: ""
        hasValue = parsed != null
        if (parsed != null) {
            parsed.date?.split("-")?.let {
                selectedYear = it[0].toInt()
                selectedMonth = it[1].toInt()
                selectedDay = it[2].toInt()
            }
            parsed.time?.let {
                selectedHour = it.substring(0, 2).toInt()
                selectedMinute = it.substring(3, 5).toInt()
                selectedSecond = if (it.length >= 8 && it[5] == ':') it.substring(6, 8).toInt() else 0
            }
        }
    }

    internal fun acceptPickerResult(isoString: String): String? {
        val value = A2UIDateTimeValues.pickerValue(isoString, attr.enableDate, attr.enableTime, minValue, maxValue)
            ?: return null
        setDateTime(value)
        return value
    }

    /**
     * Get the current selection as ISO 8601 string.
     * Returns empty string if no value has been set.
     */
    fun getISOString(): String {
        if (!hasValue) return ""
        return A2UIDateTimeValues.normalize(selectedISOValue, attr.enableDate, attr.enableTime) ?: ""
    }

    /**
     * Format the current selection for display.
     * Returns placeholder text if no value has been set.
     */
    internal fun formatDisplay(): String {
        val parsed = A2UIDateTimeValues.parse(getISOString())
            ?: return attr.label.ifBlank { "Select..." }
        val parts = mutableListOf<String>()
        if (attr.enableDate && parsed.date != null) {
            val monthName = MONTH_NAMES[selectedMonth - 1]
            parts.add("$monthName $selectedDay, $selectedYear")
        }
        if (attr.enableTime && parsed.time != null) parts.add(parsed.time.substring(0, 5))
        return parts.joinToString(" ")
    }

    private fun body(): ViewBuilder {
        val ctx = this
        return {
            // Display area: formatted text with border
            View {
                attr {
                    alignItems(FlexAlign.CENTER)
                    justifyContent(FlexJustifyContent.FLEX_START)
                    flexDirectionRow()
                    // The projected host owns height and its bounds. Fill that box so the
                    // clickable display also follows minHeight/maxHeight, not just height.
                    if ("height" in ctx.visualProps) flex(1f)
                    else height(ctx.shape("height", "text_field_min_height"))
                    alignSelf(FlexAlign.STRETCH)
                    borderRadius(ctx.shape("borderRadius", "text_field_corner_radius"))
                    border(ctx.visualBorder())
                    backgroundColor(ctx.color("backgroundColor", "input_bg"))
                    paddingLeft(ctx.shape("paddingLeft", "text_field_padding_horizontal"))
                    paddingRight(ctx.shape("paddingRight", "text_field_padding_horizontal"))
                }
                event {
                    click {
                        ctx.clickListener?.invoke()
                    }
                }
                Text {
                    attr {
                        val iconSize = ctx.shape("iconSize", "text_field_accessory_size")
                        fontSize(iconSize)
                        lineHeight(iconSize)
                        color(ctx.color("iconColor", "text_secondary"))
                        text(ctx.visualProps["iconGlyph"]?.toString() ?: "▦")
                        marginRight(ctx.shape("iconSpacing", "text_field_accessory_spacing"))
                    }
                }
                Text {
                    attr {
                        fontSize(A2UIRenderValues.toFloat(ctx.typography("fontSize")))
                        lineHeight(A2UIRenderValues.toFloat(ctx.typography("lineHeight")))
                        fontFamily(ctx.typography("fontFamily")?.toString() ?: "")
                        "fontWeight" with A2UIRenderValues.fontWeight(ctx.typography("fontWeight"))
                        letterSpacing(A2UIRenderValues.toFloat(ctx.typography("letterSpacing")))
                        color(if (ctx.hasValue) ctx.color("color", "text_primary") else ctx.color("placeholderColor", "text_tertiary"))
                        flex(1f)
                        "numberOfLines" with 1
                        text(ctx.formatDisplay())
                    }
                }
            }
        }
    }

    companion object {
        private val MONTH_NAMES = listOf(
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
        )
    }
}

/**
 * DateTimeInput attributes.
 */
class DateTimeInputAttr : ContainerAttr() {
    /** Whether date selection is enabled */
    var enableDate: Boolean by observable(true)
    /** Whether time selection is enabled */
    var enableTime: Boolean by observable(false)
    /** Display label (shown as prefix in display area and as picker dialog title) */
    var label: String by observable("")
}

internal object A2UIDateTimeValues {
    fun parse(raw: String) = com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.parse(raw)
    fun normalize(raw: String, enableDate: Boolean, enableTime: Boolean) =
        com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.normalize(raw, enableDate, enableTime)
    fun pickerValue(raw: String, enableDate: Boolean, enableTime: Boolean, min: String, max: String) =
        com.tencent.kuikly.a2ui.components.A2UIDateTimeValues.pickerValue(raw, enableDate, enableTime, min, max)
}

/**
 * DateTimeInput events.
 */
class DateTimeInputEvent : Event()

/**
 * DSL function to create a DateTimeInputView.
 */
fun ViewContainer<*, *>.DateTimeInput(init: DateTimeInputView.() -> Unit) {
    addChild(DateTimeInputView(), init)
}
