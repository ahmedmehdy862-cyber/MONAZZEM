package com.focusstudy.poc

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * دعم مشترك للاختبار الحي للمزامنة (SyncLive*Test).
 *
 * الاختبار الحي يعمل ضد نقطة النهاية الحية /api/sync على محاكي في CI،
 * بملف اختبار معزول جديد في كل تشغيل — لا يمس حساب أحمد الحقيقي إطلاقًا:
 * معرّف مستخدم عشوائي (uid) يُسجَّل عبر /api/messages فيُصدر الخادم
 * profileId جديدًا، ثم تُفعَّل المزامنة بكلمة مرور عشوائية. بيانات
 * الاعتماد تُكتب في ملف filesDir لتنتقل كمصنّف (artifact) بين مهمات
 * الـ workflow (أندرويد ← ويندوز ← أندرويد).
 *
 * ملاحظة: لا يُحذف ملف الاختبار من الخادم بعد التشغيل — لا توجد نقطة
 * حذف للحسابات؛ يبقى معزولًا ويحمل بيانات اصطناعية فقط (انظر
 * docs/sync-live-test.md).
 */
internal object SyncLiveTestSupport {

    const val CREDENTIALS_FILE = "sync-live-credentials.json"

    // قيم زرع مميزة يبحث عنها الاختبار في الطرف الآخر — لا تتداخل مع بيانات حقيقية.
    const val SEED_TASK_TITLE = "مهمة أندرويد — اختبار حي"
    const val SEED_TASK2_TITLE = "مهمة ثانية — اختبار حي"
    const val SEED_SUBJECT_NAME = "فيزياء — اختبار حي"
    const val SEED_TYPE_NAME = "مراجعة — اختبار حي"
    const val SEED_HABIT_NAME = "عادة اختبار حي"
    const val SEED_CALORIE_NAME = "أرز — اختبار حي"
    const val WINDOWS_TASK_TITLE = "مهمة ويندوز — اختبار حي"

    fun randomPassphrase(): String {
        val alphabet = ('a'..'z') + ('A'..'Z') + ('0'..'9')
        return (1..20).map { alphabet.random() }.joinToString("")
    }

    private fun randomUid(): String =
        "livetest-" + UUID.randomUUID().toString().replace("-", "").take(16)

    /**
     * يسجّل مستخدم اختبار جديد عبر /api/messages (نفس مصافحة التطبيق عند
     * أول تشغيل) ويعيد profileId الصادر من الخادم. يعيد المحاولة عند فشل
     * الشبكة العابر: دوال Vercel بلا خادم دائم تبدأ باردة أحيانًا، ومهلة
     * عميل التطبيق 6 ثوانٍ فقط — فمحاولة واحدة قد تنتهي قبل أن تستيقظ
     * الدالة، وهذا ليس فشل مزامنة.
     */
    fun registerTestProfile(): String {
        val payload = JSONObject()
            .put("action", "register")
            .put("uid", randomUid())
            .put("name", "اختبار مزامنة حي")
            .put("profile", "general")
            .put("versionName", "0.34.0")
            .put("versionCode", 43)
        val response = retryHttp("messages-register") {
            TeamMessages.request("${TeamMessages.BASE}/api/messages", "POST", payload.toString())
        }
        val profileId = JSONObject(response).optString("profileId")
        check(profileId.isNotBlank()) { "messages register did not issue a profileId: $response" }
        check(UserIdentity.isValidProfileId(profileId)) { "issued profileId is not a valid UUID: $profileId" }
        Log.d("SyncLive", "registered test profile $profileId")
        return profileId
    }

    /** يعيد المحاولة عند أي فشل شبكة عابر (مهلة، بدء بارد) — لا عند رفض صريح. */
    fun retryHttp(name: String, attempts: Int = 3, block: () -> String): String {
        var lastError: Exception? = null
        repeat(attempts) { attempt ->
            Log.d("SyncLive", "$name attempt ${attempt + 1}/$attempts")
            try {
                return block()
            } catch (error: Exception) {
                lastError = error
                Log.w("SyncLive", "$name attempt ${attempt + 1} failed: $error")
                if (attempt + 1 < attempts) Thread.sleep(10_000)
            }
        }
        throw lastError!!
    }

