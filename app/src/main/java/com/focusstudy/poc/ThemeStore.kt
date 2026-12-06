package com.focusstudy.poc

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * متجر الثيمات (بند ٤ من صوت أحمد 2026-12-05، والخطة المتفق عليها): الثيم الافتراضي
 * والثيمات الأربعة المدمجة تبقى كما هي، وأي ثيم إضافي يأتي تنزيلًا اختياريًا من خلاصة
 * JSON — معاينة وتنزيل وتطبيق من داخل التطبيق، ويعمل بلا إنترنت بعد التنزيل لأن الحزمة
 * تُحفظ كملف JSON صغير على الجهاز. الخلاصة لا تُفعَّل للمستخدمين إلا مع الإصدار.
 *
 * التنزيل ألوان فقط (كيلوبايتات): لا صور ولا مشاهد جديدة — حزمة منزّلة تستخدم تدرج
 * الخلفية العادي (scene="none") في نسخة أولى، والفجوة موثقة. بوابة التباين 7:1 نفسها
 * تُطبَّق عند التثبيت: حزمة تفشل البوابة لا تدخل الجهاز.
 */
internal data class RemoteThemeEntry(
    val pack: ThemePack,
    val version: Int,
    val notesAr: String
)

/** تحليل الخلاصة والحزم — منطق خالص قابل للاختبار. */
internal object ThemeStoreManifest {
    const val STORE_ID = "monazzem-theme-store"

    /** «#RRGGBB» أو «#AARRGGBB» إلى ARGB long. */
    fun parseColor(hex: String): Long {
        val h = hex.trim().removePrefix("#")
        require(h.length == 6 || h.length == 8) { "لون غير صالح: $hex" }
        val v = h.toLong(16)
        return if (h.length == 6) 0xFF000000L or v else v
    }

    private fun color(obj: JSONObject, key: String): Long = parseColor(obj.getString(key))

    fun parsePack(obj: JSONObject): ThemePack {
        val id = obj.getString("id").trim()
        require(id.matches(Regex("[a-z0-9][a-z0-9-]{1,31}"))) { "معرّف حزمة غير صالح: $id" }
        require(ThemePacks.byId(id) == null && id != ThemePacks.DEFAULT_ID) { "المعرّف محجوز لحزمة مدمجة: $id" }
        val colors = obj.getJSONObject("colors")
        return ThemePack(
            id = id,
            nameAr = obj.getString("nameAr"),
            dark = obj.optBoolean("dark", true),
            ink = color(colors, "ink"),
            navy = color(colors, "navy"),
            surface = color(colors, "surface"),
            surfaceHigh = color(colors, "surfaceHigh"),
            outline = color(colors, "outline"),
            textPrimary = color(colors, "textPrimary"),
            textSecondary = color(colors, "textSecondary"),
            textMuted = color(colors, "textMuted"),
            accent = color(colors, "accent"),
            scene = obj.optString("scene", "none"),
            cornerScale = obj.optDouble("cornerScale", 1.0).toFloat().coerceIn(0.8f, 1.6f),
            cutCorners = obj.optBoolean("cutCorners", false),
            photo = null
        )
    }

    fun parseIndex(jsonText: String): List<RemoteThemeEntry> {
        val root = JSONObject(jsonText)
        require(root.optString("store") == STORE_ID) { "ملف لا يخص متجر ثيمات مُنظِّم." }
        val packs: JSONArray = root.getJSONArray("packs")
        val out = mutableListOf<RemoteThemeEntry>()
        val seen = mutableSetOf<String>()
        for (i in 0 until packs.length()) {
            val obj = packs.getJSONObject(i)
            val entry = RemoteThemeEntry(
                pack = parsePack(obj),
                version = obj.optInt("version", 1).coerceAtLeast(1),
                notesAr = obj.optString("notesAr")
            )
            require(seen.add(entry.pack.id)) { "معرّف مكرر في الخلاصة: ${entry.pack.id}" }
            out += entry
        }
        return out
    }

    /** بوابة الإصدار: لا حزمة تدخل الجهاز قبل اجتياز التباين. */
    fun gateProblems(entry: RemoteThemeEntry): List<String> = ThemePacks.contrastProblems(entry.pack)

