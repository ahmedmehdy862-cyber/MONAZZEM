package com.focusstudy.poc

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseReminderDaysTest {
    private val zone = ZoneId.of("Africa/Cairo")

    @Test
    fun parseDaysFallsBackToPlanDays() {
        assertEquals(ExerciseReminderScheduler.PLAN_DAYS, ExerciseReminderPrefs.parseDays(null))
        assertEquals(ExerciseReminderScheduler.PLAN_DAYS, ExerciseReminderPrefs.parseDays(""))
        assertEquals(ExerciseReminderScheduler.PLAN_DAYS, ExerciseReminderPrefs.parseDays("x,9,0"))
    }

    @Test
    fun parseDaysReadsChosenDays() {
        assertEquals(
            setOf(DayOfWeek.SUNDAY, DayOfWeek.THURSDAY),
            ExerciseReminderPrefs.parseDays("7,4")
        )
    }

    @Test
    fun nextOccurrenceUsesChosenDaysAndExactTime() {
        // Monday 2026-12-07 16:00 Cairo; chosen days: Tuesday and Thursday, 17:45.
        val now = LocalDateTime.of(2026, 12, 7, 16, 0).atZone(zone).toInstant().toEpochMilli()
        val days = setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY)
        val next = ExerciseReminderScheduler.nextPlanOccurrence(17, 45, now, zone, days)
        val expected = LocalDateTime.of(2026, 12, 8, 17, 45).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, next)
    }

    @Test
    fun todayLaterIsStillAnOccurrence() {
        val now = LocalDateTime.of(2026, 12, 7, 16, 0).atZone(zone).toInstant().toEpochMilli()
        val next = ExerciseReminderScheduler.nextPlanOccurrence(
            16, 30, now, zone, setOf(DayOfWeek.MONDAY)
        )
        val expected = LocalDateTime.of(2026, 12, 7, 16, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, next)
    }

    @Test
    fun resultTextExplainsPolicyReasons() {
        assertTrue(exerciseResultText("dropped:daily_budget").contains("ميزانية"))
        assertTrue(exerciseResultText("deferred:prayer").contains("صلاة"))
        assertTrue(exerciseResultText("skipped_logged").contains("سجّلت"))
    }
}
