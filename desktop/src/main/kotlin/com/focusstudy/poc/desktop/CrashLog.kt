package com.focusstudy.poc.desktop

import java.io.File
import java.time.Instant

/**
 * سجل الأعطال المحلي لنسخة ويندوز. يكتب عند أي استثناء غير ملتقط سطرًا في
 * `crash.log` داخل مجلد بيانات التطبيق: الوقت، نظام التشغيل، اسم الخيط، نوع الخطأ ومكانه في
 * الكود (أول 12 سطرًا من التتبع). لا يحتوي مهامك ولا ملاحظاتك ولا أسماءك.
 * لا يُرسل شيء تلقائيًا: المستخدم يفتح الملف أو يمسحه بنفسه.
 */
object CrashLog {
    const val FILE_NAME = "crash.log"
    private const val MAX_BYTES = 200_000L
    private const val TRACE_LINES = 12

    fun file(dir: File = SyncStore.dataDir()): File = File(dir, FILE_NAME)

    /** يثبّت معالج الأعطال الافتراضي ويبقي المعالج السابق يعمل بعده. */
    fun install(dir: File = SyncStore.dataDir()) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record(error, thread.name, dir)
            previous?.uncaughtException(thread, error)
        }
    }

    fun record(error: Throwable, threadName: String, dir: File = SyncStore.dataDir(), now: Instant = Instant.now()) {
        try {
            dir.mkdirs()
            val target = file(dir)
            if (target.isFile && target.length() > MAX_BYTES) {
                // يحتفظ بآخر نصف السجل فقط حتى لا يكبر بلا حد.
                val text = target.readText()
                target.writeText(text.substring(text.length / 2).substringAfter("\n---\n", ""))
            }
            target.appendText(format(error, threadName, now))
        } catch (_: Throwable) {
            // تسجيل العطل لا يجوز أن يسبب عطلًا آخر.
        }
    }

    internal fun format(error: Throwable, threadName: String, now: Instant): String = buildString {
        append("---\n")
        append(now).append("  ")
        append(System.getProperty("os.name") ?: "?").append(' ').append(System.getProperty("os.version") ?: "").append('\n')
        append("thread=").append(threadName).append('\n')
        append(error.javaClass.name).append('\n')
        error.stackTrace.take(TRACE_LINES).forEach { append("  at ").append(it).append('\n') }
        error.cause?.let { append("caused by ").append(it.javaClass.name).append('\n') }
    }

    fun read(dir: File = SyncStore.dataDir()): String = file(dir).takeIf { it.isFile }?.readText().orEmpty()

    fun clear(dir: File = SyncStore.dataDir()) {
        file(dir).delete()
    }
}
