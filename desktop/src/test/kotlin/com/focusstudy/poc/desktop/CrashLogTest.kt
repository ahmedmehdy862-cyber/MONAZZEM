package com.focusstudy.poc.desktop

import java.nio.file.Files
import java.time.Instant
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class CrashLogTest {
    @Test
    fun recordsTypeAndLocationButNotTheMessage() {
        val dir = Files.createTempDirectory("crash").toFile()
        CrashLog.record(IllegalStateException("secret note text"), "main", dir, Instant.parse("2026-12-01T10:00:00Z"))
        val text = CrashLog.read(dir)
        assertTrue(text.contains("java.lang.IllegalStateException"))
        assertTrue(text.contains("2026-12-01T10:00:00Z"))
        assertTrue(!text.contains("secret note text"))
    }

    @Test
    fun staysBoundedAndClears() {
        val dir = Files.createTempDirectory("crash").toFile()
        repeat(3000) { CrashLog.record(RuntimeException("x"), "t", dir) }
        assertTrue(CrashLog.file(dir).length() < 400_000)
        CrashLog.clear(dir)
        assertEquals("", CrashLog.read(dir))
    }
}
