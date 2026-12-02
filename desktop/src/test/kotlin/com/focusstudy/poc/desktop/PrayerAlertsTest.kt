package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrayerAlertsTest {
    private val times = listOf(1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L, 5_000_000L)

    @Test fun alertsInsideTheWindow() {
        val d = dueAlert("2026-12-02", times, 2_030_000L, null)
        assertEquals("الظهر", d?.name)
        assertEquals("2026-12-02:1", d?.key)
    }

    @Test fun doesNotRepeat() {
        assertNull(dueAlert("2026-12-02", times, 2_030_000L, "2026-12-02:1"))
    }

    @Test fun staleOrFuturePrayersDoNotAlert() {
        assertNull(dueAlert("2026-12-02", times, 1_999_000L, null))
        assertNull(dueAlert("2026-12-02", times, 2_500_000L, null))
    }
}
