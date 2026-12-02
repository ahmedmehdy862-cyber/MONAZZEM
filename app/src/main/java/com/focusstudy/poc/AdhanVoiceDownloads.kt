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

    private const val BASE_URL = "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/adhan/"

    fun urlFor(voice: PrayerAdhanVoice): String = BASE_URL + voice.key + ".mp3"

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

    /**
     * Downloads one voice and verifies it before it becomes visible to the player.
     * Blocking; call from a worker thread. False on any network or integrity problem,
     * and no partial file is left behind.
     */
    fun download(context: Context, voice: PrayerAdhanVoice): Boolean {
        if (voice.bundled || isDownloaded(context, voice)) return true
        val target = file(context, voice)
        val tmp = File(target.parentFile, target.name + ".tmp")
        val bytes = runCatching {
            val conn = URL(urlFor(voice)).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            try {
                check(conn.responseCode in 200..299) { "HTTP ${conn.responseCode}" }
                conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }.getOrElse { return false }
        if (!matchesExpected(bytes, voice.sizeBytes, voice.sha256)) return false
        return runCatching {
            target.parentFile?.mkdirs()
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrElse {
            tmp.delete()
            false
        }
    }
}
