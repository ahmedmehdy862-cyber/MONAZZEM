package com.focusstudy.poc

import org.json.JSONObject
import java.security.MessageDigest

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
}
