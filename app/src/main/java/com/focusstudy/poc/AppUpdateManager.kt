package com.focusstudy.poc

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime

/** نسخة ويندوز (MSI) للإصدار نفسه، عندما ينشرها الموجز؛ غيابها يعني لا نسخة ويندوز بعد. */
internal data class WindowsRelease(
    val downloadUrl: String,
    val version: String,
    val sizeBytes: Long
)

internal data class AppRelease(
    val packageName: String,
    val versionCode: Long,
    val versionName: String,
    val storeUrl: String,
    val releasePageUrl: String,
    val releaseNotes: String,
    /** رابط ملف APK المباشر من الموجز؛ فارغ إن لم ينشره الموجز بعد. */
    val apkUrl: String,
    /**
     * بصمة SHA-256 لملف APK كما نشرها الموجز (A9 — يضيفها الخادم في B9).
     * null/فارغة تعني موجزًا قديمًا بلا حقل: يُتخطى التحقق ولا يفشل الفحص.
     */
    val sha256: String? = null,
    /** نسخة ويندوز من الموجز؛ null عند غياب الحقل أو فساده (لا يفشل فحص التحديث). */
    val windows: WindowsRelease? = null,
    /**
     * الموجز طلب تحديثًا إجباريًا (`minSupportedVersionCode` أعلى من النسخة المثبتة):
     * تُعرض رسالة بارزة في شاشة التحديث — لا قفل للتطبيق.
     */
    val updateRequired: Boolean = false
)

internal sealed interface UpdateCheckResult {
    data object NotConfigured : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Available(val release: AppRelease) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult

    /** No connection: silent. The cached release, if any, is still safe to use and promote. */
    data object Offline : UpdateCheckResult
}

internal object AppUpdateManager {
    const val EXTRA_OPEN_UPDATES = "com.focusstudy.poc.OPEN_UPDATES"
    private const val ACTION_CHECK = "com.focusstudy.poc.CHECK_UPDATES"
    private const val FEED_PREFS = "focus_study_update_state"
    private const val NOTIFICATION_ID = 8201
    private const val REQUEST_CODE = 8202
    private const val CHECK_INTERVAL = 24 * 60 * 60 * 1000L
    private const val CHECK_THROTTLE = 6 * 60 * 60 * 1000L
    private const val MAX_FEED_BYTES = 64 * 1024

    fun configured(): Boolean = BuildConfig.UPDATE_FEED_URL.isNotBlank()

    suspend fun check(context: Context, manual: Boolean = false): UpdateCheckResult = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        if (!configured()) return@withContext UpdateCheckResult.NotConfigured

        // Offline-first: never hit the network when there is no validated connection. A manual tap
        // is still honoured so the person can retry, but it fails silently into the cache below.
        if (!manual && !OfflineFirst.isOnline(app)) return@withContext UpdateCheckResult.Offline

