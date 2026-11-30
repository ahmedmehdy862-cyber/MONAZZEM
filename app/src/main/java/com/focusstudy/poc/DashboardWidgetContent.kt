package com.focusstudy.poc

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CoPresent
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.Note
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.Wallet
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * In-app widget rendering — v36 Phase 3.
 *
 * Every widget instance on «تخصيص واجهتي» renders its REAL content from the
 * [DashboardSnapshot] (loaded from the real repositories). The same renderers
 * back the gallery preview. This is the in-app Dashboard — NOT the
 * home-screen widgets (Glance, Phase 4) and NOT a substitute for them.
 *
 * Contract states (registry-contract.md §2): loading shows a skeleton with
 * the widget name; empty shows «لا توجد بيانات بعد» with an action to open
 * the matching section; error never crashes and never shows a blank card.
 * No avatar/photo is ever rendered here (photo safety hard rule).
 */

/** Actions a widget can perform, wired by the Dashboard screen to real stores. */
data class DashboardWidgetActions(
    val onOpen: (String) -> Unit = {},
    val onCompleteTask: (Long) -> Unit = {},
    val onToggleHabit: (Long, Boolean) -> Unit = { _, _ -> },
    val onTasbeehTap: (String) -> Unit = {},
    val onTasbeehReset: (String) -> Unit = {},
    val onLogMood: (Int) -> Unit = {},
    val onLogWird: () -> Unit = {},
    /** Open the session setup for a task (null = general session). */
    val onStartFocus: (Long?) -> Unit = {}
)

/** Registry iconKey → Material icon; unknown keys fall back to the grid mark. */
fun widgetIcon(iconKey: String): ImageVector = when (iconKey) {
    "checklist" -> Icons.Filled.Checklist
    "check_circle" -> Icons.Filled.CheckCircle
    "priority_high" -> Icons.Filled.PriorityHigh
    "pie_chart" -> Icons.Filled.PieChart
    "bar_chart" -> Icons.Filled.BarChart
    "event" -> Icons.Filled.Event
    "flag" -> Icons.Filled.Flag
    "alarm" -> Icons.Filled.Alarm
    "arrow_forward" -> Icons.Filled.ArrowForward
    "note" -> Icons.Filled.Note
    "timer" -> Icons.Filled.Timer
    "play_circle" -> Icons.Filled.PlayCircle
    "hourglass_top" -> Icons.Filled.HourglassTop
    "today" -> Icons.Filled.Today
    "calendar_month" -> Icons.Filled.CalendarMonth
    "insights" -> Icons.Filled.Insights
    "play_arrow" -> Icons.Filled.PlayArrow
    "favorite" -> Icons.Filled.Favorite
    "local_fire_department" -> Icons.Filled.LocalFireDepartment
    "donut_large" -> Icons.Filled.DonutLarge
    "view_week" -> Icons.Filled.ViewWeek
    "date_range" -> Icons.Filled.DateRange
    "star" -> Icons.Filled.Star
    "school" -> Icons.Filled.School
    "schedule" -> Icons.Filled.Schedule
    "event_note" -> Icons.Filled.EventNote
    "book" -> Icons.Filled.Book
    "quiz" -> Icons.Filled.Quiz
    "co_present" -> Icons.Filled.CoPresent
    "refresh" -> Icons.Filled.Refresh
    "wb_sunny" -> Icons.Filled.WbSunny
    "nightlight" -> Icons.Filled.Nightlight
    "mosque" -> Icons.Filled.Mosque
    "menu_book" -> Icons.Filled.MenuBook
    "auto_stories" -> Icons.Filled.AutoStories
    "notifications" -> Icons.Filled.Widgets
    "monitor_heart" -> Icons.Filled.MonitorHeart
    "wallet" -> Icons.Filled.Wallet
    "mood" -> Icons.Filled.Mood
    "fitness_center" -> Icons.Filled.FitnessCenter
    "lightbulb" -> Icons.Filled.Lightbulb
    "smart_toy" -> Icons.Filled.SmartToy
    "mail" -> Icons.Filled.Mail
    else -> Icons.Filled.Widgets
}

/** Card height on the 2-column in-app grid, by registry size. */
fun widgetCardHeightDp(size: WidgetSize): Int = when (size) {
    WidgetSize.SMALL -> 132
    WidgetSize.WIDE -> 132
    WidgetSize.MEDIUM -> 196
    WidgetSize.LARGE -> 210
    WidgetSize.TALL -> 292
}

/** The card shell: title row (tap opens the matching section) + content. */
@Composable
fun WidgetCard(
    def: WidgetDefinition,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(FocusSpacing.radiusCard),
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, FocusColors.Outline)
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { onOpen() }
            ) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape)
                        .background(FocusColors.SurfaceHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = widgetIcon(def.iconKey),
                        contentDescription = null,
                        tint = FocusColors.Teal,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = def.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = FocusColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

/** Contract empty state: message + an action that opens the matching section. */
@Composable
fun ColumnScope.WidgetEmpty(text: String = "لا توجد بيانات بعد", openLabel: String = "فتح", onOpen: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextMuted,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(6.dp))
    OutlinedButton(onClick = onOpen, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text(openLabel)
    }
}

