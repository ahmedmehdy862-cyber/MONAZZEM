package com.focusstudy.poc.widget
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/** * v36 Phase 4 — one Glance receiver per registry widget. * * The launcher lists widgets per receiver, so every registry widget needs * its own receiver even though they all render through the same * [MonazzemGlanceWidget] class (the widget id selects the content). * Generated from WidgetRegistry (45 widgets); the mapping is checked by * GlanceWidgetCatalogTest — a registry id without a receiver fails CI. */
class TodayTasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("today-tasks")
}

class CompletedTasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("completed-tasks")
}

class PriorityTasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("priority-tasks")
}

class TodayCompletionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("today-completion")
}

class WeeklyProgressWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("weekly-progress")
}

class UpcomingDeadlinesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("upcoming-deadlines")
}

class DailyGoalsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("daily-goals")
}

class OverdueTasksWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("overdue-tasks")
}

class NextTaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("next-task")
}

class QuickNotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("quick-notes")
}

class PomodoroWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("pomodoro")
}

class CurrentFocusSessionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("current-focus-session")
}

class TaskTimeLeftWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("task-time-left")
}

class TodayScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("today-schedule")
}

class WeeklyCalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("weekly-calendar")
}

class FocusStatsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("focus-stats")
}

class FocusStartStopWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("focus-start-stop")
}

class TodayHabitsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("today-habits")
}

class HabitStreakWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("habit-streak")
}

class HabitCompletionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("habit-completion")
}

class HabitWeeklyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("habit-weekly")
}

class PersonalGoalsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("personal-goals")
}

class GoalCountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("goal-countdown")
}

class SkillsProgressWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("skills-progress")
}

class StudySessionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("study-sessions")
}

class StudyHoursWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("study-hours")
}

class StudyScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("study-schedule")
}

class SubjectProgressWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("subject-progress")
}

class UpcomingExamsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("upcoming-exams")
}

class LectureNextWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("lecture-next")
}

class TasbeehWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("tasbeeh")
}

class AdhkarMorningWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("adhkar-morning")
}

class AdhkarEveningWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("adhkar-evening")
}

class PrayerTimesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("prayer-times")
}

class NextPrayerCountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("next-prayer-countdown")
}

class QuranWirdProgressWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("quran-wird-progress")
}

class AyahOfDayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("ayah-of-day")
}

class ImportantRemindersWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("important-reminders")
}

class HealthTodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("health-today")
}

class MoneyTodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("money-today")
}

class MoodTodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("mood-today")
}

class ExerciseTodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("exercise-today")
}

class DailyIntentionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("daily-intention")
}

class AssistantQuickWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("assistant-quick")
}

class TeamMessagesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MonazzemGlanceWidget("team-messages")
}

