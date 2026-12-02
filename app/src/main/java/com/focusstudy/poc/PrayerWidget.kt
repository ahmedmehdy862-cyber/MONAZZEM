package com.focusstudy.poc

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color

/** Colours a widget needs, taken from the selected theme pack (or the classic palette). */
internal data class WidgetPalette(val background: Int, val primary: Int, val secondary: Int, val accent: Int) {
    companion object {
        fun from(context: Context, nightMode: Boolean): WidgetPalette {
            ThemePackStore.ensureLoaded(context)
            val pack = ThemePackStore.current
            return if (pack != null) {
                WidgetPalette(Color(pack.surface).toArgb(), Color(pack.textPrimary).toArgb(), Color(pack.textSecondary).toArgb(), Color(pack.accent).toArgb())
            } else if (nightMode) {
                WidgetPalette(0xFF16283C.toInt(), 0xFFF7F8FA.toInt(), 0xFFC6D5E4.toInt(), 0xFF16B8A6.toInt())
            } else {
                WidgetPalette(0xFFFFFFFF.toInt(), 0xFF101F30.toInt(), 0xFF445E78.toInt(), 0xFF0C6E67.toInt())
            }
        }
    }
}

/**
 * Home-screen widget: the next prayer with a live countdown. The countdown is a system
 * Chronometer, so it ticks on its own with no timer, service or wake-ups in the app. The widget
 * is plain RemoteViews: no extra library, and it works the same on low-end and high-end phones.
 */
class PrayerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context)) }
    }

    companion object {
        /** Refresh every placed copy, for example after the person changes the theme. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PrayerWidget::class.java))
            ids.forEach { manager.updateAppWidget(it, build(context)) }
            TasksWidget.refreshAll(context)
        }

        private fun build(context: Context): RemoteViews {
            val night = (context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val palette = WidgetPalette.from(context, night)
            val views = RemoteViews(context.packageName, R.layout.widget_prayer)
            views.setInt(R.id.widget_bg, "setColorFilter", palette.background)
            views.setTextColor(R.id.widget_label, palette.secondary)
            views.setTextColor(R.id.widget_name, palette.primary)
            views.setTextColor(R.id.widget_time, palette.secondary)
            views.setTextColor(R.id.widget_countdown, palette.accent)
            val next = runCatching { PrayerCalculator.next(context) }.getOrNull()
            if (next == null) {
                views.setTextViewText(R.id.widget_name, "حدّد موقعك")
                views.setTextViewText(R.id.widget_time, "افتح التطبيق لضبط مواقيت الصلاة")
                views.setViewVisibility(R.id.widget_countdown, android.view.View.GONE)
            } else {
                views.setTextViewText(R.id.widget_name, next.name)
                views.setTextViewText(R.id.widget_time, PrayerCalculator.format(next.atMillis, AppTimeZone.zone(context)))
                views.setViewVisibility(R.id.widget_countdown, android.view.View.VISIBLE)
                val remaining = (next.atMillis - System.currentTimeMillis()).coerceAtLeast(0L)
                views.setChronometerCountDown(R.id.widget_countdown, true)
                views.setChronometer(R.id.widget_countdown, SystemClock.elapsedRealtime() + remaining, "%s", true)
            }
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}
