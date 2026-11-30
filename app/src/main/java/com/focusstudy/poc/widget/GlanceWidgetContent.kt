package com.focusstudy.poc.widget

import androidx.compose.runtime.Composable
import androidx.glance.text.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.Button
import androidx.glance.LocalContext
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.action.clickable
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.GlanceTheme
import androidx.datastore.preferences.core.booleanPreferencesKey
import java.time.Instant
import java.time.ZoneId
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.focusstudy.poc.AdhkarIndex
import com.focusstudy.poc.DashboardSnapshot
import com.focusstudy.poc.QuranData
import com.focusstudy.poc.TasbeehDhikrs
import com.focusstudy.poc.WidgetRegistry
import com.focusstudy.poc.assistantQuickText
import com.focusstudy.poc.countdownText
import com.focusstudy.poc.exerciseNameById
import com.focusstudy.poc.filterTasks
import com.focusstudy.poc.habitStreakDays
import com.focusstudy.poc.longestStreakDays
import com.focusstudy.poc.minutesText
import com.focusstudy.poc.moneyText
import com.focusstudy.poc.widgetOpenRoute
import com.focusstudy.poc.wirdRange
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/**
 * v36 Phase 4 — Glance content for all 45 registry widgets.
 *
 * Every renderer reads from the same [DashboardSnapshot] the in-app
 * Dashboard uses (real local data only — no invented content) and from the
 * widget's own Glance state (per-instance settings: dhikr, filter,
 * maxItems, minutes). Loading / empty / error states follow the registry
 * contract §2: empty shows «لا توجد بيانات بعد» + an open action, error
 * shows «تعذّر التحميل» + retry (opens the app), never a crash or blank.
 *
 * Light AND dark: colours come from [GlanceTheme] (system-resolved), never
 * hardcoded. Arabic-only, RTL (layout direction follows the locale).
 * No widget here shows the avatar photo — the profile feature has no
 * widget (photo safety hard rule).
 *
 * Pomodoro live ticking is impossible by design (Glance has no per-second
 * updates; WorkManager's floor is 15 minutes): the widget shows the state
 * at the last event and is refreshed by the session itself on start/finish
 * (see GlanceWidgetUpdater + SessionEngine hooks).
 */

private val MOOD_LABELS = listOf("سيئ", "عادي", "جيد", "سعيد", "رائع")
private val ARABIC_DAYS = listOf("السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة")

private fun timeText(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.US).format(Date(millis))

private fun dayName(date: LocalDate): String = ARABIC_DAYS[(date.dayOfWeek.value + 1) % 7]

private fun daysText(days: Long): String = when {
    days <= 0L -> "اليوم"
    days == 1L -> "غدًا"
    else -> "بعد $days يوم"
}

private fun daysUntil(targetMillis: Long, nowMillis: Long): Long =
    ((targetMillis - nowMillis) / 86_400_000L).coerceAtLeast(0)

