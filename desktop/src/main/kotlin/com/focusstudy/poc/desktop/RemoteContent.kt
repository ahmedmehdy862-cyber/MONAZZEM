package com.focusstudy.poc.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Same remote content file as the phone (remote/content.json): Quran reciters and stations, kill
 * list, switches and «ما الجديد». Strict validation, a bad item drops alone, the built-in list
 * stays when nothing valid arrives. No user data in the request.
 * Gap: workout plans and assistant phrase pools are phone-only (Windows has neither yet).
 */
data class WhatsNewItem(val id: String, val date: String, val title: String, val body: String)

data class RemoteContentData(
    val version: Int = 0,
    val switchesOff: Set<String> = emptySet(),
    val reciters: List<QuranReciter> = emptyList(),
    val stations: List<QuranStation> = emptyList(),
    val killed: Set<String> = emptySet(),
    val whatsNew: List<WhatsNewItem> = emptyList()
)

object RemoteSwitches {
    val KNOWN = setOf("quranAudio", "themeStore", "tour", "whatsNew")
    @Volatile var off: Set<String> = emptySet()
    fun enabled(key: String): Boolean = key !in off
}

object RemoteContent {
    const val MAX_BYTES = 200_000
    private const val REFRESH_MS = 24L * 60 * 60 * 1000
    val URLS = listOf(
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/MONAZZEM/main/remote/content.json",
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/MONAZZEM@main/remote/content.json"
    )
    private val ID = Regex("[a-z0-9_]{2,40}")
    private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

    @Volatile var current: RemoteContentData = RemoteContentData()
        private set

    private fun text(o: Map<String, Any?>, key: String, max: Int): String? =
        (o[key] as? String)?.trim()?.takeIf { it.isNotEmpty() && it.length <= max && '<' !in it && '>' !in it }

    @Suppress("UNCHECKED_CAST")
    private fun objects(v: Any?, cap: Int): List<Map<String, Any?>> =
        (v as? List<Any?>)?.take(cap)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()

    fun parse(json: String): RemoteContentData? = runCatching {
        if (json.length > MAX_BYTES) return null
        val root = JsonMini.obj(JsonMini.parse(json))
        if ((root["schema"] as? Double)?.toInt() != 1) return null
        @Suppress("UNCHECKED_CAST")
        val quran = root["quran"] as? Map<String, Any?> ?: emptyMap()
        @Suppress("UNCHECKED_CAST")
        val sw = root["switches"] as? Map<String, Any?> ?: emptyMap()
        RemoteContentData(
            version = (root["version"] as? Double)?.toInt() ?: 0,
            switchesOff = RemoteSwitches.KNOWN.filter { (sw[it] as? Boolean) == false }.toSet(),
            reciters = objects(quran["reciters"], 60).mapNotNull { o ->
                val id = (o["id"] as? String)?.takeIf { it.matches(ID) } ?: return@mapNotNull null
                val base = (o["base"] as? String)?.trim().orEmpty()
                if (!QuranAudioCatalog.isAllowedUrl(base) || !base.endsWith("/")) return@mapNotNull null
                QuranReciter(id, text(o, "nameAr", 60) ?: return@mapNotNull null, text(o, "riwaya", 60) ?: "حفص عن عاصم - مرتل", base)
            },
            stations = objects(quran["stations"], 60).mapNotNull { o ->
                val id = (o["id"] as? String)?.takeIf { it.matches(ID) } ?: return@mapNotNull null
                val url = (o["url"] as? String)?.trim().orEmpty()
                if (!QuranAudioCatalog.isAllowedUrl(url)) return@mapNotNull null
                QuranStation(id, text(o, "nameAr", 60) ?: return@mapNotNull null, url, text(o, "note", 80) ?: "تلاوة متواصلة")
            },
            killed = (quran["killed"] as? List<*>)?.take(100)?.mapNotNull { (it as? String)?.takeIf { s -> s.matches(ID) } }?.toSet() ?: emptySet(),
            whatsNew = objects(root["whatsNew"], 20).mapNotNull { o ->
                val id = (o["id"] as? String)?.takeIf { it.matches(ID) } ?: return@mapNotNull null
                val date = (o["date"] as? String)?.takeIf { it.matches(DATE) } ?: return@mapNotNull null
                val title = text(o, "title", 80) ?: return@mapNotNull null
                val body = text(o, "body", 400) ?: return@mapNotNull null
                WhatsNewItem(id, date, title, body)
            }
        )
    }.getOrNull()

    fun apply(data: RemoteContentData) {
        current = data
        RemoteSwitches.off = data.switchesOff
        QuranAudioCatalog.remoteReciters = data.reciters
        QuranAudioCatalog.remoteStations = data.stations
        QuranAudioCatalog.remoteKilled = data.killed
    }

    private fun cacheFile(dir: File = SyncStore.dataDir()) = File(dir, "remote_content.json")

    fun applyCached(dir: File = SyncStore.dataDir()) {
        val f = cacheFile(dir)
        if (f.isFile && f.length() <= MAX_BYTES) parse(f.readText())?.let { apply(it) }
    }

    /** Blocking; run off the UI thread. At most once every 24 hours unless forced. */
    fun refreshIfDue(dir: File = SyncStore.dataDir(), force: Boolean = false): Boolean {
        val f = cacheFile(dir)
        if (!force && f.isFile && System.currentTimeMillis() - f.lastModified() < REFRESH_MS) return false
        for (url in URLS) {
            val body = runCatching {
                val c = URL(url).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                try {
                    if (c.responseCode !in 200..299) null
                    else c.inputStream.use { it.readBytes() }.takeIf { it.size <= MAX_BYTES }?.toString(Charsets.UTF_8)
                } finally { c.disconnect() }
            }.getOrNull() ?: continue
            val parsed = parse(body) ?: continue
            runCatching { dir.mkdirs(); f.writeText(body) }
            apply(parsed)
            return true
        }
        return false
    }
}
