package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePackTest {
    @Test
    fun everyBuiltInPackPassesTheContrastGate() {
        val problems = ThemePacks.builtIn.flatMap { ThemePacks.contrastProblems(it) }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun idsAreUniqueAndLookupWorks() {
        val ids = ThemePacks.builtIn.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals("night", ThemePacks.byId("night")?.id)
        assertEquals(null, ThemePacks.byId("missing"))
    }
}
