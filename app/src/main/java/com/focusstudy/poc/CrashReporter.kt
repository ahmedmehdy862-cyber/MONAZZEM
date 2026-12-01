package com.focusstudy.poc

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Local crash and error log the person can share with us. Nothing is sent automatically.
 *
 * What it keeps: the time, the app version, the device model and Android version, and the stack
 * trace of a crash (class and method names only). Exception messages are shortened and scrubbed of
 * e-mail addresses, long numbers and links, because a message can echo what the person typed.
 * It never records tasks, notes, names, locations or sync passwords. The log is capped in size.
 */
internal object CrashReporter {
    private const val DIR = "diagnostics"
    private const val LOG = "events.log"
    private const val MAX_BYTES = 96 * 1024
    private const val MAX_MESSAGE = 160

    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val link = Regex("https?://\\S+")
    private val digits = Regex("\\d{6,}")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { record(app, "CRASH", "thread=${thread.name}", error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** A handled problem worth knowing about (a failed sync, a failed update download). */
    fun note(context: Context, tag: String, message: String, error: Throwable? = null) {
        runCatching { record(context.applicationContext, tag, message, error) }
    }

    @Synchronized
    private fun record(context: Context, kind: String, detail: String, error: Throwable?) {
        val file = logFile(context)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val sb = StringBuilder()
        sb.append("[").append(stamp).append("] ").append(kind).append(" ").append(scrub(detail)).append('\n')
        if (error != null) {
            var cause: Throwable? = error
            var depth = 0
            while (cause != null && depth < 4) {
                sb.append(if (depth == 0) "  " else "  caused by ")
                    .append(cause.javaClass.name)
                    .append(": ").append(scrub(cause.message.orEmpty())).append('\n')
                cause.stackTrace.take(18).forEach { sb.append("    at ").append(it).append('\n') }
                cause = cause.cause
                depth++
            }
        }
        if (file.length() > MAX_BYTES) {
            val keep = file.readText().takeLast(MAX_BYTES / 2)
            file.writeText(keep.substringAfter('\n'))
        }
        file.appendText(sb.toString())
    }

    internal fun scrub(text: String): String =
        text.replace(email, "<email>").replace(link, "<link>").replace(digits, "<n>")
            .replace('\n', ' ').take(MAX_MESSAGE)

    private fun logFile(context: Context): File {
        val dir = File(context.filesDir, DIR)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, LOG)
    }

    fun hasEntries(context: Context): Boolean = logFile(context).let { it.exists() && it.length() > 0 }

    fun clear(context: Context) {
        runCatching { logFile(context).delete() }
    }

    fun buildReport(context: Context): String {
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()})"
        }.getOrDefault("?")
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).apply { timeZone = TimeZone.getDefault() }.format(Date())
        val body = logFile(context).takeIf { it.exists() }?.readText().orEmpty().ifBlank { "(no entries)" }
        return buildString {
            append("Monazzem diagnostics report\n")
            append("app: ").append(context.packageName).append(' ').append(version).append('\n')
            append("device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
            append("created: ").append(now).append('\n')
            append("contains no tasks, notes, names, locations or passwords\n\n")
            append(body)
        }
    }

    /** Writes the report to a private cache file and opens the share sheet for it. */
    fun share(context: Context) {
        val dir = File(context.cacheDir, "diag").apply { mkdirs() }
        val file = File(dir, "monazzem-report.txt")
        file.writeText(buildReport(context))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Monazzem diagnostics report")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "إرسال تقرير الأخطاء").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
