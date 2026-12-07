package com.focusstudy.poc

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

/** A button on a card widget: either opens a section of the app or fires [key] to the widget's own receiver. */
internal data class CardAction(val label: String, val key: String? = null, val section: String? = null)

/** What a card widget shows. Pure data, so every widget's content is a plain function that tests can call. */
internal data class CardContent(
    val title: String,
    val value: String = "",
    val sub: String = "",
    val lines: List<String> = emptyList(),
    val actions: List<CardAction> = emptyList(),
    /** Section key opened when the card is tapped (the same keys the drawer uses). */
    val openSection: String = "today",
    /** One-row widgets (2x1, 3x1) use the compact layout. */
    val compact: Boolean = false
)

/**
 * Base for the info widgets. Same look as the older widgets (rounded card, the app palette, RTL),
 * no network, no extra library. A subclass only says what to show ([content]) and what its
 * buttons do ([onAction]). Everything refreshes about every 30 minutes and right after a button.
 */
internal abstract class CardWidget : AppWidgetProvider() {
    /** Unique per widget; used to separate PendingIntent request codes. */
    protected abstract val code: Int

    abstract fun content(context: Context): CardContent

    open fun onAction(context: Context, key: String) {}

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, buildViews(context)) }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_CARD) {
            intent.getStringExtra(EXTRA_KEY)?.let { key -> runCatching { onAction(context, key) } }
            refresh(context)
            return
        }
        super.onReceive(context, intent)
    }

    fun refresh(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, this::class.java))
        ids.forEach { manager.updateAppWidget(it, buildViews(context)) }
    }

    internal fun buildViews(context: Context): RemoteViews {
        val data = runCatching { content(context) }.getOrElse { CardContent(title = "تعذّر التحميل") }
        val night = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val palette = WidgetPalette.from(context, night)
        val views = RemoteViews(context.packageName, if (data.compact) R.layout.widget_card_compact else R.layout.widget_card)
        views.setInt(R.id.widget_bg, "setColorFilter", palette.background)
        views.setTextViewText(R.id.card_title, data.title)
        views.setTextColor(R.id.card_title, palette.accent)
        setText(views, R.id.card_value, data.value, palette.primary)
        setText(views, R.id.card_sub, data.sub, palette.secondary)
        val lineIds = listOf(R.id.card_line1, R.id.card_line2, R.id.card_line3, R.id.card_line4)
        lineIds.forEachIndexed { i, id -> setText(views, id, data.lines.getOrNull(i).orEmpty(), palette.primary) }
        val tileBg = blendColors(palette.background, palette.primary, 0.10f)
        val boxIds = listOf(R.id.card_act_box0, R.id.card_act_box1, R.id.card_act_box2, R.id.card_act_box3, R.id.card_act_box4)
        val bgIds = listOf(R.id.card_act_bg0, R.id.card_act_bg1, R.id.card_act_bg2, R.id.card_act_bg3, R.id.card_act_bg4)
        val textIds = listOf(R.id.card_act0, R.id.card_act1, R.id.card_act2, R.id.card_act3, R.id.card_act4)
        views.setViewVisibility(R.id.card_actions, if (data.actions.isEmpty()) View.GONE else View.VISIBLE)
        boxIds.indices.forEach { i ->
            val action = data.actions.getOrNull(i)
            if (action == null) {
                views.setViewVisibility(boxIds[i], View.GONE)
            } else {
                views.setViewVisibility(boxIds[i], View.VISIBLE)
                views.setTextViewText(textIds[i], action.label)
                views.setTextColor(textIds[i], palette.primary)
                views.setInt(bgIds[i], "setColorFilter", tileBg)
                views.setOnClickPendingIntent(boxIds[i], actionIntent(context, i, action))
            }
        }
        views.setOnClickPendingIntent(R.id.widget_root, sectionIntent(context, 9, data.openSection))
        return views
    }

    private fun setText(views: RemoteViews, id: Int, text: String, color: Int) {
        if (text.isBlank()) {
            views.setViewVisibility(id, View.GONE)
        } else {
            views.setViewVisibility(id, View.VISIBLE)
            views.setTextViewText(id, text)
            views.setTextColor(id, color)
        }
    }

    private fun actionIntent(context: Context, index: Int, action: CardAction): PendingIntent =
        if (action.key != null) {
            PendingIntent.getBroadcast(
                context, code * 10 + index,
                Intent(context, this::class.java).setAction(ACTION_CARD).putExtra(EXTRA_KEY, action.key),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            sectionIntent(context, index, action.section ?: "today")
        }

    private fun sectionIntent(context: Context, index: Int, section: String): PendingIntent =
        PendingIntent.getActivity(
            context, code * 10 + index,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN_SECTION, section),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    companion object {
        const val ACTION_CARD = "com.focusstudy.poc.CARD_WIDGET_ACTION"
        const val EXTRA_KEY = "card_key"
        const val EXTRA_OPEN_SECTION = "com.focusstudy.poc.OPEN_SECTION"

        /** The sections a widget may open: the same keys the drawer and bottom bar use. */
        val SECTIONS = setOf(
            "today", "tasks", "calendar", "subjects", "goals", "life", "quran", "adhkar", "courses",
            "quran_audio", "assistant", "skills", "notes", "planner", "analytics", "prayer_times", "prayer_log"
        )
    }
}
