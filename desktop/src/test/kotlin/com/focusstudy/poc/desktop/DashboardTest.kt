package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardTest {
    private val times = listOf(1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L, 5_000_000L)

    @Test
    fun picksTheFirstFuturePrayer() {
        val n = nextPrayerInfo(times, 9_000_000L, 2_500_000L)
        assertEquals("العصر", n.name)
        assertEquals(500L, n.remainingSeconds)
    }

    @Test
    fun afterIshaTheNextOneIsTomorrowsFajr() {
        val n = nextPrayerInfo(times, 9_000_000L, 6_000_000L)
        assertEquals("الفجر", n.name)
        assertEquals(3_000L, n.remainingSeconds)
    }
}
