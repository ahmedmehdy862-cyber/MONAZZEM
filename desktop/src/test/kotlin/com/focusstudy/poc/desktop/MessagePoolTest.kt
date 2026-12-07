package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagePoolTest {
    private val lists = mapOf("morning" to MessagePool.morning, "evening" to MessagePool.evening, "reminders" to MessagePool.reminders)

    @Test fun sizesMatchTheApprovedPool() {
        assertEquals(30, MessagePool.morning.size)
        assertEquals(29, MessagePool.evening.size)
        assertEquals(20, MessagePool.reminders.size)
        assertEquals(10, MessagePool.specialAbsence.size + MessagePool.specialStreak.size + MessagePool.specialFriday.size +
            MessagePool.specialExams.size + MessagePool.specialHardDay.size)
        assertTrue(MessagePool.SPECIAL_LIVE)
        assertEquals(MessagePool.specialFriday, MessagePool.specialGreeting(5, true))
        assertEquals(null, MessagePool.specialGreeting(4, true))
        assertEquals(null, MessagePool.specialGreeting(5, false))
        assertEquals(MessagePool.specialHardDay, MessagePool.specialTaskClosing(3))
        assertEquals(null, MessagePool.specialTaskClosing(2))
    }

    @Test fun noRepeatBeforeTheWholeListIsUsedAndNeverTwoInARow() {
        lists.forEach { (name, list) ->
            val seen = (0 until list.size).map { MessagePool.pick(list, 1000 + it) }
            assertEquals(name, list.size, seen.toSet().size)
            for (d in 0 until list.size * 3) assertTrue(name, MessagePool.pick(list, d) != MessagePool.pick(list, d + 1))
        }
    }

    @Test fun everyLineRendersCleanWithAndWithoutName() {
        (lists.values.flatten() + MessagePool.specialAbsence + MessagePool.specialStreak + MessagePool.specialFriday +
            MessagePool.specialExams + MessagePool.specialHardDay).forEach { line ->
            listOf("أحمد", "", "  ", null).forEach { n ->
                val t = MessagePool.render(line, n)
                assertTrue(t.isNotBlank())
                assertFalse(t, t.contains("{") || t.contains("  ") || t.contains(" ،") || t.contains(" ."))
                assertFalse(t, t.startsWith("،") || t.startsWith("."))
            }
        }
    }

    @Test fun noDuplicateLines() {
        val all = lists.values.flatten()
        assertEquals(all.size, all.toSet().size)
    }
}
