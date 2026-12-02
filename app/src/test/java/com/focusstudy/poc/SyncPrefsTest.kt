package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The companion look travels as a tiny "prefs" record, and only after the person picked one. */
class SyncPrefsTest {
    private fun build(avatar: Int?) = SyncPayload.build(
        emptyList(), emptyList(), emptyList(), emptyMap(), 1_000L, LifeSyncSnapshot(avatarKind = avatar)
    )

    @Test fun neverChosenSendsNothing() {
        assertTrue(build(null).data.getValue("prefs").isEmpty())
    }

    @Test fun chosenLookIsSent() {
        val rec = build(2).data.getValue("prefs").single()
        assertEquals("avatar", rec["id"])
        assertEquals(2, rec["avatar"])
    }

    @Test fun pullAppliesARemoteChoice() {
        val incoming = mapOf(
            "prefs" to listOf(mapOf<String, Any>("id" to "avatar", "avatar" to 1, "updatedAt" to 5_000L))
        )
        val plan = SyncApply.plan(emptyMap(), emptyMap(), incoming)
        assertEquals(1, plan.upserts.getValue("prefs").size)
    }
}