@Composable
internal fun GlanceWidgetContent(
    widgetId: String,
    snapshot: DashboardSnapshot?,
    adhkarIndex: AdhkarIndex?,
    state: Preferences
) {
    val def = WidgetRegistry.byId(widgetId)
    val title = def?.name ?: "مُنظِّم"
    val route = widgetOpenRoute(widgetId)
    val size = LocalSize.current
    val compact = size.width < 200.dp
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.background)
            .padding(12.dp)
            .cornerRadius(16.dp)
            .clickable(actionStartActivity(GlanceWidgetIntents.openAppIntent(LocalContext.current, route))),
        verticalAlignment = Alignment.Vertical.Top,
        horizontalAlignment = Alignment.Horizontal.Start
    ) {
        // Header: widget name (+ open affordance is the whole card tap).
        Text(
            text = title,
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = GlanceTheme.colors.onBackground,
                textAlign = TextAlign.Start
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        if (snapshot == null) {
            ErrorContent(route)
            return@Column
        }
        when (widgetId) {
            "today-tasks" -> TodayTasksContent(snapshot, state)
            "completed-tasks" -> SimpleTaskListContent(snapshot.doneTodayTasks, "لا توجد مهام مكتملة اليوم", route, state)
            "priority-tasks" -> SimpleTaskListContent(snapshot.priorityTasks, "لا توجد مهام ذات أولوية", route, state)
            "today-completion" -> TodayCompletionContent(snapshot)
            "weekly-progress" -> WeeklyProgressContent(snapshot)
            "upcoming-deadlines" -> UpcomingDeadlinesContent(snapshot, state)
            "daily-goals" -> GoalsContent(snapshot, state)
            "overdue-tasks" -> SimpleTaskListContent(snapshot.overdueTasks, "لا توجد مهام متأخرة — عاش!", route, state)
            "next-task" -> NextTaskContent(snapshot)
            "quick-notes" -> QuickNotesContent(snapshot, state)
            "pomodoro" -> PomodoroContent(snapshot, state)
            "current-focus-session" -> CurrentSessionContent(snapshot)
            "task-time-left" -> TaskTimeLeftContent(snapshot)
            "today-schedule" -> TodayScheduleContent(snapshot, state)
            "weekly-calendar" -> WeeklyCalendarContent(snapshot)
            "focus-stats" -> FocusStatsContent(snapshot)
            "focus-start-stop" -> FocusStartStopContent(snapshot, state)
            "today-habits" -> TodayHabitsContent(snapshot, state)
            "habit-streak" -> HabitStreakContent(snapshot)
            "habit-completion" -> HabitCompletionContent(snapshot)
            "habit-weekly" -> HabitWeeklyContent(snapshot)
            "personal-goals" -> GoalsContent(snapshot, state)
            "goal-countdown" -> GoalCountdownContent(snapshot)
            "skills-progress" -> SkillsContent(snapshot, state)
            "study-sessions" -> StudySessionsContent(snapshot, state)
            "study-hours" -> StudyHoursContent(snapshot)
            "study-schedule" -> StudyScheduleContent(snapshot, state)
            "subject-progress" -> SubjectProgressContent(snapshot, state)
            "upcoming-exams" -> UpcomingExamsContent(snapshot, state)
            "lecture-next" -> LectureNextContent(snapshot)
            "tasbeeh" -> TasbeehContent(snapshot, state, compact)
            "adhkar-morning" -> AdhkarContent(snapshot, adhkarIndex, state, "morning")
            "adhkar-evening" -> AdhkarContent(snapshot, adhkarIndex, state, "evening")
            "prayer-times" -> PrayerTimesContent(snapshot, state)
            "next-prayer-countdown" -> NextPrayerContent(snapshot)
            "quran-wird-progress" -> WirdContent(snapshot)
            "ayah-of-day" -> AyahContent(snapshot)
            "important-reminders" -> RemindersContent(snapshot, state)
            "health-today" -> HealthContent(snapshot)
            "money-today" -> MoneyContent(snapshot)
            "mood-today" -> MoodContent(snapshot)
            "exercise-today" -> ExerciseContent(snapshot, state)
            "daily-intention" -> IntentionContent(snapshot)
            "assistant-quick" -> AssistantContent(snapshot)
            "team-messages" -> TeamMessagesContent(snapshot)
            else -> EmptyContent("لا توجد بيانات بعد", route)
        }
    }
}

// ------------------------------------------------------------ shared bits

@Composable
private fun BodyText(text: String, bold: Boolean = false, size: Int = 14, maxLines: Int = 2) {
    Text(
        text = text,
        style = TextStyle(
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = size.sp,
            color = GlanceTheme.colors.onBackground,
            textAlign = TextAlign.Start
        ),
        maxLines = maxLines
    )
}

@Composable
private fun MutedText(text: String, size: Int = 12) {
    Text(
        text = text,
        style = TextStyle(
            fontSize = size.sp,
            color = GlanceTheme.colors.onSurface,
            textAlign = TextAlign.Start
        ),
        maxLines = 2
    )
}

@Composable
private fun EmptyContent(text: String, route: String) {
    BodyText(text)
    Spacer(modifier = GlanceModifier.height(8.dp))
    Button(
        text = "فتح",
        onClick = actionStartActivity(
            GlanceWidgetIntents.openAppIntent(LocalContext.current, route)
        )
    )
}

@Composable
private fun ErrorContent(route: String) {
    BodyText("تعذّر التحميل", bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("حاول مرة أخرى بفتح التطبيق")
    Spacer(modifier = GlanceModifier.height(8.dp))
    Button(
        text = "إعادة المحاولة",
        onClick = actionStartActivity(
            GlanceWidgetIntents.openAppIntent(LocalContext.current, route)
        )
    )
}

@Composable
private fun ProgressBar(fraction: Float) {
    Spacer(modifier = GlanceModifier.height(6.dp))
    LinearProgressIndicator(
        progress = fraction.coerceIn(0f, 1f),
        modifier = GlanceModifier.fillMaxWidth().height(8.dp),
        color = GlanceTheme.colors.primary
    )
}

@Composable
private fun TaskRow(task: com.focusstudy.poc.StudyTask, showComplete: Boolean = true) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(0.dp, 3.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        if (showComplete) {
            Button(
                text = "✓",
                onClick = actionRunCallback<CompleteTaskAction>(taskIdParams(task.id)),
                modifier = GlanceModifier.padding(0.dp, 0.dp, 6.dp, 0.dp)
            )
        }
        BodyText(task.title, maxLines = 1)
    }
}

