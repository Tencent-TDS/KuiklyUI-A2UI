package com.tencent.kuikly.a2ui.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.tencent.kuikly.a2ui.components.A2UIDateTimeValues
import com.tencent.kuikly.compose.foundation.background
import com.tencent.kuikly.compose.foundation.layout.Arrangement
import com.tencent.kuikly.compose.foundation.layout.BoxWithConstraints
import com.tencent.kuikly.compose.foundation.layout.height
import com.tencent.kuikly.compose.foundation.lazy.LazyColumn
import com.tencent.kuikly.compose.foundation.layout.Column
import com.tencent.kuikly.compose.foundation.layout.PaddingValues
import com.tencent.kuikly.compose.foundation.layout.Row
import com.tencent.kuikly.compose.foundation.layout.fillMaxWidth
import com.tencent.kuikly.compose.foundation.layout.padding
import com.tencent.kuikly.compose.material3.Button
import com.tencent.kuikly.compose.material3.ButtonDefaults
import com.tencent.kuikly.compose.material3.Text
import com.tencent.kuikly.compose.material3.TextField
import com.tencent.kuikly.compose.ui.Modifier
import com.tencent.kuikly.compose.ui.text.input.TextFieldValue
import com.tencent.kuikly.compose.ui.unit.dp

/** Gregorian wall-clock selection; only the shared ISO model decides accepted values. */
internal object A2UIComposeDatePickerValues {
    enum class Mode { DATE, TIME, DATE_TIME }

    data class Selection(
        val year: Int = 2000,
        val month: Int = 1,
        val day: Int = 1,
        val hour: Int = 0,
        val minute: Int = 0,
        val timeSuffix: String = "",
    )

    data class Session(val mode: Mode, val initial: Selection, val min: String, val max: String) {
        fun confirm(selection: Selection): String? = A2UIDateTimeValues.pickerValue(
            format(selection, mode), mode != Mode.TIME, mode != Mode.DATE, min, max,
        )

        fun dayEnabled(selection: Selection): Boolean {
            val date = date(selection)
            if (A2UIDateTimeValues.parse(date) == null) return false
            if (mode == Mode.DATE) return confirm(selection) != null
            if (mode == Mode.TIME) return true
            val zone = Regex("(Z|[+-][0-9]{2}:[0-9]{2})$").find(selection.timeSuffix)?.value.orEmpty()
            return A2UIDateTimeValues.pickerValue("${date}T00:00$zone", true, true, "", max) != null &&
                A2UIDateTimeValues.pickerValue("${date}T23:59:59.999999999$zone", true, true, min, "") != null
        }

        fun monthEnabled(selection: Selection): Boolean = (1..daysInMonth(selection.year, selection.month)).any {
            dayEnabled(selection.copy(day = it))
        }
    }

    fun mode(enableDate: Boolean, enableTime: Boolean): Mode? = when {
        enableDate && enableTime -> Mode.DATE_TIME
        enableDate -> Mode.DATE
        enableTime -> Mode.TIME
        else -> null
    }

    /** No hidden clock: current accepted value, minimum, 2000-01-01/00:00, then maximum. */
    fun session(enableDate: Boolean, enableTime: Boolean, current: String, min: String, max: String): Session? {
        val mode = mode(enableDate, enableTime) ?: return null
        for (bound in listOf(min, max)) {
            if (bound.isNotEmpty() && A2UIDateTimeValues.normalize(bound, enableDate, enableTime) == null) return null
        }
        val fixed = format(Selection(), mode)
        val seed = listOf(current, min, fixed, max).firstNotNullOfOrNull {
            if (it.isEmpty()) null else A2UIDateTimeValues.pickerValue(it, enableDate, enableTime, min, max)
        } ?: return null
        val parsed = A2UIDateTimeValues.parse(seed) ?: return null
        val date = parsed.date
        val time = parsed.time
        return Session(mode, Selection(
            year = date?.substring(0, 4)?.toInt() ?: 2000,
            month = date?.substring(5, 7)?.toInt() ?: 1,
            day = date?.substring(8, 10)?.toInt() ?: 1,
            hour = time?.substring(0, 2)?.toInt() ?: 0,
            minute = time?.substring(3, 5)?.toInt() ?: 0,
            timeSuffix = time?.substring(5).orEmpty(),
        ), min, max)
    }

