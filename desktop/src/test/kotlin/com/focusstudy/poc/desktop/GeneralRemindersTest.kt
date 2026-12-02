package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GeneralRemindersTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private val today = LocalDate.of(2026, 12, 2)
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private class MemStore : MetaStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String) { map[key] = value }
    }

    private fun at(h: Int, m: Int = 0) = today.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test fun onceReminderDoesNotAdvance() {
        val r = GeneralReminder(1, "x", at(10))
        assertNull(GeneralReminderLogic.advance(r, now, zone))
    }

    @Test fun dailyAdvancesToTheNextFutureSlot() {
        val r = GeneralReminder(1, "x", at(10), GeneralReminder.REPEAT_DAILY)
        assertEquals(at(10) + 86_400_000L, GeneralReminderLogic.advance(r, now, zone)!!.at)
    }

    @Test fun weeklyAdvancesSevenDays() {
        val r = GeneralReminder(1, "x", at(13), GeneralReminder.REPEAT_WEEKLY)
        // 13:00 today is still future at 12:00: advance keeps the slot (it is recomputed, not consumed).
        assertEquals(at(13), GeneralReminderLogic.advance(r, now, zone)!!.at)
        // After it fired (now past 13:00), the next slot is next week.
        val after = today.atTime(14, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(at(13) + 7 * 86_400_000L, GeneralReminderLogic.advance(r, after, zone)!!.at)
    }

    @Test fun tickFiresDueOnceAndAdvancesRepeats() {
        val store = MemStore()
        GeneralReminderStore.add(store, "مرة", at(10), GeneralReminder.REPEAT_NONE)
        GeneralReminderStore.add(store, "يومي", at(11), GeneralReminder.REPEAT_DAILY)
        GeneralReminderStore.add(store, "لسه", at(18), GeneralReminder.REPEAT_NONE)
        val sent = mutableListOf<Pair<String, String>>()
        GeneralReminderRunner.tick(store, { t, b -> sent += t to b }, now, zone)
        assertEquals(listOf("مرة", "يومي"), sent.map { it.second }.sorted())
        val remaining = GeneralReminderStore.load(store)
        // one-shot removed, daily advanced to tomorrow 11:00, future one kept
        assertEquals(2, remaining.size)
        assertTrue(remaining.any { it.text == "يومي" && it.at == at(11) + 86_400_000L })
        assertTrue(remaining.any { it.text == "لسه" })
        // no refire for the same due items
        sent.clear()
        GeneralReminderRunner.tick(store, { t, b -> sent += t to b }, now, zone)
        assertTrue(sent.isEmpty())
    }

    @Test fun storeRoundTrips() {
        val store = MemStore()
        GeneralReminderStore.add(store, "أ", at(9), GeneralReminder.REPEAT_WEEKLY)
        val loaded = GeneralReminderStore.load(store)
        assertEquals(1, loaded.size)
        assertEquals("أ", loaded[0].text)
        assertEquals(GeneralReminder.REPEAT_WEEKLY, loaded[0].repeat)
    }
}
