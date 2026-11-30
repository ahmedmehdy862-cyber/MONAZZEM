package com.focusstudy.poc.widget

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.focusstudy.poc.TasbeehDhikrs
import com.focusstudy.poc.WidgetRegistry

/**
 * v36 Phase 4 — Glance home-screen widgets: the catalog.
 *
 * One [MonazzemGlanceWidget] class renders all 45 registry widgets (the
 * widget id selects the content); each id still gets its own
 * [GlanceAppWidgetReceiver] + `appwidget-provider` XML, because the launcher
 * lists widgets per receiver, not per class. [receiverClassFor] is the
 * single mapping — the manifest, the updater and the tests all read it,
 * so a widget can never be registered in one place and forgotten in another.
 *
 * Widgets live OUTSIDE the app (Ahmed 2026-11-30 06:09): real home-screen
 * widgets added from the launcher's widget picker, usable without opening
 * the app, updated on data/session events — never by blind polling.
 * Photo safety (hard rule): no widget ever reads, shows, uploads or syncs
 * the user's avatar photo — the profile feature has no widget at all.
 *
 * Per-instance settings live in the widget's own Glance state
 * ([PreferencesGlanceStateDefinition]); the in-app Dashboard edits the
 * same registry defaults, but Glance instances keep their own state.
 * There is no Glance configuration activity in v36: instances start from
 * the registry defaults below, and the tasbeeh dhikr cycles from the
 * widget itself (the «الذكر التالي» action).
 */
object GlanceWidgetCatalog {

    // ------------------------------------------------------------ state keys
    val KEY_DHIKR = stringPreferencesKey("dhikr")
    val KEY_TARGET = intPreferencesKey("target")
    val KEY_FILTER = stringPreferencesKey("filter")
    val KEY_MAX_ITEMS = intPreferencesKey("maxItems")
    val KEY_SHOW_COMPLETED = booleanPreferencesKey("showCompleted")
    val KEY_MINUTES = intPreferencesKey("minutes")
    val KEY_ADHKAR_POS = intPreferencesKey("adhkarPos")

    /** The receiver class for a registry widget id; null for unknown ids. */
    fun receiverClassFor(widgetId: String): Class<out GlanceAppWidgetReceiver>? = when (widgetId) {
        "today-tasks" -> TodayTasksWidgetReceiver::class.java
        "completed-tasks" -> CompletedTasksWidgetReceiver::class.java
        "priority-tasks" -> PriorityTasksWidgetReceiver::class.java
        "today-completion" -> TodayCompletionWidgetReceiver::class.java
        "weekly-progress" -> WeeklyProgressWidgetReceiver::class.java
        "upcoming-deadlines" -> UpcomingDeadlinesWidgetReceiver::class.java
        "daily-goals" -> DailyGoalsWidgetReceiver::class.java
        "overdue-tasks" -> OverdueTasksWidgetReceiver::class.java
        "next-task" -> NextTaskWidgetReceiver::class.java
        "quick-notes" -> QuickNotesWidgetReceiver::class.java
        "pomodoro" -> PomodoroWidgetReceiver::class.java
        "current-focus-session" -> CurrentFocusSessionWidgetReceiver::class.java
        "task-time-left" -> TaskTimeLeftWidgetReceiver::class.java
        "today-schedule" -> TodayScheduleWidgetReceiver::class.java
        "weekly-calendar" -> WeeklyCalendarWidgetReceiver::class.java
        "focus-stats" -> FocusStatsWidgetReceiver::class.java
        "focus-start-stop" -> FocusStartStopWidgetReceiver::class.java
        "today-habits" -> TodayHabitsWidgetReceiver::class.java
        "habit-streak" -> HabitStreakWidgetReceiver::class.java
        "habit-completion" -> HabitCompletionWidgetReceiver::class.java
        "habit-weekly" -> HabitWeeklyWidgetReceiver::class.java
        "personal-goals" -> PersonalGoalsWidgetReceiver::class.java
        "goal-countdown" -> GoalCountdownWidgetReceiver::class.java
        "skills-progress" -> SkillsProgressWidgetReceiver::class.java
        "study-sessions" -> StudySessionsWidgetReceiver::class.java
        "study-hours" -> StudyHoursWidgetReceiver::class.java
        "study-schedule" -> StudyScheduleWidgetReceiver::class.java
        "subject-progress" -> SubjectProgressWidgetReceiver::class.java
        "upcoming-exams" -> UpcomingExamsWidgetReceiver::class.java
        "lecture-next" -> LectureNextWidgetReceiver::class.java
        "tasbeeh" -> TasbeehWidgetReceiver::class.java
        "adhkar-morning" -> AdhkarMorningWidgetReceiver::class.java
        "adhkar-evening" -> AdhkarEveningWidgetReceiver::class.java
        "prayer-times" -> PrayerTimesWidgetReceiver::class.java
        "next-prayer-countdown" -> NextPrayerCountdownWidgetReceiver::class.java
        "quran-wird-progress" -> QuranWirdProgressWidgetReceiver::class.java
        "ayah-of-day" -> AyahOfDayWidgetReceiver::class.java
        "important-reminders" -> ImportantRemindersWidgetReceiver::class.java
        "health-today" -> HealthTodayWidgetReceiver::class.java
        "money-today" -> MoneyTodayWidgetReceiver::class.java
        "mood-today" -> MoodTodayWidgetReceiver::class.java
        "exercise-today" -> ExerciseTodayWidgetReceiver::class.java
        "daily-intention" -> DailyIntentionWidgetReceiver::class.java
        "assistant-quick" -> AssistantQuickWidgetReceiver::class.java
        "team-messages" -> TeamMessagesWidgetReceiver::class.java
        else -> null
    }

