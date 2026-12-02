package com.focusstudy.poc.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDayTest {
    @Test fun morningMentionsStreakAndTodayPlan() {
        val t = SmartDay.body(true, DaySignals(doneYesterday = 2, dueToday = 3, streak = 5), "أحمد", 10)
        assertTrue(t.startsWith("أحمد، "))
        assertTrue(t.contains("سلسلتك 5 أيام"))
        assertTrue(t.contains("النهارده عندك 3 مهام"))
    }

    @Test fun morningOverdueComesBeforeDueToday() {
        val t = SmartDay.body(true, DaySignals(overdue = 2, dueToday = 1), "", 1)
        assertTrue(t.contains("2 متأخرة") || t.contains("مهمتين متأخرة"))
        assertTrue(!t.contains("النهارده عندك"))
    }

    @Test fun eveningCelebratesWhenDone() {
        val t = SmartDay.body(false, DaySignals(doneToday = 1), "", 1)
        assertTrue(t.contains("خلّصت مهمة واحدة"))
    }


    @Test fun courseDeadlineAddsOneLine() {
        val s = DaySignals(dueToday = 1, courseTitle = "تحليل عددي", courseLessonsLeft = 4, courseDueDays = 2)
        assertTrue(SmartDay.body(true, s, "أحمد", 1).contains("تحليل عددي"))
        assertTrue(SmartDay.body(false, s, "أحمد", 1).contains("تحليل عددي"))
        // Far deadlines stay quiet in the evening, and finished courses never appear.
        assertFalse(SmartDay.body(false, s.copy(courseDueDays = 3), "أحمد", 1).contains("تحليل عددي"))
        assertFalse(SmartDay.body(true, s.copy(courseLessonsLeft = 0), "أحمد", 1).contains("تحليل عددي"))
    }

    @Test fun followUpStopsWhenDoneOrNothingLeft() {
        assertNull(SmartDay.followUpDelayMinutes(true, DaySignals(doneToday = 1, dueToday = 2)))
        assertNull(SmartDay.followUpDelayMinutes(false, DaySignals()))
        assertEquals(180, SmartDay.followUpDelayMinutes(true, DaySignals(dueToday = 1)))
        assertEquals(90, SmartDay.followUpDelayMinutes(false, DaySignals(overdue = 1)))
    }

    @Test fun learningNeedsEnoughSamplesAndMovesOneHourAtATime() {
        assertEquals(8, MessageLearning.suggestHour(listOf(10, 10), 8, true))
        assertEquals(9, MessageLearning.suggestHour(List(8) { 10 }, 8, true))
        assertEquals(10, MessageLearning.suggestHour(List(8) { 10 }, 10, true))
        assertEquals(19, MessageLearning.suggestHour(List(8) { 18 }, 20, false))
    }
}