@Composable
fun ProgressLine(label: String, fraction: Float, valueText: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = FocusColors.TextPrimary
            )
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(FocusSpacing.progressHeight),
            color = FocusColors.Teal,
            trackColor = FocusColors.Outline
        )
    }
}

@Composable
fun BigStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = FocusColors.TextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = FocusColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun TaskRowItem(task: StudyTask, onComplete: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onComplete != null && !task.isDone) {
            Box(
                Modifier.size(24.dp).clip(CircleShape)
                    .background(FocusColors.SurfaceHigh)
                    .clickable { onComplete() },
                contentAlignment = Alignment.Center
            ) {
                Text("✓", color = FocusColors.Teal, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (task.isDone) FocusColors.TextMuted else FocusColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            task.dueAt?.let { due ->
                Text(
                    text = formatDueShort(due),
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextMuted,
                    maxLines = 1
                )
            }
        }
    }
}

/** «اليوم 14:30» / «غدًا 09:00» / «12/05» — short due label in Arabic. */
fun formatDueShort(dueAt: Long): String {
    val now = System.currentTimeMillis()
    val time = SimpleDateFormat("HH:mm", Locale("ar")).format(Date(dueAt))
    val day = 86_400_000L
    val todayStart = now - (now % day)
    return when {
        dueAt < todayStart -> SimpleDateFormat("dd/MM", Locale("ar")).format(Date(dueAt)) + " $time"
        dueAt < todayStart + day -> "اليوم $time"
        dueAt < todayStart + 2 * day -> "غدًا $time"
        else -> SimpleDateFormat("dd/MM", Locale("ar")).format(Date(dueAt)) + " $time"
    }
}

/** Renders one widget instance's real content. Unknown IDs render nothing (never crash). */
@Composable
internal fun DashboardWidgetContent(
    instance: WidgetInstance,
    snapshot: DashboardSnapshot,
    actions: DashboardWidgetActions,
    modifier: Modifier = Modifier
) {
    val def = WidgetRegistry.byId(instance.widgetId) ?: return
    val open: () -> Unit = { actions.onOpen(widgetOpenRoute(instance.widgetId)) }
    val maxItems = instance.setting("maxItems")?.toIntOrNull() ?: 5
    WidgetCard(def = def, onOpen = open, modifier = modifier) {
        when (instance.widgetId) {
            "today-tasks" -> TodayTasksContent(instance, snapshot, actions, maxItems)
            "completed-tasks" -> CompletedTasksContent(snapshot, actions, maxItems)
            "priority-tasks" -> PriorityTasksContent(snapshot, actions, maxItems)
            "today-completion" -> TodayCompletionContent(snapshot, actions)
            "weekly-progress" -> WeeklyProgressContent(snapshot, actions)
            "upcoming-deadlines" -> UpcomingDeadlinesContent(snapshot, actions, maxItems)
            "daily-goals" -> DailyGoalsContent(snapshot, actions, maxItems)
            "overdue-tasks" -> OverdueTasksContent(snapshot, actions, maxItems)
            "next-task" -> NextTaskContent(snapshot, actions)
            "quick-notes" -> QuickNotesContent(snapshot, actions, maxItems)
            "pomodoro" -> PomodoroContent(instance, snapshot, actions)
            "current-focus-session" -> CurrentSessionContent(snapshot, actions)
            "task-time-left" -> TaskTimeLeftContent(snapshot, actions)
            "today-schedule" -> TodayScheduleContent(snapshot, actions, maxItems)
            "weekly-calendar" -> WeeklyCalendarContent(snapshot, actions)
            "focus-stats" -> FocusStatsContent(snapshot, actions)
            "focus-start-stop" -> FocusStartStopContent(snapshot, actions)
            "today-habits" -> TodayHabitsContent(snapshot, actions, maxItems)
            "habit-streak" -> HabitStreakContent(instance, snapshot, actions)
            "habit-completion" -> HabitCompletionContent(snapshot, actions)
            "habit-weekly" -> HabitWeeklyContent(snapshot, actions)
            "personal-goals" -> PersonalGoalsContent(snapshot, actions, maxItems)
            "goal-countdown" -> GoalCountdownContent(snapshot, actions)
            "skills-progress" -> SkillsProgressContent(snapshot, actions, maxItems)
            "study-sessions" -> StudySessionsContent(snapshot, actions, maxItems)
            "study-hours" -> StudyHoursContent(snapshot, actions)
            "study-schedule" -> StudyScheduleContent(snapshot, actions, maxItems)
            "subject-progress" -> SubjectProgressContent(snapshot, actions, maxItems)
            "upcoming-exams" -> UpcomingExamsContent(snapshot, actions, maxItems)
            "lecture-next" -> LectureNextContent(snapshot, actions)
            "tasbeeh" -> TasbeehWidgetContent(instance, snapshot, actions)
            "adhkar-morning" -> AdhkarWidgetContent(morning = true, snapshot, actions)
            "adhkar-evening" -> AdhkarWidgetContent(morning = false, snapshot, actions)
            "prayer-times" -> PrayerTimesContent(instance, snapshot, actions)
            "next-prayer-countdown" -> NextPrayerCountdownContent(snapshot, actions)
            "quran-wird-progress" -> WirdProgressContent(snapshot, actions)
            "ayah-of-day" -> AyahOfDayContent(snapshot, actions)
            "important-reminders" -> ImportantRemindersContent(snapshot, actions, maxItems)
            "health-today" -> HealthTodayContent(snapshot, actions)
            "money-today" -> MoneyTodayContent(snapshot, actions)
            "mood-today" -> MoodTodayContent(snapshot, actions)
            "exercise-today" -> ExerciseTodayContent(snapshot, actions, maxItems)
            "daily-intention" -> DailyIntentionContent(snapshot, actions)
            "assistant-quick" -> AssistantQuickContent(snapshot, actions)
            "team-messages" -> TeamMessagesContent(snapshot, actions)
            else -> WidgetEmpty(onOpen = open)
        }
    }
}
// ---------------------------------------------------------------------------
// Per-widget renderers (all read from the real snapshot; empty store shows the
// contract empty state, never invented content).
// ---------------------------------------------------------------------------

