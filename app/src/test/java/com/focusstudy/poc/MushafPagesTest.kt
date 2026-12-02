package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The embedded mushaf catalog: every page has integrity data and the juz map tiles 1..604. */
class MushafPagesTest {

    @Test fun catalogCoversEveryPageWithIntegrityData() {
        assertEquals(604, MushafPages.COUNT)
        assertEquals(604, MushafPages.PAGES.size)
        MushafPages.PAGES.forEachIndexed { i, page ->
            assertEquals(i + 1, page.number)
            assertTrue("page ${page.number} size", page.sizeBytes > 10_000L)
            assertEquals("page ${page.number} hash", 64, page.sha256.length)
        }
    }

    @Test fun juzRangesTileTheMushafWithoutGaps() {
        var expectedStart = 1
        for (juz in 1..30) {
            val range = MushafPages.juzRange(juz)
            assertEquals("juz $juz start", expectedStart, range.first)
            expectedStart = range.last + 1
        }
        assertEquals(605, expectedStart)
        assertEquals(1, MushafPages.juzOf(1))
        assertEquals(2, MushafPages.juzOf(22))
        assertEquals(30, MushafPages.juzOf(604))
    }
}
