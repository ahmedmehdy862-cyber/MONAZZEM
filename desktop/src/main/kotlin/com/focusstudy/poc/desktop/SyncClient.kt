package com.focusstudy.poc.desktop

import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * عميل المزامنة — نسخة ويندوز من SyncAccount/SyncPayload/SyncApply في :app.
 *
 * مصدر الحقيقة: ~/workspace/windows-sync-contract.md (المجموعات العشر،
 * أشكال السجلات، قاعدة الدمج §5، معرّفات ويندوز §7).
 *
 * نفس النقطة (POST /api/sync)، ونفس الأفعال الثلاثة (register/pull/push)،
 * ونفس القواعد:
 *  - الخادم: update-site/api/sync.js + lib/sync-store.js.
 *  - كلمة المرور تُرسل في جسم الطلب عبر HTTPS فقط، وتُحفظ على الجهاز
 *    في Windows Credential Manager حصرًا (لا ملف ولا قاعدة بيانات) —
 *    انظر WindowsCredentialStore؛ فتستعيدها المزامنة التلقائية عند الفتح.
 *  - الدمج last-write-wins لكل سجل؛ والطابع الزمني المتساوي يُبقي الصف
 *    المحلي، فلا يعتمد الترتيب على من يتكلم أخيرًا.
 *  - البصمات تُحفظ فقط بعد أن يقبل الخادم الـ push، فلا يبدو تغيير محلي
 *    مزامَنًا بينما فشل إرساله.
 *  - الملاحظات («نوتة») وملاحظات المهام وملاحظة المعاملة المالية لا تعبر
 *    السلك أبدًا: البنّاء ينسخ فقط الحقول التي يقبلها الخادم (العقد §3).
 *  - `wird_settings` و`fitness_profile` و`exercise_logs` والجلسات
 *    والأحداث والتذكيرات محلية فقط في هذا الإصدار من العقد (§6).
 *
 * لا اعتماديات HTTP خارجية: java.net.http.HttpClient من JDK فقط.
 */
object SyncProtocol {
    const val BASE_URL = "https://update-site-sigma.vercel.app"
    const val SYNC_PATH = "/api/sync"

    /** المجموعات العشر، بنفس ترتيب الخادم (COLLECTIONS) وأندرويد. */
    val COLLECTIONS: List<String> = listOf(
        "tasks", "subjects", "taskTypes",
        "habits", "habitLogs", "wirdLogs", "healthLogs", "transactions", "moodLogs", "calorieLogs",
    )
}

/**
 * سجل مزامنة واحد. الحقول كلها اختيارية إلا `id`، لأن كل مجموعة تستخدم
 * subset مختلفًا (العقد §3)؛ والخادم يبيّض ما لا يعرفه ويسقطه بصمت.
 * `day` هو مفتاح السجلات اليومية (wird/health/mood) وجزء من معرّف habitLogs.
 */
@Serializable
data class SyncRecord(
    val id: String,
    val title: String? = null,
    val name: String? = null,
    val minutes: Int? = null,
    val category: String? = null,
    val priority: Int? = null,
    val status: String? = null,
    val dueAt: Long? = null,
    val recurrence: String? = null,
    val subjectId: String? = null,
    val typeId: String? = null,
    val archived: Boolean? = null,
    val createdAt: Long? = null,
    val habitId: String? = null,
    val day: String? = null,
    val pages: Int? = null,
    val surah: String? = null,
    val weight: Double? = null,
    val sleepHours: Double? = null,
    val waterCups: Int? = null,
    val exerciseMinutes: Int? = null,
    val kind: String? = null,
    val amount: Double? = null,
    val mood: Int? = null,
    val calories: Int? = null,
    val updatedAt: Long = 0,
    val deleted: Boolean? = null,
)

@Serializable
data class SyncData(
    val tasks: List<SyncRecord> = emptyList(),
    val subjects: List<SyncRecord> = emptyList(),
    val taskTypes: List<SyncRecord> = emptyList(),
    val habits: List<SyncRecord> = emptyList(),
    val habitLogs: List<SyncRecord> = emptyList(),
    val wirdLogs: List<SyncRecord> = emptyList(),
    val healthLogs: List<SyncRecord> = emptyList(),
    val transactions: List<SyncRecord> = emptyList(),
    val moodLogs: List<SyncRecord> = emptyList(),
    val calorieLogs: List<SyncRecord> = emptyList(),
) {
    fun byKind(kind: String): List<SyncRecord> = when (kind) {
        "tasks" -> tasks
        "subjects" -> subjects
        "taskTypes" -> taskTypes
        "habits" -> habits
        "habitLogs" -> habitLogs
        "wirdLogs" -> wirdLogs
        "healthLogs" -> healthLogs
        "transactions" -> transactions
        "moodLogs" -> moodLogs
        "calorieLogs" -> calorieLogs
        else -> emptyList()
    }
}

@Serializable
data class SyncSnapshot(
    val revision: Long = 0,
    val updatedAt: Long = 0,
    val data: SyncData = SyncData(),
)

@Serializable
data class SyncRequest(
    val action: String,
    val profileId: String,
    val passphrase: String,
    val data: JsonElement? = null,
    val currentPassphrase: String? = null,
    /** H1: يعلن 2 عند push/pull فيستلم العميل المغلفات المشفرة. */
    val syncVersion: Int? = null,
    val recoveryCode: String? = null,
    /** Re-seal guard (design §2.2, Option A): refuse unless the server revision still matches. */
    val baseRevision: Long? = null,
)

@Serializable
data class RegisterResponse(val ok: Boolean = false, val created: Boolean = false)

/** The outcome of a link/activation, plus whether the account was created by this call. */
data class LinkResult(val outcome: SyncOutcome, val created: Boolean)

@Serializable
data class SyncStamp(val fingerprint: String, val updatedAt: Long, val deleted: Boolean = false)

@Serializable
data class LastSync(
    val at: Long,
    val revision: Long,
    val ok: Boolean,
    val message: String,
    /** مصدر آخر دورة ناجحة: "auto" (تلقائية) أو "manual" (زر «مزامنة الآن»). */
    val trigger: String = "manual",
    /** سجلات تغيّرت وخُتمت في آخر دورة ناجحة (رُفعت فعلًا). */
    val pushedCount: Int = 0,
    /** سجلات طُبّقت من السحب في آخر دورة (upserts + deletes). */
    val appliedCount: Int = 0,
    /** سجلات حُذفت بتومبستون وارد في آخر دورة. */
    val deletedCount: Int = 0,
    /** true إن تُخطّى الرفع لأن البصمات لم تتغيّر (v36-sync-fixes (e)). */
    val skippedPush: Boolean = false,
)

/** مصدر دورة المزامنة — للشارة الصادقة. */
enum class SyncTrigger { MANUAL, AUTO }

/**
 * هل آخر مزامنة ناجحة «قديمة»؟ أي مرّ عليها أكثر من دورة سحب كاملة
 * ([SYNC_STALE_AFTER_MS] = 15 دقيقة) بلا نجاح جديد.
 */
fun isSyncStale(last: LastSync, nowMs: Long): Boolean =
    last.ok && nowMs - last.at > SYNC_STALE_AFTER_MS

/**
 * نص الشارة الصادقة (v36-sync-fixes (c)) — دالة خالصة تُختبر وحدها.
 * لا «تمت المزامنة ✓» لاصقة أبدًا: تُظهر وقت آخر نجاح + مصدره
 * (تلقائية/يدوية) + الأعداد، وتُعلن القدم صراحةً بدل إخفائها.
 */
fun honestSyncText(last: LastSync, nowMs: Long): String {
    val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale("ar"))
        .format(java.util.Date(last.at))
    if (!last.ok) return "آخر محاولة $time: ${last.message}"
    val kind = if (last.trigger == "auto") "تلقائية" else "يدوية"
    val base = if (last.skippedPush) {
        "آخر مزامنة $kind $time — لا تغييرات جديدة"
    } else {
        "آخر مزامنة $kind $time — رُفع ${last.pushedCount}، طُبّق ${last.appliedCount}"
    }
    return if (isSyncStale(last, nowMs)) {
        "$base — قديمة (آخر نجاح منذ أكثر من 15 دقيقة)"
    } else {
        base
    }
}

/**
 * حارس «السحب قبل أول دفع» (عقد v36 §2): لا دفع قبل سحب ناجح واحد
 * على الأقل على هذا الجهاز. دورة `syncNow` تسحب قبل الدفع في الدالة
 * نفسها أصلًا، فالفحص اليوم غير قابل للوصول من مسارها — لكنه يجعل
 * القاعدة صريحة وقابلة للاختبار، ويحرس أي مسار دفع مستقل يُضاف
 * لاحقًا. العلامة `has_pulled` محفوظة في `sync_meta` (نفس الاسم في
 * أندرويد) فتعيش عبر إعادة التشغيل، ولا تُمسح إلا بحذف الحساب/الأختام.
 * الدفع اليدوي معفى من الحارس (عقد §2) — ودورة `syncNow` تسحب أولًا
 * على أي حال، فالإعفاء لا يغيّر سلوكها.
 */
