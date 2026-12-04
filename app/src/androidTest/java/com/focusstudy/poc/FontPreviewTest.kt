package com.focusstudy.poc

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/**
 * معاينة خطوط العناوين المرشّحة (طلب أحمد: «عايز خط مميز» بدل Cairo في العناوين).
 *
 * يرسم العناوين نفسها بكل خط مرشّح على خلفية التطبيق الداكنة ويصدّر PNG لكل خط
 * إلى Download/qa-screenshots عبر [QaExport]. الخطوط تعيش في أصول الاختبار فقط
 * (androidTest/assets) فلا تدخل حزمة الإصدار؛ من يفوز بالاختيار يُضاف إلى
 * res/font برخصته. التراخيص كلها OFL من مستودع google/fonts:
 * Katibeh وLalezar وAref Ruqaa وReem Kufi وChanga.
 *
 * لا يحتاج نشاطًا: رسم مباشر على Bitmap بـ StaticLayout (تشكيل عربي واتجاه RTL
 * من تحليل bidi)، فيعمل بسرعة على المحاكي ضمن مهمة لقطات الواجهة.
 */
class FontPreviewTest {

    private data class Candidate(val file: String, val label: String, val note: String)

    private val candidates = listOf(
        Candidate("NotoKufi-700.ttf", "Noto Kufi Arabic 700", "كوفي هندسي بمسافة واسعة — space 340/1000"),
        Candidate("Katibeh.ttf", "Katibeh 400", "عنوان صحفي بشخصية — space 168/1000"),
        Candidate("ElMessiri-600.ttf", "El Messiri 600", "حديث ممتلئ — space 250/1000"),
        Candidate("Mirza-Bold.ttf", "Mirza 700", "نسخ عرضي — space 225/1000"),
        Candidate("Lalezar.ttf", "Lalezar 400", "عرض ثقيل صريح — space 150/1000"),
        Candidate("Rakkas.ttf", "Rakkas 400", "زخرفي جدًا — space 170/1000"),
    )

    private val headings = listOf(
        Triple("قبل ما نبدأ", 116f, 0),
        Triple("مساء الخير", 116f, 0),
        Triple("مُنظِّم", 150f, 0),
        Triple("خطتك الأسبوعية جاهزة للمراجعة والمتابعة", 88f, 0),
        Triple("نرتّب يومك معًا خطوة بخطوة", 72f, 0),
    )

    @Test
    fun renderHeadingCandidates() {
        val testCtx = InstrumentationRegistry.getInstrumentation().context
        val targetCtx = InstrumentationRegistry.getInstrumentation().targetContext
        val shotDir = File(targetCtx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        val log = StringBuilder()

        val width = 1080
        val margin = 56f
        for (c in candidates) {
            val typeface = runCatching {
                Typeface.createFromAsset(testCtx.assets, "fontcandidates/${c.file}")
            }.getOrElse {
                log.append("MISSING ${c.file}: ${it.message}\n")
                continue
            }
            val height = 1480
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.rgb(16, 31, 48)) // حبر التطبيق الداكن

            // تسمية الخط بخط النظام (لاتيني، يسار أعلى).
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(140, 160, 180)
                textSize = 40f
                textAlign = Paint.Align.LEFT
            }
            canvas.drawText("${c.label} — OFL", margin, 86f, labelPaint)
            val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(110, 128, 146)
                textSize = 34f
                textAlign = Paint.Align.LEFT
            }
            canvas.drawText(c.note, margin, 140f, notePaint)

            var y = 300f
            for ((text, sizePx, _) in headings) {
                val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(247, 240, 245)
                    textSize = sizePx
                    this.typeface = typeface
                }
                val layout = StaticLayout.Builder
                    .obtain(text, 0, text.length, paint, width - (margin * 2).toInt())
                    .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
                    .setIncludePad(false)
                    .build()
                canvas.save()
                canvas.translate(margin, y)
                layout.draw(canvas)
                canvas.restore()
                y += layout.height + 64f
            }

            val out = File(shotDir, "font-${c.file.removeSuffix(".ttf")}.png")
            runCatching {
                FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }.onFailure { log.append("WRITE FAIL ${out.name}: ${it.message}\n") }
            log.append("rendered ${out.name} size=${out.length()}\n")
            bmp.recycle()
        }

        File(shotDir, "font-preview-log.txt").writeText(log.toString())
        QaExport.exportDir(targetCtx, shotDir)
    }
}