@Composable
private fun ColumnScope.TodayTasksContent(
    instance: WidgetInstance,
    snapshot: DashboardSnapshot,
    actions: DashboardWidgetActions,
    maxItems: Int
) {
    val filter = instance.setting("filter") ?: "today"
    val showCompleted = instance.setting("showCompleted") == "true"
    val tasks = filterTasks(snapshot.tasks, filter, snapshot.now, snapshot.dayStart, snapshot.dayEnd, includeDone = showCompleted)
    if (tasks.isEmpty()) {
        WidgetEmpty(text = "لا توجد مهام لليوم بعد", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    val done = tasks.count { it.isDone }
    Text(
        text = "أنجزت $done من ${tasks.size}",
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tasks.take(maxItems).forEach { task ->
            TaskRowItem(task, onComplete = { actions.onCompleteTask(task.id) })
        }
    }
}

@Composable
private fun ColumnScope.CompletedTasksContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val done = snapshot.tasks.filter { it.isDone }.sortedByDescending { it.completedAt ?: 0L }
    if (done.isEmpty()) {
        WidgetEmpty(text = "لم تُنجز مهام بعد", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    Text("أنجزت ${done.size} ${if (done.size == 1) "مهمة" else "مهام"}", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        done.take(maxItems).forEach { TaskRowItem(it, onComplete = null) }
    }
}

@Composable
private fun ColumnScope.PriorityTasksContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val tasks = snapshot.priorityTasks
    if (tasks.isEmpty()) {
        WidgetEmpty(text = "لا توجد مهام ذات أولوية", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tasks.take(maxItems).forEach { TaskRowItem(it, onComplete = { actions.onCompleteTask(it.id) }) }
    }
}

@Composable
private fun ColumnScope.TodayCompletionContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val fraction = snapshot.todayCompletion
    val total = snapshot.tasks.count { (it.dueAt ?: Long.MAX_VALUE) in snapshot.dayStart..snapshot.dayEnd || it.isDone && (it.completedAt ?: 0L) in snapshot.dayStart..snapshot.dayEnd }
    val done = snapshot.tasks.count { it.isDone && (it.completedAt ?: 0L) in snapshot.dayStart..snapshot.dayEnd }
    if (total == 0) {
        WidgetEmpty(text = "لا توجد مهام لليوم بعد", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    BigStat(value = "${(fraction * 100).toInt()}٪", label = "أنجزت $done من $total")
    Spacer(Modifier.height(8.dp))
    ProgressLine(label = "إنجاز اليوم", fraction = fraction, valueText = "$done/$total")
}

@Composable
private fun ColumnScope.WeeklyProgressContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProgressLine(
            label = "مهام منجزة هذا الأسبوع",
            fraction = if (snapshot.tasks.isEmpty()) 0f else snapshot.completedThisWeek.toFloat() / snapshot.tasks.size.coerceAtLeast(1),
            valueText = "${snapshot.completedThisWeek}"
        )
        ProgressLine(
            label = "دقائق التركيز هذا الأسبوع",
            fraction = (snapshot.focusMinutesWeek / 600f).coerceIn(0f, 1f),
            valueText = minutesText(snapshot.focusMinutesWeek)
        )
        Text(
            text = "جلسات الأسبوع: ${snapshot.sessionsWeek.size} — اليوم: ${minutesText(snapshot.focusMinutesToday)}",
            style = MaterialTheme.typography.bodySmall,
            color = FocusColors.TextSecondary
        )
    }
}

@Composable
private fun ColumnScope.UpcomingDeadlinesContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val upcoming = snapshot.tasks
        .filter { it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED && it.dueAt != null && it.dueAt >= snapshot.now }
        .sortedBy { it.dueAt }
    if (upcoming.isEmpty()) {
        WidgetEmpty(text = "لا توجد مواعيد نهائية قادمة", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        upcoming.take(maxItems).forEach { TaskRowItem(it, onComplete = null) }
    }
}

@Composable
private fun ColumnScope.DailyGoalsContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val goals = snapshot.goals.filter { it.status == "active" }.sortedBy { it.dueAt ?: Long.MAX_VALUE }
    if (goals.isEmpty()) {
        WidgetEmpty(text = "لا توجد أهداف بعد", openLabel = "فتح الأهداف") { actions.onOpen("goals") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        goals.take(maxItems).forEach { goal ->
            ProgressLine(label = goal.title, fraction = goal.progress, valueText = "${goal.current}/${goal.target} ${goal.unit}")
        }
    }
}

@Composable
private fun ColumnScope.OverdueTasksContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val tasks = snapshot.overdueTasks
    if (tasks.isEmpty()) {
        Text("لا توجد مهام متأخرة — أحسنت!", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tasks.take(maxItems).forEach { TaskRowItem(it, onComplete = { actions.onCompleteTask(it.id) }) }
    }
}

@Composable
private fun ColumnScope.NextTaskContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val task = snapshot.nextTask
    if (task == null) {
        WidgetEmpty(text = "لا توجد مهمة تالية", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    TaskRowItem(task, onComplete = { actions.onCompleteTask(task.id) })
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = { actions.onStartFocus(task.id) },
        colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = androidx.compose.ui.graphics.Color.White)
    ) { Text("بدء جلسة") }
}

@Composable
private fun ColumnScope.QuickNotesContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val notes = snapshot.notes.sortedByDescending { it.updatedAt }
    if (notes.isEmpty()) {
        WidgetEmpty(text = "لا توجد ملاحظات بعد", openLabel = "فتح النوتة") { actions.onOpen("notes") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        notes.take(maxItems).forEach { note ->
            Text(
                text = note.title.ifBlank { note.body },
                style = MaterialTheme.typography.bodyMedium,
                color = FocusColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ColumnScope.PomodoroContent(instance: WidgetInstance, snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val minutes = instance.setting("minutes")?.toIntOrNull() ?: 25
    val active = snapshot.activeSession
    if (active != null) {
        Text("جلسة جارية: ${active.taskTitle}", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        CountdownText(targetMillis = active.endsAt)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { actions.onOpen("planner") }) { Text("فتح الجلسة") }
    } else {
        BigStat(value = "$minutes", label = "دقيقة — بومودورو")
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { actions.onStartFocus(snapshot.nextTask?.id) },
            colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = androidx.compose.ui.graphics.Color.White)
        ) { Text("بدء") }
    }
}

/** Live countdown text, recomputed every 30s (in-app only; no polling of data). */
@Composable
private fun CountdownText(targetMillis: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    Text(
        text = countdownText(targetMillis, now),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = FocusColors.Teal
    )
}

@Composable
private fun ColumnScope.CurrentSessionContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val active = snapshot.activeSession
    if (active == null) {
        WidgetEmpty(text = "لا توجد جلسة جارية", openLabel = "بدء جلسة") { actions.onStartFocus(snapshot.nextTask?.id) }
        return
    }
    Text("الجلسة الجارية", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
    Text(active.taskTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(4.dp))
    CountdownText(targetMillis = active.endsAt)
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = { actions.onOpen("planner") }) { Text("فتح الجلسة") }
}

@Composable
private fun ColumnScope.TaskTimeLeftContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val task = snapshot.nextTask
    if (task == null) {
        WidgetEmpty(text = "لا توجد مهمة تالية", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    val left = (task.plannedMinutes - task.doneMinutes).coerceAtLeast(0)
    BigStat(value = minutesText(left), label = "متبقٍ من «${task.title}»")
}

@Composable
private fun ColumnScope.TodayScheduleContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val items = ArrayList<Pair<Long, String>>()
    snapshot.eventsToday.forEach { items += it.startsAt to it.title }
    snapshot.todayOpenTasks.filter { it.dueAt != null }.forEach { items += (it.dueAt ?: 0L) to it.title }
    val sorted = items.sortedBy { it.first }
    if (sorted.isEmpty()) {
        WidgetEmpty(text = "لا توجد مواعيد اليوم", openLabel = "فتح التقويم") { actions.onOpen("calendar") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        sorted.take(maxItems).forEach { (at, title) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = SimpleDateFormat("HH:mm", Locale("ar")).format(Date(at)),
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.Teal,
                    modifier = Modifier.width(52.dp)
                )
                Text(title, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ColumnScope.WeeklyCalendarContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val dayNames = listOf("السبت", "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة")
    val dayMillis = 86_400_000L
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 0..6) {
            val start = snapshot.weekStart + i * dayMillis
            val count = snapshot.eventsWeek.count { it.startsAt in start until start + dayMillis }
            val isToday = snapshot.now in start until start + dayMillis
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(dayNames[i], style = MaterialTheme.typography.bodySmall, color = if (isToday) FocusColors.Teal else FocusColors.TextSecondary)
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier.size(26.dp).clip(CircleShape)
                        .background(if (isToday) FocusColors.Teal else FocusColors.SurfaceHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (count == 0) "–" else count.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isToday) androidx.compose.ui.graphics.Color.White else FocusColors.TextPrimary
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = "مواعيد الأسبوع: ${snapshot.eventsWeek.size}",
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
}

@Composable
private fun ColumnScope.FocusStatsContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        BigStat(value = minutesText(snapshot.focusMinutesToday), label = "تركيز اليوم")
        BigStat(value = minutesText(snapshot.focusMinutesWeek), label = "تركيز الأسبوع")
        BigStat(value = "${snapshot.sessionsWeek.size}", label = "جلسات الأسبوع")
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = "إجمالي دقائق التركيز: ${minutesText(snapshot.totalFocusedMinutes)}",
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
}

@Composable
private fun ColumnScope.FocusStartStopContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val active = snapshot.activeSession
    if (active != null) {
        Text("جلسة جارية: ${active.taskTitle}", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        CountdownText(targetMillis = active.endsAt)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { actions.onOpen("planner") }) { Text("إيقاف الجلسة") }
    } else {
        BigStat(value = minutesText(snapshot.focusMinutesToday), label = "تركيز اليوم")
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { actions.onStartFocus(snapshot.nextTask?.id) },
            colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = androidx.compose.ui.graphics.Color.White)
        ) { Text("بدء جلسة تركيز") }
    }
}

@Composable
private fun ColumnScope.TodayHabitsContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val habits = snapshot.habits.filter { !it.archived }
    if (habits.isEmpty()) {
        WidgetEmpty(text = "لا توجد عادات بعد", openLabel = "فتح حياتي") { actions.onOpen("life") }
        return
    }
    Text(
        text = "أنجزت ${snapshot.habitsDoneCount} من ${snapshot.habitsTotalCount}",
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        habits.take(maxItems).forEach { habit ->
            val done = habit.id in snapshot.habitDoneToday
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape)
                        .background(if (done) FocusColors.Teal else FocusColors.SurfaceHigh)
                        .clickable { actions.onToggleHabit(habit.id, !done) },
                    contentAlignment = Alignment.Center
                ) {
                    if (done) Text("✓", color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                Text(habit.name, style = MaterialTheme.typography.bodyMedium, color = if (done) FocusColors.TextMuted else FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ColumnScope.HabitStreakContent(instance: WidgetInstance, snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val today = LocalDate.parse(snapshot.today)
    val streak = if ((instance.setting("habitId") ?: "all") == "all") {
        snapshot.habits.filter { !it.archived }.maxOfOrNull { habitStreakDays(snapshot.habitDoneDays[it.id] ?: emptySet(), today) } ?: 0
    } else {
        val id = instance.setting("habitId")?.toLongOrNull()
        habitStreakDays(snapshot.habitDoneDays[id] ?: emptySet(), today)
    }
    val longest = snapshot.habits.filter { !it.archived }
        .maxOfOrNull { longestStreakDays(snapshot.habitDoneDays[it.id] ?: emptySet()) } ?: 0
    if (snapshot.habits.isEmpty()) {
        WidgetEmpty(text = "لا توجد عادات بعد", openLabel = "فتح حياتي") { actions.onOpen("life") }
        return
    }
    BigStat(value = "$streak", label = "يوم متتالٍ")
    Spacer(Modifier.height(4.dp))
    Text("أطول سلسلة: $longest يوم", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ColumnScope.HabitCompletionContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    if (snapshot.habitsTotalCount == 0) {
        WidgetEmpty(text = "لا توجد عادات بعد", openLabel = "فتح حياتي") { actions.onOpen("life") }
        return
    }
    BigStat(value = "${(snapshot.habitsCompletion * 100).toInt()}٪", label = "عادات اليوم")
    Spacer(Modifier.height(8.dp))
    ProgressLine(label = "إنجاز العادات", fraction = snapshot.habitsCompletion, valueText = "${snapshot.habitsDoneCount}/${snapshot.habitsTotalCount}")
}

@Composable
private fun ColumnScope.HabitWeeklyContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    if (snapshot.habits.isEmpty()) {
        WidgetEmpty(text = "لا توجد عادات بعد", openLabel = "فتح حياتي") { actions.onOpen("life") }
        return
    }
    val today = LocalDate.parse(snapshot.today)
    val dayNames = listOf("سبت", "أحد", "اثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة")
    val total = snapshot.habitsTotalCount.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 6 downTo 0) {
            val day = today.minusDays(i.toLong())
            val done = snapshot.habits.count { (snapshot.habitDoneDays[it.id] ?: emptySet()).contains(day.toString()) }
            val isToday = i == 0
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(dayNames[(day.dayOfWeek.value + 1) % 7], style = MaterialTheme.typography.bodySmall, color = if (isToday) FocusColors.Teal else FocusColors.TextSecondary)
                Spacer(Modifier.height(4.dp))
                Text("$done/$total", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun ColumnScope.PersonalGoalsContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val goals = snapshot.goals.filter { it.status == "active" }.sortedBy { it.dueAt ?: Long.MAX_VALUE }
    if (goals.isEmpty()) {
        WidgetEmpty(text = "لا توجد أهداف بعد", openLabel = "فتح الأهداف") { actions.onOpen("goals") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        goals.take(maxItems).forEach { goal ->
            ProgressLine(label = goal.title, fraction = goal.progress, valueText = "${goal.current}/${goal.target} ${goal.unit}")
        }
    }
}

@Composable
private fun ColumnScope.GoalCountdownContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val goal = snapshot.goals.filter { it.status == "active" && it.dueAt != null }.minByOrNull { it.dueAt ?: Long.MAX_VALUE }
    if (goal == null) {
        WidgetEmpty(text = "لا توجد أهداف بموعد", openLabel = "فتح الأهداف") { actions.onOpen("goals") }
        return
    }
    val days = ((goal.dueAt!! - snapshot.now) / 86_400_000L).coerceAtLeast(0)
    BigStat(value = "$days", label = "يوم حتى «${goal.title}»")
}

@Composable
private fun ColumnScope.SkillsProgressContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    if (snapshot.skills.isEmpty()) {
        WidgetEmpty(text = "لا توجد مهارات بعد", openLabel = "فتح المهارات") { actions.onOpen("skills") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        snapshot.skills.sortedByDescending { it.minutes }.take(maxItems).forEach { skill ->
            ProgressLine(label = skill.name, fraction = skill.progress, valueText = "مستوى ${skill.level}/${skill.targetLevel} — ${minutesText(skill.minutes)}")
        }
    }
}

@Composable
private fun ColumnScope.StudySessionsContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val sessions = snapshot.sessionsToday
    if (sessions.isEmpty()) {
        WidgetEmpty(text = "لا توجد جلسات مذاكرة اليوم", openLabel = "فتح المخطط") { actions.onOpen("planner") }
        return
    }
    Text("جلسات اليوم: ${sessions.size} — ${minutesText(snapshot.focusMinutesToday)}", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        sessions.take(maxItems).forEach { metric ->
            val title = snapshot.tasks.firstOrNull { it.id == metric.taskId }?.title ?: "جلسة تركيز"
            val minutes = ((metric.endsAt - metric.startedAt) / 60_000L).toInt().coerceAtLeast(0)
            Row(Modifier.fillMaxWidth()) {
                Text(title, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(minutesText(minutes), style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun ColumnScope.StudyHoursContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        BigStat(value = minutesText(snapshot.focusMinutesToday), label = "ساعات اليوم")
        BigStat(value = minutesText(snapshot.focusMinutesWeek), label = "ساعات الأسبوع")
    }
}

@Composable
private fun ColumnScope.StudyScheduleContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val upcoming = snapshot.eventsWeek.filter { it.startsAt >= snapshot.now }.sortedBy { it.startsAt }
    if (upcoming.isEmpty()) {
        WidgetEmpty(text = "لا توجد محاضرات أو جلسات قادمة", openLabel = "فتح التقويم") { actions.onOpen("calendar") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        upcoming.take(maxItems).forEach { event ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = SimpleDateFormat("dd/MM HH:mm", Locale("ar")).format(Date(event.startsAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.Teal,
                    modifier = Modifier.width(92.dp)
                )
                Text(event.title, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ColumnScope.SubjectProgressContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    if (snapshot.subjects.isEmpty()) {
        WidgetEmpty(text = "لا توجد مواد بعد", openLabel = "فتح المواد") { actions.onOpen("subjects") }
        return
    }
    val minutesBySubject = HashMap<Long, Int>()
    snapshot.sessionsWeek.forEach { metric ->
        val subjectId = snapshot.tasks.firstOrNull { it.id == metric.taskId }?.subjectId ?: return@forEach
        val minutes = ((metric.endsAt - metric.startedAt) / 60_000L).toInt().coerceAtLeast(0)
        minutesBySubject[subjectId] = (minutesBySubject[subjectId] ?: 0) + minutes
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        snapshot.subjects.take(maxItems).forEach { subject ->
            val minutes = minutesBySubject[subject.id] ?: 0
            val goal = subject.goalMinutes.coerceAtLeast(1)
            ProgressLine(label = subject.name, fraction = (minutes.toFloat() / goal).coerceIn(0f, 1f), valueText = "${minutesText(minutes)} / ${minutesText(goal)}")
        }
    }
}

@Composable
private fun ColumnScope.UpcomingExamsContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val exams = snapshot.subjects.filter { it.nextExamAt != null && it.nextExamAt >= snapshot.now }.sortedBy { it.nextExamAt }
    if (exams.isEmpty()) {
        WidgetEmpty(text = "لا توجد امتحانات قادمة", openLabel = "فتح المواد") { actions.onOpen("subjects") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        exams.take(maxItems).forEach { subject ->
            val days = ((subject.nextExamAt!! - snapshot.now) / 86_400_000L).coerceAtLeast(0)
            Row(Modifier.fillMaxWidth()) {
                Text(subject.name, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(if (days == 0L) "اليوم" else "بعد $days يوم", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = FocusColors.Teal)
            }
        }
    }
}

@Composable
private fun ColumnScope.LectureNextContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val next = snapshot.eventsWeek.filter { it.startsAt >= snapshot.now }.sortedBy { it.startsAt }.firstOrNull()
    if (next == null) {
        WidgetEmpty(text = "لا توجد محاضرة قادمة", openLabel = "فتح التقويم") { actions.onOpen("calendar") }
        return
    }
    Text(next.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(4.dp))
    Text(
        text = SimpleDateFormat("EEEE dd/MM HH:mm", Locale("ar")).format(Date(next.startsAt)),
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
    if (next.notes.isNotBlank()) {
        Text(next.notes, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ColumnScope.TasbeehWidgetContent(instance: WidgetInstance, snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val dhikrKey = instance.setting("dhikr") ?: TasbeehDhikrs.DEFAULT_KEY
    val dhikr = TasbeehDhikrs.byKey(dhikrKey) ?: TasbeehDhikrs.all.first()
    val count = snapshot.tasbeeh.countFor(dhikr.key)
    val target = snapshot.tasbeeh.targetFor(dhikr.key)
    Text(dhikr.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(4.dp))
    Button(
        onClick = { actions.onTasbeehTap(dhikr.key) },
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = androidx.compose.ui.graphics.Color.White)
    ) {
        Text("$count / $target", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = { actions.onTasbeehReset(dhikr.key) }) { Text("تصفير") }
        TextButton(onClick = { actions.onOpen("tasbeeh") }) { Text("فتح العداد") }
    }
}

@Composable
private fun ColumnScope.AdhkarWidgetContent(morning: Boolean, snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val total = snapshot.adhkarTotal
    if (total == 0) {
        WidgetEmpty(text = "تعذّر تحميل الأذكار", openLabel = "فتح الأذكار") { actions.onOpen("adhkar") }
        return
    }
    val done = if (morning) snapshot.adhkarMorningDone else snapshot.adhkarEveningDone
    BigStat(value = "$done/$total", label = if (morning) "أذكار الصباح المنجزة" else "أذكار المساء المنجزة")
    Spacer(Modifier.height(8.dp))
    ProgressLine(label = "التقدم", fraction = done.toFloat() / total, valueText = "${(done.toFloat() / total * 100).toInt()}٪")
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = { actions.onOpen("adhkar") }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text(if (done >= total) "تمت الأذكار ✓" else "متابعة الأذكار")
    }
}

@Composable
private fun ColumnScope.PrayerTimesContent(instance: WidgetInstance, snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val showNextOnly = instance.setting("showNextOnly") == "true"
    val prayers = if (showNextOnly) snapshot.nextPrayer?.let { listOf(it) } ?: emptyList() else snapshot.prayersToday
    if (prayers.isEmpty()) {
        WidgetEmpty(text = "لم تُحسب المواقيت — حدّد موقعك أولًا", openLabel = "فتح مواقيت الصلاة") { actions.onOpen("prayer_times") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        prayers.forEach { prayer ->
            val isNext = prayer == snapshot.nextPrayer
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = prayer.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal,
                    color = if (isNext) FocusColors.Teal else FocusColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = PrayerCalculator.format(prayer.atMillis),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isNext) FocusColors.Teal else FocusColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.NextPrayerCountdownContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val next = snapshot.nextPrayer
    if (next == null) {
        WidgetEmpty(text = "لم تُحسب المواقيت — حدّد موقعك أولًا", openLabel = "فتح مواقيت الصلاة") { actions.onOpen("prayer_times") }
        return
    }
    Text("الصلاة القادمة: ${next.name}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CountdownText(targetMillis = next.atMillis)
    }
    Text(
        text = PrayerCalculator.format(next.atMillis),
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ColumnScope.WirdProgressContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val range = wirdRange(snapshot.wirdSettings, snapshot.wirdTotalPages)
    if (range.completed) {
        BigStat(value = "✓", label = "ختمت المصحف — ما شاء الله")
        return
    }
    Text(
        text = "ورد اليوم: صفحات ${range.firstPage}–${range.lastPage}",
        style = MaterialTheme.typography.bodyMedium,
        color = FocusColors.TextPrimary
    )
    Text(
        text = "من سورة ${snapshot.wirdSettings.surah} — قرأت ${snapshot.wirdTotalPages} صفحة إجمالًا",
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
    Spacer(Modifier.height(8.dp))
    if (snapshot.wirdLoggedToday) {
        Text("سُجّل ورد اليوم ✓", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = FocusColors.Teal)
    } else {
        Button(
            onClick = { actions.onLogWird() },
            colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = androidx.compose.ui.graphics.Color.White)
        ) { Text("تسجيل ورد اليوم") }
    }
}

@Composable
private fun ColumnScope.AyahOfDayContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val ayah = snapshot.ayahOfDay
    if (ayah == null) {
        WidgetEmpty(text = "تعذّر تحميل آية اليوم", openLabel = "فتح المصحف") { actions.onOpen("quran") }
        return
    }
    Text(
        text = ayah.text,
        style = MaterialTheme.typography.bodyLarge,
        color = FocusColors.TextPrimary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "سورة ${snapshot.ayahSurahName} — آية ${ayah.ayah}",
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
}

@Composable
private fun ColumnScope.ImportantRemindersContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val upcoming = snapshot.reminders.filter { it.fireAt >= snapshot.now }.sortedBy { it.fireAt }
    if (upcoming.isEmpty()) {
        WidgetEmpty(text = "لا توجد تذكيرات قادمة", openLabel = "فتح المهام") { actions.onOpen("tasks") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        upcoming.take(maxItems).forEach { reminder ->
            val title = snapshot.tasks.firstOrNull { it.id == reminder.taskId }?.title ?: "تذكير"
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = SimpleDateFormat("HH:mm", Locale("ar")).format(Date(reminder.fireAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.Teal,
                    modifier = Modifier.width(52.dp)
                )
                Text(title, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ColumnScope.HealthTodayContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val health = snapshot.healthToday
    if (health == null) {
        WidgetEmpty(text = "لم تسجّل صحتك اليوم بعد", openLabel = "فتح حياتي") { actions.onOpen("life") }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        health.sleepHours?.let { Text("النوم: $it ساعة", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary) }
        health.weight?.let { Text("الوزن: $it كجم", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary) }
        Text("الماء: ${health.waterCups} أكواب", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary)
        Text("التمارين: ${minutesText(health.exerciseMinutes)}", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary)
    }
}

@Composable
private fun ColumnScope.MoneyTodayContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        BigStat(value = moneyText(snapshot.moneyOutToday), label = "مصروف اليوم")
        BigStat(value = moneyText(snapshot.moneyInToday), label = "دخل اليوم")
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = "الشهر: مصروف ${moneyText(snapshot.moneyOutMonth)} — دخل ${moneyText(snapshot.moneyInMonth)}",
        style = MaterialTheme.typography.bodySmall,
        color = FocusColors.TextSecondary
    )
}

@Composable
private fun ColumnScope.MoodTodayContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val moodLabels = listOf("سيئ جدًا", "سيئ", "عادي", "جيد", "ممتاز")
    val mood = snapshot.moodToday
    if (mood != null) {
        BigStat(value = moodLabels.getOrNull(mood - 1) ?: "—", label = "مزاج اليوم")
    } else {
        Text("كيف مزاجك اليوم؟", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary)
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for (i in 1..5) {
            Box(
                Modifier.size(32.dp).clip(CircleShape)
                    .background(if (mood == i) FocusColors.Teal else FocusColors.SurfaceHigh)
                    .clickable { actions.onLogMood(i) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$i",
                    color = if (mood == i) androidx.compose.ui.graphics.Color.White else FocusColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.ExerciseTodayContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions, maxItems: Int) {
    val done = snapshot.exerciseDoneToday
    if (!snapshot.isExerciseDay && done.isEmpty()) {
        Text("اليوم ليس من أيام التمرين (السبت/الاثنين/الأربعاء)", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextPrimary)
        return
    }
    if (done.isEmpty()) {
        WidgetEmpty(text = "لم تسجّل تمارين اليوم بعد", openLabel = "فتح حياتي") { actions.onOpen("life") }
        return
    }
    Text("أنجزت ${done.size} ${if (done.size == 1) "تمرين" else "تمارين"} اليوم", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        done.take(maxItems).forEach { log ->
            Text(
                text = exerciseNameById(log.exerciseId) ?: log.exerciseId,
                style = MaterialTheme.typography.bodyMedium,
                color = FocusColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ColumnScope.DailyIntentionContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    if (snapshot.dailyIntention.isBlank()) {
        WidgetEmpty(text = "لم تكتب نية اليوم بعد", openLabel = "فتح اليوم") { actions.onOpen("today") }
        return
    }
    Text(
        text = "«${snapshot.dailyIntention}»",
        style = MaterialTheme.typography.bodyLarge,
        color = FocusColors.TextPrimary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
    if (snapshot.intentionStreak > 1) {
        Spacer(Modifier.height(6.dp))
        Text("سلسلة النية: ${snapshot.intentionStreak} أيام", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
    }
}

@Composable
private fun ColumnScope.AssistantQuickContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    Text(
        text = assistantQuickText(snapshot),
        style = MaterialTheme.typography.bodyMedium,
        color = FocusColors.TextPrimary,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = { actions.onOpen("assistant") }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text("فتح المساعد")
    }
}

@Composable
private fun ColumnScope.TeamMessagesContent(snapshot: DashboardSnapshot, actions: DashboardWidgetActions) {
    val message = snapshot.teamMessages.firstOrNull()
    if (message == null) {
        WidgetEmpty(text = "لا توجد رسائل من الفريق", openLabel = "فتح الرسائل") { actions.onOpen("messages") }
        return
    }
    Text(message.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(4.dp))
    Text(message.body, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
}
