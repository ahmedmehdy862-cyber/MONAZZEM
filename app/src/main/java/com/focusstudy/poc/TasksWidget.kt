package com.focusstudy.poc

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

/** Pure rule for the tasks widget, covered by a unit test: which titles show and how many are left over. */
internal data class TasksWidgetLines(val lines: List<String>, val more: Int) {
    companion object {
        const val MAX_LINES = 4

        fun from(openTitles: List<String>): TasksWidgetLines {
            val clean = openTitles.map { it.trim() }.filter { it.isNotEmpty() }
            return TasksWidgetLines(clean.take(MAX_LINES), (clean.size - MAX_LINES).coerceAtLeast(0))
        }
    }
}

/** Home-screen widget listing the open tasks. Plain RemoteViews, themed like the prayer widget. */
class TasksWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, build(context)) }
    }

    companion object {
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TasksWidget::class.java))
            ids.forEach { manager.updateAppWidget(it, build(context)) }
        }

        internal fun build(context: Context): RemoteViews {
            val night = (context.resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val palette = WidgetPalette.from(context, night)
            val views = RemoteViews(context.packageName, R.layout.widget_tasks)
            views.setInt(R.id.widget_bg, "setColorFilter", palette.background)
            views.setTextColor(R.id.tasks_title, palette.accent)
            val titles = runCatching {
                StudyDb.get(context).tasks().filter { !it.isDone }.map { it.title }
            }.getOrDefault(emptyList())
            val shown = TasksWidgetLines.from(titles)
            val rows = listOf(R.id.tasks_line1, R.id.tasks_line2, R.id.tasks_line3, R.id.tasks_line4)
            rows.forEachIndexed { i, id ->
                val line = shown.lines.getOrNull(i)
                if (line == null) {
                    views.setViewVisibility(id, View.GONE)
                } else {
                    views.setViewVisibility(id, View.VISIBLE)
                    views.setTextViewText(id, "• $line")
                    views.setTextColor(id, palette.primary)
                }
            }
            views.setViewVisibility(R.id.tasks_empty, if (titles.isEmpty()) View.VISIBLE else View.GONE)
            views.setTextColor(R.id.tasks_empty, palette.secondary)
            views.setViewVisibility(R.id.tasks_more, if (shown.more > 0) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.tasks_more, "و${shown.more} أخرى")
            views.setTextColor(R.id.tasks_more, palette.secondary)
            val open = PendingIntent.getActivity(
                context, 1, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}
