package com.focusstudy.poc

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

/** يرسم كل ودجت بنفس RemoteViews التي يعرضها الlauncher، بمقاسات الخلايا الفعلية، ويلتقطها. */
class WidgetShotsTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }

    private fun dp(v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    private fun render(name: String, views: RemoteViews, wDp: Int, hDp: Int) {
        var bmp: Bitmap? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = FrameLayout(ctx)
            val v = views.apply(ctx, parent)
            val w = dp(wDp); val h = dp(hDp)
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            val pad = dp(12)
            val b = Bitmap.createBitmap(w + pad * 2, h + pad * 2, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            c.drawColor(Color.parseColor("#8A8F98"))
            c.translate(pad.toFloat(), pad.toFloat())
            v.draw(c)
            bmp = b
        }
        FileOutputStream(File(dir, "$name.png")).use { bmp!!.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun widgetShots() {
        // مواقيت: 3×3 و4×2 ثم الحد الأدنى؛ تسبيح 2×2؛ أذكار 3×2؛ مهام وورد.
        render("w1-prayer-3x3", PrayerWidget.build(ctx), 250, 250)
        render("w1-prayer-4x2", PrayerWidget.build(ctx), 320, 140)
        render("w1-prayer-min", PrayerWidget.build(ctx), 180, 180)
        render("w2-tasbeeh-2x2", TasbeehWidget.build(ctx), 140, 140)
        render("w2-tasbeeh-min", TasbeehWidget.build(ctx), 110, 110)
        render("w3-adhkar-3x2", AdhkarWidget.build(ctx), 250, 130)
        render("w3-adhkar-min", AdhkarWidget.build(ctx), 180, 110)
        render("w4-tasks-4x2", TasksWidget.build(ctx), 320, 140)
        render("w5-wird-2x2", WirdWidget.build(ctx), 140, 140)
        QaExport.exportDir(ctx, dir)
    }

    @Test
    fun cardWidgetShots() {
        render("c1-today-2x2", TodayWidget().buildViews(ctx), 140, 140)
        render("c2-calendar-4x2", CalendarWidget().buildViews(ctx), 320, 140)
        render("c3-prayerlog-4x2", PrayerLogWidget().buildViews(ctx), 320, 140)
        render("c4-habits-4x2", HabitsWidget().buildViews(ctx), 320, 140)
        render("c5-goals-2x2", GoalsWidget().buildViews(ctx), 140, 140)
        QaExport.exportDir(ctx, dir)
    }

    @Test
    fun tasbeehPlusOneAdvancesAndWraps() {
        val prefs = ctx.getSharedPreferences("tasbeeh_widget", Context.MODE_PRIVATE)
        prefs.edit().putInt("count", 0).putInt("target", 33).commit()
        val w = TasbeehWidget()
        repeat(5) { w.onReceive(ctx, Intent(TasbeehWidget.ACTION_INCREMENT)) }
        assertEquals(5, prefs.getInt("count", -1))
        prefs.edit().putInt("count", 32).commit()
        w.onReceive(ctx, Intent(TasbeehWidget.ACTION_INCREMENT))
        assertEquals(0, prefs.getInt("count", -1))
        prefs.edit().putInt("count", 0).commit()
        File(dir, "tasbeeh-plus-one.txt").writeText("ok")
        assertTrue(true)
    }
}
