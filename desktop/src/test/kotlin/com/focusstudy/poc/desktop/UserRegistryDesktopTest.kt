package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserRegistryDesktopTest {
    private class MemStore : MetaStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String) { map[key] = value }
    }

    @Test fun nothingIsSentBeforeConsent() {
        val store = MemStore()
        var calls = 0
        assertFalse(UserRegistryDesktop.register(store, "uid-1", "0.35.0") { calls++; "{}" })
        assertEquals(0, calls)
    }

    @Test fun sendsNameAndVersionAfterConsentThenOnlyOnChange() {
        val store = MemStore()
        UserRegistryDesktop.accept(store, "أحمد")
        val sent = mutableListOf<String>()
        val post: (String) -> String? = { sent += it; """{"ok":true,"profileId":"11111111-1111-1111-1111-111111111111"}""" }
        assertTrue(UserRegistryDesktop.register(store, "uid-1", "0.35.0", post))
        assertTrue(UserRegistryDesktop.register(store, "uid-1", "0.35.0", post))
        assertEquals(1, sent.size)
        assertTrue(sent[0].contains("\"name\":\"أحمد\""))
        assertTrue(sent[0].contains("Windows 0.35.0"))
        // New version: one more call, carrying the stored profile id, same uid (an update, not a new record).
        assertTrue(UserRegistryDesktop.register(store, "uid-1", "0.36.0", post))
        assertEquals(2, sent.size)
        assertTrue(sent[1].contains("\"uid\":\"uid-1\""))
        assertTrue(sent[1].contains("11111111-1111-1111-1111-111111111111"))
    }

    @Test fun blankNameUsesTheDefaultAndDeleteStopsRegistration() {
        val store = MemStore()
        UserRegistryDesktop.accept(store, "  ")
        val sent = mutableListOf<String>()
        val post: (String) -> String? = { sent += it; """{"ok":true,"profileId":"11111111-1111-1111-1111-111111111111"}""" }
        UserRegistryDesktop.register(store, "uid-1", "0.35.0", post)
        assertTrue(sent[0].contains(UserRegistryDesktop.DEFAULT_NAME))
        assertTrue(UserRegistryDesktop.deleteRecord(store, "uid-1", post))
        assertTrue(sent.last().contains("\"action\":\"delete\""))
        val before = sent.size
        assertFalse(UserRegistryDesktop.register(store, "uid-1", "0.36.0", post))
        assertEquals(before, sent.size)
        UserRegistryDesktop.saveName(store, "سارة")
        assertTrue(UserRegistryDesktop.register(store, "uid-1", "0.36.0", post))
    }

    @Test fun consentIsVersionThree() {
        val store = MemStore()
        store.put(UserRegistryDesktop.KEY_CONSENT, "2")
        assertFalse(UserRegistryDesktop.consentAccepted(store))
        UserRegistryDesktop.accept(store, "")
        assertTrue(UserRegistryDesktop.consentAccepted(store))
    }
}
