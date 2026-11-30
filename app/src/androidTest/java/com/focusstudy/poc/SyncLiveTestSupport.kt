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
     * معرّف التثبيت هو مفتاح الربط: ربط المالك M1 في `api/sync.js register`
     * يرفض بـ 403 profile_not_owner ما لم يطابق `uid` المرسل إلى /api/sync
     * معرّف المالك `owner.id` المخزّن في users blob — و`SyncAccount.register`
     * يرسل دائمًا `UserIdentity.id(context)`. لذلك يُرسَل هنا معرّف التثبيت
     * نفسه، لا معرّف عشوائي جديد (معرّف عشوائي كان يفشل كل جولات المصافحة
     * بـ REJECTED إلى الأبد، ثم يستنفد حدّ 10 محاولات تسجيل لكل IP فيتحول
     * الباقي إلى RATE_LIMITED — أثبت ذلك فحص حي مباشر). عند إعادة التسجيل
     * في جولة لاحقة يُقدَّم profileId السابق فيثبت الملكية به فيعيد الخادم
     * 200 بنفس profileId بدل 409 already_registered، ويعيد تأكيد الصف في
     * الـ blob.
     */
    fun registerTestProfile(context: Context, profileId: String? = null): String {
        val payload = JSONObject()
            .put("action", "register")
            .put("uid", UserIdentity.id(context))
            .put("name", "اختبار مزامنة حي")
            .put("profile", "general")
            .put("versionName", "0.34.0")
            .put("versionCode", 43)
        if (!profileId.isNullOrBlank()) payload.put("profileId", profileId)
        val response = retryHttp("messages-register") {
            TeamMessages.request("${TeamMessages.BASE}/api/messages", "POST", payload.toString())
        }
        val issued = JSONObject(response).optString("profileId")
        check(issued.isNotBlank()) { "messages register did not issue a profileId: $response" }
        check(UserIdentity.isValidProfileId(issued)) { "issued profileId is not a valid UUID: $issued" }
        Log.d("SyncLive", "registered test profile $issued")
        return issued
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
     *
     * تحمّل حدّ المعدّل: حدّ تسجيل /api/sync هو 10 محاولات فاشلة لكل
     * عنوان IP في 15 دقيقة، ومشغّلات CI الأخرى تتشارك عناوين الخروج
     * نفسها — فجولة قد تنتهي RATE_LIMITED لا لخطأ في هذا الفرع بل لأن
     * تشغيلًا آخر استنفد الحصة. عندها تنتظر المصافحة 6 دقائق قبل الجولة
     * التالية بدل الفشل فورًا (جولتان × 6 دقائق تغطيان نافذة 15 دقيقة
     * كاملة)؛ رفض 403 مستمر ما زال يفشل بعد الجولات الثلاث.
     */
    suspend fun handshake(context: Context, passphrase: String): String {
        // Fresh install identity per handshake: the server binds each sync
        // account to the install id (M1 owner binding), so a second handshake
        // in the same emulator run (probe, then seed) needs a fresh id — the
        // same id would 409 already_registered on messages register. Clearing
        // the identity prefs is exactly a fresh install: UserIdentity.id()
        // mints a new UUID on the next call, and registerTestProfile +
        // SyncAccount.register then agree on it.
        SecurePrefs.prefs(context, UserIdentity.PREFS).edit().clear().commit()
        var last: SyncAccount.Result = SyncAccount.Result.REJECTED
        var profileId: String? = null
        repeat(3) { round ->
            profileId = registerTestProfile(context, profileId)
            UserIdentity.storeProfileId(context, profileId!!)
            Log.d("SyncLive", "handshake round ${round + 1}/3 profile=$profileId")
            last = retrySyncRegister { SyncAccount.register(context, passphrase).result }
            if (last == SyncAccount.Result.SUCCESS) return profileId!!
            Log.w("SyncLive", "handshake round ${round + 1}/3 ended $last; fresh re-register")
            if (last == SyncAccount.Result.RATE_LIMITED && round < 2) {
                Log.w("SyncLive", "rate-limited; waiting 6 min for the 15-min register window before round ${round + 2}/3")
                delay(360_000)
            }
        }
        throw AssertionError("sync register never succeeded after 3 handshake rounds; last=$last")
    }

    /** سحب خام من الخادم (مستقل عن منطق التطبيق) — للتحقق أن البيانات وصلت فعلًا. */
    fun rawPull(profileId: String, passphrase: String): JSONObject {
        val payload = JSONObject()
            .put("action", "pull")
            .put("profileId", profileId)
            .put("passphrase", passphrase)
            // H1: بدون syncVersion=2 يعيد الخادم لقطة بلا مغلفات v2 (يجرّدها
            // لعملاء v1) فيبدو السحب فارغًا رغم وصول البيانات — خطأ كان
            // يُفشل المسبار والبذرة معًا.
            .put("syncVersion", SyncCrypto.SYNC_VERSION)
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

    /**
     * يفك تشفير لقطة مسحوبة خامًا: المجموعة ← (معرّف السلك، حقول السجل).
     * سجلات v2 تُفك بمفتاح الحساب؛ سجلات v1 (نص صريح) تُقرأ حقولها مباشرة.
     * سجل يتعذر فكه يُتخطى بهدوء مثل [SyncAccount] تمامًا.
     */
    fun decryptSnapshot(
        raw: JSONObject,
        profileId: String,
        passphrase: String,
    ): Map<String, List<Pair<String, Map<String, Any>>>> {
        val key = SyncCrypto.deriveKey(passphrase, profileId)
        val data = raw.optJSONObject("data") ?: return emptyMap()
        val out = LinkedHashMap<String, List<Pair<String, Map<String, Any>>>>()
        for (kind in SyncPayload.collections) {
            val array = data.optJSONArray(kind) ?: continue
            val records = ArrayList<Pair<String, Map<String, Any>>>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (obj.optInt("v", 1) == SyncCrypto.VERSION) {
                    val fields = SyncCrypto.decryptRecord(key, kind, id, obj.optString("enc")) ?: continue
                    records.add(id to fields)
                } else {
                    val fields = LinkedHashMap<String, Any>()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val field = keys.next()
                        if (field != "id" && field != "updatedAt" && field != "deleted") fields[field] = obj.get(field)
                    }
                    records.add(id to fields)
                }
            }
            out[kind] = records
        }
        return out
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
