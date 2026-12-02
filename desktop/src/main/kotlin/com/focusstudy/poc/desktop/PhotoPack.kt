package com.focusstudy.poc.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.getValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * One on-demand photo pack on Windows, the same model as the phone: a few real photos of
 * Islamic places used as the app-wide background through the same veil and intensity control.
 * Every pack carries its source, author and licence; a pack without them is rejected.
 */
internal data class PhotoPack(
    val id: String,
    val nameAr: String,
    val sizeBytes: Long,
    val url: String,
    val sha256: String,
    val author: String,
    val license: String,
    val sourceUrl: String,
)

internal object PhotoPacks {
    val allowedHosts = setOf("cdn.jsdelivr.net", "raw.githubusercontent.com")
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

    /** Parses the persisted feed manifest; invalid packs are dropped, never partly used. */
    fun parse(json: String): List<PhotoPack> = runCatching {
        val arr = Json.parseToJsonElement(json).jsonObject["packs"] as? JsonArray ?: return emptyList()
        arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            PhotoPack(
                id = o["id"]?.jsonPrimitive?.contentOrNull ?: "",
                nameAr = o["nameAr"]?.jsonPrimitive?.contentOrNull ?: "",
                sizeBytes = o["sizeBytes"]?.jsonPrimitive?.longOrNull ?: 0L,
                url = o["url"]?.jsonPrimitive?.contentOrNull ?: "",
                sha256 = (o["sha256"]?.jsonPrimitive?.contentOrNull ?: "").lowercase(),
                author = o["author"]?.jsonPrimitive?.contentOrNull ?: "",
                license = o["license"]?.jsonPrimitive?.contentOrNull ?: "",
                sourceUrl = o["sourceUrl"]?.jsonPrimitive?.contentOrNull ?: "",
            ).takeIf(::isValid)
        }
    }.getOrDefault(emptyList())

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun verify(p: PhotoPack, bytes: ByteArray): Boolean =
        bytes.size.toLong() == p.sizeBytes && sha256Hex(bytes) == p.sha256

    /** Same unzip rule as the phone: images only, flattened safe names, false when nothing usable. */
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

/** The active pack's photo as the app-wide background, with the same veil as the vector scenes. */
@androidx.compose.runtime.Composable
internal fun PhotoLayer(packId: String, intensity: Float, ink: androidx.compose.ui.graphics.Color, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    val path = androidx.compose.runtime.remember(packId) { PhotoPackStore.photoFile(packId)?.absolutePath }
    val bitmap by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            path?.let { p -> runCatching { java.io.FileInputStream(p).use { androidx.compose.ui.res.loadImageBitmap(it) } }.getOrNull() }
        }
    }
    val bmp = bitmap ?: return
    androidx.compose.foundation.layout.Box(modifier) {
        androidx.compose.foundation.Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = androidx.compose.ui.Modifier.fillMaxSize().alpha(intensity),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(ink.copy(alpha = sceneVeilTop(intensity)), ink.copy(alpha = sceneVeilBottom(intensity)))
                )
            )
        )
    }
}

/** On-disk store and activation for downloaded photo packs on Windows. */
internal object PhotoPackStore {
    const val KEY_ACTIVE = "photo_pack_active"
    const val KEY_MANIFEST = "photo_packs"
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

    private fun dir(id: String) = File(SyncStore.dataDir(), "photo_packs/$id")

    fun activeId(store: MetaStore): String? =
        store.get(KEY_ACTIVE)?.takeIf { photoFile(it) != null }

    fun photoFile(id: String): File? =
        dir(id).listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in imageExtensions && it.length() > 0 }
            ?.minByOrNull { it.name }

    fun isDownloaded(id: String): Boolean = photoFile(id) != null

    /** The packs the last fetched feed published; empty until the feed carries them. */
    fun available(store: MetaStore): List<PhotoPack> =
        store.get(KEY_MANIFEST)?.let { PhotoPacks.parse(it) } ?: emptyList()

    // The manifest's own home on the assets host: jsDelivr first (raw is blocked on some
    // ISPs), raw as fallback. The feed's photoPacks section stays an admin override; when it
    // is absent, the app fetches the manifest itself so the packs show in Themes.
    private val MANIFEST_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/monazzem-assets@main/packs/packs.json",
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/packs/packs.json"
    )

    /** Fetches the manifest straight from the assets host. True when a valid manifest was stored. Blocking. */
    fun refreshManifest(store: MetaStore): Boolean {
        for (url in MANIFEST_URLS) {
            val text = runCatching {
                val c = URI(url).toURL().openConnection() as HttpURLConnection
                c.connectTimeout = 10_000
                c.readTimeout = 20_000
                c.instanceFollowRedirects = true
                try {
                    if (c.responseCode !in 200..299) null
                    else c.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
                } finally {
                    c.disconnect()
                }
            }.getOrNull() ?: continue
            if (PhotoPacks.parse(text).isNotEmpty()) {
                store.put(KEY_MANIFEST, text)
                return true
            }
        }
        return false
    }

    fun activate(store: MetaStore, id: String) {
        if (photoFile(id) != null) store.put(KEY_ACTIVE, id)
    }

    fun deactivate(store: MetaStore) = store.put(KEY_ACTIVE, "")

    fun delete(store: MetaStore, id: String) {
        if (store.get(KEY_ACTIVE) == id) deactivate(store)
        runCatching { dir(id).deleteRecursively() }
    }

    /** Same download rule as the phone: allowed host, verify size + SHA-256, then unzip. */
    fun download(pack: PhotoPack, onProgress: (Float) -> Unit): Boolean {
        if (!PhotoPacks.urlAllowed(pack.url)) return false
        val tmp = File(SyncStore.dataDir(), "pack_${pack.id}.zip.part")
        return runCatching {
            val c = URI(pack.url).toURL().openConnection() as HttpURLConnection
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
            val target = dir(pack.id)
            target.deleteRecursively()
            if (!PhotoPacks.extractImages(bytes, target)) return false
            true
        }.getOrElse { false }.also { ok ->
            if (!ok) runCatching { dir(pack.id).deleteRecursively() }
            runCatching { tmp.delete() }
        }
    }
}
