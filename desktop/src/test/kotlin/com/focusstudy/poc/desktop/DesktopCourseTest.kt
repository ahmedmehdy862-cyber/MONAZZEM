package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopCourseTest {
    private val day = 86_400_000L
    private fun mk(total: Int, done: Int, due: Long?) = DesktopCourse(1, "x", "", "online", total, done, due, null, "active", 0)

    @Test fun progressAndDone() {
        val c = DesktopCourse(1, "x", "", "online", 10, 5, null, null, "active", 0)
        assertEquals(0.5f, c.progress, 0.001f)
        assertTrue(!c.isDone)
        assertTrue(mk(10, 10, null).isDone)
    }

    @Test fun paceNeedsDeadlineAndWork() {
        val now = 1_000_000L
        assertNull(DesktopCourse.lessonsPerDay(mk(10, 0, null), now))
        assertNull(DesktopCourse.lessonsPerDay(mk(10, 10, now + 5 * day), now))
        assertEquals(2.0, DesktopCourse.lessonsPerDay(mk(10, 0, now + 5 * day), now)!!, 0.001)
        // overdue: at least one day, never divide by zero
        assertEquals(10.0, DesktopCourse.lessonsPerDay(mk(10, 0, now - day), now)!!, 0.001)
    }

    @Test fun kindsAreCleaned() {
        assertEquals("online", DesktopCourse.cleanKind("online"))
        assertEquals("other", DesktopCourse.cleanKind("zzz"))
        assertEquals("جامعة", DesktopCourse.kindLabel("university"))
    }
}
