package com.focusstudy.poc

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Home-screen widget for today's wird: the pages to read from the current surah and whether
 * they are logged yet. Tapping it opens the app on the Quran page, like the wird reminder.
 */
class WirdWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context)) }
    }

    companion object {
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WirdWidget::class.java))
            ids.forEach { manager.updateAppWidget(it, build(context)) }
        }

        internal fun build(context: Context): RemoteViews {
            val night = (context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val palette = WidgetPalette.from(context, night)
            val views = RemoteViews(context.packageName, R.layout.widget_wird)
            views.setInt(R.id.widget_bg, "setColorFilter", palette.background)
            views.setTextColor(R.id.wird_title, palette.accent)

            val db = StudyDb.get(context)
            val total = runCatching { db.wirdTotalPages() }.getOrDefault(0)
            val settings = runCatching { WirdPlan.effective(context, db.wirdSettings(), total) }.getOrDefault(WirdSettings())
            val range = wirdRange(settings, total)
            val logged = runCatching { db.wirdLoggedToday(java.time.LocalDate.now().toString()) }.getOrDefault(false)

            views.setTextViewText(
                R.id.wird_range,
                when {
                    range.completed -> "أكملت ختم المصحف ✓"
                    range.firstPage == range.lastPage -> "الصفحة ${QuranData.arabicDigits(range.firstPage)} من سورة ${settings.surah}"
                    else -> "من الصفحة ${QuranData.arabicDigits(range.firstPage)} إلى ${QuranData.arabicDigits(range.lastPage)} من سورة ${settings.surah}"
                }
            )
            views.setTextColor(R.id.wird_range, palette.primary)
            views.setTextViewText(
                R.id.wird_state,
                when {
                    range.completed -> "ابدأ ختمة جديدة من شاشة حياتي"
                    logged -> "سجّلت ورد اليوم ✓"
                    else -> "لم يُسجَّل بعد"
                }
            )
            views.setTextColor(R.id.wird_state, palette.secondary)

            val open = PendingIntent.getActivity(
                context, 3,
                Intent(context, MainActivity::class.java)
                    .putExtra(WirdReminderScheduler.EXTRA_OPEN_QURAN, true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}
