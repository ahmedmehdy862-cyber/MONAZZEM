package com.focusstudy.poc

import android.content.Context

/** مظهر الويدجتس: حسب الهاتف (الافتراضي)، فاتح، داكن، أو حسب مظهر التطبيق. محفوظ على الجهاز فقط. */
internal enum class WidgetThemeMode(val key: String, val label: String) {
    PHONE("phone", "حسب الهاتف"),
    LIGHT("light", "فاتح"),
    DARK("dark", "داكن"),
    APP("app", "حسب التطبيق");

    companion object {
        fun from(key: String?): WidgetThemeMode = entries.firstOrNull { it.key == key } ?: PHONE
    }
}

internal object WidgetTheme {
    private const val PREFS = "widget_theme"
    private const val KEY = "mode"

    fun mode(context: Context): WidgetThemeMode =
        WidgetThemeMode.from(context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    /** [phoneNight] هو وضع الهاتف الحالي؛ النتيجة هي الوضع الذي ترسمه الويدجتس فعلًا. */
    fun resolveNight(context: Context, phoneNight: Boolean): Boolean = when (mode(context)) {
        WidgetThemeMode.PHONE -> phoneNight
        WidgetThemeMode.LIGHT -> false
        WidgetThemeMode.DARK -> true
        WidgetThemeMode.APP -> when (ThemeMode.from(
            context.applicationContext.getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE).getString("theme_mode", "system")
        )) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> phoneNight
        }
    }

    fun select(context: Context, mode: WidgetThemeMode) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.key).apply()
        refreshAll(context)
    }

    fun refreshAll(context: Context) {
        val app = context.applicationContext
        listOf<CardWidget>(
            TodayWidget(), CalendarWidget(), PrayerLogWidget(), HabitsWidget(), GoalsWidget(), ExamsWidget(),
            MoodWaterWidget(), MushafWidget(), CoursesWidget(), SkillsWidget(), NotesWidget(), StatsWidget(),
            FocusWidget(), AssistantWidget(), PlanWidget(), QuranListenWidget()
        ).forEach { runCatching { it.refresh(app) } }
        runCatching { PrayerWidget.refreshAll(app) }
        runCatching { TasbeehWidget.refreshAll(app) }
        runCatching { AdhkarWidget.refreshAll(app) }
        runCatching { WirdWidget.refreshAll(app) }
    }
}
