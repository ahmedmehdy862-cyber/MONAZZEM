package com.focusstudy.poc

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live probe for the v36 sync fix (contract §1–§3), against the real /api/sync
 * with FRESH test accounts only — never Ahmed's account.
 *
 * Runs in emulator-qa (connectedDebugAndroidTest, API 30 + 34) after the
 * SyncLiveTestSupport harness fix; it proves, end to end on a real server:
 *  1) register→push: with auto-sync already enabled, registering the account
 *     pushes pre-existing local tasks (pre-fix: register pushed nothing).
 *  2) enable→push: enabling auto-sync on a fresh device pulls then pushes.
 *  3) no collision: a second fresh device whose local task is ALSO row 1
 *     pushes it without overwriting the first device's tasks — wire ids are
 *     UUIDs, and the server ends up holding all three tasks.
 *
 * It wipes the local database mid-test to simulate the second device, so it
 * must run before SyncLiveSeedTest (alphabetical order does that) and it never
 * touches the shared sync-live-credentials.json file.
 */
@RunWith(AndroidJUnit4::class)
class SyncFixLiveProbeTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val uuidRegex =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    private companion object {
        const val TASK_A1 = "مهمة اختبار الإصلاح أ"
        const val TASK_A2 = "مهمة اختبار الإصلاح ب"
        const val TASK_B = "مهمة الجهاز الثاني — اختبار الإصلاح"
    }

    /** Server-side tasks, decrypted: (wire id, title). Wire ids are plaintext in the v2 envelope. */
    private fun serverTasks(profileId: String, passphrase: String): List<Pair<String, String>> {
        val raw = SyncLiveTestSupport.rawPull(profileId, passphrase)
        val array = raw.optJSONObject("data")?.optJSONArray("tasks") ?: return emptyList()
        val key = SyncCrypto.deriveKey(passphrase, profileId)
        val out = ArrayList<Pair<String, String>>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("id")
            if (obj.optInt("v", 1) == SyncCrypto.VERSION) {
                val fields = SyncCrypto.decryptRecord(key, "tasks", id, obj.optString("enc"))
                    ?: continue
                out.add(id to (fields["title"]?.toString().orEmpty()))
            } else {
                out.add(id to obj.optString("title"))
            }
        }
        return out
    }

    /** Polls the server until every expected title is present (or the deadline passes). */
    private fun awaitServerTitles(
        profileId: String,
        passphrase: String,
        expected: Set<String>,
        timeoutMs: Long = 180_000L
    ): List<Pair<String, String>> {
        val deadline = System.currentTimeMillis() + timeoutMs
        var last: List<Pair<String, String>> = emptyList()
        while (System.currentTimeMillis() < deadline) {
            last = runCatching { serverTasks(profileId, passphrase) }.getOrDefault(emptyList())
            if (expected.all { want -> last.any { it.second == want } }) return last
            Thread.sleep(5_000)
        }
        return last
    }

    @Test
    fun registerAndEnablePushWithoutCollision() {
        val passphrase = SyncLiveTestSupport.randomPassphrase()

        // Device A: auto-sync ON before the account even exists, then two local tasks.
        // Start from a clean local DB so the server holds only this probe's data
        // (the shared emulator DB still carries QA-test rows, which would make
        // the step-3 exact-set check fail on legitimate extra tasks).
        runCatching { StudyDb.resetForTest() }
        context.deleteDatabase("focus_study.db")
        val enableOutcome = AutoSync.setEnabled(context, true, passphrase)
        assertTrue(
            "enabling auto-sync needs a passphrase, got $enableOutcome",
            enableOutcome != AutoSync.EnableOutcome.NEEDS_PASSPHRASE
        )
        val db = StudyDb.get(context)
        db.insertTask(TASK_A1, 30, emptySet())
        db.insertTask(TASK_A2, 30, emptySet())

        // 1) register→push: handshake registers; register() sees auto-sync enabled
        // and triggers an immediate pull-then-push of the pre-existing tasks.
        val profileId = SyncLiveTestSupport.runLive(1_200_000) {
            SyncLiveTestSupport.handshake(context, passphrase)
        }
        val afterRegister = awaitServerTitles(profileId, passphrase, setOf(TASK_A1, TASK_A2))
        val syncState = AutoSyncState.get(context)
        android.util.Log.i(
            "SyncLiveDiag",
            "ProbeDiag after register: pendingPush=${syncState.pendingPush} " +
                "hasPulled=${syncState.hasPulled} lastAutoPushAt=${syncState.lastAutoPushAt} " +
                "lastAutoPullAt=${syncState.lastAutoPullAt} serverTasks=$afterRegister"
        )
        // Raw server state (no decryption): distinguishes "push never landed"
        // (revision 0) from "records present but undecryptable" (revision >= 1
        // with task ids) from "records absent" (revision >= 1, no task ids).
        val rawAfter = runCatching { SyncLiveTestSupport.rawPull(profileId, passphrase) }.getOrNull()
        val rawTasks = rawAfter?.optJSONObject("data")?.optJSONArray("tasks")
        val rawIds = (0 until (rawTasks?.length() ?: 0)).mapNotNull { rawTasks?.optJSONObject(it)?.optString("id") }
        android.util.Log.i(
            "SyncLiveDiag",
            "ProbeDiag raw server: revision=${rawAfter?.optLong("revision", -1)} " +
                "taskCount=${rawTasks?.length() ?: -1} taskIds=$rawIds " +
                "localTasks=${db.tasks().map { it.title to it.syncUuid }}"
        )
        assertTrue(
            "register did not push pre-existing tasks; server has $afterRegister",
            afterRegister.any { it.second == TASK_A1 } && afterRegister.any { it.second == TASK_A2 }
        )
        // Wire ids are UUIDs, not local row numbers.
        assertTrue(
            "server task ids are not UUIDs: $afterRegister",
            afterRegister.all { uuidRegex.matches(it.first) }
        )

        // 2) Second fresh device, same account: wipe everything local except the
        // profile id and the stored passphrase — a reinstall / a new phone.
        runCatching { StudyDb.resetForTest() }
        context.deleteDatabase("focus_study.db")
        context.getSharedPreferences("focus_sync_meta", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("focus_auto_sync", Context.MODE_PRIVATE).edit().clear().commit()
        AutoSync.resetForTest()
        val dbB = StudyDb.get(context)
        dbB.insertTask(TASK_B, 45, emptySet())
        val deviceBTask = dbB.tasks().single()
        assertEquals("fresh device task must be local row 1 (the old collision)", 1L, deviceBTask.id)

        // 3) enable→push on the fresh device: pulls device A's tasks first,
        // then pushes its own row-1 task under its own UUID.
        val enableB = AutoSync.setEnabled(context, true, passphrase)
        assertTrue(
            "re-enabling auto-sync needs a passphrase, got $enableB",
            enableB != AutoSync.EnableOutcome.NEEDS_PASSPHRASE
        )
        val allThree = awaitServerTitles(profileId, passphrase, setOf(TASK_A1, TASK_A2, TASK_B))
        val serverTitles = allThree.map { it.second }.toSet()
        assertTrue(
            "second device overwrote the first device's tasks (collision); server has $allThree",
            setOf(TASK_A1, TASK_A2, TASK_B).all { it in serverTitles }
        )
        assertEquals(
            "server task ids are not all distinct UUIDs: $allThree",
            3, allThree.map { it.first }.toSet().size
        )
        assertTrue(allThree.all { uuidRegex.matches(it.first) })

        // 4) Pull on device B: all three tasks coexist locally, each under its
        // own UUID — B's own row-1 task was not deleted by the pull.
        SyncLiveTestSupport.runLive {
            assertEquals(
                SyncAccount.Result.SUCCESS,
                SyncLiveTestSupport.retrySync("sync-pull-B") { SyncAccount.pull(context, passphrase) }
            )
        }
        val local = dbB.tasks()
        assertEquals(
            "device B must hold all three tasks after pull, has ${local.map { it.title }}",
            setOf(TASK_A1, TASK_A2, TASK_B),
            local.map { it.title }.toSet()
        )
        assertEquals(3, local.map { it.syncUuid }.toSet().size)
        assertNotEquals(
            "device B task lost its UUID identity",
            deviceBTask.syncUuid,
            local.first { it.title == TASK_A1 }.syncUuid
        )
    }
}
