package com.focusstudy.poc

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Home-screen tasbeeh counter: a phrase, a live count toward a target (default 33) and a
 * big +1 button that counts straight from the home screen — the tap is a broadcast handled
 * here, never opening the app, matching the notification background-action rule. Count and
 * target persist; completing the target resets the ring to zero on the next tap.
 */
class TasbeehWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_INCREMENT) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val target = prefs.getInt(KEY_TARGET, DEFAULT_TARGET)
            val count = prefs.getInt(KEY_COUNT, 0)
            prefs.edit().putInt(KEY_COUNT, if (count + 1 >= target) 0 else count + 1).apply()
            refreshAll(context)
        }
    }

    companion object {
        const val ACTION_INCREMENT = "com.focusstudy.poc.TASBEEH_INCREMENT"
        private const val PREFS = "tasbeeh_widget"
        private const val KEY_COUNT = "count"
        private const val KEY_TARGET = "target"
        private const val DEFAULT_TARGET = 33

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TasbeehWidget::class.java))
            ids.forEach { manager.updateAppWidget(it, build(context)) }
        }

        internal fun build(context: Context): RemoteViews {
            val night = (context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val palette = WidgetPalette.from(context, night)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val target = prefs.getInt(KEY_TARGET, DEFAULT_TARGET)
            val count = prefs.getInt(KEY_COUNT, 0)
            val views = RemoteViews(context.packageName, R.layout.widget_tasbeeh)
            views.setInt(R.id.widget_bg, "setColorFilter", palette.background)
            views.setTextColor(R.id.tasbeeh_phrase, palette.secondary)
            views.setTextColor(R.id.tasbeeh_count, palette.primary)
            views.setTextViewText(
                R.id.tasbeeh_count,
                "${QuranData.arabicDigits(count)} من ${QuranData.arabicDigits(target)}"
            )
            views.setProgressBar(R.id.tasbeeh_progress, target, count, false)
            val increment = PendingIntent.getBroadcast(
                context, 9,
                Intent(context, TasbeehWidget::class.java).setAction(ACTION_INCREMENT),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.tasbeeh_plus, increment)
            val open = PendingIntent.getActivity(
                context, 10, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.tasbeeh_phrase, open)
            views.setOnClickPendingIntent(R.id.tasbeeh_count, open)
            return views
        }
    }
}