    fun isLeapYear(year: Int): Boolean = year in 1..9999 && year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    fun daysInMonth(year: Int, month: Int): Int = when {
        year !in 1..9999 || month !in 1..12 -> 0
        month == 2 -> if (isLeapYear(year)) 29 else 28
        month in listOf(4, 6, 9, 11) -> 30
        else -> 31
    }

    /** Six Monday-first rows, with null cells outside the displayed month. */
    fun monthCells(selection: Selection): List<Int?> {
        val first = A2UIDateTimeValues.parse(date(selection.copy(day = 1))) ?: return emptyList()
        val leading = (first.days % 7).toInt()
        val count = daysInMonth(selection.year, selection.month)
        return List(42) { (it - leading + 1).takeIf { day -> day in 1..count } }
    }

    fun shiftMonth(selection: Selection, amount: Int): Selection? {
        if (daysInMonth(selection.year, selection.month) == 0) return null
        val index = (selection.year - 1) * 12L + selection.month - 1 + amount.toLong()
        if (index !in 0L until 9999L * 12) return null
        val year = (index / 12).toInt() + 1
        val month = (index % 12).toInt() + 1
        return selection.copy(year = year, month = month, day = selection.day.coerceIn(1, daysInMonth(year, month)))
    }

    fun withYear(selection: Selection, year: Int): Selection? {
        if (year !in 1..9999 || selection.month !in 1..12) return null
        return selection.copy(year = year, day = selection.day.coerceIn(1, daysInMonth(year, selection.month)))
    }

    fun shiftHour(selection: Selection, amount: Int): Selection = selection.copy(hour = wrap(selection.hour, amount, 24))
    fun shiftMinute(selection: Selection, amount: Int): Selection = selection.copy(minute = wrap(selection.minute, amount, 60))
    fun withTimeSuffix(selection: Selection, suffix: String): Selection? =
        selection.copy(timeSuffix = suffix).takeIf {
            A2UIDateTimeValues.normalize(format(it, Mode.TIME), false, true) != null
        }
    fun hours(): List<Int> = (0..23).toList()
    fun minutes(page: Int): List<Int> = if (page in 0..4) (page * 12 until page * 12 + 12).toList() else emptyList()

    fun commit(value: String?, canInteract: () -> Boolean, write: (String) -> Boolean, dispatch: () -> Unit): Boolean {
        if (value == null || !canInteract() || !write(value)) return false
        dispatch()
        return true
    }

    fun confirm(value: String?, current: String, canInteract: () -> Boolean, write: (String) -> Boolean,
                close: () -> Unit, dispatch: () -> Unit): Boolean {
        if (value == null || !canInteract()) return false
        if (value == current) {
            close()
            return true
        }
        return commit(value, canInteract, write) { close(); dispatch() }
    }

    fun format(selection: Selection, mode: Mode): String {
        val time = "${two(selection.hour)}:${two(selection.minute)}${selection.timeSuffix}"
        return when (mode) {
            Mode.DATE -> date(selection)
            Mode.TIME -> time
            Mode.DATE_TIME -> "${date(selection)}T$time"
        }
    }

    fun two(value: Int): String = value.toString().padStart(2, '0')
    private fun date(selection: Selection): String = "${selection.year.toString().padStart(4, '0')}-${two(selection.month)}-${two(selection.day)}"
    private fun wrap(value: Int, amount: Int, size: Int): Int = (((value + amount.toLong()) % size + size) % size).toInt()
}

private val dateEditorKey = A2UIComposeStateKey<TextFieldValue>()
private val dateAttemptedKey = A2UIComposeStateKey<Boolean>()
private enum class DatePickerPage { DATE, TIME, YEAR, HOUR, MINUTE }

