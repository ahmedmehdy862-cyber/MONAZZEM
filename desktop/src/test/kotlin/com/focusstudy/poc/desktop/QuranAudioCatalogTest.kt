package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuranAudioCatalogTest {
    @Test fun everyCatalogUrlIsAllowed() {
        QuranAudioCatalog.reciters.forEach { assertTrue(it.id, QuranAudioCatalog.isAllowedUrl(it.base)) }
        QuranAudioCatalog.stations.forEach { assertTrue(it.id, QuranAudioCatalog.isAllowedUrl(it.url)) }
    }

    @Test fun idsAreUnique() {
        val ids = QuranAudioCatalog.reciters.map { it.id } + QuranAudioCatalog.stations.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun surahUrlIsPaddedAndBounded() {
        assertEquals("https://cdn.mp3quran.net/audio/mishary-alafasy/r1/001.mp3", QuranAudioCatalog.surahUrl("alafasy", 1))
        assertEquals("https://cdn.mp3quran.net/audio/mishary-alafasy/r1/114.mp3", QuranAudioCatalog.surahUrl("alafasy", 114))
        assertNull(QuranAudioCatalog.surahUrl("alafasy", 0))
        assertNull(QuranAudioCatalog.surahUrl("alafasy", 115))
        assertNull(QuranAudioCatalog.surahUrl("unknown", 1))
    }

    @Test fun rejectsForeignHostsAndPlainHttp() {
        assertFalse(QuranAudioCatalog.isAllowedUrl("http://cdn.mp3quran.net/a.mp3"))
        assertFalse(QuranAudioCatalog.isAllowedUrl("https://evil.example/a.mp3"))
        assertFalse(QuranAudioCatalog.isAllowedUrl("https://cdn.mp3quran.net@evil.example/a.mp3"))
        assertFalse(QuranAudioCatalog.isAllowedUrl("https://cdn.mp3quran.net.evil.example/a.mp3"))
    }

    @Test fun killSwitchRemovesItems() {
        try {
            QuranAudioCatalog.killed = setOf("alafasy", "r_mix")
            assertNull(QuranAudioCatalog.surahUrl("alafasy", 1))
            assertNull(QuranAudioCatalog.station("r_mix"))
            assertFalse(QuranAudioCatalog.activeReciters().any { it.id == "alafasy" })
        } finally {
            QuranAudioCatalog.killed = emptySet()
        }
    }

    @Test fun sizeLabel() {
        assertEquals("1 KB", QuranAudioCatalog.sizeLabel(1))
        assertEquals("2.0 MB", QuranAudioCatalog.sizeLabel(2 * 1048576L))
        assertEquals("؟", QuranAudioCatalog.sizeLabel(-1))
    }
}
