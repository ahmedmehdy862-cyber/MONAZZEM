package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateCheckFlagsTest {
    @Test fun absentSectionKeepsCurrentState() =
        assertNull(UpdateCheck.killedFromFeed("""{"packageName":"x"}"""))

    @Test fun knownIdsAreAcceptedAndUnknownDropped() {
        val json = """{"quranAudio":{"killed":["alafasy","r_alafasy","not_in_catalog","BAD ID!"]}}"""
        assertEquals(setOf("alafasy", "r_alafasy"), UpdateCheck.killedFromFeed(json))
    }

    @Test fun emptyArrayUnhidesEverything() =
        assertEquals(emptySet<String>(), UpdateCheck.killedFromFeed("""{"quranAudio":{"killed":[]}}"""))

    @Test fun malformedKilledKeepsCurrentState() =
        assertNull(UpdateCheck.killedFromFeed("""{"quranAudio":{"killed":42}}"""))

    @Test fun minSupportedWindowsParsed() {
        assertEquals("1.0.0", UpdateCheck.minSupportedWindows("""{"minSupportedWindows":"1.0.0"}"""))
        assertNull(UpdateCheck.minSupportedWindows("""{"minSupportedWindows":"soon"}"""))
        assertNull(UpdateCheck.minSupportedWindows("""{}"""))
    }
}