@Composable
internal fun ComposeDateTime(scope: A2UIComposeComponentScope, enabled: Boolean) {
    val props = scope.properties
    val current = props["value"] as? String ?: ""
    val date = props["enableDate"] == true
    val time = props["enableTime"] == true
    val min = props["min"] as? String ?: ""
    val max = props["max"] as? String ?: ""
    val inputs = listOf(current, date, time, min, max)
    val draft = scope.retainedEditor(dateEditorKey, inputs, current)
    val attempted = scope.retainedState(dateAttemptedKey, inputs) { false }
    val dialog = remember(scope.node.handle, inputs) { mutableStateOf<A2UIComposeDatePickerValues.Session?>(null) }
    val latestScope = rememberUpdatedState(scope)
    val writable = "value" in scope.node.writableTokens
    val editable = enabled && (date || time) && writable
    val accepted = A2UIDateTimeValues.pickerValue(draft.value.text, date, time, min, max)
    val canInteract = { editable && latestScope.value.interactionEnabled() &&
        scope.propertiesCurrent(listOf("value", "enableDate", "enableTime", "min", "max")) }
    Column(scope.modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        (props["label"] as? String)?.let { FieldLabel(it, scope) }
        TextField(
            value = draft.value,
            onValueChange = { if (canInteract()) { draft.value = it; attempted.value = false } },
            modifier = controlSizeModifier("DateTimeInput", props).fillMaxWidth(), colors = fieldColors(scope),
            enabled = enabled && (date || time), readOnly = !writable,
            isError = !scope.node.validation.valid || attempted.value && accepted == null,
            placeholder = { Text(when { date && time -> "YYYY-MM-DDTHH:mm"; date -> "YYYY-MM-DD"; time -> "HH:mm"; else -> "Date and time selection disabled" }) },
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val buttons: @Composable () -> Unit = {
            Button(onClick = {
                if (canInteract()) {
                    val raw = draft.value.text.takeIf {
                        A2UIDateTimeValues.pickerValue(it, date, time, min, max) != null && it.isNotEmpty()
                    } ?: current
                    dialog.value = A2UIComposeDatePickerValues.session(date, time, raw, min, max)
                    if (dialog.value == null) attempted.value = true
                }
            }, enabled = editable) { Text(when { date && time -> "Choose date and time"; date -> "Choose date"; else -> "Choose time" }) }
            Button(onClick = {
                if (canInteract()) {
                    attempted.value = true
                    val value = A2UIDateTimeValues.pickerValue(draft.value.text, date, time, min, max)
                    A2UIComposeDatePickerValues.commit(value, canInteract,
                        write = { latestScope.value.writeProperty("value", it) != null },
                        dispatch = {
                            draft.value = TextFieldValue(value.orEmpty())
                            latestScope.value.dispatchAction()
                        })
                }
            }, enabled = editable) { Text("Apply") }
            }
            if (constraints.hasBoundedWidth && maxWidth < 320.dp) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { buttons() }
            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        }
        if (attempted.value && accepted == null) Text("Invalid or out-of-range ISO date/time", color = color("function_red", scope.theme))
        scope.node.validation.messages.forEach { Text(it, color = color("function_red", scope.theme)) }
    }
    val session = dialog.value
    if (session != null && editable) DateTimeDialog(scope, session, canInteract, onCancel = { dialog.value = null }, onConfirm = { selection ->
        if (canInteract()) {
            val value = session.confirm(selection)
            A2UIComposeDatePickerValues.confirm(value, current, canInteract,
                write = { latestScope.value.writeProperty("value", it) != null },
                close = {
                    draft.value = TextFieldValue(value.orEmpty())
                    attempted.value = false
                    dialog.value = null
                }, dispatch = { latestScope.value.dispatchAction() })
        }
    })
    SideEffect { if (!editable) dialog.value = null }
}

