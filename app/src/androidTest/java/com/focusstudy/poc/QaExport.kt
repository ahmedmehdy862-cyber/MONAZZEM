package com.focusstudy.poc

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import java.io.File

/**
 * يصدّر ملفات جولة QA إلى مجلد التنزيلات المشترك (Download/qa-screenshots).
 *
 * لماذا لا يكفي مجلد التطبيق الخارجي؟ لأن مهمة connectedDebugAndroidTest
 * تُلغي تثبيت التطبيق بعد انتهاء الاختبارات، فيُحذف معه
 * /sdcard/Android/data/com.focusstudy.poc/files/qa-screenshots كاملًا —
 * لذلك فشل كل سحب بعد الاختبار بـ «No such file or directory» (التشغيل
 * 45756152735) وبـ «run-as: unknown package» (التشغيل 45760986613)، رغم
 * أن اللقطات التُقطت فعلًا. ملفات التنزيلات المشتركة تبقى بعد إلغاء
 * التثبيت، ويسحبها adb pull عادي بلا run-as.
 *
 * الكتابة عبر MediaStore (بلا أي إذن — الملفات من إنشاء التطبيق نفسه)،
 * والنسخة الأحدث تحل محل أي نسخة سابقة بنفس الاسم.
 */
/**
 * مهلات انتظار موحّدة لاختبارات QA على المحاكي — ثابت واحد بدل
 * الأرقام المبعثرة في كل ملف اختبار.
 *
 * السبب: محاكي API 34 المختنق بموارد النظام في بوابة SQLCipher
 * (حوارات ANR لتطبيقات النظام غطّت الشاشة؛ عداد الإغلاق 89/86
 * مقابل 0 على API 30) — المهلات القصيرة (5–10 ثوانٍ) كانت تنتهي
 * قبل ظهور العناصر. المهلات هنا أطول لتتحمل محاكيًا بطيئًا.
 */
object QaWaits {
    /** مهلة ظهور العناصر (20 ثانية): ملصق الزوم، زر التخطي، نص الهدف، زر إيقاف الأذان. */
    const val QA_WAIT_MS = 20000L
    /** مهلة النقر على نص (15 ثانية). */
    const val QA_CLICK_MS = 15000L
}

object QaExport {

    fun exportDir(context: Context, dir: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val files = dir.listFiles()?.sortedBy { it.name } ?: return
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        for (file in files) {
            if (!file.isFile) continue
            runCatching {
                // احذف أي نسخة سابقة بنفس الاسم حتى لا تتراكم نسخ «(1)».
                resolver.query(
                    collection,
                    arrayOf(MediaStore.Downloads._ID),
                    "${MediaStore.Downloads.DISPLAY_NAME}=?",
                    arrayOf(file.name),
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        resolver.delete(
                            ContentUris.withAppendedId(collection, id), null, null,
                        )
                    }
                }
                val mime = if (file.extension == "png") "image/png" else "text/plain"
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "Download/qa-screenshots")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values) ?: return@runCatching
                resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().copyTo(out)
                }
                val done = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            }
        }
    }
}
