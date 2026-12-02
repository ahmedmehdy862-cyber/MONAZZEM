package com.focusstudy.poc.desktop

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** What the feed says about the Windows build. */
internal data class WindowsFeed(val version: String, val downloadUrl: String, val sizeBytes: Long?)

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
        fun parts(v: String) = v.split('.').map { it.toIntOrNull() ?: return false.let { -1 } }
        val a = parts(current)
        val b = parts(latest)
        if (a.size != 3 || b.size != 3 || a.any { it < 0 } || b.any { it < 0 }) return false
        for (i in 0..2) if (a[i] != b[i]) return b[i] > a[i]
        return false
    }

    fun parseFeed(text: String): WindowsFeed? = runCatching {
        val windows = Json.parseToJsonElement(text).jsonObject["windows"] as? JsonObject ?: return null
        val version = windows["version"]?.jsonPrimitive?.contentOrNull ?: return null
        val url = windows["downloadUrl"]?.jsonPrimitive?.contentOrNull ?: return null
        val uri = URI(url)
        if (!uri.scheme.equals("https", true) || uri.host.isNullOrBlank() || !uri.path.lowercase().endsWith(".msi")) return null
        WindowsFeed(version, url, windows["sizeBytes"]?.jsonPrimitive?.contentOrNull?.toLongOrNull())
    }.getOrNull()

    fun check(feedUrl: String = FEED_URL, current: String = currentVersion()): UpdateResult = try {
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
        val request = HttpRequest.newBuilder(URI(feedUrl)).timeout(Duration.ofSeconds(15)).GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200 || response.body().length > MAX_BYTES) {
            UpdateResult.Failed("تعذّر قراءة ملف التحديثات.")
        } else {
            val feed = parseFeed(response.body())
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
