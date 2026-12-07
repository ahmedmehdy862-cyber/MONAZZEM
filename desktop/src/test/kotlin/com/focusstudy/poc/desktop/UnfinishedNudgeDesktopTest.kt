package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnfinishedNudgeDesktopTest {
    private val min = 60_000L

    @Test fun waitsTheIntervalThenNudgesUpToThree() {
        assertFalse(UnfinishedNudgeDesktop.due(true, 30, true, 5, 0, 0, 29 * min))
        assertTrue(UnfinishedNudgeDesktop.due(true, 30, true, 5, 0, 0, 30 * min))
        assertTrue(UnfinishedNudgeDesktop.due(true, 30, true, 5, 2, 0, 31 * min))
        assertFalse(UnfinishedNudgeDesktop.due(true, 30, true, 5, 3, 0, 500 * min))
    }

    @Test fun neverWhenOffNotStartedOrFinished() {
        assertFalse(UnfinishedNudgeDesktop.due(false, 10, true, 5, 0, 0, 99 * min))
        assertFalse(UnfinishedNudgeDesktop.due(true, 10, false, 5, 0, 0, 99 * min))
        assertFalse(UnfinishedNudgeDesktop.due(true, 10, true, 0, 0, 0, 99 * min))
    }

    @Test fun intervalsAndLines() {
        assertEquals(30, UnfinishedNudgeDesktop.intervalOrDefault(null))
        assertEquals(60, UnfinishedNudgeDesktop.intervalOrDefault(60))
        assertEquals(30, UnfinishedNudgeDesktop.intervalOrDefault(5))
        assertEquals(3, (1..3).map { UnfinishedNudgeDesktop.body(false, it) }.toSet().size)
        assertTrue(UnfinishedNudgeDesktop.body(true, 1).contains("يا بطل"))
    }
}