@Composable
private fun DateTimeDialog(
    scope: A2UIComposeComponentScope,
    session: A2UIComposeDatePickerValues.Session,
    canInteract: () -> Boolean,
    onCancel: () -> Unit,
    onConfirm: (A2UIComposeDatePickerValues.Selection) -> Unit,
) {
    val selection = remember(session) { mutableStateOf(session.initial) }
    val initialPage = if (session.mode == A2UIComposeDatePickerValues.Mode.TIME) DatePickerPage.TIME else DatePickerPage.DATE
    val page = remember(session) { mutableStateOf(initialPage) }
    val yearDraft = remember(session) { mutableStateOf(session.initial.year.toString()) }
    val minutePage = remember(session) { mutableStateOf(session.initial.minute / 12) }
    val suffixDraft = remember(session) { mutableStateOf(session.initial.timeSuffix) }
    val suffixSelection = A2UIComposeDatePickerValues.withTimeSuffix(selection.value, suffixDraft.value)
    A2UIComposeDialog(onDismissRequest = onCancel) {
        CompositionLocalProvider(LocalA2UITheme provides scope.theme) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val viewport = if (constraints.hasBoundedHeight) maxHeight.coerceAtMost(560.dp) else 560.dp
                LazyColumn(Modifier.fillMaxWidth().height(viewport), userScrollEnabled = canInteract()) {
                    item(key = "date-picker-content") {
            Column(Modifier.fillMaxWidth().background(color("input_bg", scope.theme)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(scope.properties["label"] as? String ?: when (session.mode) {
                    A2UIComposeDatePickerValues.Mode.DATE -> "Choose date"
                    A2UIComposeDatePickerValues.Mode.TIME -> "Choose time"
                    A2UIComposeDatePickerValues.Mode.DATE_TIME -> "Choose date and time"
                })
                Text(A2UIComposeDatePickerValues.format(selection.value, session.mode))
                if (session.min.isNotEmpty()) Text("Minimum: ${session.min}")
                if (session.max.isNotEmpty()) Text("Maximum: ${session.max}")
                if (session.mode == A2UIComposeDatePickerValues.Mode.DATE_TIME) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { if (canInteract()) page.value = DatePickerPage.DATE }) { Text("Date") }
                    Button(onClick = { if (canInteract()) page.value = DatePickerPage.TIME }) { Text("Time") }
                }
                when (page.value) {
                    DatePickerPage.DATE -> DateCalendar(scope, session, selection.value, canInteract,
                        onSelect = { selection.value = it }, onYear = { yearDraft.value = selection.value.year.toString(); page.value = DatePickerPage.YEAR })
                    DatePickerPage.TIME -> {
                        Text("Hour and minute; each field wraps independently")
                        Text("Precision and zone suffix: :ss.fractionZ or :ss.fraction±HH:mm; empty keeps minute precision")
                        TextField(value = suffixDraft.value, onValueChange = {
                            if (canInteract() && it.length <= 64) {
                                suffixDraft.value = it
                                A2UIComposeDatePickerValues.withTimeSuffix(selection.value, it)?.let { next -> selection.value = next }
                            }
                        }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors(scope),
                            isError = suffixSelection == null)
                        if (suffixSelection == null) Text("Invalid seconds, fraction or zone suffix", color = color("function_red", scope.theme))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { if (canInteract()) selection.value = A2UIComposeDatePickerValues.shiftHour(selection.value, -1) }) { Text("H−") }
                            Button(onClick = { if (canInteract()) page.value = DatePickerPage.HOUR }) { Text("Hour ${A2UIComposeDatePickerValues.two(selection.value.hour)}") }
                            Button(onClick = { if (canInteract()) selection.value = A2UIComposeDatePickerValues.shiftHour(selection.value, 1) }) { Text("H+") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { if (canInteract()) selection.value = A2UIComposeDatePickerValues.shiftMinute(selection.value, -1) }) { Text("M−") }
                            Button(onClick = { if (canInteract()) { minutePage.value = selection.value.minute / 12; page.value = DatePickerPage.MINUTE } }) { Text("Minute ${A2UIComposeDatePickerValues.two(selection.value.minute)}") }
                            Button(onClick = { if (canInteract()) selection.value = A2UIComposeDatePickerValues.shiftMinute(selection.value, 1) }) { Text("M+") }
                        }
                    }
                    DatePickerPage.YEAR -> {
                        Text("Gregorian year (1–9999)")
                        TextField(value = yearDraft.value, onValueChange = {
                            if (canInteract() && it.length <= 4 && it.all { char -> char in '0'..'9' }) yearDraft.value = it
                        }, modifier = Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors(scope))
                        val candidate = yearDraft.value.toIntOrNull()?.let { A2UIComposeDatePickerValues.withYear(selection.value, it) }
                        Button(onClick = { if (canInteract() && candidate != null) { selection.value = candidate; page.value = DatePickerPage.DATE } },
                            enabled = candidate != null && session.monthEnabled(candidate)) { Text("Set year") }
                    }
                    DatePickerPage.HOUR -> {
                        Text("Select hour (00–23)")
                        NumberChoices(scope, A2UIComposeDatePickerValues.hours(), selection.value.hour) {
                            if (canInteract()) { selection.value = selection.value.copy(hour = it); page.value = DatePickerPage.TIME }
                        }
                    }
                    DatePickerPage.MINUTE -> {
                        Text("Select minute (00–59)")
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Button(onClick = { if (canInteract()) minutePage.value = (minutePage.value + 4) % 5 }) { Text("Previous") }
                            Text("${A2UIComposeDatePickerValues.two(minutePage.value * 12)}–${A2UIComposeDatePickerValues.two(minutePage.value * 12 + 11)}")
                            Button(onClick = { if (canInteract()) minutePage.value = (minutePage.value + 1) % 5 }) { Text("Next") }
                        }
                        NumberChoices(scope, A2UIComposeDatePickerValues.minutes(minutePage.value), selection.value.minute) {
                            if (canInteract()) { selection.value = selection.value.copy(minute = it); page.value = DatePickerPage.TIME }
                        }
                    }
                }
                if (page.value in listOf(DatePickerPage.YEAR, DatePickerPage.HOUR, DatePickerPage.MINUTE)) Button(onClick = {
                    if (canInteract()) page.value = if (page.value == DatePickerPage.YEAR) DatePickerPage.DATE else DatePickerPage.TIME
                }) { Text("Back") }
                val accepted = if (session.mode == A2UIComposeDatePickerValues.Mode.DATE) session.confirm(selection.value)
                    else suffixSelection?.let(session::confirm)
                if (accepted == null) Text("Selection is outside the allowed range", color = color("function_red", scope.theme))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onCancel) { Text("Cancel") }
                    Button(onClick = { if (canInteract() && accepted != null) onConfirm(selection.value) }, enabled = accepted != null) { Text("Confirm") }
                }
            }
                    }
                }
            }
        }
    }
}

