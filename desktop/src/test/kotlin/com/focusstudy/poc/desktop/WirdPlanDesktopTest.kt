package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WirdPlanDesktopTest {
    private val today = LocalDate.of(2026, 12, 7)
    private val s = WirdSettings(surah = "البقرة", startPage = 2, pagesPerDay = 2)

    @Test fun plan() {
        assertEquals(2, WirdPlanMathDesktop.plannedPages(s, 0, null, today))
        assertEquals(7, WirdPlanMathDesktop.plannedPages(s, 0, today.plusDays(89), today))
        assertEquals(603, WirdPlanMathDesktop.plannedPages(s, 0, today, today))
    }

    @Test fun streak() {
        val days = setOf(today.minusDays(1), today.minusDays(2), today.minusDays(4))
        assertEquals(2, WirdPlanMathDesktop.streak(days, today))
        assertEquals(3, WirdPlanMathDesktop.streak(days + today, today))
    }

    @Test fun progress() {
        assertFalse(WirdPlanMathDesktop.progress(10, 12, setOf(10, 12)).rangeDone)
        val p = WirdPlanMathDesktop.progress(10, 12, setOf(10, 11, 12, 13, 20))
        assertTrue(p.rangeDone)
        assertEquals(1, p.ahead)
    }
}