class PullBeforePushGuard(private val repo: DesktopRepository) {
    fun markPulled() {
        repo.putSyncMeta("has_pulled", "1")
    }

    fun canPush(): Boolean = repo.syncMeta("has_pulled") == "1"
}

sealed interface SyncOutcome {
    data class Ok(val snapshot: SyncSnapshot?) : SyncOutcome
    data class Error(val message: String, val status: Int = 0) : SyncOutcome
}

class SyncClient(
    private val baseUrl: String = SyncProtocol.BASE_URL,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .build()

    /**
     * الربط بحساب موجود — بكلمة مروره الحالية فقط، أبدًا بكلمة مختلفة.
     *
     * إصلاح جذري لمسار الربط: الخادم (`update-site/api/sync.js`) يرفض
     * `register` لحساب موجود بلا `currentPassphrase` صحيح (401) — وأندرويد
     * لا يقع فيه لأنه يسجّل مرة واحدة عند إنشاء الحساب، بينما ويندوز
     * يستدعي `register` عند كل ربط. فربط ويندوز الأول لحساب سُجّل من
     * الهاتف كان يفشل بكلمة المرور الصحيحة نفسها. لذلك: عند 401 تُعاد
     * المحاولة مرة واحدة بـ currentPassphrase = passphrase نفسها — أي
     * «اربط بالحساب الموجود بكلمة مروره الحالية»؛ وتثبيت نفس القيمة عبر
     * setAccount لا يغيّرها. كلمة مرور خاطئة تفشل في المحاولتين معًا،
     * وحساب جديد ينجح من الأولى.
     *
     * تغيير كلمة المرور له مسار مخصص ([changePassphrase] + إعادة ختم) —
     * لا يمر من هنا أبدًا: إدخال كلمة جديدة في شاشة الدخول كان يغيّر
     * تجزئة المصادقة بلا إعادة ختم، فيكسر قراءة النسخة متى صارت مشفّرة
     * (v2، التصميم §2.3). لذلك لا يقبل `register` كلمة حالية مختلفة.
     */
    fun register(profileId: String, passphrase: String): LinkResult {
        val first = registerAttempt(profileId, passphrase, null)
        // ملاحظة: `first` هو LinkResult لا SyncOutcome — فحص `first is
        // SyncOutcome.Error` كان دائمًا false (حتى المترجم نبّه: "Check for
        // instance is always 'false'") فلم تُنفَّذ إعادة المحاولة عند 401 أبدًا.
        val error = first.outcome as? SyncOutcome.Error
        if (error != null && error.status == 401) {
            return registerAttempt(profileId, passphrase, passphrase)
        }
        return first
    }

    private fun registerAttempt(profileId: String, passphrase: String, currentPassphrase: String?): LinkResult {
        val body = json.encodeToString(
            SyncRequest("register", profileId, passphrase, currentPassphrase = currentPassphrase)
        )
        return when (val result = post(body)) {
            is PostResult.Ok -> {
                val response = runCatching {
                    json.decodeFromString<RegisterResponse>(result.body)
                }.getOrDefault(RegisterResponse(false))
                if (response.ok) LinkResult(SyncOutcome.Ok(null), response.created)
                else LinkResult(SyncOutcome.Error("تعذّر ربط الحساب"), false)
            }
            is PostResult.Failed -> LinkResult(SyncOutcome.Error(result.message, result.status), false)
        }
    }

    /**
     * تغيير كلمة المرور (التصميم §2.2، الخيار أ): يبدّل تجزئة المصادقة على
     * الخادم فقط. المتصل يحدّث الخزنة بعد النجاح — لا قبله أبدًا — ثم يعيد
     * الختم عبر [SyncService.reseal]. كلمة جديدة بلا الحالية تُرفض بـ 401.
     */
    fun changePassphrase(profileId: String, currentPassphrase: String, newPassphrase: String): SyncOutcome {
        val body = json.encodeToString(
            SyncRequest(
                "changePassphrase", profileId, newPassphrase,
                currentPassphrase = currentPassphrase,
            )
        )
        return when (val result = post(body)) {
            is PostResult.Ok -> {
                val ok = runCatching {
                    json.decodeFromString<RegisterResponse>(result.body).ok
                }.getOrDefault(false)
                if (ok) SyncOutcome.Ok(null) else SyncOutcome.Error("تعذّر تغيير كلمة المرور")
            }
            is PostResult.Failed -> SyncOutcome.Error(result.message, result.status)
        }
    }

    /** يخزّن تجزئة scrypt لكود استرداد على الخادم؛ الكود نفسه لا يُخزَّن أبدًا. */
    fun setRecoveryCode(profileId: String, passphrase: String, code: String): SyncOutcome {
        val normalized = SyncRecoveryCode.normalize(code)
        if (normalized.isEmpty()) return SyncOutcome.Error("كود الاسترداد غير صحيح الصيغة")
        val body = json.encodeToString(
            SyncRequest("setRecoveryCode", profileId, passphrase, recoveryCode = normalized)
        )
        return when (val result = post(body)) {
            is PostResult.Ok -> {
                val ok = runCatching {
                    json.decodeFromString<RegisterResponse>(result.body).ok
                }.getOrDefault(false)
                if (ok) SyncOutcome.Ok(null) else SyncOutcome.Error("تعذّر حفظ كود الاسترداد")
            }
            is PostResult.Failed -> SyncOutcome.Error(result.message, result.status)
        }
    }

    /**
     * استرداد بكود لمرة واحدة (التصميم §3.2): عند النجاح حذف الخادم الحساب
     * ونسخته، فيعيد المتصل التسجيل بكلمة جديدة ويرفع بيانات هذا الجهاز.
     */
    fun resetWithRecoveryCode(profileId: String, code: String): SyncOutcome {
        val normalized = SyncRecoveryCode.normalize(code)
        if (normalized.isEmpty()) return SyncOutcome.Error("كود الاسترداد غير صحيح الصيغة")
        val body = json.encodeToString(
            SyncRequest("reset", profileId, "", recoveryCode = normalized)
        )
        return when (val result = post(body)) {
            is PostResult.Ok -> {
                val ok = runCatching {
                    json.decodeFromString<RegisterResponse>(result.body).ok
                }.getOrDefault(false)
                if (ok) SyncOutcome.Ok(null) else SyncOutcome.Error("تعذّر الاسترداد")
            }
            is PostResult.Failed -> SyncOutcome.Error(result.message, result.status)
        }
    }

    fun pull(profileId: String, passphrase: String): SyncOutcome {
        val key = SyncCrypto.deriveKey(passphrase, profileId)
        val body = json.encodeToString(
            SyncRequest("pull", profileId, passphrase, syncVersion = SyncCrypto.SYNC_VERSION)
        )
        return when (val result = post(body)) {
            is PostResult.Ok -> runCatching {
                SyncOutcome.Ok(decodeSnapshot(result.body, key))
            }.getOrElse { SyncOutcome.Error("رد غير مفهوم من الخادم") }

            is PostResult.Failed -> SyncOutcome.Error(result.message, result.status)
        }
    }

    /**
     * نجاح الـ push يرجع اللقطة المدموجة (مع revision) لا علامة ok.
     * `baseRevision` حارس إعادة الختم (التصميم §2.2): يرفض الخادم بـ 409
     * إن تغيّرت المراجعة منذ أن قرأها العميل، فيعيد العميل السحب والمحاولة.
     */
    fun push(profileId: String, passphrase: String, data: SyncData, baseRevision: Long? = null): SyncOutcome {
        val key = SyncCrypto.deriveKey(passphrase, profileId)
        val body = json.encodeToString(
            SyncRequest(
                "push", profileId, passphrase,
                data = SyncPayload.toEnvelopeJson(key, data),
                syncVersion = SyncCrypto.SYNC_VERSION,
                baseRevision = baseRevision,
            )
        )
        return when (val result = post(body)) {
            is PostResult.Ok -> runCatching {
                SyncOutcome.Ok(decodeSnapshot(result.body, key))
            }.getOrElse { SyncOutcome.Error("رد غير مفهوم من الخادم") }

            is PostResult.Failed -> SyncOutcome.Error(result.message, result.status)
        }
    }

    /**
     * P-02: يحذف نسخة المزامنة وحساب المزامنة من الخادم نهائيًا
     * (مصادقة بكلمة المرور). كلمة المرور الخاطئة ترد 401 فيُترجم إلى
     * «بيانات الدخول غير صحيحة» عبر [post].
     */
    fun deleteAccount(profileId: String, passphrase: String): SyncOutcome {
        val body = json.encodeToString(SyncRequest("delete", profileId, passphrase))
        return when (val result = post(body)) {
            is PostResult.Ok -> {
                val ok = runCatching {
                    json.decodeFromString<RegisterResponse>(result.body).ok
                }.getOrDefault(false)
                if (ok) SyncOutcome.Ok(null) else SyncOutcome.Error("تعذّر حذف حساب المزامنة")
            }
            is PostResult.Failed -> SyncOutcome.Error(result.message)
        }
    }

    /**
     * H1: يفك لقطة واردة؛ سجلات v2 تُفكّ هنا (المفتاح مشتق من كلمة
     * المرور)، وسجل يتعذر فكه يُتخطى بهدوء ولا يكسر السحب كله؛ سجلات
     * v1 (نص صريح من عميل 0.34.0) تمر كما هي.
     */
    private fun decodeSnapshot(body: String, key: ByteArray): SyncSnapshot {
        val root = json.parseToJsonElement(body).jsonObject
        val revision = root["revision"]?.jsonPrimitive?.longOrNull ?: 0L
        val updatedAt = root["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
        val dataObj = root["data"]?.jsonObject ?: return SyncSnapshot(revision, updatedAt)
        val lists = LinkedHashMap<String, List<SyncRecord>>()
        for (kind in SyncProtocol.COLLECTIONS) {
            val arr = dataObj[kind]?.jsonArray ?: continue
            val records = ArrayList<SyncRecord>()
            var skipped = 0
            for (element in arr) {
                val obj = element.jsonObject
                if (obj["v"]?.jsonPrimitive?.intOrNull == SyncCrypto.VERSION) {
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: ""
                    val enc = obj["enc"]?.jsonPrimitive?.contentOrNull ?: ""
                    val fields = if (id.isBlank() || enc.isBlank()) null
                        else SyncCrypto.decryptRecord(key, kind, id, enc)
                    if (fields == null) {
                        skipped++
                        continue
                    }
                    val record = SyncPayload.toRecord(
                        id, fields, obj["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L
                    )
                    records.add(
                        if (obj["deleted"]?.jsonPrimitive?.booleanOrNull == true) {
                            record.copy(deleted = true)
                        } else {
                            record
                        }
                    )
                    continue
                }
                records.add(json.decodeFromJsonElement<SyncRecord>(element))
            }
            if (skipped > 0) println("SyncClient: skipped $skipped undecryptable v2 records in $kind")
            lists[kind] = records
        }
        return SyncSnapshot(
            revision, updatedAt,
            SyncData(
                tasks = lists["tasks"] ?: emptyList(),
                subjects = lists["subjects"] ?: emptyList(),
                taskTypes = lists["taskTypes"] ?: emptyList(),
                habits = lists["habits"] ?: emptyList(),
                habitLogs = lists["habitLogs"] ?: emptyList(),
                wirdLogs = lists["wirdLogs"] ?: emptyList(),
                healthLogs = lists["healthLogs"] ?: emptyList(),
                transactions = lists["transactions"] ?: emptyList(),
                moodLogs = lists["moodLogs"] ?: emptyList(),
                calorieLogs = lists["calorieLogs"] ?: emptyList(),
            )
        )
    }

    private sealed interface PostResult {
        data class Ok(val body: String) : PostResult
        data class Failed(val message: String, val status: Int = 0) : PostResult
    }

    private fun post(body: String): PostResult {
        val request = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + SyncProtocol.SYNC_PATH))
            .timeout(Duration.ofSeconds(30))
            .header("Content-Type", "application/json; charset=utf-8")
            .POST(HttpRequest.BodyPublishers.ofString(body, Charsets.UTF_8))
            .build()
        val response = try {
            http.send(request, HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
        } catch (_: Exception) {
            return PostResult.Failed("تعذّر الوصول إلى خادم المزامنة — تحقق من الاتصال")
        }
        if (response.statusCode() in 200..299) return PostResult.Ok(response.body())
        val error = response.body()
        return PostResult.Failed(
            when {
                response.statusCode() == 401 -> "بيانات الدخول غير صحيحة"
                response.statusCode() == 409 -> "تعارض في المراجعة — تغيّرت النسخة على الخادم؛ أعد المحاولة"
                response.statusCode() == 429 -> "محاولات كثيرة — أعد المحاولة بعد قليل"
                response.statusCode() == 503 -> "خدمة المزامنة غير متاحة الآن"
                error.contains("profile_unknown") -> "هذا الحساب غير معروف على الخادم"
                error.contains("profile_not_owner") -> "فعّل المزامنة من الهاتف أولًا — هذا الحساب لم يُنشَأ من هذا الجهاز"
                error.contains("invalid_passphrase") -> "كلمة المرور بين 10 و 200 حرف"
                error.contains("invalid_profile") -> "معرّف الحساب غير صالح"
                else -> "فشلت المزامنة (رمز ${response.statusCode()})"
            },
            status = response.statusCode(),
        )
    }
}

/**
 * بنّاء الحمولة — مرآة SyncPayload.kt في :app، حرفيًا في اصطلاح البصمة:
 * بصمة المحتوى القانونية = حقول السجل عدا `id`/`updatedAt`/`deleted`،
 * مرتبة بالمفتاح، والأرقام تُطبَّع (30 و30L و30.0 بصمة واحدة). نفس الدالة
 * تبصم السجل المحلي والسجل الوارد، فيعرف الدفع التالي أن سجلًا طُبّق من
 * الخادم لم يتغير، فلا يعيد ختمه بطابع جديد.
 *
 * حضور الحقول الاختيارية مطابق لأندرويد: createdAt فقط إن كان > 0،
 * وarchived فقط إن كان true، وdueAt/subjectId/typeId فقط عند وجودها،
 * وcategory في المعاملة فقط إن كانت غير فارغة. ملاحظة المعاملة لا تُنسخ
 * أبدًا (العقد §3.8 و§6).
 */
object SyncPayload {
    data class Built(val data: SyncData, val stamps: Map<String, SyncStamp>)

    /** بصمة قانونية — نفس SyncPayload.contentFingerprint في :app. */
    fun contentFingerprint(content: Map<String, Any>): String =
        content.entries
            .filter { (key, _) -> key != "id" && key != "updatedAt" && key != "deleted" }
            .sortedBy { (key, _) -> key }
            .joinToString("\u001f") { (key, value) -> "$key=${canonicalValue(value)}" }

    private fun canonicalValue(value: Any): String = when (value) {
        is Number -> {
            val asDouble = value.toDouble()
            if (asDouble.isFinite() && asDouble == kotlin.math.floor(asDouble) &&
                asDouble >= Long.MIN_VALUE.toDouble() && asDouble <= Long.MAX_VALUE.toDouble()
            ) {
                asDouble.toLong().toString()
            } else {
                value.toString()
            }
        }
        else -> value.toString()
    }

    /** خريطة حقول سجل وارد، كما وصلت من الخادم بعد التبييض — للتبصيم. */
    fun recordFields(record: SyncRecord): Map<String, Any> {
        val fields = LinkedHashMap<String, Any>()
        record.title?.let { fields["title"] = it }
        record.name?.let { fields["name"] = it }
        record.minutes?.let { fields["minutes"] = it }
        record.category?.let { fields["category"] = it }
        record.priority?.let { fields["priority"] = it }
        record.status?.let { fields["status"] = it }
        record.dueAt?.let { fields["dueAt"] = it }
        record.recurrence?.let { fields["recurrence"] = it }
        record.subjectId?.let { fields["subjectId"] = it }
        record.typeId?.let { fields["typeId"] = it }
        if (record.archived == true) fields["archived"] = true
        record.createdAt?.let { fields["createdAt"] = it }
        record.habitId?.let { fields["habitId"] = it }
        record.day?.let { fields["day"] = it }
        record.pages?.let { fields["pages"] = it }
        record.surah?.let { fields["surah"] = it }
        record.weight?.let { fields["weight"] = it }
        record.sleepHours?.let { fields["sleepHours"] = it }
        record.waterCups?.let { fields["waterCups"] = it }
        record.exerciseMinutes?.let { fields["exerciseMinutes"] = it }
        record.kind?.let { fields["kind"] = it }
        record.amount?.let { fields["amount"] = it }
        record.mood?.let { fields["mood"] = it }
        record.calories?.let { fields["calories"] = it }
        return fields
    }

    /**
     * H1: يحوّل لقطة محلية إلى مغلفات v2 ({id, updatedAt, v:2, enc})؛
     * المغلفات المحذوفة (tombstones) بلا محتوى فتُرسل عارية كما هي.
     * عميل v1 يقرأ فقط السجلات غير المشفرة (الخادم يجرّد المغلفات عنه).
     */
    fun toEnvelopeJson(key: ByteArray, data: SyncData): JsonObject {
        val out = LinkedHashMap<String, JsonElement>()
        for (kind in SyncProtocol.COLLECTIONS) {
            val arr = JsonArray(data.byKind(kind).map { record ->
                if (record.deleted == true) {
                    buildJsonObject {
                        put("id", record.id)
                        put("updatedAt", record.updatedAt)
                        put("deleted", true)
                    }
                } else {
                    val enc = SyncCrypto.encryptRecord(key, kind, record.id, recordFields(record))
                    buildJsonObject {
                        put("id", record.id)
                        put("updatedAt", record.updatedAt)
                        put("v", SyncCrypto.VERSION)
                        put("enc", enc)
                    }
                }
            })
            out[kind] = arr
        }
        return JsonObject(out)
    }

    /**
     * هل هذا معرّف مزامنة مهاجر صالح للتومبستون؟ (عقد §1.5: لا تومبستون
     * أبدًا لمعرّف رقمي قديم.) المجموعات الصفية تقبل UUID فقط؛ سجلات
     * العادات تقبل `<UUID>:<day>`؛ الأنواع واليومية معرّفها نفسه دائمًا.
     */
    fun isMigratedSyncId(kind: String, id: String): Boolean = when (kind) {
        "tasks", "subjects", "habits", "transactions", "calorieLogs" ->
            SyncUuids.isUuid(id)
        "habitLogs" -> SyncUuids.isUuid(id.substringBefore(':'))
        else -> true
    }

    /**
     * forceRefresh: يعيد ختم كل سجل حي بطابع `now` حتى لو لم يتغير محتواه — خطوة
     * إعادة الختم عند تغيير كلمة المرور (التصميم §2.2، الخيار أ): إعادة التشفير
     * بمفتاح جديد يجب أن تفوز على الخادم، وLWW كان سيُبقي النسخة المشفرة
     * بالمفتاح القديم عند تساوي الطابع الزمني، فبلا الرفع يُسقَط إعادة الختم بصمت.
     */
    fun build(
        repo: DesktopRepository,
        tracked: Map<String, SyncStamp>,
        nowInput: Long,
        forceRefresh: Boolean = false,
    ): Built {
        val now = maxOf(nowInput, (tracked.values.maxOfOrNull { it.updatedAt } ?: 0L) + 1L)
        val stamps = LinkedHashMap<String, SyncStamp>()
        val lists = LinkedHashMap<String, MutableList<SyncRecord>>()
        for (kind in SyncProtocol.COLLECTIONS) lists[kind] = ArrayList()

        // عقد §1.2: معرّف السلك هو UUID؛ والمراجع (subjectId/habitId)
        // تسافر UUID أيضًا. خرائط رقمي ← UUID للصفوف المحلية.
        val subjectUuidById: Map<Long, String> =
            repo.subjects().mapNotNull { s -> s.syncUuid?.let { s.id to it } }.toMap()
        val habitUuidById: Map<Long, String> =
            repo.allHabits().mapNotNull { h -> h.syncUuid?.let { h.id to it } }.toMap()
        fun wireId(rowId: Long, uuid: String?): String = uuid ?: rowId.toString()

        /** يبني سجلًا حيًا: id + حقول + ختم يُحفظ من tracked ما دام لم يتغير. */
        fun record(kind: String, id: String, fields: Map<String, Any>): SyncRecord {
            val updatedAt = stamp(tracked, "$kind:$id", contentFingerprint(fields), now, stamps, forceRefresh)
            return toRecord(id, fields, updatedAt)
        }

        for (task in repo.tasks()) {
            val fields = LinkedHashMap<String, Any>()
            fields["title"] = task.title
            fields["minutes"] = task.plannedMinutes
            fields["category"] = task.category
            fields["priority"] = task.priority
            fields["status"] = task.status
            fields["recurrence"] = task.recurrence
            task.dueAt?.let { fields["dueAt"] = it }
            task.subjectId?.let { fields["subjectId"] = subjectUuidById[it] ?: it.toString() }
            task.typeId?.let { fields["typeId"] = it }
            lists.getValue("tasks").add(record("tasks", wireId(task.id, task.syncUuid), fields))
        }
        for (subject in repo.subjects()) {
            lists.getValue("subjects").add(
                record("subjects", wireId(subject.id, subject.syncUuid), mapOf("name" to subject.name))
            )
        }
        for (type in repo.taskTypes()) {
            val fields = LinkedHashMap<String, Any>()
            fields["name"] = type.name
            if (type.archived) fields["archived"] = true
            lists.getValue("taskTypes").add(record("taskTypes", type.id, fields))
        }
        for (habit in repo.allHabits()) {
            val fields = LinkedHashMap<String, Any>()
            fields["name"] = habit.name
            if (habit.createdAt > 0) fields["createdAt"] = habit.createdAt
            if (habit.archived) fields["archived"] = true
            lists.getValue("habits").add(record("habits", wireId(habit.id, habit.syncUuid), fields))
        }
        for (log in repo.allHabitLogs()) {
            val habitUuid = habitUuidById[log.habitId] ?: log.habitId.toString()
            lists.getValue("habitLogs").add(
                record(
                    "habitLogs", "$habitUuid:${log.day}",
                    mapOf("habitId" to habitUuid, "day" to log.day),
                )
            )
        }
        for (log in repo.allWirdLogs()) {
            lists.getValue("wirdLogs").add(
                record(
                    "wirdLogs", log.day,
                    mapOf("day" to log.day, "pages" to log.pages, "surah" to log.surah),
                )
            )
        }
        for (log in repo.allHealthLogs()) {
            val fields = LinkedHashMap<String, Any>()
            fields["day"] = log.day
            log.weight?.let { fields["weight"] = it }
            log.sleepHours?.let { fields["sleepHours"] = it }
            fields["waterCups"] = log.waterCups
            fields["exerciseMinutes"] = log.exerciseMinutes
            lists.getValue("healthLogs").add(record("healthLogs", log.day, fields))
        }
        // ملاحظة المعاملة لا تُنسخ أبدًا — تبقى على جهازها، مثل ملاحظات المهام.
        for (tx in repo.allTransactions()) {
            val fields = LinkedHashMap<String, Any>()
            fields["kind"] = tx.kind
            fields["amount"] = tx.amount
            if (tx.category.isNotBlank()) fields["category"] = tx.category
            fields["day"] = tx.day
            if (tx.createdAt > 0) fields["createdAt"] = tx.createdAt
            lists.getValue("transactions").add(record("transactions", wireId(tx.id, tx.syncUuid), fields))
        }
        for (log in repo.allMoodLogs()) {
            lists.getValue("moodLogs").add(
                record("moodLogs", log.day, mapOf("day" to log.day, "mood" to log.mood))
            )
        }
        for (entry in repo.allCalorieLogs()) {
            val fields = LinkedHashMap<String, Any>()
            fields["day"] = entry.day
            fields["name"] = entry.name
            fields["calories"] = entry.calories
            if (entry.createdAt > 0) fields["createdAt"] = entry.createdAt
            lists.getValue("calorieLogs").add(record("calorieLogs", wireId(entry.id, entry.syncUuid), fields))
        }

        // شواهد حذف للسجلات التي كانت متعقَّبة واختفت محليًا — عقد §1.5:
        // تومبستون لمعرّف رقمي قديم ممنوع أبدًا، فيُبث فقط لمعرّف مهاجر.
        val live = stamps.keys.toSet()
        for ((key, previous) in tracked) {
            if (key in live || previous.deleted) continue
            val kind = key.substringBefore(':')
            val id = key.substringAfter(':')
            if (!isMigratedSyncId(kind, id)) continue
            val list = lists[kind] ?: continue
            list.add(SyncRecord(id = id, deleted = true, updatedAt = now))
            stamps[key] = SyncStamp(previous.fingerprint, now, deleted = true)
        }
        // أبقِ الشواهد القديمة في الحمولات التالية حتى يعرف عنها جهاز كان غائبًا —
        // للمهاجرة فقط؛ شواهد رقمية قديمة تُسقط بصمت.
        for ((key, previous) in tracked) {
            if (!previous.deleted || key in stamps) continue
            val kind = key.substringBefore(':')
            val id = key.substringAfter(':')
            if (!isMigratedSyncId(kind, id)) continue
            val list = lists[kind] ?: continue
            list.add(SyncRecord(id = id, deleted = true, updatedAt = previous.updatedAt))
            stamps[key] = previous
        }

        return Built(
            data = SyncData(
                tasks = lists.getValue("tasks"),
                subjects = lists.getValue("subjects"),
                taskTypes = lists.getValue("taskTypes"),
                habits = lists.getValue("habits"),
                habitLogs = lists.getValue("habitLogs"),
                wirdLogs = lists.getValue("wirdLogs"),
                healthLogs = lists.getValue("healthLogs"),
                transactions = lists.getValue("transactions"),
                moodLogs = lists.getValue("moodLogs"),
                calorieLogs = lists.getValue("calorieLogs"),
            ),
            stamps = stamps,
        )
    }

    private fun stamp(
        tracked: Map<String, SyncStamp>, key: String, fingerprint: String, now: Long,
        out: MutableMap<String, SyncStamp>, forceRefresh: Boolean = false,
    ): Long {
        val previous = tracked[key]
        val updatedAt = if (!forceRefresh && previous?.fingerprint == fingerprint && !previous.deleted) {
            previous.updatedAt
        } else {
            now
        }
        out[key] = SyncStamp(fingerprint, updatedAt)
        return updatedAt
    }

    /** يحوّل خريطة حقول إلى SyncRecord للسلك. */
    internal fun toRecord(id: String, fields: Map<String, Any>, updatedAt: Long): SyncRecord =
        SyncRecord(
            id = id,
            title = fields["title"] as? String,
            name = fields["name"] as? String,
            minutes = (fields["minutes"] as? Number)?.toInt(),
            category = fields["category"] as? String,
            priority = (fields["priority"] as? Number)?.toInt(),
            status = fields["status"] as? String,
            dueAt = (fields["dueAt"] as? Number)?.toLong(),
            recurrence = fields["recurrence"] as? String,
            subjectId = fields["subjectId"] as? String,
            typeId = fields["typeId"] as? String,
            archived = fields["archived"] as? Boolean,
            createdAt = (fields["createdAt"] as? Number)?.toLong(),
            habitId = fields["habitId"] as? String,
            day = fields["day"] as? String,
            pages = (fields["pages"] as? Number)?.toInt(),
            surah = fields["surah"] as? String,
            weight = (fields["weight"] as? Number)?.toDouble(),
            sleepHours = (fields["sleepHours"] as? Number)?.toDouble(),
            waterCups = (fields["waterCups"] as? Number)?.toInt(),
            exerciseMinutes = (fields["exerciseMinutes"] as? Number)?.toInt(),
            kind = fields["kind"] as? String,
            amount = (fields["amount"] as? Number)?.toDouble(),
            mood = (fields["mood"] as? Number)?.toInt(),
            calories = (fields["calories"] as? Number)?.toInt(),
            updatedAt = updatedAt,
        )
}

/**
 * مخطط تطبيق pull — مرآة SyncApply.plan في :app (العقد §5):
 * - الوارد أحدث من ختمنا لذلك المفتاح يفوز: upsert، أو حذف عند التومبستون.
 * - عند تساوي updatedAt يفوز المحلي؛ والدفع التالي يعيد تأكيده.
 * - سجل بلا ختم وبلا صف محلي يُطبَّق ويُعتمد ختمه كما هو.
 * - سجل بلا ختم وله صف محلي بمحتوى مطابق يعتمد الختم فقط (بلا كتابة)؛
 *   وإن اختلف المحتوى يُبقي المحلي — الدفع التالي يختمه بطابع جديد فيفوز
 *   على الخادم. بيانات محلية لم تُزامَن لا يُكتب فوقها pull أبدًا.
 * - أختام السجلات المطبَّقة تؤخذ من السجل الوارد (بصمته وupdatedAt)، ولا
 *   يعاد ختمها بـ now: هذا ما يمنع عودة صف حذفه تومبستون في الدفع التالي.
 */
object SyncApply {
    data class Plan(
        val upserts: Map<String, List<SyncRecord>>,
        val deletes: Map<String, List<String>>,
        val stamps: Map<String, SyncStamp>,
    )

    /**
     * إعادة كتابة المعرّفات الواردة عبر `sync_id_map` قبل التخطيط
     * (عقد §1.5): معرّف رقمي له خريطة ← يُستبدل بـ UUID؛ رقمي بلا
     * خريطة ← يُسقط السجل (جهاز لم يرحّل بعد؛ محتواه سيصل بـ UUID
     * لاحقًا، فالإسقاط لا يفقد شيئًا)؛ UUID/يوم بلا خريطة ← سجل جديد
     * من جهاز مهاجر، يُخطط عاديًا. الأنواع واليومية بلا إعادة كتابة
     * (معرّفها نفسه). مراجع المهام/سجلات العادات تُعاد كتابتها إلى
     * UUID أيضًا (عقد §1.2): مرجع مادة مجهول يُسقط المرجع لا السجل،
     * ومرجع عادة مجهول يُسقط السجل — والمجهول هنا يعني غير معروف
     * محليًا ولا وارد في اللقطة نفسها.
     */
    fun rewriteIncoming(repo: DesktopRepository, incoming: SyncData): SyncData {
        /** معرّف سجل: خريطة ← UUID، رقمي بلا خريطة ← null (إسقاط)، غيره ← كما هو. */
        fun rewriteRecordId(kind: String, id: String): String? {
            if (id.isEmpty()) return null
            repo.syncIdMapUuid(kind, id)?.let { return it }
            if (SyncUuids.isLegacyNumericId(id)) return null
            return id
        }

        /** مرجع مادة: UUID ← كما هو، رقمي له خريطة ← UUID، رقمي بلا خريطة ← null. */
        fun rewriteSubjectRef(subjectId: String?): String? {
            if (subjectId == null) return null
            if (SyncUuids.isUuid(subjectId)) return subjectId
            if (SyncUuids.isLegacyNumericId(subjectId)) {
                return repo.syncIdMapUuid("subjects", subjectId)
            }
            return subjectId
        }

        /** مرجع عادة: UUID ← كما هو، رقمي له خريطة ← UUID، رقمي بلا خريطة ← null. */
        fun rewriteHabitRef(habitId: String?): String? {
            if (habitId == null) return null
            if (SyncUuids.isUuid(habitId)) return habitId
            if (SyncUuids.isLegacyNumericId(habitId)) {
                return repo.syncIdMapUuid("habits", habitId)
            }
            return habitId
        }

        // المواد والعادات أولًا: مراجعهما في اللقطة نفسها «معروفة»
        // (عقد §1.2: المواد والعادات تُطبَّق قبل المهام وسجلاتها).
        val subjects = incoming.subjects.mapNotNull { record ->
            val id = rewriteRecordId("subjects", record.id) ?: return@mapNotNull null
            record.copy(id = id)
        }
        val knownSubjectUuids = subjects.map { it.id }.toSet()
        val habits = incoming.habits.mapNotNull { record ->
            val id = rewriteRecordId("habits", record.id) ?: return@mapNotNull null
            record.copy(id = id)
        }
        val knownHabitUuids = habits.map { it.id }.toSet()

        return SyncData(
            tasks = incoming.tasks.mapNotNull { record ->
                val id = rewriteRecordId("tasks", record.id) ?: return@mapNotNull null
                // مرجع مادة مجهول محليًا وليس في اللقطة نفسها ← يُسقط
                // المرجع لا السجل (عقد §1.2).
                val subjectId = rewriteSubjectRef(record.subjectId)?.takeIf { uuid ->
                    repo.subjectIdForSyncUuid(uuid) != null || uuid in knownSubjectUuids
                }
                record.copy(id = id, subjectId = subjectId)
            },
            subjects = subjects,
            taskTypes = incoming.taskTypes,
            habits = habits,
            habitLogs = incoming.habitLogs.mapNotNull { record ->
                val mappedId = repo.syncIdMapUuid("habitLogs", record.id)
                val habitUuid = if (mappedId != null) {
                    mappedId.substringBefore(':')
                } else {
                    val prefix = record.id.substringBefore(':')
                    if (SyncUuids.isLegacyNumericId(prefix)) {
                        return@mapNotNull null // سجل عادة رقمي بلا خريطة — إسقاط.
                    }
                    prefix
                }
                // عادة مجهولة محليًا وليست في اللقطة نفسها ← إسقاط (عقد §1.2).
                if (repo.habitIdForSyncUuid(habitUuid) == null && habitUuid !in knownHabitUuids) {
                    return@mapNotNull null
                }
                val newId = mappedId ?: record.id
                val habitId = rewriteHabitRef(record.habitId) ?: habitUuid
                record.copy(id = newId, habitId = habitId)
            },
            wirdLogs = incoming.wirdLogs,
            healthLogs = incoming.healthLogs,
            transactions = incoming.transactions.mapNotNull { record ->
                val id = rewriteRecordId("transactions", record.id) ?: return@mapNotNull null
                record.copy(id = id)
            },
            moodLogs = incoming.moodLogs,
            calorieLogs = incoming.calorieLogs.mapNotNull { record ->
                val id = rewriteRecordId("calorieLogs", record.id) ?: return@mapNotNull null
                record.copy(id = id)
            },
        )
    }

    /**
     * ترتيب التطبيق (عقد §1.2): المواد والأنواع والعادات قبل المهام
     * وسجلات العادات، حتى تُحل مراجع UUID عند تنفيذ الـ upsert.
     */
    private val APPLY_ORDER = listOf(
        "subjects", "taskTypes", "habits", "tasks", "habitLogs",
        "wirdLogs", "healthLogs", "transactions", "moodLogs", "calorieLogs",
    )

    fun plan(
        repo: DesktopRepository,
        tracked: Map<String, SyncStamp>,
        incomingRaw: SyncData,
    ): Plan {
        val incoming = rewriteIncoming(repo, incomingRaw)
        val upserts = LinkedHashMap<String, MutableList<SyncRecord>>()
        val deletes = LinkedHashMap<String, MutableList<String>>()
        val stamps = LinkedHashMap<String, SyncStamp>(tracked)
        val local = LocalContentMaps(repo)

        for (kind in APPLY_ORDER) {
            for (record in incoming.byKind(kind)) {
                val id = record.id
                if (id.isEmpty()) continue
                val key = "$kind:$id"
                val updatedAt = record.updatedAt
                val deleted = record.deleted == true
                val fingerprint = SyncPayload.contentFingerprint(SyncPayload.recordFields(record))
                val stamp = tracked[key]
                val localFields = local.fields(kind, id)

                val apply = when {
                    stamp != null -> updatedAt > stamp.updatedAt
                    localFields == null -> true
                    SyncPayload.contentFingerprint(localFields) == fingerprint -> {
                        // نفس المحتوى، وأول مرة نرى ختمه: نعتمد الختم بلا كتابة.
                        stamps[key] = SyncStamp(fingerprint, updatedAt)
                        false
                    }
                    else -> false // تغيير محلي غير مزامَن يفوز؛ الدفع التالي يختمه.
                }
                if (!apply) continue
                if (deleted) {
                    deletes.getOrPut(kind) { ArrayList() }.add(id)
                    stamps[key] = SyncStamp(fingerprint, updatedAt, deleted = true)
                } else {
                    upserts.getOrPut(kind) { ArrayList() }.add(record)
                    stamps[key] = SyncStamp(fingerprint, updatedAt)
                }
            }
        }
        return Plan(upserts = upserts, deletes = deletes, stamps = stamps)
    }

    /** خرائط محتوى السجلات المحلية (id + حقول، بلا updatedAt) للمقارنة. */
    private class LocalContentMaps(repo: DesktopRepository) {
        private val maps: MutableMap<String, MutableMap<String, Map<String, Any>>> =
            mutableMapOf<String, MutableMap<String, Map<String, Any>>>().apply {
            for (kind in SyncProtocol.COLLECTIONS) {
                put(kind, LinkedHashMap<String, Map<String, Any>>())
            }
            // عقد §1.2: المفاتيح والمراجع بصيغة السلك (UUID) حتى تتطابق
            // البصمات بين المحلي والوارد؛ والرقم القديم احتياط فقط.
            val subjectUuidById: Map<Long, String> =
                repo.subjects().mapNotNull { s -> s.syncUuid?.let { s.id to it } }.toMap()
            val habitUuidById: Map<Long, String> =
                repo.allHabits().mapNotNull { h -> h.syncUuid?.let { h.id to it } }.toMap()
            fun wireKey(rowId: Long, uuid: String?): String = uuid ?: rowId.toString()
            for (task in repo.tasks()) {
                val fields = LinkedHashMap<String, Any>()
                fields["title"] = task.title
                fields["minutes"] = task.plannedMinutes
                fields["category"] = task.category
                fields["priority"] = task.priority
                fields["status"] = task.status
                fields["recurrence"] = task.recurrence
                task.dueAt?.let { fields["dueAt"] = it }
                task.subjectId?.let { fields["subjectId"] = subjectUuidById[it] ?: it.toString() }
                task.typeId?.let { fields["typeId"] = it }
                getValue("tasks")[wireKey(task.id, task.syncUuid)] = fields
            }
            for (subject in repo.subjects()) {
                getValue("subjects")[wireKey(subject.id, subject.syncUuid)] = mapOf("name" to subject.name)
            }
            for (type in repo.taskTypes()) {
                val fields = LinkedHashMap<String, Any>()
                fields["name"] = type.name
                if (type.archived) fields["archived"] = true
                getValue("taskTypes")[type.id] = fields
            }
            for (habit in repo.allHabits()) {
                val fields = LinkedHashMap<String, Any>()
                fields["name"] = habit.name
                if (habit.createdAt > 0) fields["createdAt"] = habit.createdAt
                if (habit.archived) fields["archived"] = true
                getValue("habits")[wireKey(habit.id, habit.syncUuid)] = fields
            }
            for (log in repo.allHabitLogs()) {
                val habitUuid = habitUuidById[log.habitId] ?: log.habitId.toString()
                getValue("habitLogs")["$habitUuid:${log.day}"] =
                    mapOf("habitId" to habitUuid, "day" to log.day)
            }
            for (log in repo.allWirdLogs()) {
                getValue("wirdLogs")[log.day] =
                    mapOf("day" to log.day, "pages" to log.pages, "surah" to log.surah)
            }
            for (log in repo.allHealthLogs()) {
                val fields = LinkedHashMap<String, Any>()
                fields["day"] = log.day
                log.weight?.let { fields["weight"] = it }
                log.sleepHours?.let { fields["sleepHours"] = it }
                fields["waterCups"] = log.waterCups
                fields["exerciseMinutes"] = log.exerciseMinutes
                getValue("healthLogs")[log.day] = fields
            }
            for (tx in repo.allTransactions()) {
                val fields = LinkedHashMap<String, Any>()
                fields["kind"] = tx.kind
                fields["amount"] = tx.amount
                if (tx.category.isNotBlank()) fields["category"] = tx.category
                fields["day"] = tx.day
                if (tx.createdAt > 0) fields["createdAt"] = tx.createdAt
                getValue("transactions")[wireKey(tx.id, tx.syncUuid)] = fields
            }
            for (log in repo.allMoodLogs()) {
                getValue("moodLogs")[log.day] = mapOf("day" to log.day, "mood" to log.mood)
            }
            for (entry in repo.allCalorieLogs()) {
                val fields = LinkedHashMap<String, Any>()
                fields["day"] = entry.day
                fields["name"] = entry.name
                fields["calories"] = entry.calories
                if (entry.createdAt > 0) fields["createdAt"] = entry.createdAt
                getValue("calorieLogs")[wireKey(entry.id, entry.syncUuid)] = fields
            }
        }

        fun fields(kind: String, id: String): Map<String, Any>? = maps[kind]?.get(id)
    }

    /** تنفيذ المخطط على قاعدة البيانات المحلية. */
    fun execute(repo: DesktopRepository, plan: Plan) {
        for ((kind, ids) in plan.deletes) {
            for (id in ids) deleteLocal(repo, kind, id)
        }
        for ((kind, records) in plan.upserts) {
            for (record in records) upsertLocal(repo, kind, record)
        }
    }

    /**
     * حل معرّف سلك (UUID بعد الترحيل) إلى صف محلي؛ والرقم القديم إلى
     * نفسه. null إن لم يوجد الصف (سجل حُذف محليًا أصلًا، أو UUID مجهول).
     */
    private fun resolveRowId(repo: DesktopRepository, kind: String, id: String): Long? {
        if (SyncUuids.isUuid(id)) return when (kind) {
            "tasks" -> repo.taskIdForSyncUuid(id)
            "subjects" -> repo.subjectIdForSyncUuid(id)
            "habits" -> repo.habitIdForSyncUuid(id)
            "transactions" -> repo.transactionIdForSyncUuid(id)
            "calorieLogs" -> repo.calorieIdForSyncUuid(id)
            else -> null
        }
        return id.toLongOrNull()
    }

    /** حل مرجع مادة/عادة وارد (UUID) إلى صف محلي؛ مجهول ← null. */
    private fun resolveRefRowId(repo: DesktopRepository, kind: String, ref: String?): Long? {
        if (ref == null) return null
        if (SyncUuids.isUuid(ref)) return when (kind) {
            "subjects" -> repo.subjectIdForSyncUuid(ref)
            "habits" -> repo.habitIdForSyncUuid(ref)
            else -> null
        }
        return ref.toLongOrNull()
    }

    private fun deleteLocal(repo: DesktopRepository, kind: String, id: String) {
        when (kind) {
            "tasks" -> resolveRowId(repo, kind, id)?.let { repo.deleteTask(it) }
            "subjects" -> resolveRowId(repo, kind, id)?.let { repo.deleteSubject(it) }
            "taskTypes" -> repo.deleteTaskType(id)
            "habits" -> resolveRowId(repo, kind, id)?.let { repo.deleteHabit(it) }
            "habitLogs" -> {
                val prefix = id.substringBefore(':')
                val habitId = if (SyncUuids.isUuid(prefix)) {
                    repo.habitIdForSyncUuid(prefix)
                } else {
                    prefix.toLongOrNull()
                } ?: return
                val day = id.substringAfter(':', "")
                if (day.isNotEmpty()) repo.deleteHabitLog(habitId, day)
            }
            "wirdLogs" -> repo.deleteWirdLog(id)
            "healthLogs" -> repo.deleteHealthLog(id)
            "transactions" -> resolveRowId(repo, kind, id)?.let { repo.deleteTransaction(it) }
            "moodLogs" -> repo.deleteMoodLog(id)
            "calorieLogs" -> resolveRowId(repo, kind, id)?.let { repo.deleteCalorieEntry(it) }
        }
    }

    private fun upsertLocal(repo: DesktopRepository, kind: String, record: SyncRecord) {
        when (kind) {
            "tasks" -> {
                // سجل وارد بمعرّف UUID: صف محلي جديد بمعرّف سالب + UUID
                // محفوظ؛ أو تحديث الصف الموجود بالـ UUID نفسه.
                val localId = resolveRowId(repo, kind, record.id)
                val local = localId?.let { repo.task(it) }
                val done = record.status == "done"
                val completedAt = if (done) local?.completedAt ?: record.updatedAt else null
                // مرجع مادة مجهول يُسقط (عقد §1.2) لا أن يُخترع صف له.
                val subjectRowId = resolveRefRowId(repo, "subjects", record.subjectId)
                if (local == null) {
                    repo.insertTaskFromSync(
                        id = WindowsIds.next(), title = record.title.orEmpty(),
                        minutes = (record.minutes ?: 25).coerceIn(1, 720),
                        category = record.category ?: "study",
                        priority = (record.priority ?: 1).coerceIn(0, 3),
                        status = record.status ?: "todo",
                        dueAt = record.dueAt, recurrence = record.recurrence ?: "none",
                        subjectId = subjectRowId,
                        typeId = record.typeId, isDone = done,
                        createdAt = record.updatedAt, completedAt = completedAt,
                        syncUuid = record.id.takeIf { SyncUuids.isUuid(it) },
                    )
                } else {
                    repo.updateTaskFromSync(
                        id = local.id, title = record.title.orEmpty(),
                        minutes = (record.minutes ?: local.plannedMinutes).coerceIn(1, 720),
                        category = record.category ?: local.category,
                        priority = (record.priority ?: local.priority).coerceIn(0, 3),
                        status = record.status ?: local.status,
                        dueAt = record.dueAt, recurrence = record.recurrence ?: local.recurrence,
                        subjectId = subjectRowId, typeId = record.typeId, isDone = done, completedAt = completedAt,
                    )
                }
            }
            "subjects" -> {
                val name = record.name.orEmpty()
                if (name.isBlank()) return
                val localId = resolveRowId(repo, kind, record.id)
                if (localId == null) {
                    repo.insertSubjectFromSync(
                        WindowsIds.next(), name, record.updatedAt,
                        record.id.takeIf { SyncUuids.isUuid(it) },
                    )
                } else {
                    repo.updateSubjectFromSync(localId, name)
                }
            }
            "taskTypes" -> {
                val name = record.name.orEmpty()
                if (name.isBlank()) return
                if (repo.taskTypes().none { it.id == record.id }) {
                    repo.insertTaskTypeFromSync(record.id, name, record.archived == true)
                } else {
                    repo.updateTaskTypeFromSync(record.id, name, record.archived == true)
                }
            }
            "habits" -> {
                val name = record.name.orEmpty()
                if (name.isBlank()) return
                val localId = resolveRowId(repo, kind, record.id)
                if (localId == null) {
                    repo.insertHabitFromSync(
                        WindowsIds.next(), name, record.createdAt ?: record.updatedAt,
                        record.archived == true, record.id.takeIf { SyncUuids.isUuid(it) },
                    )
                } else {
                    repo.updateHabitFromSync(localId, name, record.archived == true)
                }
            }
            "habitLogs" -> {
                // id مشتق "<habitUuid>:<day>"؛ وإن غاب يُشتق من الحقلين.
                // عادة مجهولة تُسقط السجل كله (عقد §1.2).
                val habitId = resolveRefRowId(repo, "habits", record.habitId)
                    ?: record.id.substringBefore(':').let { prefix ->
                        if (SyncUuids.isUuid(prefix)) repo.habitIdForSyncUuid(prefix)
                        else prefix.toLongOrNull()
                    } ?: return
                val day = record.day ?: record.id.substringAfter(':', "")
                if (day.isEmpty()) return
                repo.insertHabitLogFromSync(habitId, day)
            }
            "wirdLogs" -> {
                val day = record.day ?: record.id
                val pages = (record.pages ?: 0).coerceIn(1, 604)
                repo.upsertWirdFromSync(day, pages, record.surah.orEmpty())
            }
            "healthLogs" -> {
                val day = record.day ?: record.id
                repo.upsertHealthFromSync(
                    HealthLog(
                        day = day,
                        weight = record.weight?.takeIf { it in 20.0..500.0 },
                        sleepHours = record.sleepHours?.takeIf { it in 0.0..24.0 },
                        waterCups = (record.waterCups ?: 0).coerceIn(0, 100),
                        exerciseMinutes = (record.exerciseMinutes ?: 0).coerceIn(0, 1440),
                    )
                )
            }
            "transactions" -> {
                val kind = record.kind ?: return
                if (kind != "income" && kind != "expense") return
                val amount = record.amount ?: return
                if (amount <= 0 || amount > 1e12) return
                val day = record.day ?: return
                val incomingUuid = record.id.takeIf { SyncUuids.isUuid(it) }
                val localId = resolveRowId(repo, "transactions", record.id)
                val existing = localId?.let { repo.transactionById(it) }
                if (existing == null) {
                    // الملاحظة لا تعبر السلك أبدًا: الوارد بلا note، والمحلي
                    // غير موجود أصلًا — تُحفظ فارغة. الصف المحلي جديد
                    // بمعرّف سالب + UUID الوارد.
                    repo.insertTransactionFromSync(
                        MoneyTransaction(
                            id = WindowsIds.next(), kind = kind, amount = amount,
                            category = record.category.orEmpty(), note = "",
                            day = day, createdAt = record.createdAt ?: record.updatedAt,
                            syncUuid = incomingUuid,
                        )
                    )
                } else {
                    // تحديث الحقول المتزامنة فقط؛ note المحلية لا تُمس.
                    repo.deleteTransaction(existing.id)
                    repo.insertTransactionFromSync(
                        existing.copy(
                            kind = kind, amount = amount,
                            category = record.category.orEmpty(), day = day,
                            syncUuid = incomingUuid ?: existing.syncUuid,
                        )
                    )
                }
            }
            "moodLogs" -> {
                val day = record.day ?: record.id
                val mood = (record.mood ?: 0).coerceIn(1, 5)
                repo.upsertMoodFromSync(day, mood)
            }
            "calorieLogs" -> {
                val day = record.day ?: return
                val name = record.name.orEmpty()
                if (name.isBlank()) return
                val calories = (record.calories ?: 0).coerceIn(1, 10000)
                val incomingUuid = record.id.takeIf { SyncUuids.isUuid(it) }
                val localId = resolveRowId(repo, "calorieLogs", record.id)
                val existing = localId?.let { repo.calorieEntryById(it) }
                if (existing == null) {
                    repo.insertCalorieFromSync(
                        CalorieEntry(
                            WindowsIds.next(), day, name, calories,
                            record.createdAt ?: record.updatedAt, incomingUuid,
                        )
                    )
                } else {
                    repo.deleteCalorieEntry(existing.id)
                    repo.insertCalorieFromSync(
                        CalorieEntry(
                            existing.id, day, name, calories, existing.createdAt,
                            incomingUuid ?: existing.syncUuid,
                        )
                    )
                }
            }
        }
    }
}

/** دورة «مزامنة الآن»: pull ← تخطيط وتطبيق ← push، مع حفظ البصمات بعد القبول فقط. */
class SyncService(
    private val repo: DesktopRepository,
    private val client: SyncClient = SyncClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val pullGuard = PullBeforePushGuard(repo)

    /** للاختبار: هل اكتمل سحب ناجح واحد على الأقل على هذا الجهاز؟ */
    fun hasPulledOnce(): Boolean = pullGuard.canPush()

    fun loadStamps(): Map<String, SyncStamp> =
        repo.syncMeta("stamps")?.let {
            runCatching { json.decodeFromString<Map<String, SyncStamp>>(it) }.getOrDefault(emptyMap())
        } ?: emptyMap()

    fun lastSync(): LastSync? =
        repo.syncMeta("last_sync")?.let {
            runCatching { json.decodeFromString<LastSync>(it) }.getOrNull()
        }

    private fun saveLastSync(value: LastSync) {
        repo.putSyncMeta("last_sync", json.encodeToString(value))
    }

    /**
     * H1 — تغيير كلمة مرور المزامنة: النسخة المخزنة على الخادم مشفرة
     * بالمفتاح القديم ولا يمكن فكها بالمفتاح الجديد (ولا استرجاعها من
     * الخادم أبدًا). الترتيب: (1) سحب بالمفتاح القديم فتصل أحدث نسخة
     * محليًا، (2) تغيير كلمة المرور على الخادم (changePassphrase)،
     * (3) رفع كل شيء معادًا تشفيره بالمفتاح الجديد وبطوابع زمنية جديدة
     * فيفوز على الخادم. البيانات المحلية لا تُفقد في أي خطوة؛ وإن فشل
     * التغيير على الخادم يبقى كل شيء كما هو.
     */
    fun changePassphrase(profileId: String, oldPassphrase: String, newPassphrase: String): SyncOutcome {
        val pulled = client.pull(profileId, oldPassphrase)
        val snapshot = when (pulled) {
            is SyncOutcome.Error -> {
                saveLastSync(LastSync(System.currentTimeMillis(), 0, false, pulled.message))
                return pulled
            }
            is SyncOutcome.Ok -> pulled.snapshot ?: SyncSnapshot()
        }
        pullGuard.markPulled() // عقد §2: أي سحب ناجح يعلّم has_pulled.
        val plan = SyncApply.plan(repo, loadStamps(), snapshot.data)
        SyncApply.execute(repo, plan)
        // Server-side password change (recovery-code track): the auth hash moves to the
        // new secret here; the re-encrypted push below follows.
        val changed = client.changePassphrase(profileId, oldPassphrase, newPassphrase)
        if (changed is SyncOutcome.Error) return changed
        val built = SyncPayload.build(repo, plan.stamps, System.currentTimeMillis(), forceRefresh = true)
        val pushed = client.push(profileId, newPassphrase, built.data)
        return when (pushed) {
            is SyncOutcome.Error -> {
                saveLastSync(LastSync(System.currentTimeMillis(), snapshot.revision, false, pushed.message))
                pushed
            }
            is SyncOutcome.Ok -> {
                repo.putSyncMeta("stamps", json.encodeToString(built.stamps))
                val revision = pushed.snapshot?.revision ?: snapshot.revision
                saveLastSync(LastSync(System.currentTimeMillis(), revision, true, "تم تغيير كلمة المرور وإعادة تشفير النسخة المزامَنة"))
                SyncOutcome.Ok(pushed.snapshot)
            }
        }
    }

    /**
     * P-02: يحذف حساب المزامنة من الخادم، ثم يمسح الأختام المحلية
     * فيبدأ أي ربط لاحق من جديد. البيانات المحلية على هذا الجهاز
     * لا تُمسّ — الحذف الشامل المحلي زر منفصل في التطبيق.
     */
    fun deleteAccount(session: SyncSession): SyncOutcome {
        val profileId = session.profileId ?: return SyncOutcome.Error("الحساب غير مرتبط")
        val passphrase = session.passphrase()
        if (passphrase.isBlank()) return SyncOutcome.Error("أدخل كلمة مرور المزامنة")
        val outcome = client.deleteAccount(profileId, passphrase)
        if (outcome is SyncOutcome.Ok) {
            repo.putSyncMeta("stamps", "{}")
            repo.putSyncMeta("has_pulled", "0") // عقد §2: حذف الحساب يمسح الحارس.
            saveLastSync(LastSync(System.currentTimeMillis(), 0, true, "حُذف حساب المزامنة من الخادم"))
        }
        return outcome
    }

    /**
     * إعادة الختم بعد تغيير كلمة المرور (التصميم §2.2، الخيار أ): سحب لقراءة أحدث
     * مراجعة، ثم دفع كل السجلات المحلية بختم +1ms ومع `baseRevision`؛ عند 409
     * يعيد السحب والمحاولة حتى ثلاث مرات. تُستدعى بعد أن حدّث المتصل الخزنة
     * بكلمة المرور الجديدة — لا قبلها أبدًا.
     */
    fun reseal(session: SyncSession): SyncOutcome {
        val profileId = session.profileId ?: return SyncOutcome.Error("الحساب غير مرتبط")
        val passphrase = session.passphrase()
        if (passphrase.isBlank()) return SyncOutcome.Error("أدخل كلمة مرور المزامنة")
        repeat(3) { attempt ->
            val pulled = client.pull(profileId, passphrase)
            val snapshot = when (pulled) {
                is SyncOutcome.Error -> return pulled
                is SyncOutcome.Ok -> pulled.snapshot ?: SyncSnapshot()
            }
            pullGuard.markPulled() // عقد §2: أي سحب ناجح يعلّم has_pulled.
            val plan = SyncApply.plan(repo, loadStamps(), snapshot.data)
            SyncApply.execute(repo, plan)
            val built = SyncPayload.build(repo, plan.stamps, System.currentTimeMillis(), forceRefresh = true)
            val pushed = client.push(profileId, passphrase, built.data, baseRevision = snapshot.revision)
            when (pushed) {
                is SyncOutcome.Ok -> {
                    repo.putSyncMeta("stamps", json.encodeToString(built.stamps))
                    val revision = pushed.snapshot?.revision ?: snapshot.revision
                    saveLastSync(LastSync(System.currentTimeMillis(), revision, true, "تمت المزامنة"))
                    return pushed
                }
                is SyncOutcome.Error -> {
                    if (pushed.status == 409 && attempt < 2) {
                        // كاتب متزامن سبقنا: نعيد السحب والختم من المراجعة الجديدة.
                    } else {
                        saveLastSync(LastSync(System.currentTimeMillis(), snapshot.revision, false, pushed.message))
                        return pushed
                    }
                }
            }
        }
        return SyncOutcome.Error("تعذّرت إعادة الرفع — ستكتمل مع المزامنة التالية")
    }

    /**
     * دورة مزامنة واحدة: pull ← تخطيط وتطبيق ← push (ما لم تتخطَّه (e)).
     *
     * (e) تخطّي الرفع عند ثبات البصمة: كانت كل دورة ترفع اللقطة كاملة
     * حتى بلا أي تغيير. الآن، إن لم يطبّق السحب شيئًا ولم يختم البناء
     * شيئًا جديدًا (`built.stamps == stampsBefore`)، يُتخطى الـ push
     * وتُسجَّل الدورة ناجحةً بـ `skippedPush = true`. أي تغيير محلي،
     * أو سجل وارد أحدث، أو تومبستون معلّق يغيّر خريطة البصمات فيُرفع
     * كالمعتاد. (d) الحارس: لا دفع قبل سحب ناجح — يُعلَّم هنا بعد كل
     * سحب ناجح ويُفحص قبل الدفع.
     */
    fun syncNow(session: SyncSession, trigger: SyncTrigger = SyncTrigger.MANUAL): SyncOutcome {
        val profileId = session.profileId ?: return SyncOutcome.Error("الحساب غير مرتبط")
        val passphrase = session.passphrase()
        if (passphrase.isBlank()) return SyncOutcome.Error("أدخل كلمة مرور المزامنة")
        // التزامن متسلسل لكل حساب (العقد §5): لا push وpull متوازيين أبدًا.
        val stampsBefore = loadStamps()
        val pulled = client.pull(profileId, passphrase)
        val snapshot = when (pulled) {
            is SyncOutcome.Error -> {
                saveLastSync(LastSync(System.currentTimeMillis(), 0, false, pulled.message, trigger = trigger.name.lowercase()))
                return pulled
            }
            is SyncOutcome.Ok -> pulled.snapshot ?: SyncSnapshot()
        }
        pullGuard.markPulled()
        val plan = SyncApply.plan(repo, stampsBefore, snapshot.data)
        SyncApply.execute(repo, plan)
        val appliedCount = plan.upserts.values.sumOf { it.size } + plan.deletes.values.sumOf { it.size }
        val deletedCount = plan.deletes.values.sumOf { it.size }
        val built = SyncPayload.build(repo, plan.stamps, System.currentTimeMillis())
        if (built.stamps == stampsBefore) {
            // لا تغييرات: السحب وحده كافٍ؛ الرفع كان سيعيد الحمولة نفسها.
            saveLastSync(
                LastSync(
                    System.currentTimeMillis(), snapshot.revision, true, "لا تغييرات جديدة",
                    trigger = trigger.name.lowercase(), pushedCount = 0,
                    appliedCount = appliedCount, deletedCount = deletedCount,
                    skippedPush = true,
                )
            )
            return SyncOutcome.Ok(snapshot)
        }
        if (!pullGuard.canPush()) {
            return SyncOutcome.Error("تعذّر الدفع قبل أول سحب ناجح — أعد المحاولة")
        }
        val pushedCount = built.stamps.count { (key, stamp) -> plan.stamps[key] != stamp }
        val pushed = client.push(profileId, passphrase, built.data)
        return when (pushed) {
            is SyncOutcome.Error -> {
                saveLastSync(LastSync(System.currentTimeMillis(), snapshot.revision, false, pushed.message, trigger = trigger.name.lowercase()))
                pushed
            }
            is SyncOutcome.Ok -> {
                // حُفظ البصمات بعد قبول الخادم فقط (قاعدة أندرويد نفسها).
                repo.putSyncMeta("stamps", json.encodeToString(built.stamps))
                val revision = pushed.snapshot?.revision ?: snapshot.revision
                saveLastSync(
                    LastSync(
                        System.currentTimeMillis(), revision, true, "تمت المزامنة",
                        trigger = trigger.name.lowercase(), pushedCount = pushedCount,
                        appliedCount = appliedCount, deletedCount = deletedCount,
                    )
                )
                SyncOutcome.Ok(pushed.snapshot)
            }
        }
    }
}
