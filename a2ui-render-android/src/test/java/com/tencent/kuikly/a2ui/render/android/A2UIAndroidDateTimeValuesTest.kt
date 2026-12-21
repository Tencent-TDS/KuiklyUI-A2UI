package com.tencent.kuikly.a2ui.render.android

import com.tencent.kuikly.a2ui.render.android.A2UIAndroidDateTimeValues.Action
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidDateTimeValues.Selection
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidDateTimeValues.Session
import java.util.TimeZone
import org.junit.Test

/** Pure JVM regressions; no Android runtime is needed. */
class A2UIAndroidDateTimeValuesTest {

    private fun session(value: String, date: Boolean = false, time: Boolean = true, min: String = "", max: String = "") =
        Session.create(date, time, value, min, max)

    private fun equal(expected: Any?, actual: Any?) {
        check(expected == actual) { "Expected <$expected>, actual <$actual>" }
    }

    private fun rejected(block: () -> Unit) {
        check(runCatching(block).exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun timeOnlyInitializesWithoutDateSeparator() {
        val picker = session("09:07:41")
        equal(9, picker.initial.hour)
        equal(7, picker.initial.minute)
        equal("09:07:41", picker.result(Action.CONFIRM))
    }

    @Test
    fun emitsOnlyTheSelectedMode() {
        equal("2026-12-21", session("2026-12-21", true, false).result(Action.CONFIRM))
        equal("09:07:41", session("09:07:41").result(Action.CONFIRM))
        equal("2026-12-21T09:07:41", session("2026-12-21T09:07:41", true, true).result(Action.CONFIRM))
    }

    @Test
    fun preservesUneditedSecondFractionAndOffset() {
        for (suffix in listOf(":41.125+08:00", ":41-05:30", ":41Z", ":41.001", "+08:00", "-00:00")) {
            val picker = session("09:07$suffix")
            equal("09:07$suffix", picker.result(Action.CONFIRM))
            equal("10:08$suffix", picker.result(Action.CONFIRM, picker.initial.copy(hour = 10, minute = 8)))
            val full = session("2026-12-21T09:07$suffix", true, true)
            equal("2026-12-22T09:07$suffix", full.result(Action.CONFIRM, full.initial.copy(day = 22)))
        }
    }

    @Test
    fun doesNotInventSecondsOrUtc() {
        equal("09:07", session("09:07").result(Action.CONFIRM))
        equal("2026-12-21T09:07", session("2026-12-21T09:07", true, true).result(Action.CONFIRM))
        equal("00:00", session("").result(Action.CONFIRM))
    }

    @Test
    fun projectsLegacyFullValues() {
        val full = "2026-12-21T09:07:41.125-05:30"
        equal("2026-12-21", session(full, true, false).result(Action.CONFIRM))
        equal("09:07:41.125-05:30", session(full).result(Action.CONFIRM))
        equal("09:07:41.125-05:30", session(full, min = full, max = full).result(Action.CONFIRM))
    }

    @Test
    fun clearAndCancelAreDifferent() {
        for ((date, time, value, min, max) in listOf(
            listOf("true", "false", "2026-12-21", "2026-12-21", "2026-12-22"),
            listOf("false", "true", "09:07:41", "09:00", "10:00"),
            listOf("true", "true", "2026-12-21T09:07:41", "2026-12-21T09:00", "2026-12-21T10:00")
        )) {
            val picker = session(value, date.toBoolean(), time.toBoolean(), min, max)
            equal("", picker.result(Action.CLEAR))
            equal(null, picker.result(Action.CANCEL))
            equal(value, picker.result(Action.CONFIRM))
        }
    }

    @Test
    fun validatesDateAndTimeBoundsInclusively() {
        val date = session("2026-12-21", true, false, "2026-12-21", "2026-12-21")
        equal("2026-12-21", date.result(Action.CONFIRM))
        equal(null, date.result(Action.CONFIRM, date.initial.copy(day = 20)))
        equal(null, date.result(Action.CONFIRM, date.initial.copy(day = 22)))
        val time = session("09:07:41.125", min = "09:07:41.125", max = "09:07:41.125")
        equal("09:07:41.125", time.result(Action.CONFIRM))
        equal(null, time.result(Action.CONFIRM, time.initial.copy(minute = 6)))
        equal(null, time.result(Action.CONFIRM, time.initial.copy(minute = 8)))
        equal(null, session("09:07:40", min = "09:07:41").result(Action.CONFIRM))
        equal(null, session("09:07:41.126", max = "09:07:41.125").result(Action.CONFIRM))
    }

    @Test
    fun comparesZonedDateTimeInstants() {
        val value = "2026-12-21T09:07:41+08:00"
        val bound = "2026-12-21T01:07:41Z"
        equal(value, session(value, true, true, bound, bound).result(Action.CONFIRM))
        equal(null, session(value, true, true, "2026-12-21T01:07:42Z").result(Action.CONFIRM))
        val crossingMidnight = "2026-12-21T00:30:15+02:00"
        val utc = "2026-12-20T22:30:15Z"
        equal(crossingMidnight, session(crossingMidnight, true, true, utc, utc).result(Action.CONFIRM))
        equal("09:07:41+08:00", session("09:07:41+08:00", min = "01:07:41Z", max = "01:07:41Z").result(Action.CONFIRM))
    }

    @Test
    fun comparesUnzonedBoundsByWallClock() {
        val value = "2026-12-21T09:07:41-05:30"
        equal(value, session(value, true, true, "2026-12-21T09:07:40", "2026-12-21T09:07:42").result(Action.CONFIRM))
    }

    @Test
    fun comparesFractionsWithoutFloatingPointLoss() {
        equal(null, session("09:07:41.12345678901234567891", max = "09:07:41.12345678901234567890").result(Action.CONFIRM))
        equal(null, session("9999-12-31T09:07:41.000000001", true, true,
            "9999-12-31T09:07:41.000000002").result(Action.CONFIRM))
        val value = "09:07:41.12345678901234567890"
        equal(value, session(value, min = value, max = value).result(Action.CONFIRM))
    }

    @Test
    fun rejectsInvalidOrReversedBounds() {
        for (invalid in listOf("invalid", "   ", "09:60", "2026-02-30", "2026-12-21")) {
            rejected { session("09:07", min = invalid) }
            rejected { session("09:07", max = invalid) }
        }
        rejected { session("09:07", min = "10:00", max = "09:00") }
        rejected { session("2026-12-21", true, false, "2026-12-22", "2026-12-20") }
        rejected { session("2026-12-21T09:07", true, true, "2026-12-21", "") }
    }

    @Test
    fun rejectsInvalidCalendarAndClockValues() {
        for (invalid in listOf("24:00", "09:60", "09:00:60", "09:00-24:00", "09:00+08:60", "09:00junk")) {
            rejected { session(invalid) }
        }
        for (invalid in listOf("1900-02-29", "2025-02-29", "2026-04-31", "0000-01-01", "2026-00-01")) {
            rejected { session(invalid, true, false) }
        }
        equal("2000-02-29", session("2000-02-29", true, false).result(Action.CONFIRM))
        val picker = session("09:07")
        equal(null, picker.result(Action.CONFIRM, picker.initial.copy(hour = 24)))
    }

    @Test
    fun translatesUiDateBoundsToRetainedOffset() {
        val picker = session("2026-12-21T00:30:15+02:00", true, true,
            "2026-12-20T22:30:15Z", "2026-12-20T22:30:15Z")
        equal(Selection(2026, 12, 21, 0, 0), picker.dateLimit(true))
        equal(Selection(2026, 12, 21, 0, 0), picker.dateLimit(false))
        val previous = session("2026-12-20T23:30:15-02:00", true, true, "2026-12-21T01:30:15Z")
        equal(Selection(2026, 12, 20, 0, 0), previous.dateLimit(true))
        equal(Selection(2026, 12, 21, 0, 0), session("2026-12-21", true, false,
            "2026-12-21", "2026-12-21").dateLimit(true))
    }

    @Test
    fun doesNotUseDeviceTimezoneForResults() {
        val original = TimeZone.getDefault()
        try {
            for (zone in listOf("UTC", "Asia/Shanghai", "America/New_York")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                equal("2026-12-21T09:07:41", session("2026-12-21T09:07:41", true, true).result(Action.CONFIRM))
                equal("09:07:41.125-05:30", session("09:07:41.125-05:30").result(Action.CONFIRM))
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun rejectsDisabledMode() {
        rejected { session("", false, false) }
    }
}
