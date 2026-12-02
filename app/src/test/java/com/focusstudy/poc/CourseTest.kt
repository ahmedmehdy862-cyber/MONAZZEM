package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseTest {
    private val day = 86_400_000L

    @Test fun progressAndDone() {
        val c = Course(1, "x", lessonsTotal = 10, lessonsDone = 5)
        assertEquals(0.5f, c.progress, 0.001f)
        assertTrue(!c.isDone)
        assertTrue(c.copy(lessonsDone = 10).isDone)
    }

    @Test fun paceNeedsDeadlineAndWork() {
        val now = 1_000_000L
        assertNull(Course.lessonsPerDay(Course(1, "x", lessonsTotal = 10), now))
        assertNull(Course.lessonsPerDay(Course(1, "x", lessonsTotal = 10, lessonsDone = 10, dueAt = now + 5 * day), now))
        assertEquals(2.0, Course.lessonsPerDay(Course(1, "x", lessonsTotal = 10, dueAt = now + 5 * day), now)!!, 0.001)
        // overdue: at least one day, never divide by zero
        assertEquals(10.0, Course.lessonsPerDay(Course(1, "x", lessonsTotal = 10, dueAt = now - day), now)!!, 0.001)
    }

    @Test fun kindsAreCleaned() {
        assertEquals("online", Course.cleanKind("online"))
        assertEquals("other", Course.cleanKind("zzz"))
        assertEquals("جامعة", Course.kindLabel("university"))
    }
}