    /** يعيد محاولة عملية مزامنة ما دامت نتيجتها NETWORK_ERROR فقط. */
    suspend fun retrySync(
        name: String,
        attempts: Int = 3,
        block: suspend () -> SyncAccount.Result,
    ): SyncAccount.Result {
        var last: SyncAccount.Result = SyncAccount.Result.NETWORK_ERROR
        repeat(attempts) { attempt ->
            Log.d("SyncLive", "$name attempt ${attempt + 1}/$attempts")
            last = block()
            if (last != SyncAccount.Result.NETWORK_ERROR) return last
            Log.w("SyncLive", "$name attempt ${attempt + 1} -> NETWORK_ERROR")
            if (attempt + 1 < attempts) delay(10_000)
        }
        return last
    }

    /**
     * يعيد محاولة تسجيل المزامنة عند الرفض أيضًا — لسبب واحد محدد وموثّق:
     * مسجل المزامنة على الخادم (`api/sync.js register`) يتحقق من وجود
     * profileId في users blob الذي كتبه للتو تسجيل messages؛ وقراءة Blob
     * قد تعيد نسخة قديمة للحظات، فيرفض بـ 403 profile_unknown ثم يقبل
     * بعد ثوانٍ. هذا سباق انتشار خادم، لا خطأ مصادقة: كلمة مرور خاطئة
     * تبقى مرفوضة إلى الأبد، فإعادة المحاولة لا تخفي فشلًا حقيقيًا —
     * بل تمنح الانتشار حتى 60 ثانية ثم تفشل بصوت عالٍ. لا تُستخدم
     * لدفع/سحب (مصادقتهما على مخزن المزامنة نفسه، لا على users blob).
     */
    suspend fun retrySyncRegister(
        attempts: Int = 6,
        block: suspend () -> SyncAccount.Result,
    ): SyncAccount.Result {
        var last: SyncAccount.Result = SyncAccount.Result.REJECTED
        repeat(attempts) { attempt ->
            Log.d("SyncLive", "sync-register attempt ${attempt + 1}/$attempts")
            last = block()
            if (last == SyncAccount.Result.SUCCESS) return last
            Log.w("SyncLive", "sync-register attempt ${attempt + 1} -> $last")
            if (attempt + 1 < attempts) delay(10_000)
        }
        return last
    }

    /**
     * مصافحة كاملة: تسجيل messages ثم تسجيل المزامنة، مع إعادة المحاولة.
     *
     * جولة واحدة تكفي عادةً (التشغيل 45805805550: رفض ثم نجاح بعد 10
     * ثوانٍ). لكن التشغيل 45807585928 رُفض في 6 محاولات متتالية على مدى
     * 60 ثانية — فإما أن انتشار users blob تجاوز الدقيقة، أو أن صف
     * المستخدم ضاع أصلًا: `upsertUser` يقرأ ثم يكتب بلا تحكم تزامن،
     * فتسجيلان متزامنان (مستخدم حقيقي يفتح التطبيق أول مرة في اللحظة
     * نفسها) قد يكتب أحدهما فوق الآخر بناءً على قراءة قديمة فيفقد صف
     * الآخر. لذلك تعيد المصافحة التسجيل كاملًا بملف جديد حتى 3 جولات
     * (نحو 3 دقائق كحد أقصى): الجولة الجديدة تعيد تأكيد الصف في الـ
     * blob فتشفي الحالتين معًا. كلمة مرور خاطئة تبقى مرفوضة إلى الأبد
     * في كل جولة، فلا يخفي هذا فشل مصادقة حقيقيًا. يعيد profileId
     * النهائي الناجح، أو يرمي AssertionError بنتيجة آخر محاولة.
     */
    suspend fun handshake(context: Context, passphrase: String): String {
        var last: SyncAccount.Result = SyncAccount.Result.REJECTED
        repeat(3) { round ->
            val profileId = registerTestProfile()
            UserIdentity.storeProfileId(context, profileId)
            Log.d("SyncLive", "handshake round ${round + 1}/3 profile=$profileId")
            // إصلاح فرعي محلي (v36، المساعد — المرحلة 7/8): `register()` يعيد
            // `RegisterOutcome` لا `Result`؛ فكّ الغلاف بـ `.result` ليتطابق
            // مع توقيع `retrySyncRegister`. نفس الإصلاح موجود على فرع
            // `v36-sync-fixes-android` (السطر 168)؛ والإصلاح المشترك على
            // main ما زال مستحقًا من مسار المزامنة — لا يُعتمد على هذا هنا.
            last = retrySyncRegister { SyncAccount.register(context, passphrase).result }
            if (last == SyncAccount.Result.SUCCESS) return profileId
            Log.w("SyncLive", "handshake round ${round + 1}/3 ended $last; fresh re-register")
        }
        throw AssertionError("sync register never succeeded after 3 handshake rounds; last=$last")
    }

