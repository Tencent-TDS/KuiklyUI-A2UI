package com.tencent.kuikly.a2ui.catalog

internal fun catalogFormatMatches(format: String, value: String): Boolean {
    fun date(text: String): Boolean {
        if (!Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$").matches(text)) return false
        val year = text.substring(0, 4).toInt()
        val month = text.substring(5, 7).toInt()
        val day = text.substring(8, 10).toInt()
        val days = listOf(31, if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
        return month in 1..12 && day in 1..days[month - 1]
    }
    fun time(text: String): Boolean = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]:([0-5][0-9]|60)(\\.[0-9]+)?([zZ]|[+-]([01][0-9]|2[0-3]):[0-5][0-9])$").matches(text)
    return when (format) {
        "date" -> date(value)
        "time" -> time(value)
        "date-time" -> value.length > 11 && value[10] in listOf('T', 't') && date(value.take(10)) && time(value.substring(11))
        "uri" -> Regex("^[A-Za-z][A-Za-z0-9+.-]*:[^\\s]*$").matches(value) && !Regex("%(?![0-9A-Fa-f]{2})").containsMatchIn(value)
        "uri-reference" -> !value.any { it.isWhitespace() } && !Regex("%(?![0-9A-Fa-f]{2})").containsMatchIn(value)
        "email" -> Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(value)
        "regex" -> try { Regex(value); true } catch (_: Exception) { false }
        else -> false
    }
}
