package com.focusstudy.poc.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Desktop counterpart of Android AdhkarAudio: the same assets host, the same catalog,
 * the same byte-exact verification. Clips download once into the app data dir and are
 * reused afterwards. Playback runs on PcmAudio (JLayer decode + javax.sound), so
 * pause / resume / stop / next all work, at parity with Android.
 */
object AdhkarAudioDesktop {

    data class Entry(val name: String, val sizeBytes: Long, val sha256: String)
    data class Catalog(val version: Int, val files: Map<String, Entry>)

    private val BASE_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/monazzem-assets@main/adhkar-audio/v1/",
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/adhkar-audio/v1/"
    )

    private val EVENING_VARIANTS = setOf(77, 78, 80, 81, 89, 90)

    fun fileName(itemId: Int, morning: Boolean): String =
        if (!morning && itemId in EVENING_VARIANTS) "${itemId}e.mp3" else "$itemId.mp3"

    private fun dir(): File = File(SyncStore.dataDir(), "adhkar-audio")

    fun localFile(name: String): File = File(dir(), name)

    private fun fetchBytes(url: String): ByteArray? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        try {
            if (c.responseCode !in 200..299) return null
            c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    fun fetchCatalog(): Catalog? {
        for (base in BASE_URLS) {
            val bytes = fetchBytes(base + "catalog.json") ?: continue
            val parsed = runCatching {
                val json = Json.parseToJsonElement(String(bytes, Charsets.UTF_8)).jsonObject
                val filesJson = json.getValue("files").jsonObject
                val files = LinkedHashMap<String, Entry>(filesJson.size)
                for ((name, element) in filesJson) {
                    val f = element.jsonObject
                    files[name] = Entry(
                        name,
                        f.getValue("size").jsonPrimitive.long,
                        f.getValue("sha256").jsonPrimitive.content
                    )
                }
                Catalog(json["version"]?.jsonPrimitive?.int ?: 1, files)
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun isDownloaded(entry: Entry): Boolean {
        val f = localFile(entry.name)
        return f.isFile && f.length() == entry.sizeBytes
    }

    /** Blocking download with byte-exact verification; false when every host fails. */
    fun download(entry: Entry): Boolean {
        if (isDownloaded(entry)) return true
        for (base in BASE_URLS) {
            val bytes = fetchBytes(base + entry.name) ?: continue
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val ok = bytes.size.toLong() == entry.sizeBytes &&
                digest.joinToString("") { "%02x".format(it) } == entry.sha256
            if (!ok) continue
            val target = localFile(entry.name)
            val tmp = File(dir(), entry.name + ".tmp")
            return runCatching {
                dir().mkdirs()
                tmp.writeBytes(bytes)
                if (target.exists()) target.delete()
                tmp.renameTo(target)
            }.getOrElse { runCatching { tmp.delete() }; false }
        }
        return false
    }
}

/** Sequential recitation player: each dhikr loops its full count, then the next starts.
 *  Built on PcmAudio, so pause/resume works mid-clip on Windows too. */
object AdhkarReciteDesktopPlayer {

    var playing by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var statusText by mutableStateOf<String?>(null)
        private set

    /** «ردّد معي»: بعد كل مقطع ينتظر المستخدم حتى يضغط «رددت» (على ويندوز بدون صوت، انظر الفجوة). */
    var awaitingReply by mutableStateOf(false)
        private set
    @Volatile private var replyTapped = false

    fun replied() { replyTapped = true }

    @Volatile private var clip: PcmAudio? = null
    @Volatile private var stopRequested = false
    @Volatile private var skipRequested = false

    fun stop() {
        stopRequested = true
        clip?.stopRequested = true
    }

    fun next() {
        skipRequested = true
        clip?.skipRequested = true
    }

    fun pause() {
        if (!playing || paused) return
        paused = true
        clip?.paused = true
    }

    fun resume() {
        if (!paused) return
        paused = false
        clip?.paused = false
    }

    /** Blocking; run on a background thread. Plays the whole period from startIndex. */
    fun play(items: List<AdhkarItem>, morning: Boolean, startIndex: Int, respondByTap: Boolean = false) {
        if (playing) return
        stopRequested = false
        skipRequested = false
        paused = false
        playing = true
        try {
            var i = startIndex.coerceIn(0, items.lastIndex)
            while (i <= items.lastIndex && !stopRequested) {
                val item = items[i]
                val file = AdhkarAudioDesktop.localFile(AdhkarAudioDesktop.fileName(item.id, morning))
                if (!file.isFile) break
                var remaining = item.repeat
                while (remaining > 0 && !stopRequested && !skipRequested) {
                    statusText = "ذكر ${toArabicIndic(i + 1)} من ${toArabicIndic(items.size)} · باقي ${toArabicIndic(remaining)}"
                    val mine = PcmAudio(file)
                    clip = mine
                    val end = mine.playToEnd()
                    if (clip === mine) clip = null
                    when (end) {
                        PcmAudio.End.COMPLETED -> {
                            if (respondByTap) {
                                replyTapped = false
                                awaitingReply = true
                                while (!replyTapped && !stopRequested && !skipRequested) Thread.sleep(100)
                                awaitingReply = false
                                replyTapped = false
                                if (stopRequested || skipRequested) break
                            }
                            remaining--
                        }
                        PcmAudio.End.SKIPPED -> break
                        PcmAudio.End.STOPPED -> break
                    }
                }
                if (stopRequested) break
                skipRequested = false
                i++
            }
        } finally {
            clip?.stopRequested = true
            clip = null
            awaitingReply = false
            playing = false
            paused = false
            statusText = null
            stopRequested = false
            skipRequested = false
        }
    }
}
