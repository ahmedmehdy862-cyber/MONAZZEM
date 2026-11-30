package com.focusstudy.poc

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/**
 * الاختبار الحي — المزامنة التلقائية: هل يرفع الهاتف مهامه القديمة وحده؟
 *
 * يعمل على محاكي API 34 في CI (workflow sync-auto-live-test.yml) ضد نقطة
 * النهاية الحية /api/sync، بملف اختبار معزول جديد — لا يمس حساب أحمد إطلاقًا.
 * بلا واجهة: يعمل مباشرة مع StudyDb وAutoSync وSyncAccount، والمفتاح
 * «مزامنة تلقائية» يستدعي [AutoSync.setEnabled] نفسه بالضبط (انظر
 * SyncAccountScreen.kt:338)، فيختبر هذا الاختبار مسار المفتاح نفسه.
 *
 * يثبت بالفحص الحي (سحب خام v2 مستقل عن منطق التطبيق + فك تشفير):
 *  1) المزامنة التلقائية مطفأة افتراضيًا.
 *  2) تفعيلها لا يرفع المهام الموجودة قبل التفعيل (ولا يعلّمها معلّقة).
 *  3) تعديل مهمة قديمة بعد التفعيل يدفعها بعد مهلة الهدوء (30 ثانية).
 *  4) الرفع اليدوي «رفع البيانات» يرفع كل شيء.
 * ثم يصدّر بيانات الاعتماد وحالة المراقبة لمهمة ويندوز في الـ workflow.
 */
@RunWith(AndroidJUnit4::class)
class SyncAutoPushLiveTest {

    companion object {
        const val TASK_ONE_TITLE = "AUTO-SYNC-TASK-ONE"
        const val TASK_ONE_EDITED_TITLE = "AUTO-SYNC-TASK-ONE-EDITED"
        const val TASK_TWO_TITLE = "AUTO-SYNC-TASK-TWO"
        const val STATUS_FILE = "sync-auto-status.json"
    }

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * فحص خام للخادم، مستقل عن منطق مزامنة التطبيق: سحب مع syncVersion 2
     * ثم فك تشفير عناوين المهام بمفتاح الحساب. يعيد (المراجعة، عناوين
     * المهام على الخادم). لا يغيّر قاعدة الجهاز ولا حالة المزامنة.
     */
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

    /** يراقب الخادم حتى المهلة، ويعيد اتحاد كل ما شوهد + آخر مراجعة. */
    private fun pollServerTitles(
        profileId: String,
        passphrase: String,
        timeoutMs: Long,
        intervalMs: Long = 15_000L,
    ): Pair<Long, Set<String>> {
        val deadline = System.currentTimeMillis() + timeoutMs
        val seen = mutableSetOf<String>()
        var lastRevision = -1L
        while (true) {
            runCatching { serverTaskTitles(profileId, passphrase) }.onSuccess { (rev, titles) ->
                lastRevision = rev
                seen.addAll(titles)
                Log.i("SyncAutoPush", "poll rev=$rev titles=$titles")
                println("SyncAutoPush poll rev=$rev titles=$titles")
            }.onFailure {
                Log.w("SyncAutoPush", "poll failed: $it")
            }
            if (System.currentTimeMillis() >= deadline) return lastRevision to seen
            Thread.sleep(intervalMs)
        }
    }

