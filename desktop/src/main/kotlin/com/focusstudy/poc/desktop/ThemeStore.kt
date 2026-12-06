package com.focusstudy.poc.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * متجر الثيمات على ويندوز (بند ٤) — نفس خلاصة أندرويد ونفس البوابة: تنزيل اختياري
 * من store/index.json، تثبيت بعد اجتياز التباين، وتخزين محلي يعمل بلا إنترنت.
 * التحليل عبر [JsonMini] لأن org.json غير متاح على سطح المكتب.
 */
internal data class RemoteThemeEntry(
    val pack: ThemePack,
    val version: Int,
    val notesAr: String
)

internal object ThemeStoreManifest {
    const val STORE_ID = "monazzem-theme-store"

    fun parseColor(hex: String): Long {
        val h = hex.trim().removePrefix("#")
        require(h.length == 6 || h.length == 8) { "لون غير صالح: $hex" }
        val v = h.toLong(16)
        return if (h.length == 6) 0xFF000000L or v else v
    }

    private fun color(colors: Map<String, Any?>, key: String): Long = parseColor(JsonMini.str(colors[key]))

    fun parsePack(obj: Map<String, Any?>): ThemePack {
        val id = JsonMini.str(obj["id"]).trim()
        require(id.matches(Regex("[a-z0-9][a-z0-9-]{1,31}"))) { "معرّف حزمة غير صالح: $id" }
        require(ThemePacks.byId(id) == null && id != ThemePacks.DEFAULT_ID) { "المعرّف محجوز لحزمة مدمجة: $id" }
        val colors = JsonMini.obj(obj["colors"])
        return ThemePack(
            id = id,
            nameAr = JsonMini.str(obj["nameAr"]),
            dark = (obj["dark"] as? Boolean) ?: true,
            ink = color(colors, "ink"),
            navy = color(colors, "navy"),
            surface = color(colors, "surface"),
            surfaceHigh = color(colors, "surfaceHigh"),
            outline = color(colors, "outline"),
            textPrimary = color(colors, "textPrimary"),
            textSecondary = color(colors, "textSecondary"),
            textMuted = color(colors, "textMuted"),
            accent = color(colors, "accent"),
            scene = (obj["scene"] as? String) ?: "none",
            cornerScale = ((obj["cornerScale"] as? Double) ?: 1.0).toFloat().coerceIn(0.8f, 1.6f),
            cutCorners = (obj["cutCorners"] as? Boolean) ?: false,
            photo = null
        )
    }

    fun parseIndex(jsonText: String): List<RemoteThemeEntry> {
        val root = JsonMini.obj(JsonMini.parse(jsonText))
        require(root["store"] == STORE_ID) { "ملف لا يخص متجر ثيمات مُنظِّم." }
        val packs = JsonMini.arr(root["packs"])
        val out = mutableListOf<RemoteThemeEntry>()
        val seen = mutableSetOf<String>()
        for (raw in packs) {
            val obj = JsonMini.obj(raw)
            val entry = RemoteThemeEntry(
                pack = parsePack(obj),
                version = ((obj["version"] as? Double) ?: 1.0).toInt().coerceAtLeast(1),
                notesAr = (obj["notesAr"] as? String).orEmpty()
            )
            require(seen.add(entry.pack.id)) { "معرّف مكرر في الخلاصة: ${entry.pack.id}" }
            out += entry
        }
        return out
    }

    fun gateProblems(entry: RemoteThemeEntry): List<String> = ThemePacks.contrastProblems(entry.pack)

    private fun hex(v: Long) = "#%08X".format(v)

    fun packToJson(entry: RemoteThemeEntry): String {
        val p = entry.pack
        fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
        return buildString {
            append("{\n")
            append("  \"id\": ").append(q(p.id)).append(",\n")
            append("  \"nameAr\": ").append(q(p.nameAr)).append(",\n")
            append("  \"version\": ").append(entry.version).append(",\n")
            append("  \"notesAr\": ").append(q(entry.notesAr)).append(",\n")
            append("  \"dark\": ").append(p.dark).append(",\n")
            append("  \"colors\": {\n")
            val colors = listOf(
                "ink" to p.ink, "navy" to p.navy, "surface" to p.surface, "surfaceHigh" to p.surfaceHigh,
                "outline" to p.outline, "textPrimary" to p.textPrimary, "textSecondary" to p.textSecondary,
                "textMuted" to p.textMuted, "accent" to p.accent
            )
            colors.forEachIndexed { idx, (k, v) ->
                append("    \"").append(k).append("\": ").append(q(hex(v)))
                append(if (idx == colors.lastIndex) "\n" else ",\n")
            }
            append("  },\n")
            append("  \"cornerScale\": ").append(p.cornerScale.toDouble()).append(",\n")
            append("  \"cutCorners\": ").append(p.cutCorners).append(",\n")
            append("  \"scene\": ").append(q(p.scene)).append('\n')
            append("}")
        }
    }
}

internal object ThemePackDownloads {
    private fun dir(): File = File(SyncStore.dataDir(), "theme_store_packs").apply { mkdirs() }

    fun installed(): List<RemoteThemeEntry> =
        dir().listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
            runCatching {
                val obj = JsonMini.obj(JsonMini.parse(f.readText(Charsets.UTF_8)))
                RemoteThemeEntry(
                    pack = ThemeStoreManifest.parsePack(obj),
                    version = ((obj["version"] as? Double) ?: 1.0).toInt(),
                    notesAr = (obj["notesAr"] as? String).orEmpty()
                )
            }.getOrNull()
        }.sortedBy { it.pack.nameAr }

    fun isInstalled(id: String): Boolean = File(dir(), "$id.json").exists()

    fun find(id: String): ThemePack? = installed().firstOrNull { it.pack.id == id }?.pack

    fun install(entry: RemoteThemeEntry) {
        val problems = ThemeStoreManifest.gateProblems(entry)
        require(problems.isEmpty()) { "الحزمة مرفوضة لضعف التباين: ${problems.joinToString()}" }
        File(dir(), "${entry.pack.id}.json").writeText(ThemeStoreManifest.packToJson(entry), Charsets.UTF_8)
    }

    fun remove(id: String) {
        File(dir(), "$id.json").delete()
    }
}

internal object ThemeStoreFeed {
    const val FEED_URL = "https://raw.githubusercontent.com/ahmedmehdy862-cyber/MONAZZEM/main/store/index.json"
    private const val MAX_FEED_BYTES = 64 * 1024

    sealed class Result {
        data class Ok(val entries: List<RemoteThemeEntry>) : Result()
        data class Failed(val reason: String) : Result()
    }

    fun fetch(): Result = try {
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
            if (code !in 200..299) return Result.Failed("تعذّر الوصول إلى المتجر (HTTP $code).")
            connection.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_FEED_BYTES) return Result.Failed("ملف المتجر أكبر من الحجم المسموح.")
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
