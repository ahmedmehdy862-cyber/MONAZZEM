package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EventReminderPlanTest {
    private val start = 1_800_000_000_000L

    @Test
    fun defaultIsThirtyMinutesAndOneDayForExams() {
        assertEquals(30, EventReminderPlan.defaultFor("دراسة"))
        assertEquals(30, EventReminderPlan.defaultFor("محاضرة"))
        assertEquals(1440, EventReminderPlan.defaultFor("امتحان"))
        assertEquals(30, EventReminderPlan.defaultFor("استراحة"))
    }

    @Test
    fun fireAtSubtractsTheOffset() {
        assertEquals(start - 30 * 60_000L, EventReminderPlan.fireAt(start, 30, start - 60 * 60_000L))
        assertEquals(start, EventReminderPlan.fireAt(start, 0, start - 1L))
        assertEquals(start - 1440 * 60_000L, EventReminderPlan.fireAt(start, 1440, start - 2 * 1440 * 60_000L))
    }

    @Test
    fun noneOrPastFiresNothing() {
        assertNull(EventReminderPlan.fireAt(start, EventReminderPlan.NONE, start - 60_000L))
        assertNull(EventReminderPlan.fireAt(start, 30, start)) // الوقت فات خلاص
        assertNull(EventReminderPlan.fireAt(start, 0, start + 1L))
    }

    @Test
    fun everyOffsetHasALabelAndNotificationText() {
        EventReminderPlan.offsets.forEach { offset ->
            val label = EventReminderPlan.labelFor(offset.minutes)
            assertEquals(false, label.isBlank())
            if (offset.minutes >= 0) {
                val text = EventReminderPlan.text("مراجعة فيزياء", offset.minutes)
                assertEquals(true, text.contains("مراجعة فيزياء"))
            }
        }
    }

    @Test
    fun labelFallsBackForUnknownOffsets() {
        assertEquals("بدون تذكير", EventReminderPlan.labelFor(-5))
        assertEquals("قبله بـ 45 دقيقة", EventReminderPlan.labelFor(45))
    }
}
