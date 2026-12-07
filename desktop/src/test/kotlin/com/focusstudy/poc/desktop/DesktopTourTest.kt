package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopTourTest {
    @Test
    fun stepsAreCompleteAndClean() {
        val steps = DesktopTour.steps
        assertEquals(16, steps.size)
        steps.forEach { s ->
            assertTrue(s.title.isNotBlank() && s.body.isNotBlank())
            assertFalse("فراغ مزدوج في ${s.title}", s.body.contains("  "))
            assertFalse("فراغ قبل علامة في ${s.title}", s.body.contains(" ،") || s.body.contains(" ."))
            assertTrue("نهاية ${s.title}", s.body.endsWith("."))
        }
        assertEquals(steps.size, steps.map { it.title }.toSet().size)
    }
}
