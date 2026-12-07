package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PrayerFollowUpDesktopTest {
    private val base = 1_000_000_000L
    private val times = listOf(base, base + 6 * 3_600_000L, base + 9 * 3_600_000L, base + 12 * 3_600_000L, base + 13 * 3_600_000L)

    @Test fun dueOnlyFifteenMinutesAfterThePrayer() {
        assertTrue(PrayerFollowUpDesktop.due("d", times, base + 14 * 60_000L, emptySet()).isEmpty())
        assertEquals(listOf(0), PrayerFollowUpDesktop.due("d", times, base + 15 * 60_000L, emptySet()))
        assertEquals(listOf(0), PrayerFollowUpDesktop.due("d", times, base + 24 * 60_000L, emptySet()))
        assertTrue(PrayerFollowUpDesktop.due("d", times, base + 26 * 60_000L, emptySet()).isEmpty())
    }

    @Test fun notNotifiedTwice() {
        assertTrue(PrayerFollowUpDesktop.due("d", times, base + 16 * 60_000L, setOf("d:0")).isEmpty())
    }

    @Test fun pendingEndsWhenLoggedOrAfterTwoHours() {
        val p = PrayerFollowUpDesktop.Pending(LocalDate.of(2026, 12, 7), 0, "الفجر", base)
        assertTrue(PrayerFollowUpDesktop.stillPending(p, base + 60_000L, logged = false))
        assertFalse(PrayerFollowUpDesktop.stillPending(p, base + 60_000L, logged = true))
        assertFalse(PrayerFollowUpDesktop.stillPending(p, base + 3 * 3_600_000L, logged = false))
    }

    @Test fun textIsSimpleFormalArabic() {
        assertEquals("هل صلّيت الفجر؟", PrayerFollowUpDesktop.title("الفجر"))
        assertTrue(PrayerFollowUpDesktop.body("الفجر").startsWith("سجّل صلاة الفجر"))
    }
}
