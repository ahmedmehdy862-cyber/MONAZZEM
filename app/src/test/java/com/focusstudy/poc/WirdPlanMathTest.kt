package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WirdPlanMathTest {
    private val today = LocalDate.of(2026, 12, 7)
    private val s = WirdSettings(surah = "البقرة", startPage = 2, pagesPerDay = 2)

    @Test fun noTargetKeepsFixedPages() {
        assertEquals(2, WirdPlanMath.plannedPages(s, 0, null, today))
        assertEquals(2, WirdPlanMath.plannedPages(s, 0, today.minusDays(1), today))
    }

    @Test fun targetDateSplitsRemainingOverDaysLeft() {
        // 603 pages remain from page 2; 90 days inclusive -> ceil(603/90) = 7
        assertEquals(7, WirdPlanMath.plannedPages(s, 0, today.plusDays(89), today))
        // last day: everything left
        assertEquals(603, WirdPlanMath.plannedPages(s, 0, today, today))
    }

    @Test fun missedDaysSpreadOverTheRest() {
        val onTrack = WirdPlanMath.plannedPages(s, 70, today.plusDays(79), today) // 80 days
        val behind = WirdPlanMath.plannedPages(s, 7, today.plusDays(79), today)
        assertTrue(behind > onTrack)
    }

    @Test fun finishedBookFallsBackToFixed() {
        assertEquals(2, WirdPlanMath.plannedPages(s, 603, today.plusDays(10), today))
    }

    @Test fun streakCountsBackAndSurvivesUntilEndOfToday() {
        val days = setOf(today.minusDays(1), today.minusDays(2), today.minusDays(3), today.minusDays(5))
        assertEquals(3, WirdPlanMath.streak(days, today))
        assertEquals(4, WirdPlanMath.streak(days + today, today))
        assertEquals(0, WirdPlanMath.streak(setOf(today.minusDays(2)), today))
    }

    @Test fun autoProgressNeedsEveryPageThenCountsAhead() {
        assertFalse(WirdPlanMath.progress(10, 12, setOf(10, 12)).rangeDone)
        val p = WirdPlanMath.progress(10, 12, setOf(10, 11, 12, 13, 14, 20))
        assertTrue(p.rangeDone)
        assertEquals(2, p.ahead)
        assertEquals(0, WirdPlanMath.progress(10, 12, setOf(10, 11, 12)).ahead)
    }
}