// ------------------------------------------------------------ A. tasks

@Composable
private fun TodayTasksContent(snapshot: DashboardSnapshot, state: Preferences) {
    val filter = resolveFilter(state)
    val maxItems = resolveMaxItems(state, 5)
    val includeDone = state[GlanceWidgetCatalog.KEY_SHOW_COMPLETED] ?: false
    val tasks = filterTasks(snapshot.tasks, filter, snapshot.now, snapshot.dayStart, snapshot.dayEnd, includeDone)
        .take(maxItems)
    if (tasks.isEmpty()) {
        EmptyContent("لا توجد مهام بعد", "tasks")
        return
    }
    tasks.forEach { TaskRow(it) }
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("المتبقي اليوم: ${snapshot.todayOpenTasks.size}")
}

@Composable
private fun SimpleTaskListContent(
    tasks: List<com.focusstudy.poc.StudyTask>,
    emptyText: String,
    route: String,
    state: Preferences
) {
    val maxItems = resolveMaxItems(state, 5)
    val shown = tasks.take(maxItems)
    if (shown.isEmpty()) {
        EmptyContent(emptyText, route)
        return
    }
    shown.forEach { TaskRow(it) }
}

@Composable
private fun TodayCompletionContent(snapshot: DashboardSnapshot) {
    val due = snapshot.tasks.filter {
        (it.dueAt ?: Long.MAX_VALUE) in snapshot.dayStart..snapshot.dayEnd ||
            (it.isDone && (it.completedAt ?: 0L) in snapshot.dayStart..snapshot.dayEnd)
    }
    val done = due.count { it.isDone }
    val pct = if (due.isEmpty()) 0 else (done * 100 / due.size)
    BodyText("$pct٪", bold = true, size = 28, maxLines = 1)
    MutedText("أنجزت $done من ${due.size} مهام اليوم")
    ProgressBar(snapshot.todayCompletion)
}

@Composable
private fun WeeklyProgressContent(snapshot: DashboardSnapshot) {
    BodyText("أنجزت ${snapshot.completedThisWeek} مهمة هذا الأسبوع", bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("وقت التركيز: ${minutesText(snapshot.focusMinutesWeek)}")
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("جلسات هذا الأسبوع: ${snapshot.sessionsWeek.size}")
}

@Composable
private fun UpcomingDeadlinesContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val upcoming = snapshot.tasks
        .filter { it.status != com.focusstudy.poc.TaskStatus.DONE && it.status != com.focusstudy.poc.TaskStatus.CANCELLED && it.dueAt != null && it.dueAt >= snapshot.now }
        .sortedBy { it.dueAt }
        .take(maxItems)
    if (upcoming.isEmpty()) {
        EmptyContent("لا توجد مواعيد نهائية قادمة", "tasks")
        return
    }
    upcoming.forEach { task ->
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            BodyText(task.title, maxLines = 1)
            Spacer(modifier = GlanceModifier.width(6.dp))
            MutedText(daysText(daysUntil(task.dueAt!!, snapshot.now)))
        }
    }
}

@Composable
private fun GoalsContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val goals = snapshot.goals.filter { it.status == "active" }.take(maxItems)
    if (goals.isEmpty()) {
        EmptyContent("لا توجد أهداف بعد", "goals")
        return
    }
    goals.forEach { goal ->
        BodyText(goal.title, maxLines = 1)
        MutedText("${goal.current} / ${goal.target} ${goal.unit}")
        ProgressBar(goal.progress)
        Spacer(modifier = GlanceModifier.height(4.dp))
    }
}

@Composable
private fun NextTaskContent(snapshot: DashboardSnapshot) {
    val next = snapshot.nextTask
    if (next == null) {
        EmptyContent("لا توجد مهام قادمة — يومك حر!", "tasks")
        return
    }
    BodyText(next.title, bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText(if (next.dueAt != null) "الموعد: ${timeText(next.dueAt)} — ${daysText(daysUntil(next.dueAt, snapshot.now))}" else "بلا موعد محدد")
    Spacer(modifier = GlanceModifier.height(8.dp))
    Button(
        text = "بدء جلسة",
        onClick = actionRunCallback<StartPomodoroAction>(widgetIdParams("next-task"))
    )
}

// ------------------------------------------------------------ B. focus

@Composable
private fun QuickNotesContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 3)
    val notes = snapshot.notes.take(maxItems)
    if (notes.isEmpty()) {
        EmptyContent("لا توجد ملاحظات بعد", "notes")
        return
    }
    notes.forEach { note ->
        BodyText(note.title.ifBlank { "ملاحظة" }, bold = true, maxLines = 1)
        if (note.body.isNotBlank()) MutedText(note.body)
        Spacer(modifier = GlanceModifier.height(4.dp))
    }
}

