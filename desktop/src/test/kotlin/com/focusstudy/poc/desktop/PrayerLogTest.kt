package com.focusstudy.poc.desktop

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerLogTest {
    private fun full(status: PrayerStatus = PrayerStatus.ON_TIME): PrayerDayLog =
        PrayerSlot.entries.associateWith { PrayerEntry(status) }

    @Test fun ringShowsEachPrayerStatusOrNull() {
        val d = LocalDate.of(2026, 12, 6)
        val ring = PrayerLogMath.ring(d, mapOf(d to mapOf(
            PrayerSlot.FAJR to PrayerEntry(PrayerStatus.ON_TIME),
            PrayerSlot.ASR to PrayerEntry(PrayerStatus.MISSED)
        )))
        assertEquals(PrayerStatus.ON_TIME, ring.segments[0])
        assertNull(ring.segments[1])
        assertEquals(PrayerStatus.MISSED, ring.segments[2])
        assertEquals(2, ring.loggedCount)
        assertFalse(ring.isComplete)
    }

    @Test fun lateCountsAsCompleteButMissedDoesNot() {
        val d = LocalDate.of(2026, 12, 6)
        assertTrue(PrayerLogMath.ring(d, mapOf(d to full(PrayerStatus.LATE))).isComplete)
        val oneMissed = full().toMutableMap().apply { put(PrayerSlot.DHUHR, PrayerEntry(PrayerStatus.MISSED)) }
        assertFalse(PrayerLogMath.ring(d, mapOf(d to oneMissed)).isComplete)
    }

    @Test fun monthHasOneRingPerDay() {
        assertEquals(31, PrayerLogMath.monthRings(2026, 12, emptyMap()).size)
        assertEquals(28, PrayerLogMath.monthRings(2026, 2, emptyMap()).size)
    }

    @Test fun streakEndsAtTodayOrYesterday() {
        val today = LocalDate.of(2026, 12, 6)
        val h = mapOf(today.minusDays(1) to full(), today.minusDays(2) to full())
        assertEquals(2, PrayerLogMath.fullDayStreak(today, h))
        assertEquals(3, PrayerLogMath.fullDayStreak(today, h + (today to full())))
        assertEquals(0, PrayerLogMath.fullDayStreak(today, mapOf(today.minusDays(2) to full())))
    }

    @Test fun monthPercent() {
        val d = LocalDate.of(2026, 12, 1)
        assertNull(PrayerLogMath.monthOnTimePercent(2026, 12, emptyMap()))
        val h = mapOf(d to mapOf(
            PrayerSlot.FAJR to PrayerEntry(PrayerStatus.ON_TIME),
            PrayerSlot.DHUHR to PrayerEntry(PrayerStatus.LATE)
        ))
        assertEquals(50, PrayerLogMath.monthOnTimePercent(2026, 12, h))
    }

    @Test fun badgesProgressAndEarn() {
        val today = LocalDate.of(2026, 12, 6)
        val h = (1L..7L).associate { today.minusDays(it) to full() }
        val b = PrayerBadges.compute(today, h).associateBy { it.id }
        assertTrue(b.getValue("first_full_day").earned)
        assertTrue(b.getValue("full_streak_7").earned)
        assertFalse(b.getValue("full_streak_30").earned)
        assertEquals(7, b.getValue("full_streak_30").progress)
        assertTrue(b.getValue("fajr_7").earned)
        assertEquals(35, b.getValue("on_time_100").progress)
    }
}