    /** يراقب حتى ظهور عنوان معين أو انتهاء المهلة. */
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
                Log.i("SyncAutoPush", "poll-until rev=$rev titles=$titles wanted=$wanted")
                println("SyncAutoPush poll-until rev=$rev titles=$titles wanted=$wanted")
            }
            if (wanted in seen || System.currentTimeMillis() >= deadline) {
                return lastRevision to seen
            }
            Thread.sleep(15_000L)
        }
    }

    @Test
    fun preExistingTasksDoNotPushOnEnable() {
        val day = LocalDate.now().toString()
        val passphrase = SyncLiveTestSupport.randomPassphrase()

        // 1) ملف اختبار معزول جديد — لا يمس حساب أحمد إطلاقًا.
        // مهلة 25 دقيقة: المصافحة قد تنتظر نافذة محدد المعدل (15 دقيقة)
        // إن قُفل عنوان IP المشترك للعدّاء (التشغيل 46350596675).
        val profileId = try {
            SyncLiveTestSupport.runLive(1_500_000) {
                SyncLiveTestSupport.handshake(context, passphrase)
            }
        } catch (error: Throwable) {
            // مسار الفشل: اكتب حالة تشخيصية (سجل محاولات التسجيل) قبل
            // إعادة الرمي، حتى يصل السجل كمصنّف رغم فشل الاختبار.
            // + مسبار خام واحد بنفس حمولة SyncAccount.register بالضبط،
            // يسجّل رمز HTTP والجسم حرفيًا — لأن REJECTED وحدها لا تميّز
            // بين 400 و401 و403 (التشغيل 46352243793: 8/8 REJECTED بلا
            // سبب ظاهر، بينما المسبار اليدوي من خارج المحاكي نجح فورًا).
            val rawProbe = try {
                val probePayload = JSONObject()
                    .put("action", "register")
                    .put("profileId", UserIdentity.profileId(context))
                    .put("passphrase", passphrase)
                    .put("currentPassphrase", passphrase)
                    .put("uid", UserIdentity.id(context))
                val probeResponse = TeamMessages.request(
                    "${TeamMessages.BASE}/api/sync", "POST", probePayload.toString(),
                )
                JSONObject().put("status", 200).put("body", probeResponse)
            } catch (httpError: HttpStatusException) {
                JSONObject().put("status", httpError.status).put("body", httpError.body)
            } catch (probeError: Throwable) {
                JSONObject().put("status", -1).put("body", probeError.toString())
            }
            val attempts = org.json.JSONArray()
            SyncLiveTestSupport.lastRegisterAttempts.forEach { attempts.put(it) }
            val failure = JSONObject()
                .put("phase", "handshake-failed")
                .put("failure", error.toString())
                .put("registerAttempts", attempts)
                .put("rawRegisterProbe", rawProbe)
            File(context.filesDir, STATUS_FILE).writeText(failure.toString())
            println("SyncAutoPush HANDSHAKE FAILED: $error attempts=$attempts rawProbe=$rawProbe")
            throw error
        }
        assertEquals(profileId, UserIdentity.profileId(context))

        // 2) المزامنة التلقائية مطفأة افتراضيًا.
        val stateBefore = AutoSyncState.get(context)
        assertFalse("auto-sync must default OFF", stateBefore.enabled)
        assertFalse("nothing pending before any change", stateBefore.pendingPush)
        println("SyncAutoPush default: enabled=${stateBefore.enabled} pendingPush=${stateBefore.pendingPush}")

        // 3) مهمتان موجودتان قبل التفعيل.
        val db = StudyDb.get(context)
        val task1Id = db.insertTask(
            title = TASK_ONE_TITLE,
            plannedMinutes = 25,
            blockedPackages = emptySet(),
            category = TaskCategory.PERSONAL,
        )
        val task2Id = db.insertTask(
            title = TASK_TWO_TITLE,
            plannedMinutes = 30,
            blockedPackages = emptySet(),
            category = TaskCategory.PERSONAL,
        )
        assertTrue(db.tasks().any { it.id == task1Id && it.title == TASK_ONE_TITLE })
        assertTrue(db.tasks().any { it.id == task2Id && it.title == TASK_TWO_TITLE })

        // 4) تفعيل المزامنة التلقائية — نفس استدعاء المفتاح في الواجهة.
        val outcome = AutoSync.setEnabled(context, true, passphrase)
        assertTrue(
            "setEnabled must succeed, got $outcome",
            outcome == AutoSync.EnableOutcome.ENABLED_ENCRYPTED ||
                outcome == AutoSync.EnableOutcome.ENABLED_SESSION_ONLY,
        )
        assertTrue(AutoSyncState.get(context).enabled)
        assertFalse(
            "enabling must not mark pre-existing tasks pending",
            AutoSyncState.get(context).pendingPush,
        )
        println("SyncAutoPush enableOutcome=$outcome")

        // 5) انتظار 120 ثانية مع مراقبة الخادم: لا شيء قد يصل.
        val (revAfterEnable, seenAfterEnable) = pollServerTitles(profileId, passphrase, 120_000L)
        println("SyncAutoPush after-enable rev=$revAfterEnable titles=$seenAfterEnable")
        assertTrue(
            "enabling auto-sync must NOT push pre-existing tasks; server saw $seenAfterEnable (rev $revAfterEnable)",
            TASK_ONE_TITLE !in seenAfterEnable && TASK_TWO_TITLE !in seenAfterEnable,
        )

        // 6) تعديل مهمة قديمة بعد التفعيل — الدفع بعد مهلة الهدوء (30 ث).
        val task1 = db.tasks().first { it.id == task1Id }
        db.updateTask(task1.copy(title = TASK_ONE_EDITED_TITLE, plannedMinutes = 26))
        assertTrue(AutoSyncState.get(context).pendingPush)
        val (revAfterEdit, seenAfterEdit) = pollServerTitlesUntil(
            profileId, passphrase, TASK_ONE_EDITED_TITLE, 180_000L,
        )
        println("SyncAutoPush after-edit rev=$revAfterEdit titles=$seenAfterEdit")
        assertTrue(
            "edited pre-existing task must be pushed after the debounce; server saw $seenAfterEdit (rev $revAfterEdit)",
            TASK_ONE_EDITED_TITLE in seenAfterEdit,
        )

        // 7) الرفع اليدوي «رفع البيانات» يرفع كل شيء.
        val manual = SyncLiveTestSupport.runLive {
            AutoSync.manualSync(context, isPush = true, passphrase)
        }
        assertEquals(SyncAccount.Result.SUCCESS, manual)
        val (revAfterManual, seenAfterManual) = pollServerTitlesUntil(
            profileId, passphrase, TASK_TWO_TITLE, 120_000L,
        )
        println("SyncAutoPush after-manual rev=$revAfterManual titles=$seenAfterManual")
        assertTrue(
            "manual push must deliver every task; server saw $seenAfterManual (rev $revAfterManual)",
            TASK_ONE_EDITED_TITLE in seenAfterManual && TASK_TWO_TITLE in seenAfterManual,
        )

        // 8) تصدير بيانات الاعتماد + حالة المراقبة لمهمة ويندوز.
        val credentials = JSONObject()
            .put("profileId", profileId)
            .put("passphrase", passphrase)
            .put("day", day)
            .put("androidTaskId", task1Id)
        val credFile = SyncLiveTestSupport.writeCredentials(context, credentials)
        assertTrue(credFile.exists())
        fun titlesJson(titles: Set<String>): org.json.JSONArray {
            val arr = org.json.JSONArray()
            titles.forEach { arr.put(it) }
            return arr
        }
        val status = JSONObject()
            .put("profileId", profileId)
            .put("day", day)
            .put("toggleDefaultOff", true)
            .put("enableOutcome", outcome.name)
            .put("pendingPushAfterEnable", false)
            .put("revisionAfterEnable", revAfterEnable)
            .put("serverTitlesAfterEnable", titlesJson(seenAfterEnable))
            .put("editedTitle", TASK_ONE_EDITED_TITLE)
            .put("revisionAfterEdit", revAfterEdit)
            .put("serverTitlesAfterEdit", titlesJson(seenAfterEdit))
            .put("manualPushResult", manual.name)
            .put("revisionAfterManual", revAfterManual)
            .put("serverTitlesAfterManual", titlesJson(seenAfterManual))
            .put("taskOneEditedTitle", TASK_ONE_EDITED_TITLE)
            .put("taskTwoTitle", TASK_TWO_TITLE)
        File(context.filesDir, STATUS_FILE).writeText(status.toString())
        println("SyncAutoPush DONE revAfterEnable=$revAfterEnable revAfterEdit=$revAfterEdit revAfterManual=$revAfterManual")
    }
}
