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

    /** HTTP status of the last server refusal, for the message shown to the person. */
    internal var lastHttpCode = 0
        private set

    private fun fetchBytes(url: String): Pair<ByteArray?, FetchResult> {
        val conn = URI(url).toURL().openConnection() as HttpURLConnection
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

    /** Every asset host is tried in order, so a blocked host falls through to the next one. */
    fun downloadPage(page: Int): FetchResult {
        if (isDownloaded(page)) return FetchResult.OK
        val meta = MushafPages.page(page)
        val target = file(page)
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

    fun downloadRange(
        range: IntRange,
        isCancelled: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): FetchResult {
        val pages = range.toList()
        var done = 0
        for (page in pages) {
            if (isCancelled()) return FetchResult.NO_NETWORK
            if (!isDownloaded(page)) {
                val result = downloadPage(page)
                if (result != FetchResult.OK) return result
            }
            done += 1
            onProgress(done, pages.size)
        }
        return FetchResult.OK
    }

    fun removeAll() {
        File(SyncStore.dataDir(), "mushaf-hafs-v1").deleteRecursively()
    }
}
