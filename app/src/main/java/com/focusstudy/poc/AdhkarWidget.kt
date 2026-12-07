package com.focusstudy.poc

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Home-screen widget for morning/evening adhkar: how much of each session is left today.
 * Tapping it opens the app on the adhkar screen.
 */
class AdhkarWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context)) }
    }

    companion object {
        const val EXTRA_OPEN_ADHKAR = "com.focusstudy.poc.OPEN_ADHKAR"

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AdhkarWidget::class.java))
            ids.forEach { manager.updateAppWidget(it, build(context)) }
        }

        private fun sessionText(left: List<Int>?, label: String): String = when {
            left == null -> "$label: لسه ما بدأتش"
            left.sum() == 0 -> "$label: خلصتها ✓"
            else -> "$label: فاضل ${left.sum()} ذكر"
        }

        internal fun build(context: Context): RemoteViews {
            val night = (context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val palette = WidgetPalette.from(context, night)
            val views = RemoteViews(context.packageName, R.layout.widget_adhkar)
            views.setInt(R.id.widget_bg, "setColorFilter", palette.background)
            views.setTextColor(R.id.adhkar_title, palette.accent)

            val todayKey = java.time.LocalDate.now().toString()
            val index = runCatching { QuranData.loadAdhkar(context) }.getOrNull()
            val saved = index?.let { runCatching { AdhkarProgressStore(context).load(todayKey, it.items.size) }.getOrNull() }
            views.setTextViewText(R.id.adhkar_morning, sessionText(saved?.morning, "الصباح"))
            views.setTextColor(R.id.adhkar_morning, palette.primary)
            views.setTextViewText(R.id.adhkar_evening, sessionText(saved?.evening, "المساء"))
            views.setTextColor(R.id.adhkar_evening, palette.secondary)
            val doneSessions = listOfNotNull(saved?.morning, saved?.evening).count { it.sum() == 0 }
            views.setTextViewText(
                R.id.adhkar_summary,
                "أكملت ${QuranData.arabicDigits(doneSessions)} من ${QuranData.arabicDigits(2)}"
            )
            views.setTextColor(R.id.adhkar_summary, palette.accent)

            val open = PendingIntent.getActivity(
                context, 4,
                Intent(context, MainActivity::class.java)
                    .putExtra(EXTRA_OPEN_ADHKAR, true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}
