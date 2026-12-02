package com.focusstudy.poc

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * One on-demand photo pack: a few real photos of Islamic places used as app-wide backgrounds
 * (through the same veil and intensity control as the vector scenes). Nothing ships in the APK.
 * Every photo carries its source, author and licence; a pack without them is rejected.
 */
data class PhotoPack(
    val id: String,
    val nameAr: String,
    val sizeBytes: Long,
    val url: String,
    val sha256: String,
    val author: String,
    val license: String,
    val sourceUrl: String,
)

object PhotoPacks {
    /** Hosts a pack may be downloaded from: our own storage only. */
    val allowedHosts = setOf("f005.backblazeb2.com", "s3.us-east-005.backblazeb2.com")
    const val MAX_PACK_BYTES = 40L * 1024 * 1024

    fun isValid(p: PhotoPack): Boolean =
        p.id.matches(Regex("[a-z0-9_]{2,40}")) &&
            p.nameAr.isNotBlank() &&
            p.sizeBytes in 1..MAX_PACK_BYTES &&
            p.sha256.matches(Regex("[0-9a-f]{64}")) &&
            p.author.isNotBlank() && p.license.isNotBlank() && p.sourceUrl.startsWith("https://") &&
            urlAllowed(p.url)

    fun urlAllowed(url: String): Boolean {
        if (!url.startsWith("https://") || url.contains('@')) return false
        return url.removePrefix("https://").substringBefore('/').substringBefore(':').lowercase() in allowedHosts
    }

    /** Parses the manifest from the content feed; invalid packs are dropped, never partly used. */
    fun parse(json: String): List<PhotoPack> = runCatching {
        val arr = JSONObject(json).getJSONArray("packs")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            PhotoPack(
                o.optString("id"), o.optString("nameAr"), o.optLong("sizeBytes"), o.optString("url"),
                o.optString("sha256").lowercase(), o.optString("author"), o.optString("license"), o.optString("sourceUrl")
            ).takeIf(::isValid)
        }
    }.getOrDefault(emptyList())

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** True when the downloaded bytes are exactly what the manifest promised. */
    fun verify(p: PhotoPack, bytes: ByteArray): Boolean =
        bytes.size.toLong() == p.sizeBytes && sha256Hex(bytes) == p.sha256

    /**
     * Unzips a photo pack: image files only (.jpg/.jpeg/.png/.webp), flattened to safe names.
     * Anything else, and any path that tries to escape the target directory, is skipped.
     * False when the zip holds no usable image at all.
     */
    fun extractImages(zipBytes: ByteArray, destDir: File): Boolean {
        val allowed = setOf("jpg", "jpeg", "png", "webp")
        var kept = 0
        destDir.mkdirs()
        ZipInputStream(zipBytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                if (!entry.isDirectory && name.isNotBlank() && !name.contains("..") &&
                    name.substringAfterLast('.', "").lowercase() in allowed
                ) {
                    File(destDir, name).outputStream().use { out -> zip.copyTo(out) }
                    kept++
                }
                zip.closeEntry()
            }
        }
        return kept > 0
    }
}

/** On-disk store and activation for downloaded photo packs. */
internal object PhotoPackStore {
    private const val FILE = "photo_pack"
    private const val KEY_ACTIVE = "active_id"
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

    private val activeState = androidx.compose.runtime.mutableStateOf<String?>(null)
    private var loaded = false

    /** The pack whose photo is the app-wide background right now; null means the vector scene. */
    val activeId: String? get() = activeState.value

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun dir(context: Context, id: String) =
        File(context.applicationContext.filesDir, "photo_packs/$id")

    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        activeState.value = prefs(context).getString(KEY_ACTIVE, null)
            ?.takeIf { photoFile(context, it) != null }
    }

    /** The pack's background photo (first image by name), or null when not downloaded. */
    fun photoFile(context: Context, id: String): File? =
        dir(context, id).listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in imageExtensions && it.length() > 0 }
            ?.minByOrNull { it.name }

    fun isDownloaded(context: Context, id: String): Boolean = photoFile(context, id) != null

    fun activate(context: Context, id: String) {
        if (photoFile(context, id) == null) return
        activeState.value = id
        prefs(context).edit().putString(KEY_ACTIVE, id).apply()
    }

    fun deactivate(context: Context) {
        activeState.value = null
        prefs(context).edit().remove(KEY_ACTIVE).apply()
    }

    fun delete(context: Context, id: String) {
        if (activeState.value == id) deactivate(context)
        runCatching { dir(context, id).deleteRecursively() }
    }

    /**
     * Downloads the pack zip straight from the allowed host, verifies size and SHA-256 against
     * the manifest before anything touches disk permanently, then unzips the images.
     */
    fun download(context: Context, pack: PhotoPack, onProgress: (Float) -> Unit): Boolean {
        if (!PhotoPacks.urlAllowed(pack.url)) return false
        val tmp = File(context.applicationContext.cacheDir, "pack_${pack.id}.zip.part")
        return runCatching {
            val c = URL(pack.url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 10_000
            c.readTimeout = 20_000
            if (c.responseCode != 200) { c.disconnect(); return false }
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        // Never write more than the manifest promised plus slack for zip framing.
                        if (done + n > PhotoPacks.MAX_PACK_BYTES + 1024 * 1024) return false
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            c.disconnect()
            val bytes = tmp.readBytes()
            if (!PhotoPacks.verify(pack, bytes)) return false
            val target = dir(context, pack.id)
            target.deleteRecursively()
            if (!PhotoPacks.extractImages(bytes, target)) return false
            true
        }.getOrElse { false }.also { ok ->
            if (!ok) runCatching { dir(context, pack.id).deleteRecursively() }
            runCatching { tmp.delete() }
        }
    }
}
