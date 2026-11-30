package com.focusstudy.poc

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * الاختبار الحي — الدفع الدوري من الهاتف (للفحص الدوري في ويندوز).
 *
 * يعمل على محاكي API 34 جديد في CI (workflow sync-auto-live-test.yml،
 * مهمة android-periodic-push) بالتوازي مع مهمة ويندوز: يقرأ بيانات اعتماد
 * ملف الاختبار نفسه (التي صدّرها SyncAutoPushLiveTest كمصنّف)، يفعّل
 * المزامنة التلقائية، ثم يضيف مهمة بعنوان ثابت. يراقب الخادم حتى تصل
 * المهمة بالدفع التلقائي (بعد مهلة الهدوء 30 ث)؛ وإن لم تصل خلال 180
 * ثانية، يدفع مرة واحدة يدويًا ويسجّل ذلك بصراحة في ملف الحالة، حتى
 * يبقى فحص ويندوز الدوري حاسمًا (مهمة على الخادم قبل موعد السحب
 * الدوري) مع معرفة أي مسار أوصلها.
 *
 * لا يمس حساب أحمد إطلاقًا — نفس ملف الاختبار المعزول من المهمة الأولى.
 */
@RunWith(AndroidJUnit4::class)
class SyncPeriodicPushLiveTest {

    companion object {
        const val PERIODIC_TITLE = "AUTO-PERIODIC-PROBE"
        const val STATUS_FILE = "sync-periodic-status.json"
    }

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** فحص خام للخادم (v2 + فك تشفير)، مثل SyncAutoPushLiveTest. */
    private fun serverTaskTitles(profileId: String, passphrase: String): Pair<Long, Set<String>> {
        val key = SyncCrypto.deriveKey(passphrase, profileId)
        val payload = JSONObject()
            .put("action", "pull")
            .put("profileId", profileId)
            .put("passphrase", passphrase)
            .put("syncVersion", SyncCrypto.SYNC_VERSION)
        val response = SyncLiveTestSupport.retryHttp("sync-v2-pull") {
            TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
        }
        val json = JSONObject(response)
        val revision = json.optLong("revision", -1L)
        val titles = mutableSetOf<String>()
        val tasks = json.optJSONObject("data")?.optJSONArray("tasks")
        if (tasks != null) {
            for (i in 0 until tasks.length()) {
                val env = tasks.optJSONObject(i) ?: continue
                val id = env.optString("id")
                val enc = env.optString("enc")
                if (id.isBlank() || enc.isBlank()) continue
                val fields = SyncCrypto.decryptRecord(key, "tasks", id, enc) ?: continue
                (fields["title"] as? String)?.let { titles.add(it) }
            }
        }
        return revision to titles
    }

    private fun pollServerTitlesUntil(
        profileId: String,
        passphrase: String,
        wanted: String,
        timeoutMs: Long,
    ): Pair<Long, Set<String>> {
        val deadline = System.currentTimeMillis() + timeoutMs
        val seen = mutableSetOf<String>()
        var lastRevision = -1L
        while (true) {
            runCatching { serverTaskTitles(profileId, passphrase) }.onSuccess { (rev, titles) ->
                lastRevision = rev
                seen.addAll(titles)
                Log.i("SyncPeriodicPush", "poll rev=$rev titles=$titles wanted=$wanted")
                println("SyncPeriodicPush poll rev=$rev titles=$titles wanted=$wanted")
            }
            if (wanted in seen || System.currentTimeMillis() >= deadline) {
                return lastRevision to seen
            }
            Thread.sleep(15_000L)
        }
    }

    @Test
    fun periodicTaskPushesFromPhone() {
        // 1) نفس ملف الاختبار من المهمة الأولى (دُفع إلى /sdcard قبل التشغيل).
        val creds = SyncLiveTestSupport.readCredentials(context)
        val profileId = creds.getString("profileId")
        val passphrase = creds.getString("passphrase")
        UserIdentity.storeProfileId(context, profileId)
        println("SyncPeriodicPush profile=$profileId")

        // 2) تفعيل المزامنة التلقائية على هذا المحاكي الجديد.
        val outcome = AutoSync.setEnabled(context, true, passphrase)
        assertTrue(
            "setEnabled must succeed, got $outcome",
            outcome == AutoSync.EnableOutcome.ENABLED_ENCRYPTED ||
                outcome == AutoSync.EnableOutcome.ENABLED_SESSION_ONLY,
        )
        assertTrue(AutoSyncState.get(context).enabled)

        // 3) مهمة جديدة بعد التفعيل — كتابتها تُشعل الدفع التلقائي بعد الهدوء.
        val db = StudyDb.get(context)
        val taskId = db.insertTask(
            title = PERIODIC_TITLE,
            plannedMinutes = 15,
            blockedPackages = emptySet(),
            category = TaskCategory.PERSONAL,
        )
        assertTrue(db.tasks().any { it.id == taskId && it.title == PERIODIC_TITLE })

        // 4) مراقبة الخادم حتى 180 ثانية للدفع التلقائي.
        var (revision, seen) = pollServerTitlesUntil(profileId, passphrase, PERIODIC_TITLE, 180_000L)
        var pushPath = "auto"
        if (PERIODIC_TITLE !in seen) {
            // احتياط موثّق: دفعة يدوية واحدة حتى لا يفقد فحص ويندوز الدوري
            // مادته؛ تُسجَّل في الحالة فلا يُنسب الدفع التلقائي ما لم يحدث.
            println("SyncPeriodicPush auto-push did not deliver in 180s; one manual push")
            val manual = SyncLiveTestSupport.runLive {
                AutoSync.manualSync(context, isPush = true, passphrase)
            }
            assertEquals(SyncAccount.Result.SUCCESS, manual)
            val afterManual = pollServerTitlesUntil(profileId, passphrase, PERIODIC_TITLE, 120_000L)
            revision = afterManual.first
            seen = afterManual.second
            pushPath = "manual-fallback"
        }
        assertTrue(
            "periodic probe task must reach the server; saw $seen (rev $revision, path $pushPath)",
            PERIODIC_TITLE in seen,
        )
        println("SyncPeriodicPush DONE path=$pushPath rev=$revision titles=$seen")

        val status = JSONObject()
            .put("profileId", profileId)
            .put("periodicTitle", PERIODIC_TITLE)
            .put("pushPath", pushPath)
            .put("revision", revision)
        File(context.filesDir, STATUS_FILE).writeText(status.toString())
    }
}
