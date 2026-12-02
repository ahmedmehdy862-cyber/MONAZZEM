package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {
    @Test fun versionOrdering() {
        assertTrue(UpdateCheck.isNewer("0.35.0", "0.36.0"))
        assertTrue(UpdateCheck.isNewer("0.35.9", "1.0.0"))
        assertFalse(UpdateCheck.isNewer("0.35.0", "0.35.0"))
        assertFalse(UpdateCheck.isNewer("0.36.0", "0.35.9"))
        assertFalse(UpdateCheck.isNewer("0.35.0", "garbage"))
    }

    @Test fun feedMustHaveAnHttpsMsiLink() {
        val ok = """{"windows":{"version":"0.36.0","downloadUrl":"https://example.com/a/MONAZZEM.msi","sizeBytes":123}}"""
        assertEquals("0.36.0", UpdateCheck.parseFeed(ok)?.version)
        assertNull(UpdateCheck.parseFeed("""{"windows":{"version":"0.36.0","downloadUrl":"http://example.com/a.msi"}}"""))
        assertNull(UpdateCheck.parseFeed("""{"windows":{"version":"0.36.0","downloadUrl":"https://example.com/a.exe"}}"""))
        assertNull(UpdateCheck.parseFeed("""{"nothing":1}"""))
        assertNull(UpdateCheck.parseFeed("not json"))
    }

    @Test fun currentVersionIsReadFromTheBuild() {
        assertNotNull(UpdateCheck.currentVersion())
        assertTrue(UpdateCheck.currentVersion().matches(Regex("""\d+\.\d+\.\d+""")))
    }
}
