package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Test

class TasksWidgetLinesTest {
    @Test fun capsAtFourAndCountsRest() {
        val r = TasksWidgetLines.from(listOf("أ", "ب", "ج", "د", "هـ", "و"))
        assertEquals(listOf("أ", "ب", "ج", "د"), r.lines)
        assertEquals(2, r.more)
    }

    @Test fun dropsBlankTitles() {
        val r = TasksWidgetLines.from(listOf(" ", "مذاكرة "))
        assertEquals(listOf("مذاكرة"), r.lines)
        assertEquals(0, r.more)
    }
}