@Composable
private fun PomodoroContent(snapshot: DashboardSnapshot, state: Preferences) {
    val minutes = resolveMinutes(state)
    val active = snapshot.activeSession
    if (active != null) {
        BodyText("جلسة جارية", bold = true)
        Spacer(modifier = GlanceModifier.height(4.dp))
        MutedText(active.taskTitle)
        Spacer(modifier = GlanceModifier.height(4.dp))
        BodyText(countdownText(active.endsAt, snapshot.now), bold = true, size = 18)
    } else {
        BodyText("بومودورو — $minutes دقيقة", bold = true)
        Spacer(modifier = GlanceModifier.height(4.dp))
        MutedText("جاهز للبدء — يُحدَّث عند بدء الجلسة وانتهائها")
        Spacer(modifier = GlanceModifier.height(8.dp))
        Button(
            text = "بدء",
            onClick = actionRunCallback<StartPomodoroAction>(widgetIdParams("pomodoro"))
        )
    }
}

@Composable
private fun CurrentSessionContent(snapshot: DashboardSnapshot) {
    val active = snapshot.activeSession
    if (active == null) {
        EmptyContent("لا توجد جلسة جارية", "planner")
        return
    }
    BodyText(active.taskTitle, bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    BodyText(countdownText(active.endsAt, snapshot.now), bold = true, size = 18)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("إنهاء الجلسة يتم من داخل التطبيق")
}

@Composable
private fun TaskTimeLeftContent(snapshot: DashboardSnapshot) {
    val next = snapshot.nextTask
    if (next == null) {
        EmptyContent("لا توجد مهمة قادمة", "tasks")
        return
    }
    BodyText(next.title, bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    BodyText("متبقٍ ${minutesText(next.remainingMinutes)}", bold = true, size = 18)
    ProgressBar(next.progress)
}

@Composable
private fun TodayScheduleContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val events = snapshot.eventsToday.sortedBy { it.startsAt }.take(maxItems)
    val tasks = snapshot.todayOpenTasks.filter { it.dueAt != null }.sortedBy { it.dueAt }.take(maxItems)
    if (events.isEmpty() && tasks.isEmpty()) {
        EmptyContent("لا توجد مواعيد اليوم", "calendar")
        return
    }
    events.forEach { event ->
        BodyText("${timeText(event.startsAt)} — ${event.title}", maxLines = 1)
    }
    tasks.forEach { task ->
        BodyText("${timeText(task.dueAt!!)} — ${task.title}", maxLines = 1)
    }
}

@Composable
private fun WeeklyCalendarContent(snapshot: DashboardSnapshot) {
    val today = LocalDate.parse(snapshot.today)
    val weekStart = today.with(java.time.DayOfWeek.SATURDAY)
    for (offset in 0..6) {
        val day = weekStart.plusDays(offset.toLong())
        val (start, end) = com.focusstudy.poc.dayBounds(day, java.time.ZoneId.systemDefault())
        val count = snapshot.eventsWeek.count { it.startsAt in start..end }
        val mark = if (day == today) " ← اليوم" else ""
        BodyText("${dayName(day)}: ${if (count == 0) "—" else "$count موعد"}$mark", maxLines = 1)
    }
}

@Composable
private fun FocusStatsContent(snapshot: DashboardSnapshot) {
    BodyText("اليوم: ${minutesText(snapshot.focusMinutesToday)}", bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("هذا الأسبوع: ${minutesText(snapshot.focusMinutesWeek)}")
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("جلسات اليوم: ${snapshot.sessionsToday.size}")
}

@Composable
private fun FocusStartStopContent(snapshot: DashboardSnapshot, state: Preferences) {
    val active = snapshot.activeSession
    if (active != null) {
        BodyText("جلسة جارية: ${active.taskTitle}", bold = true)
        Spacer(modifier = GlanceModifier.height(4.dp))
        BodyText(countdownText(active.endsAt, snapshot.now), bold = true, size = 18)
        Spacer(modifier = GlanceModifier.height(4.dp))
        MutedText("الإيقاف يتم من داخل التطبيق")
    } else {
        BodyText("لا توجد جلسة جارية", bold = true)
        Spacer(modifier = GlanceModifier.height(8.dp))
        Button(
            text = "بدء جلسة تركيز",
            onClick = actionRunCallback<StartPomodoroAction>(widgetIdParams("focus-start-stop"))
        )
    }
}

// ------------------------------------------------------------ C. habits/goals

@Composable
private fun TodayHabitsContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val habits = snapshot.habits.filter { !it.archived }.take(maxItems)
    if (habits.isEmpty()) {
        EmptyContent("لا توجد عادات بعد", "life")
        return
    }
    habits.forEach { habit ->
        val done = habit.id in snapshot.habitDoneToday
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Button(
                text = if (done) "✓" else "○",
                onClick = actionRunCallback<ToggleHabitAction>(habitIdParams(habit.id)),
                modifier = GlanceModifier.padding(0.dp, 0.dp, 6.dp, 0.dp)
            )
            BodyText(habit.name, maxLines = 1)
        }
    }
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("أنجزت ${snapshot.habitsDoneCount} من ${snapshot.habitsTotalCount} عادات")
}

