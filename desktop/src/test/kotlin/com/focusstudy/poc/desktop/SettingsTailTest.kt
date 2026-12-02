package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTailTest {
    @Test
    fun keepsOnlyTheLastNonBlankLines() {
        val text = (1..100).joinToString("\n") { if (it % 10 == 0) "" else "line $it" }
        val tail = crashLogTail(text, 5).lines()
        assertEquals(5, tail.size)
        assertEquals("line 99", tail.last())
    }

    @Test
    fun emptyLogGivesEmptyTail() {
        assertEquals("", crashLogTail(""))
    }
}
