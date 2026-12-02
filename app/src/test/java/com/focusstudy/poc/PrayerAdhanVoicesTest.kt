package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerAdhanVoicesTest {

    @Test
    fun `every voice is either bundled or carries download metadata`() {
        PrayerAdhanVoice.entries.forEach { voice ->
            if (voice.bundled) {
                assertEquals("${voice.key}: bundled voices keep no checksum", "", voice.sha256)
                assertEquals(0L, voice.sizeBytes)
            } else {
                assertTrue("${voice.key}: size recorded", voice.sizeBytes > 0)
                assertTrue(
                    "${voice.key}: sha256 is 64 lowercase hex",
                    voice.sha256.matches(Regex("[0-9a-f]{64}"))
                )
            }
        }
    }

    @Test
    fun `bundled set is the small offline core`() {
        val bundled = PrayerAdhanVoice.entries.filter { it.bundled }.map { it.key }
        assertEquals(listOf("default", "makkah", "misr"), bundled)
    }

    @Test
    fun `keys are unique and unknown keys fall back to default`() {
        assertEquals(PrayerAdhanVoice.entries.size, PrayerAdhanVoice.entries.map { it.key }.distinct().size)
        assertEquals(PrayerAdhanVoice.DEFAULT, PrayerAdhanVoice.from("no-such-voice"))
        assertEquals(PrayerAdhanVoice.DEFAULT, PrayerAdhanVoice.from(null))
    }

    @Test
    fun `resolved keeps ready voices and falls back otherwise`() {
        assertEquals(PrayerAdhanVoice.AFASY, PrayerAdhanVoice.resolved(PrayerAdhanVoice.AFASY, ready = true))
        assertEquals(PrayerAdhanVoice.DEFAULT, PrayerAdhanVoice.resolved(PrayerAdhanVoice.AFASY, ready = false))
        // Bundled voices never need the ready flag.
        assertEquals(PrayerAdhanVoice.MAKKAH, PrayerAdhanVoice.resolved(PrayerAdhanVoice.MAKKAH, ready = false))
    }

    @Test
    fun `download urls use the voice key on the files host`() {
        assertEquals(
            "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/adhan/afasy.mp3",
            AdhanVoiceDownloads.urlFor(PrayerAdhanVoice.AFASY)
        )
    }

    @Test
    fun `checksum verification is exact`() {
        val bytes = "abc".toByteArray()
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertTrue(AdhanVoiceDownloads.matchesExpected(bytes, 3, sha))
        assertFalse(AdhanVoiceDownloads.matchesExpected(bytes, 4, sha))
        assertFalse(AdhanVoiceDownloads.matchesExpected(bytes, 3, sha.replace('b', 'a')))
    }
}
