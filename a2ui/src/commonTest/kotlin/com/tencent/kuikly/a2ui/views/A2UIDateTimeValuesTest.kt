package com.tencent.kuikly.a2ui.views

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class A2UIDateTimeValuesTest {
    @Test
    fun preservesThreeModesWithoutInventingUtcOrSeconds() {
        assertEquals("2026-12-21", A2UIDateTimeValues.normalize("2026-12-21", true, false))
        assertEquals("09:07", A2UIDateTimeValues.normalize("09:07", false, true))
        assertEquals("2026-12-21T09:07", A2UIDateTimeValues.normalize("2026-12-21T09:07", true, true))
    }

    @Test
    fun preservesSecondsFractionAndPositiveOrNegativeOffset() {
        for (time in listOf("09:07:41.125+08:00", "09:07:41-05:30", "09:07:41Z", "09:07:41.001")) {
            assertEquals(time, A2UIDateTimeValues.normalize(time, false, true))
            val value = "2026-12-21T$time"
            assertEquals(value, A2UIDateTimeValues.normalize(value, true, true))
        }
    }

    @Test
    fun projectsLegacyFullPickerResultToDateOrTime() {
        val value = "2026-12-21T09:07:41.125-05:30"
        assertEquals("2026-12-21", A2UIDateTimeValues.normalize(value, true, false))
        assertEquals("09:07:41.125-05:30", A2UIDateTimeValues.normalize(value, false, true))
    }

    @Test
    fun rejectsMissingPartsAndDisabledMode() {
        assertNull(A2UIDateTimeValues.normalize("09:07", true, true))
        assertNull(A2UIDateTimeValues.normalize("2026-12-21", true, true))
        assertNull(A2UIDateTimeValues.normalize("2026-12-21", false, true))
        assertNull(A2UIDateTimeValues.normalize("09:07", true, false))
        assertNull(A2UIDateTimeValues.normalize("2026-12-21T09:07", false, false))
    }

    @Test
    fun validatesCalendarLeapYearsAndClockRanges() {
        for (value in listOf("2024-02-29", "2000-02-29", "2026-12-31", "23:59:59.999+23:59")) {
            assertNotNull(A2UIDateTimeValues.parse(value), value)
        }
        for (value in listOf("1900-02-29", "2025-02-29", "2026-04-31", "2026-00-01", "2026-13-01",
            "2026-01-00", "0000-01-01", "24:00", "09:60", "09:00:60", "09:00-24:00", "09:00+08:60",
            "2026-12-21T", "2026-12-21T09:00T10:00", "09:00junk", "not-a-date")) {
            assertNull(A2UIDateTimeValues.parse(value), value)
        }
    }

    @Test
    fun blankAndMalformedResultsAreNotAccepted() {
        for (value in listOf("   ", "2026-02-30", "nope")) {
            assertNull(A2UIDateTimeValues.pickerValue(value, true, false, "", ""), value)
        }
    }

    @Test
    fun explicitEmptyConfirmationClearsSelectionRegardlessOfBounds() {
        assertEquals("", A2UIDateTimeValues.pickerValue("", true, false, "2026-12-21", "2026-12-22"))
        assertEquals("", A2UIDateTimeValues.pickerValue("", false, true, "09:00", "10:00"))
        assertEquals("", A2UIDateTimeValues.pickerValue("", true, true, "", ""))
        assertNull(A2UIDateTimeValues.pickerValue("", false, false, "", ""))
    }

    @Test
    fun dateBoundariesAreInclusiveAndCanBeCleared() {
        assertEquals("2026-12-21", A2UIDateTimeValues.pickerValue("2026-12-21", true, false, "2026-12-21", "2026-12-21"))
        assertNull(A2UIDateTimeValues.pickerValue("2026-12-20", true, false, "2026-12-21", ""))
        assertNull(A2UIDateTimeValues.pickerValue("2026-12-22", true, false, "", "2026-12-21"))
        assertEquals("2026-12-20", A2UIDateTimeValues.pickerValue("2026-12-20", true, false, "", ""))
    }

    @Test
    fun timeBoundariesRetainSecondPrecision() {
        assertNull(A2UIDateTimeValues.pickerValue("09:07:40", false, true, "09:07:41", ""))
        assertNull(A2UIDateTimeValues.pickerValue("09:07:41.126", false, true, "", "09:07:41.125"))
        assertEquals("09:07:41.125", A2UIDateTimeValues.pickerValue("09:07:41.125", false, true, "09:07:41.125", "09:07:41.125"))
    }

    @Test
    fun zonedDateTimeBoundsCompareInstantsWithoutRewritingOffset() {
        val value = "2026-12-21T09:07:41+08:00"
        val instant = "2026-12-21T01:07:41Z"
        assertEquals(value, A2UIDateTimeValues.pickerValue(value, true, true, instant, instant))
        assertNull(A2UIDateTimeValues.pickerValue(value, true, true, "2026-12-21T01:07:42Z", ""))
        val crossingMidnight = "2026-12-21T00:30:15+02:00"
        assertEquals(crossingMidnight, A2UIDateTimeValues.pickerValue(crossingMidnight, true, true,
            "2026-12-20T22:30:15Z", "2026-12-20T22:30:15Z"))
    }

    @Test
    fun unzonedBoundsUseWallClockRatherThanInventingTimezone() {
        val value = "2026-12-21T09:07:41-05:30"
        assertEquals(value, A2UIDateTimeValues.pickerValue(value, true, true,
            "2026-12-21T09:07:40", "2026-12-21T09:07:42"))
    }

    @Test
    fun fractionsRemainExactAtLargeDateEpochs() {
        val bound = "2026-12-21T09:00:00.000000Z"
        assertNull(A2UIDateTimeValues.pickerValue("2026-12-21T09:00:00.000001Z", true, true, "", bound))
        assertNull(A2UIDateTimeValues.pickerValue("2026-12-21T08:59:59.999999999Z", true, true, bound, ""))
        val exact = "2026-12-21T17:00:00.000000000+08:00"
        assertEquals(exact, A2UIDateTimeValues.pickerValue(exact, true, true, bound, bound))
        assertNull(A2UIDateTimeValues.pickerValue("9999-12-31T23:59:59.123456790", true, true, "", "9999-12-31T23:59:59.123456789"))
    }

    @Test
    fun reversedFractionalBoundariesAreNotRoundedToTheSameInstant() {
        assertNull(A2UIDateTimeValues.pickerValue("2026-12-21T09:00:00.1", true, true,
            "2026-12-21T09:00:00.100000001", "2026-12-21T09:00:00.100000000"))
        assertEquals("09:00:00.100000000", A2UIDateTimeValues.pickerValue("09:00:00.100000000", false, true,
            "09:00:00.1", "09:00:00.10"))
    }

    @Test
    fun reversedBoundsRejectSelectionAndMalformedBoundsAreIgnored() {
        assertNull(A2UIDateTimeValues.pickerValue("2026-12-21", true, false, "2026-12-22", "2026-12-20"))
        assertEquals("2026-12-21", A2UIDateTimeValues.pickerValue("2026-12-21", true, false, "invalid", ""))
    }
}
