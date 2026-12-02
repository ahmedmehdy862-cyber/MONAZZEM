package com.focusstudy.poc

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * On-demand Madinah mushaf pages.
 *
 * Nothing ships inside the APK: a page takes space only after the person asks for it, whether
 * page by page while reading, a whole juz, or the full mushaf in one tap. Every page verifies
 * byte-for-byte against the size and SHA-256 embedded in [MushafPages]; a mismatch never
 * reaches the screen. Partial downloads are per-page atomic, so any interrupted batch resumes
 * where it stopped.
 *
 * Only [downloadPage] touches the network; it is blocking on purpose and belongs on
 * Dispatchers.IO.
 */
internal object MushafDownloads {

    private const val BASE_URL = "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/mushaf-hafs-v1/"

    fun urlFor(page: Int): String = BASE_URL + "%03d".format(page) + ".webp"

    fun file(context: Context, page: Int): File =
        File(context.filesDir, "mushaf-hafs-v1/" + "%03d".format(page) + ".webp")

    /** Local presence means the size matches the catalog; anything else downloads again. */
    fun isDownloaded(context: Context, page: Int): Boolean {
        val f = file(context, page)
        return f.isFile && f.length() == MushafPages.page(page).sizeBytes
    }

    fun isJuzDownloaded(context: Context, juz: Int): Boolean =
        MushafPages.juzRange(juz).all { isDownloaded(context, it) }

    fun downloadedCount(context: Context): Int =
        (1..MushafPages.COUNT).count { isDownloaded(context, it) }

    fun isFullyDownloaded(context: Context): Boolean =
        downloadedCount(context) == MushafPages.COUNT

    /** Space the downloaded pages occupy right now, in bytes. */
    fun usedBytes(context: Context): Long {
        val dir = File(context.filesDir, "mushaf-hafs-v1")
        return dir.listFiles()?.filter { it.isFile && it.extension == "webp" }?.sumOf { it.length() } ?: 0L
    }

    private fun matchesExpected(bytes: ByteArray, sizeBytes: Long, sha256: String): Boolean {
        if (bytes.size.toLong() != sizeBytes) return false
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) } == sha256
    }

    /**
     * Downloads one page and verifies it before it becomes visible to the reader.
     * Blocking; call from a worker thread. False on any network or integrity problem,
     * and no partial file is left behind.
     */
    fun downloadPage(context: Context, page: Int): Boolean {
        if (isDownloaded(context, page)) return true
        val meta = MushafPages.page(page)
        val target = file(context, page)
        val tmp = File(target.parentFile, target.name + ".tmp")
        val bytes = runCatching {
            val conn = URL(urlFor(page)).openConnection() as HttpURLConnection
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

    /**
     * Downloads a range of pages in order, reporting (done, total) after each page.
     * Stops at the first failure or when [isCancelled] turns true; already-downloaded
     * pages are skipped, so a stopped batch is a resumable one by construction.
     * Returns true only when every page in the range is on the device.
     */
    fun downloadRange(
        context: Context,
        range: IntRange,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Boolean {
        val pages = range.toList()
        var done = 0
        for (page in pages) {
            if (isCancelled()) return false
            if (!isDownloaded(context, page)) {
                if (!downloadPage(context, page)) return false
            }
            done += 1
            onProgress(done, pages.size)
        }
        return true
    }

    /** Removes every downloaded page. The reader keeps working: pages stream again on demand. */
    fun removeAll(context: Context) {
        File(context.filesDir, "mushaf-hafs-v1").deleteRecursively()
    }
}
