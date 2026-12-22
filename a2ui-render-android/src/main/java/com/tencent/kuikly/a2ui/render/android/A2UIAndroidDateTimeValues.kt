package com.tencent.kuikly.a2ui.render.android

import java.math.BigDecimal
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

/** Picker-only logic, independent of Android UI and compatible with API 21. */
internal object A2UIAndroidDateTimeValues {
    enum class Mode { DATE, TIME, DATE_TIME }
    enum class Action { CONFIRM, CLEAR, CANCEL }

    data class Selection(
        val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int
    )

    private data class Parsed(
        val date: String?, val time: String?, val days: Long,
        val seconds: Long, val fraction: BigDecimal, val offsetMinutes: Int?
    )

    class Session private constructor(
        val mode: Mode,
        val initial: Selection,
        private val timeSuffix: String,
        private val offsetMinutes: Int?,
        private val lower: Parsed?,
        private val upper: Parsed?
    ) {
        fun result(action: Action, selection: Selection = initial): String? {
            if (action == Action.CANCEL) return null
            if (action == Action.CLEAR) return ""
            val date = "${selection.year.toString().padStart(4, '0')}-${two(selection.month)}-${two(selection.day)}"
            val time = "${two(selection.hour)}:${two(selection.minute)}$timeSuffix"
            val value = when (mode) {
                Mode.DATE -> date
                Mode.TIME -> time
                Mode.DATE_TIME -> "${date}T$time"
            }
            val parsed = parse(value) ?: return null
            if (lower != null && compare(parsed, lower) < 0) return null
            if (upper != null && compare(parsed, upper) > 0) return null
            return value
        }

        /** Translate a zoned datetime bound to the offset retained by this picker. */
        fun dateLimit(minimum: Boolean): Selection? {
            val bound = (if (minimum) lower else upper) ?: return null
            val date = bound.date ?: return null
            val shift = if (mode == Mode.DATE_TIME && offsetMinutes != null && bound.offsetMinutes != null) {
                val seconds = bound.seconds - bound.offsetMinutes * 60L + offsetMinutes * 60L
                val days = seconds / 86400L
                if (seconds < 0 && seconds % 86400L != 0L) days - 1 else days
            } else 0L
            val calendar = calendar(date.substring(0, 4).toInt(), date.substring(5, 7).toInt(), date.substring(8, 10).toInt())
            calendar.add(Calendar.DAY_OF_MONTH, shift.toInt())
            val year = calendar.get(Calendar.YEAR)
            if (calendar.get(Calendar.ERA) != GregorianCalendar.AD || year !in 1..9999) return null
            return Selection(year, calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH), 0, 0)
        }

        companion object {
            fun create(
                enableDate: Boolean, enableTime: Boolean, value: String, min: String, max: String,
                fallback: Selection = Selection(2025, 1, 1, 0, 0)
            ): Session {
                val mode = when {
                    enableDate && enableTime -> Mode.DATE_TIME
                    enableDate -> Mode.DATE
                    enableTime -> Mode.TIME
                    else -> throw IllegalArgumentException("Date/time picker has no enabled mode")
                }
                fun projected(raw: String): Parsed? {
                    val parsed = parse(raw) ?: return null
                    return when (mode) {
                        Mode.DATE -> parsed.date?.let(::parse)
                        Mode.TIME -> parsed.time?.let(::parse)
                        Mode.DATE_TIME -> parsed.takeIf { it.date != null && it.time != null }
                    }
                }
                fun bound(raw: String): Parsed? {
                    if (raw.isEmpty()) return null
                    return requireNotNull(projected(raw)) { "Invalid date/time picker boundary" }
                }
                val lower = bound(min)
                val upper = bound(max)
                require(lower == null || upper == null || compare(lower, upper) <= 0) {
                    "Date/time picker boundaries are reversed"
                }
                val parsed = if (value.isEmpty()) null else requireNotNull(projected(value)) {
                    "Invalid date/time picker value"
                }
                val date = parsed?.date
                val time = parsed?.time
                val initial = Selection(
                    date?.substring(0, 4)?.toInt() ?: fallback.year,
                    date?.substring(5, 7)?.toInt() ?: fallback.month,
                    date?.substring(8, 10)?.toInt() ?: fallback.day,
                    time?.substring(0, 2)?.toInt() ?: fallback.hour,
                    time?.substring(3, 5)?.toInt() ?: fallback.minute
                )
                return Session(mode, initial, time?.substring(5) ?: "", parsed?.offsetMinutes, lower, upper)
            }
        }
    }

    private val datePattern = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val timePattern = Regex("([0-9]{2}):([0-9]{2})(?::([0-9]{2})(\\.[0-9]+)?)?(Z|[+-][0-9]{2}:[0-9]{2})?")

    private fun parse(raw: String): Parsed? {
        val value = raw.trim()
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
            val lengths = intArrayOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
            if (day !in 1..lengths[month - 1]) return null
            val previous = (year - 1).toLong()
            days = previous * 365 + previous / 4 - previous / 100 + previous / 400 + day - 1
            for (index in 0 until month - 1) days += lengths[index]
        }
        var seconds = 0L
        var fraction = BigDecimal.ZERO
        var offset: Int? = null
        if (time != null) {
            val match = timePattern.matchEntire(time) ?: return null
            val hour = match.groupValues[1].toInt()
            val minute = match.groupValues[2].toInt()
            val second = match.groupValues[3].toIntOrNull() ?: 0
            if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
            seconds = hour * 3600L + minute * 60L + second
            if (match.groupValues[4].isNotEmpty()) fraction = BigDecimal(match.groupValues[4])
            val zone = match.groupValues[5]
            if (zone == "Z") offset = 0
            else if (zone.isNotEmpty()) {
                val zoneHour = zone.substring(1, 3).toInt()
                val zoneMinute = zone.substring(4, 6).toInt()
                if (zoneHour !in 0..23 || zoneMinute !in 0..59) return null
                offset = (zoneHour * 60 + zoneMinute) * if (zone[0] == '-') -1 else 1
            }
        }
        return Parsed(date, time, days, seconds, fraction, offset)
    }

    private fun compare(left: Parsed, right: Parsed): Int {
        val useOffset = left.offsetMinutes != null && right.offsetMinutes != null
        fun seconds(value: Parsed): Long = value.days * 86400L + value.seconds -
            if (useOffset) (value.offsetMinutes ?: 0) * 60L else 0L
        val whole = seconds(left).compareTo(seconds(right))
        return if (whole != 0) whole else left.fraction.compareTo(right.fraction)
    }

    private fun two(value: Int): String = value.toString().padStart(2, '0')

    private fun calendar(year: Int, month: Int, day: Int): GregorianCalendar =
        GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            gregorianChange = java.util.Date(Long.MIN_VALUE)
            clear()
            set(year, month - 1, day)
        }
}
