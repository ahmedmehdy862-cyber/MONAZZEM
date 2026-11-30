package com.focusstudy.poc

import android.content.Context
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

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

    /**
     * يسجّل مستخدم اختبار جديد عبر /api/messages (نفس مصافحة التطبيق عند
     * أول تشغيل) ويعيد profileId الصادر من الخادم. يعيد المحاولة عند فشل
     * الشبكة العابر: دوال Vercel بلا خادم دائم تبدأ باردة أحيانًا، ومهلة
     * عميل التطبيق 6 ثوانٍ فقط — فمحاولة واحدة قد تنتهي قبل أن تستيقظ
     * الدالة، وهذا ليس فشل مزامنة.
     *
     * يجب أن يكون الـ uid هو معرّف التثبيت نفسه (UserIdentity.id) لا
     * عشوائيًا: مسجل المزامنة الحي يتحقق من الملكية (M1 H2) — عند أول
     * تسجيل يرفض بـ 403 profile_not_owner إن لم يكن الـ uid المرسل هو
     * مالك الصف في سجل المستخدمين. النسخة السابقة استخدمت uid عشوائيًا
     * ففشلت المصافحة بـ 8/8 REJECTED (التشغيلان 46352243793 و46353966618؛
     * المسبار الخام أثبت 403 profile_not_owner)، بينما التطبيق الحقيقي
     * يرسل معرّف التثبيت في التسجيلين معًا فيعمل. في جولة ثانية يعيد
     * الخادم الملف نفسه (upsert بالمفتاح id)، فيُعاد تسجيل المزامنة
     * لنفس الملف — وهذا مقصود.
     */
    fun registerTestProfile(context: Context): String {
        val payload = JSONObject()
            .put("action", "register")
            .put("uid", UserIdentity.id(context))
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

    /** سجل محاولات تسجيل المزامنة الأخيرة — يُكتب في ملف الحالة عند الفشل. */
    val lastRegisterAttempts = mutableListOf<String>()

    /**
     * يعيد محاولة تسجيل المزامنة عند الرفض أيضًا — لسبب واحد محدد وموثّق:
     * مسجل المزامنة على الخادم (`api/sync.js register`) يتحقق من وجود
     * profileId في users blob الذي كتبه للتو تسجيل messages؛ وقراءة Blob
     * قد تعيد نسخة قديمة للحظات، فيرفض بـ 403 profile_unknown ثم يقبل
     * بعد ثوانٍ. هذا سباق انتشار خادم، لا خطأ مصادقة: كلمة مرور خاطئة
     * تبقى مرفوضة إلى الأبد، فإعادة المحاولة لا تخفي فشلًا حقيقيًا —
     * بل تمنح الانتشار حتى دقيقتين ثم تفشل بصوت عالٍ. لا تُستخدم
     * لدفع/سحب (مصادقتهما على مخزن المزامنة نفسه، لا على users blob).
     *
     * ميزانية محدد المعدل (lib/sync-rate-limit.js): التسجيل مسموح بـ 10
     * محاولات فاشلة فقط لكل 15 دقيقة لكل عنوان IP — وكل 403 يستهلك خانة،
     * والنجاح وحده يصفّر العدّاد. لذلك: 4 محاولات فقط بفاصل 30 ثانية
     * (تغطي 120 ثانية وتحرق ≤4 خانات في الجولة)، حتى لا يقفل الاختبار
     * نفسه بنفسه؛ التشغيل 46350596675 أثبت أن 18 محاولة (6×3 جولات)
     * تتجاوز الميزانية فتنتهي بـ RATE_LIMITED.
     */
    suspend fun retrySyncRegister(
        attempts: Int = 4,
        block: suspend () -> SyncAccount.RegisterOutcome,
    ): SyncAccount.RegisterOutcome {
        var last: SyncAccount.RegisterOutcome =
            SyncAccount.RegisterOutcome(SyncAccount.Result.REJECTED, false)
        repeat(attempts) { attempt ->
            Log.d("SyncLive", "sync-register attempt ${attempt + 1}/$attempts")
            last = block()
            lastRegisterAttempts.add("attempt ${attempt + 1}/$attempts -> ${last.result}")
            Log.w("SyncLive", "sync-register attempt ${attempt + 1} -> ${last.result}")
            if (last.result == SyncAccount.Result.SUCCESS) return last
            if (attempt + 1 < attempts) delay(30_000)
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
     * الآخر. لذلك تعيد المصافحة التسجيل كاملًا بملف جديد حتى جولتين (كل
     * جولة 4 محاولات بفاصل 30 ثانية — نحو 4 دقائق إجمالًا): الجولة
     * الجديدة تعيد تأكيد الصف في الـ blob فتشفي الحالتين معًا. وإن
     * انتهت الجولتان بـ RATE_LIMITED، تنتظر نافذة محدد المعدل كاملة
     * (15 دقيقة) ثم جولة أخيرة واحدة — الطلبات المحظورة لا تستهلك
     * خانات. كلمة مرور خاطئة تبقى مرفوضة إلى الأبد في كل جولة، فلا
     * يخفي هذا فشل مصادقة حقيقيًا. يعيد profileId النهائي الناجح، أو
     * يرمي AssertionError بنتيجة آخر محاولة.
     */
    suspend fun handshake(context: Context, passphrase: String): String {
        lastRegisterAttempts.clear()
        var last: SyncAccount.RegisterOutcome =
            SyncAccount.RegisterOutcome(SyncAccount.Result.REJECTED, false)
        repeat(2) { round ->
            val profileId = registerTestProfile(context)
            UserIdentity.storeProfileId(context, profileId)
            Log.d("SyncLive", "handshake round ${round + 1}/2 profile=$profileId")
            last = retrySyncRegister { SyncAccount.register(context, passphrase) }
            if (last.result == SyncAccount.Result.SUCCESS) return profileId
            Log.w("SyncLive", "handshake round ${round + 1}/2 ended ${last.result}; fresh re-register")
        }
        if (last.result == SyncAccount.Result.RATE_LIMITED) {
            // محدد المعدل (10 فاشلة / 15 دقيقة / IP): الطلبات المحظورة لا
            // تستهلك خانات، فالانتظار نافذة كاملة ثم جولة واحدة أخيرة هو
            // الطريق الصحيح — لا إعادة تشغيل الـ workflow (ستصطدم بالنافذة
            // نفسها). التشغيل 46350596675 انتهى هكذا.
            Log.w("SyncLive", "handshake rate-limited; waiting out the 15-min limiter window")
            println("SyncLive handshake RATE_LIMITED — waiting 900s for the limiter window")
            delay(900_000)
            lastRegisterAttempts.add("--- after 900s limiter wait ---")
            val profileId = registerTestProfile(context)
            UserIdentity.storeProfileId(context, profileId)
            Log.d("SyncLive", "handshake final round profile=$profileId")
            last = retrySyncRegister { SyncAccount.register(context, passphrase) }
            if (last.result == SyncAccount.Result.SUCCESS) return profileId
        }
        throw AssertionError("sync register never succeeded after handshake rounds; last=$last")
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
