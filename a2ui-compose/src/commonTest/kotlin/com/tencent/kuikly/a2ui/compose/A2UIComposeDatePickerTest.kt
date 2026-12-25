package com.tencent.kuikly.a2ui.compose

import com.tencent.kuikly.a2ui.components.A2UIDateTimeValues
import com.tencent.kuikly.a2ui.compose.A2UIComposeDatePickerValues.Mode
import com.tencent.kuikly.a2ui.compose.A2UIComposeDatePickerValues.Selection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class A2UIComposeDatePickerTest {
    private fun session(date: Boolean = true, time: Boolean = false, current: String = "", min: String = "", max: String = "") =
        assertNotNull(A2UIComposeDatePickerValues.session(date, time, current, min, max))

    @Test fun threeModesAndDisabledModeAreExplicit() {
        assertEquals(Mode.DATE, A2UIComposeDatePickerValues.mode(true, false))
        assertEquals(Mode.TIME, A2UIComposeDatePickerValues.mode(false, true))
        assertEquals(Mode.DATE_TIME, A2UIComposeDatePickerValues.mode(true, true))
        assertNull(A2UIComposeDatePickerValues.mode(false, false))
        assertNull(A2UIComposeDatePickerValues.session(false, false, "", "", ""))
    }

    @Test fun emptyValuesHaveDeterministicClockFreeSeeds() {
        val date = session()
        val time = session(false, true)
        val both = session(true, true)
        assertEquals("2000-01-01", date.confirm(date.initial))
        assertEquals("00:00", time.confirm(time.initial))
        assertEquals("2000-01-01T00:00", both.confirm(both.initial))
        assertEquals(date, session())
    }

    @Test fun emptyValuesPreferMinimumIncludingItsPrecisionAndZone() {
        val date = session(min = "2050-06-17")
        assertEquals("2050-06-17", date.confirm(date.initial))
        val time = session(false, true, min = "09:07:41.125+08:00")
        assertEquals("09:07:41.125+08:00", time.confirm(time.initial))
        val both = session(true, true, min = "2026-12-21T09:07:41.125Z")
        assertEquals("2026-12-21T09:07:41.125Z", both.confirm(both.initial))
    }

    @Test fun maximumSeedsValuesWhenFixedSeedIsTooLate() {
        val date = session(max = "1990-02-02")
        assertEquals("1990-02-02", date.confirm(date.initial))
        val time = session(false, true, max = "00:00:00Z")
        assertEquals("00:00", time.confirm(time.initial))
        val both = session(true, true, max = "1990-02-02T12:34:56-05:30")
        assertEquals("1990-02-02T12:34:56-05:30", both.confirm(both.initial))
    }

    @Test fun acceptedCurrentValueWinsOverMinimum() {
        val picker = session(current = "2026-12-21", min = "2026-01-01")
        assertEquals("2026-12-21", picker.confirm(picker.initial))
    }

    @Test fun malformedOrOutOfRangeCurrentFallsBackToAnAcceptedSeed() {
        for (current in listOf("invalid", "2026-02-30", "2026-01-01")) {
            val picker = session(current = current, min = "2026-06-01", max = "2026-06-30")
            assertEquals("2026-06-01", picker.confirm(picker.initial))
        }
    }

    @Test fun modeProjectionUsesSharedNormalization() {
        val raw = "2026-12-21T09:07:41.125+08:00"
        for ((date, time) in listOf(true to false, false to true, true to true)) {
            val picker = session(date, time, raw)
            assertEquals(A2UIDateTimeValues.normalize(raw, date, time), picker.confirm(picker.initial))
        }
    }

    @Test fun malformedAndReversedBoundsCannotCreateASession() {
        assertNull(A2UIComposeDatePickerValues.session(true, false, "", "invalid", ""))
        assertNull(A2UIComposeDatePickerValues.session(false, true, "", "", "24:00"))
        assertNull(A2UIComposeDatePickerValues.session(true, false, "", "2026-06-30", "2026-06-01"))
        assertNull(A2UIComposeDatePickerValues.session(false, true, "", "10:00", "09:00"))
        assertNull(A2UIComposeDatePickerValues.session(true, true, "", "2026-01-02T00:00Z", "2026-01-01T00:00Z"))
    }

    @Test fun gregorianCenturyAndFourHundredYearRulesAreRespected() {
        assertTrue(A2UIComposeDatePickerValues.isLeapYear(2000))
        assertTrue(A2UIComposeDatePickerValues.isLeapYear(2024))
        assertFalse(A2UIComposeDatePickerValues.isLeapYear(1900))
        assertFalse(A2UIComposeDatePickerValues.isLeapYear(2100))
        assertEquals(29, A2UIComposeDatePickerValues.daysInMonth(2000, 2))
        assertEquals(28, A2UIComposeDatePickerValues.daysInMonth(1900, 2))
        assertEquals(30, A2UIComposeDatePickerValues.daysInMonth(2026, 4))
        assertEquals(31, A2UIComposeDatePickerValues.daysInMonth(2026, 12))
        assertEquals(0, A2UIComposeDatePickerValues.daysInMonth(0, 2))
        assertEquals(0, A2UIComposeDatePickerValues.daysInMonth(10000, 2))
        assertEquals(0, A2UIComposeDatePickerValues.daysInMonth(2026, 13))
    }

    @Test fun calendarCellsAreMondayFirstAndIncludeOnlyRealDays() {
        val january = A2UIComposeDatePickerValues.monthCells(Selection(2024, 1, 1))
        assertEquals(42, january.size)
        assertEquals(1, january.first())
        assertEquals((1..31).toList(), january.filterNotNull())
        val february = A2UIComposeDatePickerValues.monthCells(Selection(2024, 2, 29))
        assertEquals(listOf(null, null, null, 1, 2, 3, 4), february.take(7))
        assertEquals((1..29).toList(), february.filterNotNull())
        val september = A2UIComposeDatePickerValues.monthCells(Selection(2024, 9, 1))
        assertEquals(6, september.indexOf(1))
        assertTrue(A2UIComposeDatePickerValues.monthCells(Selection(10000, 1, 1)).isEmpty())
    }

    @Test fun monthNavigationClampsDaysAndCrossesYears() {
        val leap = assertNotNull(A2UIComposeDatePickerValues.shiftMonth(Selection(2024, 1, 31), 1))
        assertEquals(Selection(2024, 2, 29), leap)
        assertEquals(Selection(2023, 2, 28), A2UIComposeDatePickerValues.shiftMonth(Selection(2023, 1, 31), 1))
        assertEquals(Selection(2027, 1, 31), A2UIComposeDatePickerValues.shiftMonth(Selection(2026, 12, 31), 1))
        assertEquals(Selection(2025, 12, 1), A2UIComposeDatePickerValues.shiftMonth(Selection(2026, 1, 1), -1))
        assertEquals(Selection(2027, 1, 31), A2UIComposeDatePickerValues.shiftMonth(Selection(2026, 1, 31), 12))
    }

    @Test fun yearJumpsAreBoundedWithoutHugeOptionLists() {
        val leap = Selection(2024, 2, 29)
        assertEquals(Selection(2023, 2, 28), A2UIComposeDatePickerValues.withYear(leap, 2023))
        assertEquals(Selection(9999, 2, 28), A2UIComposeDatePickerValues.withYear(leap, 9999))
        assertNull(A2UIComposeDatePickerValues.withYear(leap, 0))
        assertNull(A2UIComposeDatePickerValues.withYear(leap, 10000))
        assertNull(A2UIComposeDatePickerValues.shiftMonth(Selection(1, 1, 1), -1))
        assertNull(A2UIComposeDatePickerValues.shiftMonth(Selection(9999, 12, 31), 1))
        assertNull(A2UIComposeDatePickerValues.shiftMonth(leap, Int.MAX_VALUE))
        assertNull(A2UIComposeDatePickerValues.shiftMonth(leap, Int.MIN_VALUE))
    }

    @Test fun hoursAndMinutesWrapIndependentlyAndPreserveSuffix() {
        val value = Selection(2026, 12, 21, 23, 59, ":41.125+08:00")
        assertEquals(value.copy(hour = 0), A2UIComposeDatePickerValues.shiftHour(value, 1))
        assertEquals(value.copy(minute = 0), A2UIComposeDatePickerValues.shiftMinute(value, 1))
        assertEquals(value.copy(hour = 23), A2UIComposeDatePickerValues.shiftHour(value.copy(hour = 0), -1))
        assertEquals(value.copy(minute = 59), A2UIComposeDatePickerValues.shiftMinute(value.copy(minute = 0), -1))
        assertEquals(value, A2UIComposeDatePickerValues.shiftHour(value, 24))
        assertEquals(value, A2UIComposeDatePickerValues.shiftMinute(value, 60))
        assertTrue(A2UIComposeDatePickerValues.shiftHour(value, Int.MAX_VALUE).hour in 0..23)
        assertTrue(A2UIComposeDatePickerValues.shiftMinute(value, Int.MIN_VALUE).minute in 0..59)
    }

    @Test fun everyHourAndMinuteHasASmallSelectionPage() {
        assertEquals((0..23).toList(), A2UIComposeDatePickerValues.hours())
        val pages = (0..4).map(A2UIComposeDatePickerValues::minutes)
        assertTrue(pages.all { it.size == 12 })
        assertEquals((0..59).toList(), pages.flatten())
        assertTrue(A2UIComposeDatePickerValues.minutes(-1).isEmpty())
        assertTrue(A2UIComposeDatePickerValues.minutes(5).isEmpty())
    }

    @Test fun invalidGregorianDatesAndClockFieldsCannotConfirm() {
        val date = session()
        for (value in listOf(Selection(1900, 2, 29), Selection(2026, 2, 30), Selection(2026, 4, 31),
            Selection(0, 1, 1), Selection(10000, 1, 1), Selection(2026, 13, 1), Selection(2026, 1, 0))) {
            assertNull(date.confirm(value), value.toString())
        }
        val time = session(false, true)
        for (value in listOf(Selection(hour = 24), Selection(hour = -1), Selection(minute = 60), Selection(minute = -1),
            Selection(timeSuffix = ":60"), Selection(timeSuffix = "+24:00"))) {
            assertNull(time.confirm(value), value.toString())
        }
    }

    @Test fun boundsAreInclusiveAndDisableUnavailableCalendarDaysAndMonths() {
        val picker = session(min = "2026-12-21", max = "2026-12-22")
        assertEquals("2026-12-21", picker.confirm(picker.initial))
        assertEquals("2026-12-22", picker.confirm(picker.initial.copy(day = 22)))
        assertNull(picker.confirm(picker.initial.copy(day = 20)))
        assertFalse(picker.dayEnabled(picker.initial.copy(day = 20)))
        assertTrue(picker.dayEnabled(picker.initial.copy(day = 21)))
        assertFalse(picker.dayEnabled(picker.initial.copy(day = 23)))
        assertTrue(picker.monthEnabled(picker.initial))
        assertFalse(picker.monthEnabled(picker.initial.copy(month = 11)))
    }

    @Test fun boundaryDayRemainsSelectableEvenWhenCurrentTimeNeedsChanging() {
        val picker = session(true, true, current = "2026-12-21T18:00", min = "2026-12-21T17:00", max = "2026-12-22T09:00")
        val next = picker.initial.copy(day = 22)
        assertTrue(picker.dayEnabled(next))
        assertNull(picker.confirm(next))
        assertEquals("2026-12-22T09:00", picker.confirm(next.copy(hour = 9)))
        assertFalse(picker.dayEnabled(next.copy(day = 23)))
        assertFalse(picker.dayEnabled(next.copy(day = 20)))
    }

    @Test fun zonedBoundsCompareInstantsAndPreserveOriginalOffsetAndPrecision() {
        val raw = "2026-12-21T09:07:41.125+08:00"
        val bound = "2026-12-21T01:07:41.125Z"
        val picker = session(true, true, raw, bound, bound)
        assertEquals(raw, picker.confirm(picker.initial))
        assertNull(picker.confirm(picker.initial.copy(minute = 8)))
        assertTrue(picker.dayEnabled(picker.initial))
        val midnight = session(true, true, "2026-12-21T00:30:15+02:00", "2026-12-20T22:30:15Z", "2026-12-20T22:30:15Z")
        assertTrue(midnight.dayEnabled(midnight.initial))
        assertFalse(midnight.dayEnabled(midnight.initial.copy(day = 20)))
    }

    @Test fun unzonedBoundsUseWallClockAndSecondsRemainUnchanged() {
        val picker = session(false, true, "09:07:41.125+08:00", "09:07:41", "09:08:42")
        assertEquals("09:08:41.125+08:00", picker.confirm(picker.initial.copy(minute = 8)))
        assertNull(picker.confirm(picker.initial.copy(minute = 9)))
    }

    @Test fun selectionChangesAreDraftsAndDoNotMutateSessionInitial() {
        val picker = session(current = "2026-12-21")
        val initial = picker.initial
        val draft = initial.copy(day = 22)
        assertEquals("2026-12-22", picker.confirm(draft))
        assertEquals(initial, picker.initial)
        assertEquals("2026-12-21", picker.confirm(picker.initial))
    }

    @Test fun invalidDisabledAndRejectedWritesNeverDispatch() {
        var writes = 0
        var dispatches = 0
        val write: (String) -> Boolean = { writes++; false }
        val dispatch = { dispatches++; Unit }
        assertFalse(A2UIComposeDatePickerValues.commit(null, { true }, write, dispatch))
        assertFalse(A2UIComposeDatePickerValues.commit("2026-12-21", { false }, write, dispatch))
        assertEquals(0, writes)
        assertFalse(A2UIComposeDatePickerValues.commit("2026-12-21", { true }, write, dispatch))
        assertEquals(1, writes)
        assertEquals(0, dispatches)
    }

    @Test fun unchangedConfirmationClosesWithoutWritingOrDispatching() {
        val events = mutableListOf<String>()
        assertTrue(A2UIComposeDatePickerValues.confirm("2026-12-24", "2026-12-24", { true },
            { events.add("write"); false }, { events.add("close") }, { events.add("dispatch") }))
        assertEquals(listOf("close"), events)
        events.clear()
        assertFalse(A2UIComposeDatePickerValues.confirm("2026-12-24", "2026-12-24", { false },
            { events.add("write"); true }, { events.add("close") }, { events.add("dispatch") }))
        assertTrue(events.isEmpty())
        assertFalse(A2UIComposeDatePickerValues.confirm(null, "2026-12-24", { true },
            { true }, { events.add("close") }, { events.add("dispatch") }))
        assertTrue(events.isEmpty())
    }

    @Test fun changedConfirmationClosesOnlyAfterSuccessfulWrite() {
        val events = mutableListOf<String>()
        assertFalse(A2UIComposeDatePickerValues.confirm("2026-12-25", "2026-12-24", { true },
            { events.add("rejected"); false }, { events.add("close") }, { events.add("dispatch") }))
        assertEquals(listOf("rejected"), events)
        events.clear()
        assertTrue(A2UIComposeDatePickerValues.confirm("2026-12-25", "2026-12-24", { true },
            { events.add("write"); true }, { events.add("close") }, { events.add("dispatch") }))
        assertEquals(listOf("write", "close", "dispatch"), events)
    }

    @Test fun successfulConfirmationWritesBeforeDispatchAndClearIsExplicit() {
        val events = mutableListOf<String>()
        assertTrue(A2UIComposeDatePickerValues.commit("2026-12-21", { true }, { events.add("write:$it"); true }, { events.add("dispatch") }))
        assertEquals(listOf("write:2026-12-21", "dispatch"), events)
        events.clear()
        assertTrue(A2UIComposeDatePickerValues.commit("", { true }, { events.add("write:$it"); true }, { events.add("dispatch") }))
        assertEquals(listOf("write:", "dispatch"), events)
    }

    @Test fun fourDigitGregorianYearEndpointsRemainSelectable() {
        val picker = session()
        assertEquals("0001-01-01", picker.confirm(Selection(1, 1, 1)))
        assertEquals("9999-12-31", picker.confirm(Selection(9999, 12, 31)))
        assertEquals(0, A2UIComposeDatePickerValues.monthCells(Selection(1, 1, 1)).indexOf(1))
        val bounded = session(min = "9999-12-31", max = "9999-12-31")
        assertTrue(bounded.dayEnabled(bounded.initial))
        assertFalse(bounded.dayEnabled(bounded.initial.copy(day = 30)))
    }

    @Test fun narrowSecondPrecisionRangesRequireIsoTextEditingRatherThanSuffixLoss() {
        val picker = session(false, true, "09:00:59", "09:00:59", "09:01:01")
        val nextMinute = A2UIComposeDatePickerValues.shiftMinute(picker.initial, 1)
        assertEquals("09:01:59", A2UIComposeDatePickerValues.format(nextMinute, Mode.TIME))
        assertNull(picker.confirm(nextMinute))
        assertEquals("09:01:01", A2UIDateTimeValues.pickerValue("09:01:01", false, true, picker.min, picker.max))
        assertEquals(":59", picker.initial.timeSuffix)
    }

    @Test fun changingSelectionKeepsTheSharedModelAsTheOnlyAcceptanceRule() {
        val raw = "2024-02-29T09:07:41.125+08:00"
        for ((date, time) in listOf(true to false, false to true, true to true)) {
            val picker = session(date, time, raw)
            for (minute in listOf(0, 7, 59, 60)) {
                val selected = picker.initial.copy(minute = minute)
                val formatted = A2UIComposeDatePickerValues.format(selected, picker.mode)
                assertEquals(A2UIDateTimeValues.pickerValue(formatted, date, time, "", ""), picker.confirm(selected))
            }
        }
    }
}