@Composable
private fun HabitStreakContent(snapshot: DashboardSnapshot) {
    val today = LocalDate.parse(snapshot.today)
    val streaks = snapshot.habits.map { habit ->
        habitStreakDays(snapshot.habitDoneDays[habit.id].orEmpty(), today)
    }
    val best = streaks.maxOrNull() ?: 0
    val longest = snapshot.habits.map { habit ->
        longestStreakDays(snapshot.habitDoneDays[habit.id].orEmpty())
    }.maxOrNull() ?: 0
    BodyText("أطول سلسلة حالية: $best يوم", bold = true, size = 18)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("أطول سلسلة على الإطلاق: $longest يوم")
}

@Composable
private fun HabitCompletionContent(snapshot: DashboardSnapshot) {
    val pct = (snapshot.habitsCompletion * 100).toInt()
    BodyText("$pct٪", bold = true, size = 28, maxLines = 1)
    MutedText("أنجزت ${snapshot.habitsDoneCount} من ${snapshot.habitsTotalCount} عادات اليوم")
    ProgressBar(snapshot.habitsCompletion)
}

@Composable
private fun HabitWeeklyContent(snapshot: DashboardSnapshot) {
    val today = LocalDate.parse(snapshot.today)
    for (offset in 6 downTo 0) {
        val day = today.minusDays(offset.toLong())
        val done = snapshot.habitDoneDays.values.count { day.toString() in it }
        val total = snapshot.habitsTotalCount
        BodyText("${dayName(day)}: $done / $total", maxLines = 1)
    }
}

@Composable
private fun GoalCountdownContent(snapshot: DashboardSnapshot) {
    val goal = snapshot.goals
        .filter { it.status == "active" && it.dueAt != null && it.dueAt >= snapshot.now }
        .minByOrNull { it.dueAt!! }
    if (goal == null) {
        EmptyContent("لا يوجد هدف بموعد قادم", "goals")
        return
    }
    BodyText(goal.title, bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    BodyText(daysText(daysUntil(goal.dueAt!!, snapshot.now)), bold = true, size = 20)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("${(goal.progress * 100).toInt()}٪ من الهدف (${goal.current} / ${goal.target} ${goal.unit})")
    ProgressBar(goal.progress)
}

@Composable
private fun SkillsContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val skills = snapshot.skills.take(maxItems)
    if (skills.isEmpty()) {
        EmptyContent("لا توجد مهارات بعد", "skills")
        return
    }
    skills.forEach { skill ->
        BodyText(skill.name, maxLines = 1)
        MutedText("المستوى ${skill.level} من ${skill.targetLevel} — ${minutesText(skill.minutes)} تدريب")
        ProgressBar(skill.progress)
        Spacer(modifier = GlanceModifier.height(4.dp))
    }
}

// ------------------------------------------------------------ D. study

@Composable
private fun StudySessionsContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val sessions = snapshot.sessionsToday.take(maxItems)
    if (sessions.isEmpty()) {
        EmptyContent("لا توجد جلسات مذاكرة اليوم", "planner")
        return
    }
    sessions.forEach { metric ->
        val title = snapshot.tasks.firstOrNull { it.id == metric.taskId }?.title ?: "جلسة مذاكرة"
        val minutes = ((metric.endsAt - metric.startedAt) / 60_000L).toInt().coerceAtLeast(0)
        BodyText("$title — ${minutesText(minutes)}", maxLines = 1)
    }
}