    /** Every registry widget id has a receiver (the registry is the source of truth). */
    val allIds: List<String> get() = WidgetRegistry.all.map { it.id }

    /** Minimum provider size (dp) for a widget: its smallest supported registry size. */
    fun minSizeDp(widgetId: String): Pair<Int, Int> {
        val def = WidgetRegistry.byId(widgetId) ?: return 180 to 180
        val smallest = def.sizes.minByOrNull { it.minWidthDp * it.minHeightDp }
            ?: return 180 to 180
        return smallest.minWidthDp to smallest.minHeightDp
    }
}

/** Dhikr key stored in the widget state, resolved against the registry (unknown → default). */
fun resolveDhikrKey(state: Preferences): String {
    val key = state[GlanceWidgetCatalog.KEY_DHIKR] ?: TasbeehDhikrs.DEFAULT_KEY
    return TasbeehDhikrs.byKey(key)?.key ?: TasbeehDhikrs.DEFAULT_KEY
}

/** Tasbeeh target from widget state, clamped to the registry range (default: the dhikr's own). */
fun resolveTarget(state: Preferences, dhikrKey: String): Int {
    val dhikr = TasbeehDhikrs.byKey(dhikrKey) ?: TasbeehDhikrs.all.first()
    val stored = state[GlanceWidgetCatalog.KEY_TARGET]
    return if (stored == null) dhikr.defaultTarget else stored.coerceIn(1, 100000)
}

/** Task filter from widget state (registry default: "today"). */
fun resolveFilter(state: Preferences): String {
    val filter = state[GlanceWidgetCatalog.KEY_FILTER] ?: "today"
    return if (filter in setOf("today", "all", "overdue")) filter else "today"
}

/** Max items from widget state, clamped to the registry range 1..10 (default 5, notes 3). */
fun resolveMaxItems(state: Preferences, default: Int = 5): Int {
    val stored = state[GlanceWidgetCatalog.KEY_MAX_ITEMS] ?: return default.coerceIn(1, 10)
    return stored.coerceIn(1, 10)
}

/** Pomodoro minutes from widget state, clamped to the registry range 5..120 (default 25). */
fun resolveMinutes(state: Preferences): Int {
    val stored = state[GlanceWidgetCatalog.KEY_MINUTES] ?: return 25
    return stored.coerceIn(5, 120)
}

/**
 * Next adhkar item to show: the first item with remaining count > 0 at or
 * after [from] (wrapping around). -1 when every item is done. Pure.
 */
fun nextRemainingAdhkarIndex(remaining: List<Int>, from: Int): Int {
    if (remaining.isEmpty()) return -1
    for (offset in remaining.indices) {
        val index = (from + offset) % remaining.size
        if (remaining[index] > 0) return index
    }
    return -1
}