@Composable
private fun DateCalendar(
    scope: A2UIComposeComponentScope,
    session: A2UIComposeDatePickerValues.Session,
    selected: A2UIComposeDatePickerValues.Selection,
    canInteract: () -> Boolean,
    onSelect: (A2UIComposeDatePickerValues.Selection) -> Unit,
    onYear: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val previous = A2UIComposeDatePickerValues.shiftMonth(selected, -1)
        val next = A2UIComposeDatePickerValues.shiftMonth(selected, 1)
        Button(onClick = { if (canInteract() && previous != null) onSelect(previous) }, modifier = Modifier.weight(1f),
            enabled = previous != null && session.monthEnabled(previous), contentPadding = PaddingValues(0.dp)) { Text("Previous") }
        Button(onClick = { if (canInteract()) onYear() }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
            Text("${selected.year}-${A2UIComposeDatePickerValues.two(selected.month)}")
        }
        Button(onClick = { if (canInteract() && next != null) onSelect(next) }, modifier = Modifier.weight(1f),
            enabled = next != null && session.monthEnabled(next), contentPadding = PaddingValues(0.dp)) { Text("Next") }
    }
    Row(Modifier.fillMaxWidth()) { listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { Text(it, Modifier.weight(1f)) } }
    A2UIComposeDatePickerValues.monthCells(selected).chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            week.forEach { day ->
                val candidate = day?.let { selected.copy(day = it) }
                Button(onClick = { if (canInteract() && candidate != null && session.dayEnabled(candidate)) onSelect(candidate) },
                    modifier = Modifier.weight(1f), enabled = candidate != null && session.dayEnabled(candidate), contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = color(if (day == selected.day) "button_primary" else "input_bg", scope.theme),
                        contentColor = color(if (day == selected.day) "button_primary_title" else "text_primary", scope.theme),
                    )) { Text(day?.toString() ?: "") }
            }
        }
    }
}

@Composable
private fun NumberChoices(scope: A2UIComposeComponentScope, values: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    values.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth()) {
            row.forEach { value ->
                Button(onClick = { onSelect(value) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = color(if (value == selected) "button_primary" else "input_bg", scope.theme),
                        contentColor = color(if (value == selected) "button_primary_title" else "text_primary", scope.theme),
                    )) { Text(A2UIComposeDatePickerValues.two(value)) }
            }
        }
    }
}
