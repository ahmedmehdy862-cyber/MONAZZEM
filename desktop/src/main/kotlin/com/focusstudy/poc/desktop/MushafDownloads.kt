package com.focusstudy.poc.desktop

import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/**
 * On-demand Madinah mushaf pages (Windows): same catalog, same URLs and the same
 * byte-for-byte verification as the Android reader. A page takes disk space only after
 * the person asks for it; partial batches resume because every page file is atomic.
 * All functions are blocking and belong on Dispatchers.IO.
 */
internal object MushafDownloads {

    private const val BASE_URL = "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/mushaf-hafs-v1/"

    fun urlFor(page: Int): String = BASE_URL + "%03d".format(page) + ".webp"

    fun file(page: Int): File =
        File(SyncStore.dataDir(), "mushaf-hafs-v1/" + "%03d".format(page) + ".webp")

    fun isDownloaded(page: Int): Boolean {
        val f = file(page)
        return f.isFile && f.length() == MushafPages.page(page).sizeBytes
    }

    fun downloadedCount(): Int = (1..MushafPages.COUNT).count { isDownloaded(it) }

    private fun matchesExpected(bytes: ByteArray, sizeBytes: Long, sha256: String): Boolean {
        if (bytes.size.toLong() != sizeBytes) return false
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) } == sha256
    }

    fun downloadPage(page: Int): Boolean {
        if (isDownloaded(page)) return true
        val meta = MushafPages.page(page)
        val target = file(page)
        val tmp = File(target.parentFile, target.name + ".tmp")
        val bytes = runCatching {
            val conn = URI(urlFor(page)).toURL().openConnection() as HttpURLConnection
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
        if (!matchesExpected(bytes, meta.sizeBytes, meta.sha256)) return false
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

    fun downloadRange(
        range: IntRange,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Boolean {
        val pages = range.toList()
        var done = 0
        for (page in pages) {
            if (isCancelled()) return false
            if (!isDownloaded(page) && !downloadPage(page)) return false
            done += 1
            onProgress(done, pages.size)
        }
        return true
    }

    fun removeAll() {
        File(SyncStore.dataDir(), "mushaf-hafs-v1").deleteRecursively()
    }
}
