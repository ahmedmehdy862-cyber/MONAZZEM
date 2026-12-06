package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepAdhkarOffsetTest {
    @Test
    fun sleepAdhkarComeNinetyMinutesAfterIsha() {
        assertEquals(90, DhikrReminderScheduler.NIGHT_AFTER_ISHA_MINUTES)
    }
}
