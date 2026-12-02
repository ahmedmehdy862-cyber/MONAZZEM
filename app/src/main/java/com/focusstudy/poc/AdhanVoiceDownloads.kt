package com.focusstudy.poc

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * On-demand adhan voices.
 *
 * Three voices stay bundled in the APK (the default, Makkah and Misr) so the alarm always has
 * a sound, even offline. The other six download once from the files host and then live on the
 * device exactly like the bundled ones. Every download is checked byte-for-byte against the
 * size and SHA-256 recorded in [PrayerAdhanVoice]; a mismatch never reaches the player.
 *
 * Only [download] touches the network; it is blocking on purpose and belongs on Dispatchers.IO.
 */
internal object AdhanVoiceDownloads {

    // jsDelivr CDN first (raw.githubusercontent.com is blocked on some ISPs), raw as fallback.
    private val BASE_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/monazzem-assets@main/adhan/",
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/adhan/"
    )

    fun urlFor(voice: PrayerAdhanVoice): String = BASE_URLS[0] + voice.key + ".mp3"

    fun file(context: Context, voice: PrayerAdhanVoice): File =
        File(context.filesDir, "adhan/" + voice.key + ".mp3")

    /** Local presence means the size matches the catalog; anything else downloads again. */
    fun isDownloaded(context: Context, voice: PrayerAdhanVoice): Boolean {
        if (voice.bundled) return true
        val f = file(context, voice)
        return f.isFile && f.length() == voice.sizeBytes
    }

    /** Byte-exact check: the size and SHA-256 the catalog promises, nothing else. */
    fun matchesExpected(bytes: ByteArray, sizeBytes: Long, sha256: String): Boolean {
        if (bytes.size.toLong() != sizeBytes) return false
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) } == sha256
    }

    /** HTTP status of the last server refusal, for the message shown to the person. */
    internal var lastHttpCode = 0
        private set

    private fun fetchBytes(url: String): Pair<ByteArray?, FetchResult> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                lastHttpCode = code
                return null to FetchResult.SERVER_ERROR
            }
            return conn.inputStream.use { it.readBytes() } to FetchResult.OK
        } catch (e: Exception) {
            return null to FetchResult.NO_NETWORK
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Downloads one voice and verifies it before it becomes visible to the player.
     * Blocking; call from a worker thread. Every asset host is tried in order, so a host
     * unreachable on the person's network falls through to the next one. No partial
     * file is left behind.
     */
    fun download(context: Context, voice: PrayerAdhanVoice): FetchResult {
        if (voice.bundled || isDownloaded(context, voice)) return FetchResult.OK
        val target = file(context, voice)
        val tmp = File(target.parentFile, target.name + ".tmp")
        var result = FetchResult.NO_NETWORK
        for (host in BASE_URLS.indices) {
            val (bytes, fetchResult) = fetchBytes(BASE_URLS[host] + voice.key + ".mp3")
            if (bytes == null) {
                result = fetchResult
                continue
            }
            if (!matchesExpected(bytes, voice.sizeBytes, voice.sha256)) {
                result = FetchResult.DAMAGED
                continue
            }
            return runCatching {
                target.parentFile?.mkdirs()
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                FetchResult.OK
            }.getOrElse {
                tmp.delete()
                FetchResult.STORAGE
            }
        }
        return result
    }
}
