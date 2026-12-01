package com.focusstudy.poc

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeneralReminderLogicTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private val day = 24 * 3_600_000L

    @Test
    fun oneShotEndsAfterFiring() {
        assertNull(GeneralReminderLogic.advance(GeneralReminder(1, "x", 1_000L), 2_000L, zone))
    }

    @Test
    fun dailyAdvancesPastNowKeepingTheClockTime() {
        val base = 1_800_000_000_000L
        val next = GeneralReminderLogic.advance(GeneralReminder(1, "x", base, GeneralReminder.REPEAT_DAILY), base + 3 * day + 5_000L, zone)!!
        assertEquals(true, next.at > base + 3 * day)
        assertEquals(true, next.at <= base + 4 * day + 3_600_000L)
    }

    @Test
    fun nextDueIsEarliestAndDueFiltersByNow() {
        val a = GeneralReminder(1, "a", 5_000L)
        val b = GeneralReminder(2, "b", 1_000L)
        assertEquals(2L, GeneralReminderLogic.nextDue(listOf(a, b))!!.id)
        assertEquals(listOf(b), GeneralReminderLogic.due(listOf(a, b), 2_000L))
    }
}
