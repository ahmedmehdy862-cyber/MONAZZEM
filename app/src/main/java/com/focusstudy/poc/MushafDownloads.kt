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
internal enum class FetchResult { OK, NO_NETWORK, SERVER_ERROR, DAMAGED, STORAGE }

/** Arabic message matching each failure; the old text blamed the connection for everything. */
internal fun fetchFailureMessage(result: FetchResult, httpCode: Int): String = when (result) {
    FetchResult.OK -> ""
    FetchResult.NO_NETWORK -> "لا يوجد اتصال بالإنترنت. تحقق من الشبكة ثم أعد المحاولة."
    FetchResult.SERVER_ERROR -> "الخادم لم يسلّم الملف (رمز $httpCode). أعد المحاولة بعد قليل."
    FetchResult.DAMAGED -> "الملف وصل غير مكتمل. أعد المحاولة."
    FetchResult.STORAGE -> "تعذّر الحفظ على الجهاز. تأكد من توفر مساحة كافية."
}

internal object MushafDownloads {

    // jsDelivr CDN first: raw.githubusercontent.com is unreachable on some ISPs, which
    // surfaced as a false "no internet" for mushaf downloads. Raw is the fallback host.
    private val BASE_URLS = listOf(
        "https://cdn.jsdelivr.net/gh/ahmedmehdy862-cyber/monazzem-assets@main/mushaf-hafs-v1/",
        "https://raw.githubusercontent.com/ahmedmehdy862-cyber/monazzem-assets/main/mushaf-hafs-v1/"
    )

    fun urlFor(page: Int): String = urlFor(page, 0)

    private fun urlFor(page: Int, host: Int): String =
        BASE_URLS[host] + "%03d".format(page) + ".webp"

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

    private fun storeBytes(target: File, tmp: File, bytes: ByteArray): Boolean =
        runCatching {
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

    /**
     * Downloads one page and verifies it before it becomes visible to the reader.
     * Blocking; call from a worker thread. Every asset host is tried in order, so a host
     * unreachable on the person's network falls through to the next one. No partial
     * file is left behind.
     */
    fun downloadPage(context: Context, page: Int): FetchResult {
        if (isDownloaded(context, page)) return FetchResult.OK
        val meta = MushafPages.page(page)
        val target = file(context, page)
        val tmp = File(target.parentFile, target.name + ".tmp")
        var result = FetchResult.NO_NETWORK
        for (host in BASE_URLS.indices) {
            val (bytes, fetchResult) = fetchBytes(urlFor(page, host))
            if (bytes == null) {
                result = fetchResult
                continue
            }
            if (!matchesExpected(bytes, meta.sizeBytes, meta.sha256)) {
                result = FetchResult.DAMAGED
                continue
            }
            return if (storeBytes(target, tmp, bytes)) FetchResult.OK else FetchResult.STORAGE
        }
        return result
    }

    /**
     * Downloads a range of pages in order, reporting (done, total) after each page.
     * Stops at the first failure or when [isCancelled] turns true; already-downloaded
     * pages are skipped, so a stopped batch is a resumable one by construction.
     * Returns OK only when every page in the range is on the device; the callers
     * check [isCancelled] before showing any failure.
     */
    fun downloadRange(
        context: Context,
        range: IntRange,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): FetchResult {
        val pages = range.toList()
        var done = 0
        for (page in pages) {
            if (isCancelled()) return FetchResult.NO_NETWORK
            if (!isDownloaded(context, page)) {
                val result = downloadPage(context, page)
                if (result != FetchResult.OK) return result
            }
            done += 1
            onProgress(done, pages.size)
        }
        return FetchResult.OK
    }

    /** Removes every downloaded page. The reader keeps working: pages stream again on demand. */
    fun removeAll(context: Context) {
        File(context.filesDir, "mushaf-hafs-v1").deleteRecursively()
    }
}
