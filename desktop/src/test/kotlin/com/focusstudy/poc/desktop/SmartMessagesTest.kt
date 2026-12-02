package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SmartMessagesTest {
    private val zone = ZoneId.of("Africa/Cairo")
    private val day = 86_400_000L
    private val today = LocalDate.of(2026, 12, 2)
    private val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()

    private class MemStore : MetaStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String) { map[key] = value }
    }

    private fun task(done: Boolean, dueAt: Long?, completedAt: Long?, status: String = "todo") =
        DesktopTask(1, "x", 30, 0, done, 0L, "study", null, 1, status, dueAt, null, "none", completedAt)

    @Test fun signalsMirrorAndroid() {
        val tasks = listOf(
            task(done = true, dueAt = null, completedAt = todayStart + 3_600_000),
            task(done = true, dueAt = null, completedAt = todayStart - 3_600_000),
            task(done = false, dueAt = todayStart + 5 * 3_600_000, completedAt = null),
            task(done = false, dueAt = todayStart - 2 * day, completedAt = null),
            task(done = false, dueAt = null, completedAt = null),
            task(done = true, dueAt = null, completedAt = null, status = "cancelled"),
        )
        val s = SmartMessages.signalsFromTasks(tasks, today, zone)
        assertEquals(DaySignals(doneYesterday = 1, doneToday = 1, dueToday = 1, overdue = 1, open = 3, streak = 2), s)
    }

    @Test fun morningFiresOnceADayWithOneFollowUp() {
        val store = MemStore()
        val sent = mutableListOf<Pair<String, String>>()
        val open = listOf(task(done = false, dueAt = todayStart + 5 * 3_600_000, completedAt = null))
        val at8 = today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        val send: (String, String) -> Unit = { t, b -> sent += t to b }

        // Before the hour: nothing.
        SmartMessages.tick(store, open, send, at8 - 60_000, zone)
        assertTrue(sent.isEmpty())

        // At the hour: the morning message fires and a follow-up is scheduled.
        SmartMessages.tick(store, open, send, at8 + 60_000, zone)
        assertEquals(listOf("صباح الخير ☀️"), sent.map { it.first })
        assertEquals((at8 + 60_000 + 180 * 60_000L).toString(), store.map["smart_follow_at"])

        // Same day, same period: no second message.
        SmartMessages.tick(store, open, send, at8 + 30 * 60_000L, zone)
        assertEquals(1, sent.size)

        // The follow-up fires at its time, once.
        SmartMessages.tick(store, open, send, at8 + 60_000 + 181 * 60_000L, zone)
        assertEquals(listOf("صباح الخير ☀️", "خطوة صغيرة"), sent.map { it.first })
        SmartMessages.tick(store, open, send, at8 + 60_000 + 200 * 60_000L, zone)
        assertEquals(2, sent.size)
    }

    @Test fun followUpSkippedWhenWorkIsDone() {
        val store = MemStore()
        val sent = mutableListOf<Pair<String, String>>()
        val send: (String, String) -> Unit = { t, b -> sent += t to b }
        val at20 = today.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        val open = listOf(task(done = false, dueAt = todayStart + 5 * 3_600_000, completedAt = null))

        SmartMessages.tick(store, open, send, at20 + 60_000, zone)
        assertEquals(1, sent.size)

        // The task got done before the follow-up: nothing more is sent.
        val done = listOf(task(done = true, dueAt = null, completedAt = at20 + 30 * 60_000L))
        SmartMessages.tick(store, done, send, at20 + 60_000 + 91 * 60_000L, zone)
        assertEquals(1, sent.size)
    }

    @Test fun hourAnchorsThenLearnsOneStepPerFiredMessage() {
        val store = MemStore()
        // Observed opens around 10:00 (alternating so the median is 10).
        repeat(4) {
            SmartMessages.recordOpen(store, 9)
            SmartMessages.recordOpen(store, 10)
        }
        // First touch anchors to the user's hour without jumping.
        assertEquals(8, SmartMessages.peekHour(store, 8, morning = true))
        val sent = mutableListOf<Pair<String, String>>()
        val send: (String, String) -> Unit = { t, b -> sent += t to b }
        val open = listOf(task(done = false, dueAt = todayStart + 5 * 3_600_000, completedAt = null))
        val at8 = today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
        SmartMessages.tick(store, open, send, at8 + 60_000, zone)
        // After the fired message the learned hour moved exactly one step toward 10.
        assertEquals(9, SmartMessages.peekHour(store, 8, morning = true))
    }
}
