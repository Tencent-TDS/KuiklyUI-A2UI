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
        if (attr.enableTime && parsed.time != null) parts.add(parsed.time)
        return parts.joinToString(" ")
    }

    private fun body(): ViewBuilder {
        val ctx = this
        return {
            // Display area: formatted text with border
            View {
                attr {
                    allCenter()
                    flexDirectionRow()
                    height(ctx.shape("height", "text_field_min_height"))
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
                        fontSize(ctx.shape("iconSize", "text_field_accessory_size"))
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
    internal data class Parsed(
        val value: String,
        val date: String?,
        val time: String?,
        val days: Long,
        val seconds: Double,
        val offsetMinutes: Int?
    )

    private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val timePattern = Regex("([0-9]{2}):([0-9]{2})(?::([0-9]{2})(\\.[0-9]+)?)?(Z|[+-][0-9]{2}:[0-9]{2})?")

    fun parse(raw: String): Parsed? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        val date: String?
        val time: String?
        if ('T' in value) {
            val parts = value.split('T')
            if (parts.size != 2) return null
            date = parts[0]
            time = parts[1]
        } else if (datePattern.matches(value)) {
            date = value
            time = null
        } else {
            date = null
            time = value
        }
        var days = 0L
        if (date != null) {
            if (!datePattern.matches(date)) return null
            val year = date.substring(0, 4).toInt()
            val month = date.substring(5, 7).toInt()
            val day = date.substring(8, 10).toInt()
            if (year !in 1..9999 || month !in 1..12) return null
            val leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
            val monthDays = listOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
            if (day !in 1..monthDays[month - 1]) return null
            val previous = (year - 1).toLong()
            days = previous * 365 + previous / 4 - previous / 100 + previous / 400 +
                monthDays.take(month - 1).sum() + day - 1
        }
        var seconds = 0.0
        var offset: Int? = null
        if (time != null) {
            val match = timePattern.matchEntire(time) ?: return null
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].toInt()
            val second = match.groupValues[3].toIntOrNull() ?: 0
            if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
            seconds = hour * 3600.0 + minute * 60.0 + second +
                (match.groupValues[4].toDoubleOrNull() ?: 0.0)
            val zone = match.groupValues[5]
            if (zone == "Z") offset = 0
            else if (zone.isNotEmpty()) {
                val zoneHour = zone.substring(1, 3).toInt()
                val zoneMinute = zone.substring(4, 6).toInt()
                if (zoneHour !in 0..23 || zoneMinute !in 0..59) return null
                offset = (zoneHour * 60 + zoneMinute) * if (zone[0] == '-') -1 else 1
            }
        }
        return Parsed(value, date, time, days, seconds, offset)
    }

    fun normalize(raw: String, enableDate: Boolean, enableTime: Boolean): String? {
        val parsed = parse(raw) ?: return null
        return when {
            enableDate && enableTime -> if (parsed.date != null && parsed.time != null) parsed.value else null
            enableDate -> parsed.date
            enableTime -> parsed.time
            else -> null
        }
    }

    fun pickerValue(raw: String, enableDate: Boolean, enableTime: Boolean, min: String, max: String): String? {
        if (!enableDate && !enableTime) return null
        if (raw.isEmpty()) return ""
        val value = normalize(raw, enableDate, enableTime) ?: return null
        val parsed = parse(value) ?: return null
        fun bound(rawBound: String): Parsed? = normalize(rawBound, enableDate, enableTime)?.let(::parse)
        val lower = bound(min)
        val upper = bound(max)
        if (lower != null && upper != null && compare(lower, upper) > 0) return null
        if (lower != null && compare(parsed, lower) < 0) return null
        if (upper != null && compare(parsed, upper) > 0) return null
        return value
    }

    private fun compare(left: Parsed, right: Parsed): Int {
        val useOffset = left.offsetMinutes != null && right.offsetMinutes != null
        fun number(value: Parsed): Double = value.days * 86400.0 + value.seconds -
            if (useOffset) (value.offsetMinutes ?: 0) * 60.0 else 0.0
        return number(left).compareTo(number(right))
    }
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
