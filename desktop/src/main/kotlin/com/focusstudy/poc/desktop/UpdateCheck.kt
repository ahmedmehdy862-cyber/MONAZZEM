package com.focusstudy.poc.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** What the feed says about the Windows build. */
internal data class WindowsFeed(
    val version: String,
    val downloadUrl: String,
    val sizeBytes: Long?,
    /** The feed asked for a forced update (`minSupportedWindows` newer than the installed build). */
    val required: Boolean = false,
)

/** Result shown in Settings. */
internal sealed class UpdateResult {
    data class Newer(val feed: WindowsFeed) : UpdateResult()
    data class UpToDate(val version: String) : UpdateResult()
    data class Failed(val reason: String) : UpdateResult()
}

/**
 * Checks the same feed the Android app uses. It only reads the feed and offers the MSI link; it
 * never installs anything by itself, and the link must be an https .msi.
 */
internal object UpdateCheck {
    const val FEED_URL = "https://update-site-sigma.vercel.app/api/latest"
    private const val MAX_BYTES = 64 * 1024

    fun currentVersion(): String = runCatching {
        UpdateCheck::class.java.getResourceAsStream("/version.properties")?.use { s ->
            java.util.Properties().apply { load(s) }.getProperty("version")
        }
    }.getOrNull()?.takeIf { it.matches(Regex("""\d+\.\d+\.\d+""")) } ?: "0.0.0"

    /** True when [latest] is a higher x.y.z than [current]. Malformed input is never newer. */
    fun isNewer(current: String, latest: String): Boolean {
        fun parts(v: String): List<Int> = v.split('.').map { it.toIntOrNull() ?: -1 }
        val a = parts(current)
        val b = parts(latest)
        if (a.size != 3 || b.size != 3 || a.any { it < 0 } || b.any { it < 0 }) return false
        for (i in 0..2) if (a[i] != b[i]) return b[i] > a[i]
        return false
    }

    /** The feed's forced-update floor for Windows (`minSupportedWindows`, an x.y.z version), if any. */
    fun minSupportedWindows(text: String): String? = runCatching {
        Json.parseToJsonElement(text).jsonObject["minSupportedWindows"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.matches(Regex("""\d+\.\d+\.\d+""")) }
    }.getOrNull()

    fun parseFeed(text: String): WindowsFeed? = runCatching {
        val windows = Json.parseToJsonElement(text).jsonObject["windows"] as? JsonObject ?: return null
        val version = windows["version"]?.jsonPrimitive?.contentOrNull ?: return null
        val url = windows["downloadUrl"]?.jsonPrimitive?.contentOrNull ?: return null
        val uri = URI(url)
        if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || !uri.path.lowercase().endsWith(".msi")) return null
        WindowsFeed(version, url, windows["sizeBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull())
    }.getOrNull()

    /**
     * Reads the optional `quranAudio.killed` array from the feed, the same kill switch as
     * Android: reciter/station IDs to hide until the source is fixed, without an app update.
     * Null when the feed carries no such section; an explicit empty array un-hides everything.
     * Only IDs that exist in the catalog are accepted, so a bad entry can never empty it.
     */
    fun killedFromFeed(text: String): Set<String>? = runCatching {
        val section = Json.parseToJsonElement(text).jsonObject["quranAudio"] as? JsonObject ?: return null
        val arr = section["killed"] as? JsonArray ?: return null
        arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            .filter { it.matches(Regex("[a-z0-9_]{2,40}")) }
            .filter { id ->
                QuranAudioCatalog.reciters.any { it.id == id } || QuranAudioCatalog.stations.any { it.id == id }
            }
            .toSet()
    }.getOrNull()

    /** The feed's photo-pack manifest section (`photoPacks`), kept raw for [PhotoPacks.parse]. */
    fun photoPacksJson(text: String): String? = runCatching {
        (Json.parseToJsonElement(text).jsonObject["photoPacks"] as? JsonObject)?.toString()
    }.getOrNull()

    /** Fetches the feed once and applies its kill switch to the catalog, persisting it in [store]. */
    fun refreshContentFlags(store: MetaStore, feedUrl: String = FEED_URL) { runCatching {
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
        val request = HttpRequest.newBuilder(URI(feedUrl)).timeout(Duration.ofSeconds(15)).GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) return@runCatching
        killedFromFeed(response.body())?.let { killed ->
            store.put(KEY_QURAN_KILLED, killed.joinToString(","))
            QuranAudioCatalog.killed = killed
        }
        photoPacksJson(response.body())?.let { store.put(PhotoPackStore.KEY_MANIFEST, it) }
    } }

    const val KEY_QURAN_KILLED = "quran_killed"

    /** Applies the persisted kill switch at app start, before any network runs. */
    fun applyCachedContentFlags(store: MetaStore) {
        val stored = store.get(KEY_QURAN_KILLED) ?: return
        QuranAudioCatalog.killed = stored.split(',').filter { it.isNotBlank() }.toSet()
    }

    const val KEY_UPDATE_NOTIFIED = "update_notified_version"

    /** One tray notice per version: only when the feed is newer than this build and not already announced. */
    fun shouldNotify(current: String, feedVersion: String, lastNotified: String?): Boolean =
        isNewer(current, feedVersion) && feedVersion != lastNotified

    fun notificationTitle(): String = "تحديث جديد لمُنظِّم"

    fun notificationBody(version: String): String =
        "الإصدار $version جاهز. افتح «الإعدادات» ثم اضغط «ابحث عن تحديث» لتنزيله متى شئت."

    /**
     * Background check: reads the feed (current version only, nothing else leaves the device) and
     * returns the version to announce, once. It never downloads or installs anything.
     */
    fun versionToAnnounce(store: MetaStore, feedUrl: String = FEED_URL, current: String = currentVersion()): String? {
        val r = check(feedUrl, current) as? UpdateResult.Newer ?: return null
        val v = r.feed.version
        if (!shouldNotify(current, v, store.get(KEY_UPDATE_NOTIFIED))) return null
        store.put(KEY_UPDATE_NOTIFIED, v)
        return v
    }

    fun check(feedUrl: String = FEED_URL, current: String = currentVersion()): UpdateResult = try {
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
        val request = HttpRequest.newBuilder(URI(feedUrl)).timeout(Duration.ofSeconds(15)).GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200 || response.body().length > MAX_BYTES) {
            UpdateResult.Failed("تعذّر قراءة ملف التحديثات.")
        } else {
            val feed = parseFeed(response.body())?.let { f ->
                f.copy(required = minSupportedWindows(response.body())?.let { isNewer(current, it) } == true)
            }
            when {
                feed == null -> UpdateResult.Failed("ملف التحديثات لا يحتوي على نسخة ويندوز صالحة.")
                isNewer(current, feed.version) -> UpdateResult.Newer(feed)
                else -> UpdateResult.UpToDate(current)
            }
        }
    } catch (e: Exception) {
        UpdateResult.Failed("لا يوجد اتصال بالإنترنت أو تعذّر الوصول إلى مصدر التحديثات.")
    }
}
