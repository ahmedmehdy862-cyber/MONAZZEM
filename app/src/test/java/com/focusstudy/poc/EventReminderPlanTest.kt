package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class EventReminderPlanTest {
    private val start = 1_800_000_000_000L
    private val zone: ZoneId = ZoneId.of("Africa/Cairo")

    @Test
    fun reminderMustBeUpcomingAndNotAfterStart() {
        val now = start - 3 * 60_000L
        assertTrue(EventReminderPlan.validate(start - 60_000L, start, now))
        assertTrue(EventReminderPlan.validate(start, start, now)) // في الموعد نفسه مسموح
        assertFalse(EventReminderPlan.validate(start + 60_000L, start, now)) // بعد الموعد مرفوض
        assertFalse(EventReminderPlan.validate(now, start, now)) // الوقت فات خلاص
    }

    @Test
    fun notificationTextUsesArabicCountRules() {
        assertEquals("موعدك دلوقتي: مراجعة", EventReminderPlan.text("مراجعة", start, start))
        assertEquals("بعد دقيقة: مراجعة", EventReminderPlan.text("مراجعة", start - 60_000L, start))
        assertEquals("بعد دقيقتين: مراجعة", EventReminderPlan.text("مراجعة", start - 2 * 60_000L, start))
        assertEquals("بعد 5 دقائق: مراجعة", EventReminderPlan.text("مراجعة", start - 5 * 60_000L, start))
        assertEquals("بعد 45 دقيقةً: مراجعة", EventReminderPlan.text("مراجعة", start - 45 * 60_000L, start))
        assertEquals("بعد ساعة: مراجعة", EventReminderPlan.text("مراجعة", start - 60 * 60_000L, start))
        assertEquals("بعد ساعتين: مراجعة", EventReminderPlan.text("مراجعة", start - 2 * 60 * 60_000L, start))
        assertEquals("بعد 3 ساعات: مراجعة", EventReminderPlan.text("مراجعة", start - 3 * 60 * 60_000L, start))
        assertEquals("بعد يوم: مراجعة", EventReminderPlan.text("مراجعة", start - 1440 * 60_000L, start))
        assertEquals("بعد يومين: مراجعة", EventReminderPlan.text("مراجعة", start - 2 * 1440 * 60_000L, start))
        assertEquals("بعد 3 أيام: مراجعة", EventReminderPlan.text("مراجعة", start - 3 * 1440 * 60_000L, start))
    }

    @Test
    fun displayLabelIsNotBlank() {
        assertTrue(EventReminderPlan.displayLabel(start, zone).isNotBlank())
    }
}
