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
        render("d1-exams-2x2", ExamsWidget().buildViews(ctx), 140, 140)
        render("d2-moodwater-4x1", MoodWaterWidget().buildViews(ctx), 280, 70)
        render("d3-mushaf-2x2", MushafWidget().buildViews(ctx), 140, 140)
        render("d4-courses-3x2", CoursesWidget().buildViews(ctx), 210, 140)
        render("d5-skills-2x2", SkillsWidget().buildViews(ctx), 140, 140)
        render("d6-notes-2x2", NotesWidget().buildViews(ctx), 140, 140)
        render("d7-stats-3x2", StatsWidget().buildViews(ctx), 210, 140)
        render("d8-focus-2x2", FocusWidget().buildViews(ctx), 140, 140)
        render("d9-assistant-2x1", AssistantWidget().buildViews(ctx), 140, 70)
        render("d11-plan-4x2", PlanWidget().buildViews(ctx), 320, 140)
        render("d10-listen-3x1", QuranListenWidget().buildViews(ctx), 210, 70)
        QaExport.exportDir(ctx, dir)
    }

    /** Same widgets with sample data: this is what a person with real content sees. The data is wiped by the other tests' fresh install. */
    @Test
    fun cardWidgetShotsWithSampleData() {
        seedSample()
        render("s1-today-2x2", TodayWidget().buildViews(ctx), 140, 140)
        render("s2-calendar-4x2", CalendarWidget().buildViews(ctx), 320, 140)
        render("s3-prayerlog-4x2", PrayerLogWidget().buildViews(ctx), 320, 140)
        render("s4-habits-4x2", HabitsWidget().buildViews(ctx), 320, 140)
        render("s5-goals-2x2", GoalsWidget().buildViews(ctx), 140, 140)
        render("s6-courses-3x2", CoursesWidget().buildViews(ctx), 210, 140)
        render("s7-skills-2x2", SkillsWidget().buildViews(ctx), 140, 140)
        render("s8-plan-4x2", PlanWidget().buildViews(ctx), 320, 140)
        QaExport.exportDir(ctx, dir)
    }

    private fun seedSample() {
        val db = StudyDb.get(ctx)
        val now = System.currentTimeMillis()
        val day = java.time.LocalDate.now(AppTimeZone.zone(ctx))
        val h1 = db.addHabit("قراءة")
        db.addHabit("رياضة")
        db.addHabit("نوم مبكر")
        db.setHabitDone(h1, day.toString(), true)
        db.addGoal("ختم المصحف", 30, "جزءًا", now + 20 * 86_400_000L, "")
        db.addGoal("تعلّم الإنجليزية", 100, "درس", null, "")
        db.addCourse("أساسيات الخوارزميات", "منصة", "online", 20, null, null)
        db.addSkill("البرمجة")
        db.insertEvent("محاضرة الفيزياء", "class", now + 3_600_000L, now + 7_200_000L)
        db.insertEvent("اجتماع المجموعة", "meeting", now + 90_000_000L, now + 93_600_000L)
        db.setPrayerStatus(day, PrayerSlot.FAJR, PrayerStatus.ON_TIME, true)
        db.setPrayerStatus(day, PrayerSlot.DHUHR, PrayerStatus.LATE, false)
        db.setPrayerStatus(day, PrayerSlot.ASR, PrayerStatus.MISSED, false)
    }

    private val nightCtx: Context by lazy {
        val cfg = android.content.res.Configuration(ctx.resources.configuration)
        cfg.uiMode = (cfg.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK.inv()) or
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        ctx.createConfigurationContext(cfg)
    }

    /** Dark mode: every widget rendered with the same sample data under a night configuration. */
    @Test
    fun darkWidgetShots() {
        seedSample()
        val n = nightCtx
        render("k1-prayer-3x3", PrayerWidget.build(n), 250, 250)
        render("k2-tasbeeh-2x2", TasbeehWidget.build(n), 140, 140)
        render("k3-adhkar-3x2", AdhkarWidget.build(n), 250, 130)
        render("k4-tasks-4x2", TasksWidget.build(n), 320, 140)
        render("k5-wird-2x2", WirdWidget.build(n), 140, 140)
        render("k6-today-2x2", TodayWidget().buildViews(n), 140, 140)
        render("k7-calendar-4x2", CalendarWidget().buildViews(n), 320, 140)
        render("k8-prayerlog-4x2", PrayerLogWidget().buildViews(n), 320, 140)
        render("k9-habits-4x2", HabitsWidget().buildViews(n), 320, 140)
        render("ka-goals-2x2", GoalsWidget().buildViews(n), 140, 140)
        render("kb-exams-2x2", ExamsWidget().buildViews(n), 140, 140)
        render("kc-moodwater-4x1", MoodWaterWidget().buildViews(n), 280, 70)
        render("kd-mushaf-2x2", MushafWidget().buildViews(n), 140, 140)
        render("ke-courses-3x2", CoursesWidget().buildViews(n), 210, 140)
        render("kf-skills-2x2", SkillsWidget().buildViews(n), 140, 140)
        render("kg-notes-2x2", NotesWidget().buildViews(n), 140, 140)
        render("kh-stats-3x2", StatsWidget().buildViews(n), 210, 140)
        render("ki-focus-2x2", FocusWidget().buildViews(n), 140, 140)
        render("kj-assistant-2x1", AssistantWidget().buildViews(n), 140, 70)
        render("kk-plan-4x2", PlanWidget().buildViews(n), 320, 140)
        render("kl-listen-3x1", QuranListenWidget().buildViews(n), 210, 70)
        QaExport.exportDir(ctx, dir)
    }


    /** Dark theme packs (the app's own dark themes) on a few widgets, plus the widget-theme setting (light/dark forced on a phone in dark mode). */
    @Test
    fun darkPackAndSettingShots() {
        seedSample()
        val n = nightCtx
        for (pack in listOf("dawn", "geometry", "night")) {
            ThemePackStore.select(ctx, pack)
            render("p-$pack-prayerlog", PrayerLogWidget().buildViews(n), 320, 140)
            render("p-$pack-habits", HabitsWidget().buildViews(n), 320, 140)
            render("p-$pack-today", TodayWidget().buildViews(n), 140, 140)
            render("p-$pack-goals", GoalsWidget().buildViews(n), 140, 140)
        }
        ThemePackStore.select(ctx, null)
        WidgetTheme.select(ctx, WidgetThemeMode.LIGHT)
        render("m-forcedlight-on-darkphone-habits", HabitsWidget().buildViews(n), 320, 140)
        WidgetTheme.select(ctx, WidgetThemeMode.DARK)
        render("m-forceddark-on-lightphone-habits", HabitsWidget().buildViews(ctx), 320, 140)
        WidgetTheme.select(ctx, WidgetThemeMode.PHONE)
        render("m-phone-on-darkphone-habits", HabitsWidget().buildViews(n), 320, 140)
        QaExport.exportDir(ctx, dir)
    }

    @Test
    fun prayerLogTapCyclesAndHabitTapToggles() {
        val db = StudyDb.get(ctx)
        val day = java.time.LocalDate.now(AppTimeZone.zone(ctx))
        db.clearPrayerStatus(day, PrayerSlot.ISHA)
        val w = PrayerLogWidget()
        val seen = ArrayList<PrayerStatus?>()
        repeat(4) {
            w.onReceive(ctx, Intent(CardWidget.ACTION_CARD).putExtra(CardWidget.EXTRA_KEY, "cycle:isha"))
            seen += db.prayerHistory(day, day)[day]?.get(PrayerSlot.ISHA)?.status
        }
        assertEquals(listOf(PrayerStatus.ON_TIME, PrayerStatus.LATE, PrayerStatus.MISSED, null), seen)
        val id = db.addHabit("اختبار الودجت")
        val hw = HabitsWidget()
        hw.onReceive(ctx, Intent(CardWidget.ACTION_CARD).putExtra(CardWidget.EXTRA_KEY, "habit:$id"))
        assertTrue(db.allHabitLogs().any { it.habitId == id && it.day == day.toString() })
        hw.onReceive(ctx, Intent(CardWidget.ACTION_CARD).putExtra(CardWidget.EXTRA_KEY, "habit:$id"))
        assertTrue(db.allHabitLogs().none { it.habitId == id && it.day == day.toString() })
        File(dir, "card-taps.txt").writeText("ok")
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