@Composable
private fun StudyHoursContent(snapshot: DashboardSnapshot) {
    BodyText("اليوم: ${minutesText(snapshot.focusMinutesToday)}", bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("هذا الأسبوع: ${minutesText(snapshot.focusMinutesWeek)}")
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("إجمالي وقت التركيز: ${minutesText(snapshot.totalFocusedMinutes)}")
}

@Composable
private fun StudyScheduleContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val events = snapshot.eventsWeek.filter { it.startsAt >= snapshot.now }.sortedBy { it.startsAt }.take(maxItems)
    if (events.isEmpty()) {
        EmptyContent("لا توجد محاضرات أو جلسات قادمة", "calendar")
        return
    }
    events.forEach { event ->
        BodyText("${timeText(event.startsAt)} — ${event.title}", maxLines = 1)
    }
}

@Composable
private fun SubjectProgressContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    if (snapshot.subjects.isEmpty()) {
        EmptyContent("لا توجد مواد بعد", "subjects")
        return
    }
    val minutesBySubject = HashMap<Long, Int>()
    snapshot.sessionsWeek.forEach { metric ->
        val subjectId = snapshot.tasks.firstOrNull { it.id == metric.taskId }?.subjectId ?: return@forEach
        val minutes = ((metric.endsAt - metric.startedAt) / 60_000L).toInt().coerceAtLeast(0)
        minutesBySubject[subjectId] = (minutesBySubject[subjectId] ?: 0) + minutes
    }
    snapshot.subjects.take(maxItems).forEach { subject ->
        val minutes = minutesBySubject[subject.id] ?: 0
        val goal = subject.goalMinutes.coerceAtLeast(1)
        BodyText(subject.name, maxLines = 1)
        MutedText("${minutesText(minutes)} / ${minutesText(goal)}")
        ProgressBar(minutes.toFloat() / goal)
        Spacer(modifier = GlanceModifier.height(4.dp))
    }
}

@Composable
private fun UpcomingExamsContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val exams = snapshot.subjects
        .filter { it.nextExamAt != null && it.nextExamAt >= snapshot.now }
        .sortedBy { it.nextExamAt }
        .take(maxItems)
    if (exams.isEmpty()) {
        EmptyContent("لا توجد امتحانات قادمة", "subjects")
        return
    }
    exams.forEach { subject ->
        val days = daysUntil(subject.nextExamAt!!, snapshot.now)
        BodyText("${subject.name} — ${daysText(days)}", maxLines = 1)
    }
}

