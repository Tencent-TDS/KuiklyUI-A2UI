package com.tencent.kuikly.a2ui.components

import com.tencent.kuikly.a2ui.theme.A2UIThemeResolver

/** Renderer-neutral rules. Structured styles stay structured until a backend applies them. */
object A2UIComponentSpecs {
    val sizeStyleKeys: Set<String> = setOf("width", "height", "minWidth", "minHeight", "maxWidth", "maxHeight")

    /** These controls keep their own dimensions when rendered with accessory content. */
    fun sizesApplyToInnerControl(component: String): Boolean = when (component) {
        "TextField", "Button", "DateTimeInput", "Slider", "AudioPlayer" -> true
        else -> false
    }

    private val commonStyles = sizeStyleKeys + setOf(
        "margin", "marginTop", "marginBottom", "marginLeft", "marginRight",
        "backgroundColor", "backgroundLinearGradient", "borderRadius", "border",
        "opacity", "visibility", "overflow", "zIndex", "boxShadow", "transform", "positionType", "top", "left", "bottom", "right",
    )
    private val textStyles = setOf(
        "fontSize", "color", "fontWeight", "fontStyle", "fontFamily", "textAlign", "textDecoration",
        "lineHeight", "lineSpacing", "letterSpacing", "numberOfLines", "firstLineHeadIndent", "textShadow",
    )

    private val containerStyles = setOf("padding", "paddingTop", "paddingBottom", "paddingLeft", "paddingRight")
    private val styledContainers = setOf("Row", "Column", "Card", "List", "Tabs", "Modal")

    fun acceptsStyle(component: String, key: String): Boolean =
        key in commonStyles || component in styledContainers && key in containerStyles ||
            component == "Text" && key in textStyles || component == "MyA2UIView" && key == "color"

    fun styles(component: String, properties: Map<String, Any?>): Map<String, Any?> =
        A2UIStyleNormalization.normalize((properties["styles"] as? Map<*, *>).orEmpty().entries.mapNotNull { (key, value) ->
            (key as? String)?.takeIf { value != null && acceptsStyle(component, it) }?.let { it to value }
        }.toMap())

    fun typographyRole(variant: String): String = when (val role = variant.lowercase()) {
        "h1", "h2", "h3", "h4", "h5", "caption", "body" -> role
        else -> "body"
    }

    fun textStyle(properties: Map<String, Any?>, theme: A2UIThemeResolver): Map<String, Any?> =
        theme.typography(typographyRole(properties["variant"] as? String ?: "body")) +
            styles("Text", properties).filterKeys { it in textStyles }

    fun enabled(properties: Map<String, Any?>, valid: Boolean): Boolean =
        valid && properties["disabled"] != true && properties["enabled"] != false
}

/** Choice interaction rules shared by the semantic and DSL renderers. */
object A2UIChoiceValues {
    fun selection(selected: List<String>, value: String, variant: String): List<String> = when (variant) {
        "mutuallyExclusive" -> if (value in selected) emptyList() else listOf(value)
        "multipleSelection" -> if (value in selected) selected.filter { it != value } else selected + value
        else -> listOf(value)
    }
}

/** ISO calendar, clock and bound rules shared by every DateTimeInput renderer. */
object A2UIDateTimeValues {
    data class Parsed(
        val value: String,
        val date: String?,
        val time: String?,
        val days: Long,
        val seconds: Double,
        val offsetMinutes: Int?,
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
            days = previous * 365 + previous / 4 - previous / 100 + previous / 400 + monthDays.take(month - 1).sum() + day - 1
        }
        var seconds = 0.0
        var offset: Int? = null
        if (time != null) {
            val match = timePattern.matchEntire(time) ?: return null
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].toInt()
            val second = match.groupValues[3].toIntOrNull() ?: 0
            if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
            seconds = hour * 3600.0 + minute * 60.0 + second + (match.groupValues[4].toDoubleOrNull() ?: 0.0)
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
        fun wholeSeconds(value: Parsed): Long {
            val match = value.time?.let(timePattern::matchEntire)
            val hour = match?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val minute = match?.groupValues?.get(2)?.toLongOrNull() ?: 0L
            val second = match?.groupValues?.get(3)?.toLongOrNull() ?: 0L
            return value.days * 86400L + hour * 3600L + minute * 60L + second -
                if (useOffset) (value.offsetMinutes ?: 0) * 60L else 0L
        }
        val whole = wholeSeconds(left).compareTo(wholeSeconds(right))
        if (whole != 0) return whole
        fun fraction(value: Parsed): String = value.time?.let(timePattern::matchEntire)?.groupValues?.get(4)?.removePrefix(".").orEmpty()
        val a = fraction(left)
        val b = fraction(right)
        for (index in 0 until maxOf(a.length, b.length)) {
            val digit = (a.getOrNull(index) ?: '0').compareTo(b.getOrNull(index) ?: '0')
            if (digit != 0) return digit
        }
        return 0
    }
}
