package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tasbeeh counter rules — pure logic, no database, no device. */
class TasbeehCounterTest {

    private val day = "2026-11-30"
    private val otherDay = "2026-12-01"

    @Test
    fun eightStandardPhrasesWithSaneTargets() {
        assertEquals(8, TasbeehDhikrs.all.size)
        assertEquals("subhanallah", TasbeehDhikrs.DEFAULT_KEY)
        TasbeehDhikrs.all.forEach { dhikr ->
            assertTrue(dhikr.text.isNotBlank())
            assertTrue(dhikr.defaultTarget in 1..1000)
        }
        assertEquals("سبحان الله", TasbeehDhikrs.byKey("subhanallah")!!.text)
        assertEquals(33, TasbeehDhikrs.byKey("subhanallah")!!.defaultTarget)
        assertEquals(100, TasbeehDhikrs.byKey("astaghfirullah")!!.defaultTarget)
    }

    @Test
    fun incrementDecrementReset() {
        var state = TasbeehCounter.emptyDay(day)
        assertEquals(0, state.countFor("subhanallah"))
        state = TasbeehCounter.increment(state, "subhanallah", day)
        state = TasbeehCounter.increment(state, "subhanallah", day)
        assertEquals(2, state.countFor("subhanallah"))
        state = TasbeehCounter.decrement(state, "subhanallah", day)
        assertEquals(1, state.countFor("subhanallah"))
        state = TasbeehCounter.reset(state, "subhanallah", day)
        assertEquals(0, state.countFor("subhanallah"))
    }

    @Test
    fun decrementNeverGoesBelowZero() {
        var state = TasbeehCounter.emptyDay(day)
        state = TasbeehCounter.decrement(state, "subhanallah", day)
        assertEquals(0, state.countFor("subhanallah"))
    }

    @Test
    fun phrasesAreIndependent() {
        var state = TasbeehCounter.emptyDay(day)
        state = TasbeehCounter.increment(state, "subhanallah", day)
        state = TasbeehCounter.increment(state, "alhamdulillah", day)
        state = TasbeehCounter.increment(state, "alhamdulillah", day)
        assertEquals(1, state.countFor("subhanallah"))
        assertEquals(2, state.countFor("alhamdulillah"))
        assertEquals(3, state.total)
    }

    @Test
    fun newDayStartsAtZero() {
        var state = TasbeehCounter.emptyDay(day)
        state = TasbeehCounter.increment(state, "subhanallah", day)
        assertEquals(1, state.countFor("subhanallah"))
        state = TasbeehCounter.increment(state, "subhanallah", otherDay)
        assertEquals(otherDay, state.day)
        assertEquals(1, state.countFor("subhanallah"))
        // The new day kept only its own increments: yesterday's count is gone from this state.
        state = TasbeehCounter.resetDay(state, otherDay)
        assertEquals(0, state.total)
    }

    @Test
    fun targetCompletionAndCustomTargets() {
        var state = TasbeehCounter.emptyDay(day)
        assertFalse(state.isComplete("subhanallah"))
        repeat(33) { state = TasbeehCounter.increment(state, "subhanallah", day) }
        assertTrue(state.isComplete("subhanallah"))
        assertEquals(1, state.completedCount)
        state = TasbeehCounter.setTarget(state, "subhanallah", day, 100)
        assertEquals(100, state.targetFor("subhanallah"))
        assertFalse(state.isComplete("subhanallah"))
        state = TasbeehCounter.setTarget(state, "subhanallah", day, 0)
        assertEquals(1, state.targetFor("subhanallah"))
        state = TasbeehCounter.setTarget(state, "subhanallah", day, 999999)
        assertEquals(TasbeehCounter.MAX_TARGET, state.targetFor("subhanallah"))
    }

    @Test
    fun nextDhikrWrapsAround() {
        assertEquals("alhamdulillah", TasbeehCounter.nextDhikr("subhanallah").key)
        val last = TasbeehDhikrs.all.last()
        assertEquals(TasbeehDhikrs.all.first(), TasbeehCounter.nextDhikr(last.key))
        assertEquals(TasbeehDhikrs.all.first(), TasbeehCounter.nextDhikr("no-such-key"))
    }

    @Test
    fun unknownDhikrKeyIsRejected() {
        try {
            TasbeehCounter.increment(TasbeehCounter.emptyDay(day), "no-such-dhikr", day)
            assertTrue("expected IllegalArgumentException", false)
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no-such-dhikr"))
        }
    }
}