@Composable
private fun LectureNextContent(snapshot: DashboardSnapshot) {
    val next = snapshot.eventsWeek.filter { it.startsAt >= snapshot.now }.minByOrNull { it.startsAt }
    if (next == null) {
        EmptyContent("لا توجد محاضرات قادمة", "calendar")
        return
    }
    BodyText(next.title, bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("${dayName(Instant.ofEpochMilli(next.startsAt).atZone(ZoneId.systemDefault()).toLocalDate())} — ${timeText(next.startsAt)}")
}

// ------------------------------------------------------------ E. islamic

@Composable
private fun TasbeehContent(snapshot: DashboardSnapshot, state: Preferences, compact: Boolean) {
    val dhikrKey = resolveDhikrKey(state)
    val dhikr = TasbeehDhikrs.byKey(dhikrKey) ?: TasbeehDhikrs.all.first()
    val target = resolveTarget(state, dhikrKey)
    val count = snapshot.tasbeeh.countFor(dhikrKey)
    BodyText(dhikr.text, bold = true, size = 18)
    Spacer(modifier = GlanceModifier.height(2.dp))
    BodyText("$count / $target", bold = true, size = 24, maxLines = 1)
    ProgressBar(if (target <= 0) 0f else count.toFloat() / target)
    Spacer(modifier = GlanceModifier.height(8.dp))
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
        Button(
            text = "＋ تسبيحة",
            onClick = actionRunCallback<TasbeehIncrementAction>(widgetIdParams("tasbeeh"))
        )
        Spacer(modifier = GlanceModifier.width(6.dp))
        Button(
            text = "−",
            onClick = actionRunCallback<TasbeehDecrementAction>(widgetIdParams("tasbeeh"))
        )
    }
    if (!compact) {
        Spacer(modifier = GlanceModifier.height(6.dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
            Button(
                text = "الذكر التالي",
                onClick = actionRunCallback<TasbeehNextDhikrAction>(widgetIdParams("tasbeeh"))
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Button(
                text = "تصفير",
                onClick = actionRunCallback<TasbeehResetAction>(widgetIdParams("tasbeeh"))
            )
        }
        Spacer(modifier = GlanceModifier.height(4.dp))
        MutedText("إجمالي تسبيحات اليوم: ${snapshot.tasbeeh.total}")
    }
}

@Composable
private fun AdhkarContent(
    snapshot: DashboardSnapshot,
    adhkarIndex: AdhkarIndex?,
    state: Preferences,
    set: String
) {
    val items = adhkarIndex?.items.orEmpty()
    if (items.isEmpty()) {
        EmptyContent("تعذّرت قراءة الأذكار", "adhkar")
        return
    }
    val remaining = if (set == "evening") snapshot.adhkarEveningLeft else snapshot.adhkarMorningLeft
    val left = if (remaining.size == items.size) remaining else items.map { it.repeat }
    val pos = state[GlanceWidgetCatalog.KEY_ADHKAR_POS] ?: 0
    val current = nextRemainingAdhkarIndex(left, pos)
    val done = left.count { it <= 0 }
    if (current < 0) {
        BodyText("أكملت أذكار ${if (set == "evening") "المساء" else "الصباح"} كلها — تقبّل الله", bold = true)
        Spacer(modifier = GlanceModifier.height(4.dp))
        MutedText("المصدر: ${adhkarIndex?.source ?: "حصن المسلم"}")
        return
    }
    val item = items[current]
    BodyText(item.text, size = 14, maxLines = 4)
    Spacer(modifier = GlanceModifier.height(6.dp))
    MutedText("متبقٍ ${left[current]} من ${item.repeat} — أنجزت $done من ${items.size}")
    Spacer(modifier = GlanceModifier.height(8.dp))
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Vertical.CenterVertically) {
        Button(
            text = "إكمال الذكر",
            onClick = actionRunCallback<AdhkarCompleteAction>(adhkarParams("adhkar-$set", set))
        )
        Spacer(modifier = GlanceModifier.width(6.dp))
        Button(
            text = "التالي",
            onClick = actionRunCallback<AdhkarNextAction>(adhkarParams("adhkar-$set", set))
        )
    }
}

@Composable
private fun PrayerTimesContent(snapshot: DashboardSnapshot, state: Preferences) {
    val nextOnly = state[booleanPreferencesKey("showNextOnly")] ?: false
    if (snapshot.prayersToday.isEmpty()) {
        EmptyContent("لم تُحسب مواقيت اليوم بعد — افتح إعدادات الصلاة", "prayer_times")
        return
    }
    val prayers = if (nextOnly) snapshot.nextPrayer?.let { listOf(it) } ?: emptyList() else snapshot.prayersToday
    prayers.forEach { prayer ->
        val isNext = prayer.name == snapshot.nextPrayer?.name && prayer.atMillis == snapshot.nextPrayer?.atMillis
        BodyText(
            "${prayer.name}: ${timeText(prayer.atMillis)}${if (isNext) " ← القادمة" else ""}",
            bold = isNext, maxLines = 1
        )
    }
}

@Composable
private fun NextPrayerContent(snapshot: DashboardSnapshot) {
    val next = snapshot.nextPrayer
    if (next == null) {
        EmptyContent("لم تُحسب الصلاة القادمة بعد", "prayer_times")
        return
    }
    BodyText("الصلاة القادمة: ${next.name}", bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    BodyText(countdownText(next.atMillis, snapshot.now), bold = true, size = 20)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("الموعد: ${timeText(next.atMillis)}")
}

@Composable
private fun WirdContent(snapshot: DashboardSnapshot) {
    val range = wirdRange(snapshot.wirdSettings, snapshot.wirdTotalPages)
    if (range.completed) {
        BodyText("تم ختم المصحف كاملًا — تقبّل الله", bold = true)
        return
    }
    BodyText("ورد اليوم: صفحات ${range.firstPage}–${range.lastPage}", bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("السورة: ${snapshot.wirdSettings.surah} — ${snapshot.wirdSettings.pagesPerDay} صفحات يوميًا")
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("إجمالي ما قرأته: ${snapshot.wirdTotalPages} صفحة")
    Spacer(modifier = GlanceModifier.height(8.dp))
    if (snapshot.wirdLoggedToday) {
        MutedText("تم تسجيل ورد اليوم ✓")
    } else {
        Button(
            text = "تسجيل ورد اليوم",
            onClick = actionRunCallback<LogWirdAction>(widgetIdParams("quran-wird-progress"))
        )
    }
}

@Composable
private fun AyahContent(snapshot: DashboardSnapshot) {
    val ayah = snapshot.ayahOfDay
    if (ayah == null) {
        EmptyContent("تعذّرت قراءة آية اليوم", "quran")
        return
    }
    BodyText(ayah.text, size = 15, maxLines = 5)
    Spacer(modifier = GlanceModifier.height(6.dp))
    MutedText("سورة ${snapshot.ayahSurahName} — آية ${ayah.ayah}")
}

// ------------------------------------------------------------ F. personal

@Composable
private fun RemindersContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 5)
    val reminders = snapshot.reminders.take(maxItems)
    if (reminders.isEmpty()) {
        EmptyContent("لا توجد تذكيرات مهمة", "tasks")
        return
    }
    reminders.forEach { reminder ->
        val task = snapshot.tasks.firstOrNull { it.id == reminder.taskId }
        val label = task?.title ?: "تذكير"
        BodyText("$label — ${timeText(reminder.fireAt)}", maxLines = 1)
    }
}

@Composable
private fun HealthContent(snapshot: DashboardSnapshot) {
    val health = snapshot.healthToday
    if (health == null) {
        EmptyContent("لم تسجّل صحتك اليوم بعد", "life")
        return
    }
    if (health.sleepHours != null) BodyText("النوم: ${health.sleepHours} ساعة")
    BodyText("الماء: ${health.waterCups} كوب")
    BodyText("الرياضة: ${health.exerciseMinutes} دقيقة")
    if (health.weight != null) BodyText("الوزن: ${health.weight} كجم")
}

@Composable
private fun MoneyContent(snapshot: DashboardSnapshot) {
    BodyText("مصروف اليوم: ${moneyText(snapshot.moneyOutToday)}", bold = true)
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("دخل اليوم: ${moneyText(snapshot.moneyInToday)}")
    Spacer(modifier = GlanceModifier.height(4.dp))
    MutedText("هذا الشهر — مصروف: ${moneyText(snapshot.moneyOutMonth)} / دخل: ${moneyText(snapshot.moneyInMonth)}")
}

@Composable
private fun MoodContent(snapshot: DashboardSnapshot) {
    val mood = snapshot.moodToday
    if (mood == null) {
        BodyText("لم تسجّل مزاجك اليوم بعد")
        Spacer(modifier = GlanceModifier.height(4.dp))
        MutedText("اضغط لفتح المزاج وتسجيله")
    } else {
        val label = MOOD_LABELS.getOrElse(mood - 1) { "مسجَّل" }
        BodyText("مزاجك اليوم: $label", bold = true, size = 18)
        Spacer(modifier = GlanceModifier.height(4.dp))
        MutedText("آخر الأيام: ${snapshot.moodRecent.take(3).joinToString("، ") { MOOD_LABELS.getOrElse(it.mood - 1) { "؟" } }}")
    }
}

@Composable
private fun ExerciseContent(snapshot: DashboardSnapshot, state: Preferences) {
    val maxItems = resolveMaxItems(state, 3)
    if (!snapshot.isExerciseDay && snapshot.exerciseDoneToday.isEmpty()) {
        EmptyContent("اليوم ليس يوم تمارين — أيام التمارين: السبت والاثنين والأربعاء", "life")
        return
    }
    val done = snapshot.exerciseDoneToday.take(maxItems)
    if (done.isEmpty()) {
        BodyText("اليوم يوم تمارين — لم تسجّل أي تمرين بعد")
    } else {
        BodyText("أنجزت ${snapshot.exerciseDoneToday.size} تمارين اليوم", bold = true)
        done.forEach { entry ->
            BodyText("✓ ${exerciseNameById(entry.exerciseId) ?: "تمرين"}", maxLines = 1)
        }
    }
}

@Composable
private fun IntentionContent(snapshot: DashboardSnapshot) {
    if (snapshot.dailyIntention.isBlank()) {
        EmptyContent("لم تحفظ نية اليوم بعد", "today")
        return
    }
    BodyText("«${snapshot.dailyIntention}»", bold = true, size = 15, maxLines = 4)
    Spacer(modifier = GlanceModifier.height(6.dp))
    MutedText("سلسلة أيام النية: ${snapshot.intentionStreak} يوم")
}

// ------------------------------------------------------------ app

@Composable
private fun AssistantContent(snapshot: DashboardSnapshot) {
    BodyText(assistantQuickText(snapshot), size = 14, maxLines = 4)
}

@Composable
private fun TeamMessagesContent(snapshot: DashboardSnapshot) {
    val messages = snapshot.teamMessages.take(3)
    if (messages.isEmpty()) {
        EmptyContent("لا توجد رسائل من الفريق", "messages")
        return
    }
    messages.forEach { message ->
        BodyText(message.title, bold = true, maxLines = 1)
        MutedText(message.body, size = 12)
        Spacer(modifier = GlanceModifier.height(4.dp))
    }
}
