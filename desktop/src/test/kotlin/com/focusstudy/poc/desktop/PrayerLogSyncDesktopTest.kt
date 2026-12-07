package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerLogSyncDesktopTest {
    @Test fun wireFormMatchesAndroid() {
        val entries = mapOf("fajr" to ("on_time" to true), "asr" to ("late" to false))
        val text = PrayerLogSyncDesktop.encode(entries)
        assertEquals("asr:late:0,fajr:on_time:1", text)
        assertEquals(entries.toSortedMap(), PrayerLogSyncDesktop.decode(text).toSortedMap())
        assertTrue(PrayerLogSyncDesktop.decode("junk,a:b").isEmpty())
    }

    @Test fun prayerLogIsAnEncryptedOnlyKind() {
        assertTrue("prayerLog" in SyncProtocol.COLLECTIONS)
        assertTrue("prayerLog" in SyncProtocol.ENCRYPTED_ONLY)
    }
}