        val preferences = app.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && now - preferences.getLong("last_check_at", 0L) < CHECK_THROTTLE) {
            val cached = readCachedResult(app)
            if (cached is UpdateCheckResult.Available) notifyIfNeeded(app, cached.release)
            return@withContext cached
        }

        try {
            val feedUrl = URL(BuildConfig.UPDATE_FEED_URL)
            require(feedUrl.protocol.equals("https", ignoreCase = true)) { "مصدر التحديثات يجب أن يستخدم اتصالًا آمنًا (HTTPS)." }
            val connection = (feedUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val jsonText = try {
                val code = connection.responseCode
                if (code !in 200..299) error("تعذّر الوصول إلى مصدر التحديثات (HTTP $code).")
                if (connection.contentLengthLong > MAX_FEED_BYTES) error("ملف تحديثات أكبر من الحجم المسموح.")
                connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_FEED_BYTES) error("ملف تحديثات أكبر من الحجم المسموح.")
                        output.write(buffer, 0, count)
                    }
                    output.toString(Charsets.UTF_8.name())
                }
            } finally {
                connection.disconnect()
            }

            val json = JSONObject(jsonText)
            val packageName = json.getString("packageName")
            // A7: صياغة قابلة للتنفيذ بدل تشخيص المطور — المستخدم يعرف ماذا يفعل.
            require(packageName == app.packageName) {
                "ملف التحديث لا يخص هذا التطبيق. تأكد أنك حمّلت التحديث من داخل التطبيق أو من صفحة المتجر الرسمية، ثم اضغط «فحص الآن» لإعادة المحاولة."
            }
            val versionCode = json.getLong("versionCode")
            require(versionCode > 0) { "رقم إصدار غير صالح." }
            val releasePage = requireHttps(json.getString("releasePageUrl"), "صفحة الإصدار")
            val storeUrl = json.optString("storeUrl").trim().takeIf { it.isNotEmpty() }
                ?.let { requireHttps(it, "رابط المتجر") }.orEmpty()
            val release = AppRelease(
                packageName = packageName,
                versionCode = versionCode,
                versionName = json.optString("versionName", versionCode.toString()),
                storeUrl = storeUrl,
                releasePageUrl = releasePage,
                releaseNotes = json.optString("releaseNotes", "تحسينات وإصلاحات جديدة."),
                apkUrl = json.optString("apkUrl").trim().takeIf { it.isNotEmpty() }
                    ?.let { requireHttps(it, "رابط ملف التحديث") }.orEmpty(),
                sha256 = json.optString("sha256").trim().lowercase()
                    .takeIf { it.matches(Regex("[0-9a-f]{64}")) },
                windows = parseWindows(json)
            )

            preferences.edit()
                .putLong("last_check_at", now)
                .putString("latest_release", jsonText)
                .apply()
            applyContentFlags(app, json)
            val currentVersion = currentVersionCode(app)
            val flagged = release.copy(updateRequired = requiredFloor(json) > currentVersion)
            if (flagged.versionCode > currentVersion) {
                notifyIfNeeded(app, flagged)
                UpdateCheckResult.Available(flagged)
            } else {
                UpdateCheckResult.UpToDate
            }
        } catch (exception: Exception) {
            // A failed network call offline is not an error state; it is the normal offline path.
            if (!OfflineFirst.isOnline(app)) {
                NetworkRetryJob.schedule(app)
                UpdateCheckResult.Offline
            } else {
                UpdateCheckResult.Failed(exception.message?.take(160) ?: "تعذّر فحص التحديثات الآن.")
            }
        }
    }

    /** The last release the feed reported, even when the Android app is already up to date. */
    fun cachedRelease(context: Context): AppRelease? {
        val raw = context.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
            .getString("latest_release", null) ?: return null
        return runCatching { parseRelease(JSONObject(raw)) }.getOrNull()
    }

    private fun parseRelease(json: JSONObject): AppRelease = AppRelease(
        packageName = json.getString("packageName"),
        versionCode = json.getLong("versionCode"),
        versionName = json.optString("versionName", ""),
        storeUrl = json.optString("storeUrl").trim().takeIf { it.isNotEmpty() }
            ?.let { requireHttps(it, "رابط المتجر") }.orEmpty(),
        releasePageUrl = requireHttps(json.getString("releasePageUrl"), "صفحة الإصدار"),
        releaseNotes = json.optString("releaseNotes", "تحسينات وإصلاحات جديدة."),
        apkUrl = json.optString("apkUrl").trim().takeIf { it.isNotEmpty() }
            ?.let { requireHttps(it, "رابط ملف التحديث") }.orEmpty(),
        sha256 = json.optString("sha256").trim().lowercase()
            .takeIf { it.matches(Regex("[0-9a-f]{64}")) },
        windows = parseWindows(json)
    )

    private fun readCachedResult(context: Context): UpdateCheckResult {
        val raw = context.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
            .getString("latest_release", null) ?: return UpdateCheckResult.Failed("تعذّر قراءة نتيجة الفحص السابق.")
        return runCatching {
            val json = JSONObject(raw)
            applyContentFlags(context, json)
            val release = parseRelease(json)
            val flagged = release.copy(updateRequired = requiredFloor(json) > currentVersionCode(context))
            if (flagged.versionCode > currentVersionCode(context)) UpdateCheckResult.Available(flagged)
            else UpdateCheckResult.UpToDate
        }.getOrElse { UpdateCheckResult.Failed("تعذّر قراءة بيانات الإصدار المحفوظة.") }
    }

    /**
     * Reads the optional `quranAudio.killed` array from the feed: reciter/station IDs to hide
     * until the source is fixed, without an app update. Null when the feed carries no such
     * section (the current state is kept); an explicit empty array un-hides everything.
     * Never throws, and only IDs that exist in the catalog are accepted, so a bad feed
     * entry can never empty the catalog by accident.
     */
    fun killedFromFeed(json: JSONObject): Set<String>? = runCatching {
        val arr = json.optJSONObject("quranAudio")?.optJSONArray("killed") ?: return null
        (0 until arr.length())
            .mapNotNull { arr.optString(it).takeIf { id -> id.matches(Regex("[a-z0-9_]{2,40}")) } }
            .filter { id ->
                QuranAudioCatalog.reciters.any { it.id == id } || QuranAudioCatalog.stations.any { it.id == id }
            }
            .toSet()
    }.getOrNull()

    /** The feed's forced-update floor: versions below `minSupportedVersionCode` must update. */
    private fun requiredFloor(json: JSONObject): Long =
        runCatching { json.optLong("minSupportedVersionCode", 0L) }.getOrDefault(0L)

    /**
     * The feed's photo-pack manifest section (`photoPacks`, a `{packs:[…]}` object), kept raw.
     * Null when absent: the previous manifest stays. Validation happens at read time through
     * [PhotoPacks.parse], which drops any invalid pack.
     */
    fun photoPacksSection(json: JSONObject): String? = runCatching {
        json.getJSONObject("photoPacks").toString()
    }.getOrNull()

    // The manifest's own home on the assets host: jsDelivr first (raw is blocked on some
    // ISPs), raw as fallback. The feed's photoPacks section stays an admin override; when it
    // is absent (today's feed), the app fetches the manifest itself so the packs show in
    // Themes without waiting for a feed deploy.
    private val PHOTO_PACK_MANIFEST_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/monazzem-assets@main/packs/packs.json",
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/packs/packs.json"
    )

    /**
     * Fetches the photo-pack manifest straight from the assets host and persists it exactly
     * like the feed's section would. True when a valid, non-empty manifest was stored.
     * Blocking; belongs on Dispatchers.IO.
     */
    fun refreshPhotoPacksFromHost(app: Context): Boolean {
        for (url in PHOTO_PACK_MANIFEST_URLS) {
            val text = runCatching {
                val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = true
                try {
                    if (conn.responseCode !in 200..299) null
                    else conn.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                } finally {
                    conn.disconnect()
                }
            }.getOrNull() ?: continue
            if (PhotoPacks.parse(text).isNotEmpty()) {
                app.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
                    .edit().putString("photo_packs", text).apply()
                return true
            }
        }
        return false
    }

    /** The photo packs the last fetched feed published; empty until the feed carries them. */
    fun persistedPhotoPacks(context: Context): List<PhotoPack> =
        context.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
            .getString("photo_packs", null)
            ?.let { PhotoPacks.parse(it) } ?: emptyList()

    /** Applies the feed's content flags (kill switch, photo-pack manifest) and persists them for offline starts. */
    private fun applyContentFlags(app: Context, json: JSONObject) {
        val prefs = app.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
        killedFromFeed(json)?.let { killed ->
            prefs.edit().putString("quran_killed", killed.joinToString(",")).apply()
            QuranAudioCatalog.killed = killed
        }
        photoPacksSection(json)?.let { section ->
            prefs.edit().putString("photo_packs", section).apply()
        }
    }

    /** Applies the persisted kill switch at app start, before any network runs. */
    fun applyCachedContentFlags(context: Context) {
        val stored = context.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
            .getString("quran_killed", null) ?: return
        QuranAudioCatalog.killed = stored.split(',').filter { it.isNotBlank() }.toSet()
    }

    /**
     * Reads the optional `windows` object from the feed (`{downloadUrl, version, sizeBytes}`).
     * Never throws: a malformed object is the same as no Windows release, so a bad feed value
     * can never break the Android update check.
     */
    private fun parseWindows(json: JSONObject): WindowsRelease? = runCatching {
        val obj = json.optJSONObject("windows") ?: return null
        val downloadUrl = obj.optString("downloadUrl").trim().takeIf { it.isNotEmpty() }
            ?.let { requireHttps(it, "رابط نسخة ويندوز") } ?: return null
        val uri = Uri.parse(downloadUrl)
        require(uri.path.orEmpty().lowercase().endsWith(".msi")) { "رابط نسخة ويندوز يجب أن ينتهي بـ .msi." }
        val version = obj.optString("version").trim()
        require(Regex("""\d+\.\d+\.\d+""").matches(version)) { "رقم نسخة ويندوز غير صالح." }
        val sizeBytes = obj.optLong("sizeBytes", 0L)
        require(sizeBytes > 0) { "حجم نسخة ويندوز غير صالح." }
        WindowsRelease(downloadUrl = downloadUrl, version = version, sizeBytes = sizeBytes)
    }.getOrNull()

    private fun requireHttps(value: String, label: String): String {
        val uri = Uri.parse(value)
        require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) { "$label يجب أن يكون رابط HTTPS صالحًا." }
        return value
    }

    private fun currentVersionCode(context: Context): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode.toLong()
        }

    private fun notifyIfNeeded(context: Context, release: AppRelease) {
        val prefs = context.getSharedPreferences(FEED_PREFS, Context.MODE_PRIVATE)
        if (prefs.getLong("last_notified_version", 0L) >= release.versionCode) return
        if (!AppNotifications.canPost(context)) return
        val openUpdates = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_UPDATES, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val message = "الإصدار ${release.versionName} يضيف تحسينات جديدة. افتح التطبيق لتنزيله وتثبيته مباشرةً من الداخل."
        val notification = AppNotifications.builder(
            context = context,
            channel = AppNotifications.UPDATE,
            title = "تحديث جديد لمُنظِّم",
            message = message,
            contentIntent = openUpdates
        ).build()
        AppNotifications.manager(context).notify(NOTIFICATION_ID, notification)
        prefs.edit().putLong("last_notified_version", release.versionCode).apply()
    }

    fun schedule(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = checkPendingIntent(context)
        if (!configured()) {
            alarmManager.cancel(pending)
            return
        }
        val triggerAt = ZonedDateTime.now().plusMinutes(10).toInstant().toEpochMilli()
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
    }

    private fun checkPendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, AppUpdateReceiver::class.java).setAction(ACTION_CHECK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    suspend fun dispatchScheduledCheck(context: Context) {
        check(context, manual = false)
        val pending = checkPendingIntent(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + CHECK_INTERVAL,
            pending
        )
    }
}

class AppUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AppUpdateManager.dispatchScheduledCheck(context.applicationContext)
            } finally {
                result.finish()
            }
        }
    }
}
