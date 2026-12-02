package com.focusstudy.poc.desktop

import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPrefsTest {
    @Test fun prefsIsAnEncryptedOnlyCollection() {
        assertTrue("prefs" in SyncProtocol.COLLECTIONS)
        assertTrue("prefs" in SyncProtocol.ENCRYPTED_ONLY)
    }
}
