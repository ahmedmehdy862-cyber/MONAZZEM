package com.focusstudy.poc

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * On-demand adhkar recitation audio.
 *
 * Nothing is bundled in the APK: the 24 morning clips, the 6 evening variants and the
 * spoken reminder clips download once from the assets host and then live on the device,
 * exactly like the mushaf pages and the extra adhan voices. The catalog on the host is
 * the single source of truth: every file is verified byte-for-byte against the size and
 * SHA-256 it records before it becomes visible to the player.
 *
 * The voice is AI-generated (license-clean, no third-party recording) — the catalog
 * version bumps when the voice is regenerated, and a version change invalidates the
 * cached files so devices pick up the new voice on the next download pass.
 *
 * Only [fetchCatalog] and [download] touch the network; both are blocking on purpose
 * and belong on Dispatchers.IO.
 */
internal object AdhkarAudio {

    data class Entry(val name: String, val sizeBytes: Long, val sha256: String)

    data class Catalog(val version: Int, val files: Map<String, Entry>)

    private const val CATALOG_VERSION = 1
    private const val REMINDER_MORNING = "reminder_morning.mp3"
    private const val REMINDER_EVENING = "reminder_evening.mp3"
    private const val REMINDER_SLEEP = "reminder_sleep.mp3"

    // jsDelivr CDN first (raw.githubusercontent.com is blocked on some ISPs), raw as fallback.
    private val BASE_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/monazzem-assets@main/adhkar-audio/v1/",
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/adhkar-audio/v1/"
    )

    fun fileName(itemId: Int, morning: Boolean): String =
        if (!morning && itemId in EVENING_VARIANTS) "${itemId}e.mp3" else "$itemId.mp3"

    fun reminderName(momentKey: String): String? = when (momentKey) {
        DhikrReminderScheduler.MORNING -> REMINDER_MORNING
        DhikrReminderScheduler.EVENING -> REMINDER_EVENING
        DhikrReminderScheduler.NIGHT -> REMINDER_SLEEP
        else -> null
    }

    /** The six adhkar whose evening wording differs from the morning one (see adhkar.json). */
    private val EVENING_VARIANTS = setOf(77, 78, 80, 81, 89, 90)

    private fun dir(context: Context): File = File(context.filesDir, "adhkar-audio")

    fun localFile(context: Context, name: String): File = File(dir(context), name)

    /** Local presence means the size matches the catalog entry; anything else downloads again. */
    fun isDownloaded(context: Context, entry: Entry): Boolean {
        val f = localFile(context, entry.name)
        return f.isFile && f.length() == entry.sizeBytes
    }

    /** True when every clip a period needs is already on the device. */
    fun periodReady(context: Context, catalog: Catalog, items: List<AdhkarItem>, morning: Boolean): Boolean =
        items.all { item ->
            catalog.files[fileName(item.id, morning)]?.let { isDownloaded(context, it) } == true
        }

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

    /** Blocking; call from Dispatchers.IO. Returns null when no host answers. */
    fun fetchCatalog(): Catalog? {
        for (base in BASE_URLS) {
            val (bytes, result) = fetchBytes(base + "catalog.json")
            if (result != FetchResult.OK || bytes == null) continue
            val parsed = runCatching {
                val json = JSONObject(bytes.toString(Charsets.UTF_8))
                val filesJson = json.getJSONObject("files")
                val files = LinkedHashMap<String, Entry>(filesJson.length())
                for (name in filesJson.keys()) {
                    val f = filesJson.getJSONObject(name)
                    files[name] = Entry(name, f.getLong("size"), f.getString("sha256"))
                }
                Catalog(json.optInt("version", CATALOG_VERSION), files)
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    /**
     * Downloads one clip and verifies it before it becomes visible to the player.
     * Blocking; call from Dispatchers.IO. Every host is tried in order, so a host
     * unreachable on the person's network falls through to the next one. No partial
     * file is left behind.
     */
    fun download(context: Context, entry: Entry): FetchResult {
        if (isDownloaded(context, entry)) return FetchResult.OK
        val target = localFile(context, entry.name)
        val tmp = File(dir(context), entry.name + ".tmp")
        var result = FetchResult.NO_NETWORK
        for (base in BASE_URLS) {
            val (bytes, r) = fetchBytes(base + entry.name)
            if (bytes == null) { result = r; continue }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val ok = bytes.size.toLong() == entry.sizeBytes &&
                digest.joinToString("") { "%02x".format(it) } == entry.sha256
            if (!ok) { result = FetchResult.DAMAGED; continue }
            runCatching {
                dir(context).mkdirs()
                tmp.writeBytes(bytes)
                if (target.exists()) target.delete()
                tmp.renameTo(target)
            }.onFailure { return FetchResult.STORAGE }
            return FetchResult.OK
        }
        runCatching { tmp.delete() }
        return result
    }

    /** Blocking; downloads every clip a period needs. Stops at the first failure. */
    fun downloadPeriod(
        context: Context,
        catalog: Catalog,
        items: List<AdhkarItem>,
        morning: Boolean,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): FetchResult {
        val needed = items.mapNotNull { catalog.files[fileName(it.id, morning)] }
            .filter { !isDownloaded(context, it) }
        if (needed.isEmpty()) return FetchResult.OK
        needed.forEachIndexed { index, entry ->
            val r = download(context, entry)
            if (r != FetchResult.OK) return r
            onProgress(index + 1, needed.size)
        }
        return FetchResult.OK
    }

    fun downloadReminder(context: Context, catalog: Catalog, momentKey: String): FetchResult {
        val name = reminderName(momentKey) ?: return FetchResult.OK
        val entry = catalog.files[name] ?: return FetchResult.OK
        return download(context, entry)
    }
}