    /** سحب خام من الخادم (مستقل عن منطق التطبيق) — للتحقق أن البيانات وصلت فعلًا. */
    fun rawPull(profileId: String, passphrase: String): JSONObject {
        val payload = JSONObject()
            .put("action", "pull")
            .put("profileId", profileId)
            .put("passphrase", passphrase)
        val response = retryHttp("sync-raw-pull") {
            TeamMessages.request("${TeamMessages.BASE}/api/sync", "POST", payload.toString())
        }
        return JSONObject(response)
    }

    /**
     * تشخيص (يُطبع دائمًا بعد السحب وقبل الـ assertions): ماذا أعادت اللقطة
     * المسحوبة فعلًا من الخادم، وماذا في القاعدة المحلية بعدها — يحدد إن كان
     * الخلل في السحب أم في التطبيق. سحب خام مستقل عن منطق التطبيق (rawPull).
     * يظهر في system-out بتقرير XML (println) وفي logcat (Log.i) فيُصنَّف في
     * مصنّف sync-live-verify-logcat. لا يغيّر أي assertion.
     */
    fun dumpSyncDiag(profileId: String, passphrase: String, localTasks: List<StudyTask>) {
        val snapshot = runCatching { rawPull(profileId, passphrase) }.getOrNull()
        val snapArray = snapshot?.optJSONObject("data")?.optJSONArray("tasks")
        val snapLines = StringBuilder()
        if (snapArray == null) {
            snapLines.append("RAW_PULL_FAILED")
        } else {
            for (i in 0 until snapArray.length()) {
                val t = snapArray.optJSONObject(i) ?: continue
                snapLines.append("{id=${t.opt("id")} title=${t.optString("title")} ")
                snapLines.append("status=${t.optString("status")} updatedAt=${t.optLong("updatedAt")} ")
                snapLines.append("deleted=${t.optBoolean("deleted", false)}} ")
            }
        }
        val winInSnapshot = if (snapArray == null) false else
            (0 until snapArray.length()).any { snapArray.optJSONObject(it)?.optString("title") == WINDOWS_TASK_TITLE }
        val localLines = localTasks.joinToString(" ") {
            "{id=${it.id} title=${it.title} status=${it.status} isDone=${it.isDone}}"
        }
        val text = "SyncLiveDiag revision=${snapshot?.optLong("revision", -1L)} " +
            "snapshotTasks=${snapArray?.length() ?: -1} [$snapLines] " +
            "localTasks=${localTasks.size} [$localLines] " +
            "winInSnapshot=$winInSnapshot " +
            "winInLocal=${localTasks.any { it.title == WINDOWS_TASK_TITLE }}"
        println(text)
        Log.i("SyncLiveDiag", text)
    }

    fun writeCredentials(context: Context, credentials: JSONObject): File {
        val file = File(context.filesDir, CREDENTIALS_FILE)
        file.writeText(credentials.toString())
        return file
    }

    fun readCredentials(context: Context): JSONObject {
        val internal = File(context.filesDir, CREDENTIALS_FILE)
        val external = File(context.getExternalFilesDir(null), CREDENTIALS_FILE)
        val file = when {
            internal.exists() -> internal
            external.exists() -> external
            else -> error("sync-live-credentials.json not found (neither filesDir nor external files)")
        }
        return JSONObject(file.readText())
    }

    /** شبكة حقيقية + مهلة صريحة: runTest بساعة افتراضية لا يصلح لطلبات HTTP حية. */
    fun <T> runLive(timeoutMs: Long = 180_000, block: suspend () -> T): T = runBlocking {
        withTimeout(timeoutMs) { block() }
    }
}
