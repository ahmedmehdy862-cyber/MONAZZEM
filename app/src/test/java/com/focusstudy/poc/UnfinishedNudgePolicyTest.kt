package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnfinishedNudgePolicyTest {
    @Test fun intervalsAndDefault() {
        assertEquals(listOf(10, 30, 60), UnfinishedNudgePolicy.INTERVALS)
        assertEquals(30, UnfinishedNudgePolicy.intervalOrDefault(7))
        assertEquals(60, UnfinishedNudgePolicy.intervalOrDefault(60))
    }

    @Test fun capsAtThreeAndStopsWhenDoneOrNewDayOrOff() {
        assertTrue(UnfinishedNudgePolicy.shouldNudge(true, 0, 5, true))
        assertTrue(UnfinishedNudgePolicy.shouldNudge(true, 2, 5, true))
        assertFalse(UnfinishedNudgePolicy.shouldNudge(true, 3, 5, true))
        assertFalse(UnfinishedNudgePolicy.shouldNudge(true, 0, 0, true))
        assertFalse(UnfinishedNudgePolicy.shouldNudge(true, 0, 5, false))
        assertFalse(UnfinishedNudgePolicy.shouldNudge(false, 0, 5, true))
        assertTrue(UnfinishedNudgePolicy.hasMore(2))
        assertFalse(UnfinishedNudgePolicy.hasMore(3))
    }

    @Test fun linesAreEgyptianAndDiffer() {
        val b = (1..3).map { UnfinishedNudgePolicy.body(true, it) }
        assertEquals(3, b.toSet().size)
        assertTrue(b.all { it.contains("يا بطل") })
        assertTrue(UnfinishedNudgePolicy.body(false, 1).contains("أذكار المساء"))
    }
}