    fun packToJson(entry: RemoteThemeEntry): String {
        fun hex(v: Long) = "#%08X".format(v)
        val colors = JSONObject()
            .put("ink", hex(entry.pack.ink)).put("navy", hex(entry.pack.navy))
            .put("surface", hex(entry.pack.surface)).put("surfaceHigh", hex(entry.pack.surfaceHigh))
            .put("outline", hex(entry.pack.outline)).put("textPrimary", hex(entry.pack.textPrimary))
            .put("textSecondary", hex(entry.pack.textSecondary)).put("textMuted", hex(entry.pack.textMuted))
            .put("accent", hex(entry.pack.accent))
        return JSONObject()
            .put("id", entry.pack.id)
            .put("nameAr", entry.pack.nameAr)
            .put("version", entry.version)
            .put("notesAr", entry.notesAr)
            .put("dark", entry.pack.dark)
            .put("colors", colors)
            .put("cornerScale", entry.pack.cornerScale.toDouble())
            .put("cutCorners", entry.pack.cutCorners)
            .put("scene", entry.pack.scene)
            .toString()
    }
}

/** الحزم المنزّلة على الجهاز: ملف JSON لكل حزمة في مجلد خاص. */
internal object ThemePackDownloads {
    private const val DIR = "theme_store_packs"

    private fun dir(context: Context): File =
        File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    fun installed(context: Context): List<RemoteThemeEntry> =
        dir(context).listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
            runCatching {
                val obj = JSONObject(f.readText(Charsets.UTF_8))
                RemoteThemeEntry(
                    pack = ThemeStoreManifest.parsePack(obj),
                    version = obj.optInt("version", 1),
                    notesAr = obj.optString("notesAr")
                )
            }.getOrNull()
        }.sortedBy { it.pack.nameAr }

    fun isInstalled(context: Context, id: String): Boolean = File(dir(context), "$id.json").exists()

    fun find(context: Context, id: String): ThemePack? =
        installed(context).firstOrNull { it.pack.id == id }?.pack

    /** التثبيت يمر ببوابة التباين؛ يرمي IllegalArgumentException بأسباب الرفض. */
    fun install(context: Context, entry: RemoteThemeEntry) {
        val problems = ThemeStoreManifest.gateProblems(entry)
        require(problems.isEmpty()) { "الحزمة مرفوضة لضعف التباين: ${problems.joinToString()}" }
        File(dir(context), "${entry.pack.id}.json").writeText(ThemeStoreManifest.packToJson(entry), Charsets.UTF_8)
    }

    fun remove(context: Context, id: String) {
        File(dir(context), "$id.json").delete()
    }
}

/** جلب الخلاصة — نفس قيود مدير التحديثات: HTTPS، سقف 64KB، مهلة 8 ثوانٍ، واحترام عدم الاتصال. */
internal object ThemeStoreFeed {
    // قرار مسجّل: raw.githubusercontent بدل GitHub Pages — لا تغيير في إعدادات المستودع،
    // ونفس الشفافية (الملف في المستودع العام نفسه). يمكن التحويل لاحقًا دون تغيير الكود.
    const val FEED_URL = "https://raw.githubusercontent.com/ahmedmehdy862-cyber/MONAZZEM/main/store/index.json"
    private const val MAX_FEED_BYTES = 64 * 1024

    sealed class Result {
        data class Ok(val entries: List<RemoteThemeEntry>) : Result()
        data class Failed(val reason: String) : Result()
    }

    suspend fun fetch(context: Context): Result = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        if (!RemoteSwitches.enabled("themeStore")) return@withContext Result.Failed("المتجر متوقف مؤقتًا. جرّب لاحقًا.")
        if (!OfflineFirst.isOnline(app)) return@withContext Result.Failed("لا يوجد اتصال بالإنترنت.")
        try {
            val url = URL(FEED_URL)
            val connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val text = try {
                val code = connection.responseCode
                if (code !in 200..299) return@withContext Result.Failed("تعذّر الوصول إلى المتجر (HTTP $code).")
                connection.inputStream.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_FEED_BYTES) return@withContext Result.Failed("ملف المتجر أكبر من الحجم المسموح.")
                        output.write(buffer, 0, count)
                    }
                    output.toString(Charsets.UTF_8.name())
                }
            } finally {
                connection.disconnect()
            }
            Result.Ok(ThemeStoreManifest.parseIndex(text))
        } catch (t: Throwable) {
            Result.Failed("تعذّر تحميل المتجر: ${t.message ?: "خطأ غير معروف"}")
        }
    }
}
