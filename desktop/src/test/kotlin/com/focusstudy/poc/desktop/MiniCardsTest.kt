package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MiniCardsTest {
    @Test fun prayerTileCyclesThroughFourStatesAndBack() {
        var s: PrayerStatus? = null
        val seen = ArrayList<PrayerStatus?>()
        repeat(4) { s = nextPrayerStatus(s); seen += s }
        assertEquals(listOf(PrayerStatus.ON_TIME, PrayerStatus.LATE, PrayerStatus.MISSED, null), seen)
        assertNull(s)
    }

    @Test fun marksAreDistinct() {
        val marks = listOf(null, PrayerStatus.ON_TIME, PrayerStatus.LATE, PrayerStatus.MISSED).map { prayerStatusMark(it) }
        assertEquals(4, marks.toSet().size)
    }
}
