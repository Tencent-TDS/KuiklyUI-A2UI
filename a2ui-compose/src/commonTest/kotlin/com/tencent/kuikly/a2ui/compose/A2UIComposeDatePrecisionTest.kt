package com.tencent.kuikly.a2ui.compose

import kotlin.test.*

class A2UIComposeDatePrecisionTest {
    @Test fun dialogSuffixEditsSecondsFractionAndOffsetWithoutLosingOtherFields() {
        val current = A2UIComposeDatePickerValues.Selection(2026, 12, 24, 9, 1, ":59.123Z")
        for (suffix in listOf(":01", ":01.000000001", ":01.123+08:00", ":01.123-02:30", "Z", "")) {
            val next = assertNotNull(A2UIComposeDatePickerValues.withTimeSuffix(current, suffix), suffix)
            assertEquals(current.copy(timeSuffix = suffix), next)
        }
        for (suffix in listOf(":60", ":-1", ":01.", ":01.1+25:00", ":01.1+08:60", "junk", ":01<script>"))
            assertNull(A2UIComposeDatePickerValues.withTimeSuffix(current, suffix), suffix)
    }
    @Test fun narrowRangeCanBeReachedDirectlyInDialog() {
        val session = assertNotNull(A2UIComposeDatePickerValues.session(false, true, "09:00:59", "09:00:59", "09:01:01"))
        val minute = A2UIComposeDatePickerValues.shiftMinute(session.initial, 1)
        assertNull(session.confirm(minute))
        val selected = assertNotNull(A2UIComposeDatePickerValues.withTimeSuffix(minute, ":01"))
        assertEquals("09:01:01", session.confirm(selected))
        assertEquals("09:01:00.999999999", session.confirm(selected.copy(timeSuffix = ":00.999999999")))
        assertNull(session.confirm(selected.copy(timeSuffix = ":01.000000001")))
    }
}
