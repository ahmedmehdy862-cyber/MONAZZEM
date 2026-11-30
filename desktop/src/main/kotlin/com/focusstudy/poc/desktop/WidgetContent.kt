package com.focusstudy.poc.desktop

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * محتوى الويدجت داخل لوحة التحكم — v36 Phase 3 (Desktop).
 *
 * كل لقطة (snapshot) تُبنى من المستودعات المحلية الحقيقية
 * ([DesktopRepository]) وقت العرض: لا بيانات تجريبية ولا نصوص
 * مخترعة أبدًا. منذ المرحلة 5 كل الويدجتات الـ 45 لها بيانات حقيقية
 * (الأذكار من adhkar.json، المواقيت من حساب فلكي، آية اليوم من نص
 * المصحف، النية والمساعد ورسائل الفريق من المخازن المحلية).
 *
 * ويدجت التركيز الستة أصبحت `DEFINED` في المرحلة 5 بعد استمرارية
 * المؤقت (FocusTimer persistence)؛ التوقيت الحي يُحدَّث عند الأحداث
 * (بدء/إيقاف/انتهاء) لا بالاستطلاع — نفس قيد أندرويد في العقد §1.
 */

/** إجراء على عنصر داخل لقطة ويدجت (إكمال مهمة / تسجيل عادة). */
enum class SnapshotActionKind { NONE, COMPLETE_TASK, TOGGLE_HABIT }

data class SnapshotItem(
    val text: String,
    val actionKind: SnapshotActionKind = SnapshotActionKind.NONE,
    /** معرّف المهمة أو العادة للإجراء؛ null عندما لا يوجد إجراء. */
    val actionId: Long? = null,
    val done: Boolean = false
)

data class WidgetSnapshot(
    val widgetId: String,
    val title: String,
    val headline: String? = null,
    val items: List<SnapshotItem> = emptyList(),
    /** تقدّم 0..1 عندما يكون للويدجت نسبة (إنجاز، ورد، تسبيح). */
    val progress: Float? = null,
    val empty: Boolean = false,
    val emptyMessage: String? = null,
    /** سبب صريح عندما لا توجد بيانات هذا الويدجت على سطح المكتب بعد. */
    val unavailableReason: String? = null,
    /** ملاحظة جاهزية (مثال: التوقيت الحي يحتاج المرحلة 5). */
    val note: String? = null
)

interface WidgetContentProvider {
    fun snapshot(instance: WidgetInstance, today: String = todayKey()): WidgetSnapshot
}

private fun startOfDayMs(day: String): Long = try {
    LocalDate.parse(day).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
} catch (_: Exception) {
    System.currentTimeMillis()
}

private fun formatTime(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("HH:mm", Locale("ar")))

private fun daysUntil(ms: Long): Long {
    val today = LocalDate.now()
    val date = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    return java.time.temporal.ChronoUnit.DAYS.between(today, date)
}

class DesktopWidgetContentProvider(private val repo: DesktopRepository) : WidgetContentProvider {

    /** إجراءات الويدجت من داخل اللوحة — تكتب في المستودع الحقيقي مباشرة. */
    fun setTaskDone(id: Long, done: Boolean) = repo.setTaskDone(id, done)
    fun setHabitDone(id: Long, day: String, done: Boolean) = repo.setHabitDone(id, day, done)
    fun tasbeehTap(dhikrKey: String, day: String, target: Int): Int =
        repo.tasbeehIncrement(dhikrKey, day, target)
    fun tasbeehDayData(day: String): TasbeehDayData = repo.tasbeehDay(day)

    override fun snapshot(instance: WidgetInstance, today: String): WidgetSnapshot {
        val def = WidgetRegistry.byId(instance.widgetId)
            ?: return WidgetSnapshot(instance.widgetId, instance.widgetId, empty = true, emptyMessage = "ويدجت غير معروف")
        val maxItems = instance.setting("maxItems")?.toIntOrNull()?.coerceIn(1, 10) ?: 5
        // المرحلة 5: استمرارية المؤقت موجودة؛ لا ملاحظة جاهزية بعد.
        val phase5Note: String? = null
        return when (instance.widgetId) {
            "today-tasks" -> todayTasks(instance, today, maxItems)
            "completed-tasks" -> completedTasks(maxItems, def)
            "priority-tasks" -> priorityTasks(maxItems, def)
            "today-completion" -> todayCompletion(def)
            "weekly-progress" -> weeklyProgress(def)
            "upcoming-deadlines" -> upcomingDeadlines(maxItems, def)
            "daily-goals" -> goalsSnapshot(maxItems, def)
            "overdue-tasks" -> overdueTasks(maxItems, def)
            "next-task" -> nextTask(def)
            "quick-notes" -> quickNotes(maxItems, def)
            "pomodoro" -> pomodoroSnapshot(instance, today, def, phase5Note)
            "current-focus-session" -> focusSessionSnapshot(today, def, phase5Note)
            "task-time-left" -> taskTimeLeft(def, phase5Note)
            "today-schedule" -> todaySchedule(maxItems, today, def)
            "weekly-calendar" -> weeklyCalendar(today, def)
            "focus-stats" -> focusStats(today, def, phase5Note)
            "focus-start-stop" -> focusStartStop(today, def, phase5Note)
            "today-habits" -> todayHabits(instance, today, maxItems, def)
            "habit-streak" -> habitStreak(today, def)
            "habit-completion" -> habitCompletion(today, def)
            "habit-weekly" -> habitWeekly(today, def)
            "personal-goals" -> goalsSnapshot(maxItems, def)
            "goal-countdown" -> goalCountdown(def)
            "skills-progress" -> skillsProgress(maxItems, def)
            "study-sessions" -> studySessions(today, maxItems, def, phase5Note)
            "study-hours" -> studyHours(today, def, phase5Note)
            "study-schedule" -> studySchedule(maxItems, today, def)
            "subject-progress" -> subjectProgress(maxItems, def)
            "upcoming-exams" -> upcomingExams(maxItems, def)
            "lecture-next" -> lectureNext(today, def)
            "tasbeeh" -> tasbeehSnapshot(instance, today, def)
            "adhkar-morning", "adhkar-evening" -> adhkarSnapshot(today, def)
            "prayer-times", "next-prayer-countdown" -> prayerSnapshot(today, def)
            "quran-wird-progress" -> wirdProgress(today, def)
            "ayah-of-day" -> ayahSnapshot(today, def)
            "important-reminders" -> importantReminders(maxItems, def)
            "health-today" -> healthToday(today, def)
            "money-today" -> moneyToday(today, def)
            "mood-today" -> moodToday(today, def)
            "exercise-today" -> exerciseToday(today, maxItems, def)
            "daily-intention" -> intentionSnapshot(today, def)
            "assistant-quick" -> assistantSnapshot(today, def)
            "team-messages" -> teamMessagesSnapshot(def)
            else -> WidgetSnapshot(instance.widgetId, def.name, empty = true, emptyMessage = "لا توجد بيانات بعد")
        }
    }

    // ------------------------------------------------------------- مهام

    private fun openTasks(): List<DesktopTask> = repo.tasks().filter { !it.isDone }

    private fun todayTasks(instance: WidgetInstance, today: String, maxItems: Int): WidgetSnapshot {
        val def = WidgetRegistry.byId("today-tasks")!!
        val filter = instance.setting("filter") ?: "today"
        val showCompleted = instance.setting("showCompleted") == "true"
        val all = repo.tasks()
        val list = when (filter) {
            "overdue" -> all.filter { !it.isDone && it.dueAt != null && it.dueAt < startOfDayMs(today) }
            "all" -> all
            else -> all.filter { !it.isDone }
        }.filter { showCompleted || !it.isDone }
        val shown = list.take(maxItems)
        val done = all.count { it.isDone }
        return WidgetSnapshot(
            widgetId = "today-tasks", title = def.name,
            headline = "${all.count { !it.isDone }} متبقية • $done مكتملة",
            items = shown.map {
                SnapshotItem(it.title, SnapshotActionKind.COMPLETE_TASK, it.id, it.isDone)
            },
            progress = if (all.isEmpty()) null else done.toFloat() / all.size,
            empty = list.isEmpty(), emptyMessage = "لا توجد مهام بعد"
        )
    }

    private fun completedTasks(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val done = repo.tasks().filter { it.isDone }.take(maxItems)
        return WidgetSnapshot(
            widgetId = "completed-tasks", title = def.name,
            headline = "${repo.tasks().count { it.isDone }} مهمة مكتملة",
            items = done.map { SnapshotItem(it.title, done = true) },
            empty = done.isEmpty(), emptyMessage = "لم تُكمل أي مهمة بعد"
        )
    }

    private fun priorityTasks(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val list = openTasks().sortedByDescending { it.priority }.take(maxItems)
        return WidgetSnapshot(
            widgetId = "priority-tasks", title = def.name,
            items = list.map { SnapshotItem("${it.title} • أولوية ${it.priority}", SnapshotActionKind.COMPLETE_TASK, it.id) },
            empty = list.isEmpty(), emptyMessage = "لا توجد مهام بعد"
        )
    }

    private fun todayCompletion(def: WidgetDefinition): WidgetSnapshot {
        val all = repo.tasks()
        val done = all.count { it.isDone }
        val pct = if (all.isEmpty()) 0 else (done * 100 / all.size)
        return WidgetSnapshot(
            widgetId = "today-completion", title = def.name,
            headline = "$pct٪",
            progress = if (all.isEmpty()) 0f else done.toFloat() / all.size,
            items = listOf(SnapshotItem("$done من ${all.size} مهمة مكتملة")),
            empty = all.isEmpty(), emptyMessage = "لا توجد مهام بعد"
        )
    }

    private fun weeklyProgress(def: WidgetDefinition): WidgetSnapshot {
        val weekStart = startOfDayMs(todayKey()) - 6L * 24 * 60 * 60 * 1000
        val sessions = repo.sessionsSince(weekStart).filter { it.state == "completed" }
        val minutes = sessions.sumOf { ((it.endsAt - it.startedAt) / 60000).coerceAtLeast(0) }
        val doneWeek = repo.tasks().count { it.isDone && (it.completedAt ?: 0L) >= weekStart }
        return WidgetSnapshot(
            widgetId = "weekly-progress", title = def.name,
            headline = "$minutes دقيقة تركيز هذا الأسبوع",
            items = listOf(
                SnapshotItem("جلسات مكتملة: ${sessions.size}"),
                SnapshotItem("مهام أُنجزت هذا الأسبوع: $doneWeek")
            )
        )
    }

    private fun upcomingDeadlines(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val now = System.currentTimeMillis()
        val list = openTasks().filter { it.dueAt != null && it.dueAt >= now }
            .sortedBy { it.dueAt }.take(maxItems)
        return WidgetSnapshot(
            widgetId = "upcoming-deadlines", title = def.name,
            items = list.map {
                val days = daysUntil(it.dueAt!!)
                SnapshotItem("${it.title} • ${if (days == 0L) "اليوم" else "بعد $days يوم"}")
            },
            empty = list.isEmpty(), emptyMessage = "لا توجد مواعيد نهائية قادمة"
        )
    }

    private fun overdueTasks(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val now = System.currentTimeMillis()
        val list = openTasks().filter { it.dueAt != null && it.dueAt < now }.take(maxItems)
        return WidgetSnapshot(
            widgetId = "overdue-tasks", title = def.name,
            headline = if (list.isEmpty()) null else "${list.size} متأخرة",
            items = list.map { SnapshotItem(it.title, SnapshotActionKind.COMPLETE_TASK, it.id) },
            empty = list.isEmpty(), emptyMessage = "لا توجد مهام متأخرة"
        )
    }

    private fun nextTask(def: WidgetDefinition): WidgetSnapshot {
        val next = openTasks().sortedWith(
            compareBy<DesktopTask> { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.createdAt }
        ).firstOrNull()
        return WidgetSnapshot(
            widgetId = "next-task", title = def.name,
            headline = next?.title,
            items = next?.let { listOf(SnapshotItem("${it.plannedMinutes} دقيقة مخططة")) } ?: emptyList(),
            empty = next == null, emptyMessage = "لا توجد مهمة تالية"
        )
    }

    private fun quickNotes(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val notes = repo.notes().take(maxItems)
        return WidgetSnapshot(
            widgetId = "quick-notes", title = def.name,
            items = notes.map { SnapshotItem((it.title.ifBlank { it.body }).take(60)) },
            empty = notes.isEmpty(), emptyMessage = "لا توجد ملاحظات بعد"
        )
    }

    // ------------------------------------------------------------- تركيز

    private fun pomodoroSnapshot(instance: WidgetInstance, today: String, def: WidgetDefinition, note: String?): WidgetSnapshot {
        val minutes = instance.setting("minutes")?.toIntOrNull() ?: 25
        val sessionsToday = repo.sessionsSince(startOfDayMs(today)).count { it.state == "completed" }
        return WidgetSnapshot(
            widgetId = "pomodoro", title = def.name,
            headline = "$minutes دقيقة",
            items = listOf(SnapshotItem("جلسات مكتملة اليوم: $sessionsToday")),
            note = note
        )
    }

    private fun focusSessionSnapshot(today: String, def: WidgetDefinition, note: String?): WidgetSnapshot {
        val sessions = repo.sessionsSince(startOfDayMs(today))
        return WidgetSnapshot(
            widgetId = "current-focus-session", title = def.name,
            headline = if (sessions.isEmpty()) "لا توجد جلسة اليوم" else "جلسات اليوم: ${sessions.size}",
            items = sessions.take(3).map {
                SnapshotItem("${formatTime(it.startedAt)} – ${formatTime(it.endsAt)} • ${it.state}")
            },
            empty = sessions.isEmpty(), emptyMessage = "لم تبدأ أي جلسة تركيز اليوم",
            note = note
        )
    }

    private fun taskTimeLeft(def: WidgetDefinition, note: String?): WidgetSnapshot {
        val next = openTasks().sortedWith(
            compareBy<DesktopTask> { it.dueAt ?: Long.MAX_VALUE }.thenBy { it.createdAt }
        ).firstOrNull()
        val left = next?.let { (it.plannedMinutes - it.doneMinutes).coerceAtLeast(0) }
        return WidgetSnapshot(
            widgetId = "task-time-left", title = def.name,
            headline = next?.let { "$left دقيقة متبقية" },
            items = next?.let { listOf(SnapshotItem(it.title)) } ?: emptyList(),
            empty = next == null, emptyMessage = "لا توجد مهمة تالية",
            note = note
        )
    }

    private fun todaySchedule(maxItems: Int, today: String, def: WidgetDefinition): WidgetSnapshot {
        val from = startOfDayMs(today)
        val events = repo.eventsFrom(from).take(maxItems)
        return WidgetSnapshot(
            widgetId = "today-schedule", title = def.name,
            items = events.map { SnapshotItem("${formatTime(it.startsAt)} • ${it.title}") },
            empty = events.isEmpty(), emptyMessage = "لا توجد مواعيد اليوم"
        )
    }

    private fun weeklyCalendar(today: String, def: WidgetDefinition): WidgetSnapshot {
        val from = startOfDayMs(today)
        val events = repo.eventsFrom(from)
        val byDay = events.groupBy {
            Instant.ofEpochMilli(it.startsAt).atZone(ZoneId.systemDefault()).toLocalDate().toString()
        }
        return WidgetSnapshot(
            widgetId = "weekly-calendar", title = def.name,
            headline = "${events.size} موعدًا هذا الأسبوع",
            items = byDay.entries.sortedBy { it.key }.take(7).map { (day, list) ->
                SnapshotItem("${displayDay(day)}: ${list.size} موعد")
            },
            empty = events.isEmpty(), emptyMessage = "لا توجد مواعيد هذا الأسبوع"
        )
    }

    private fun focusStats(today: String, def: WidgetDefinition, note: String?): WidgetSnapshot {
        val dayStart = startOfDayMs(today)
        val weekStart = dayStart - 6L * 24 * 60 * 60 * 1000
        val todaySessions = repo.sessionsSince(dayStart).filter { it.state == "completed" }
        val weekSessions = repo.sessionsSince(weekStart).filter { it.state == "completed" }
        val todayMinutes = todaySessions.sumOf { ((it.endsAt - it.startedAt) / 60000).coerceAtLeast(0) }
        val weekMinutes = weekSessions.sumOf { ((it.endsAt - it.startedAt) / 60000).coerceAtLeast(0) }
        return WidgetSnapshot(
            widgetId = "focus-stats", title = def.name,
            headline = "$todayMinutes دقيقة اليوم",
            items = listOf(
                SnapshotItem("جلسات اليوم: ${todaySessions.size}"),
                SnapshotItem("دقائق الأسبوع: $weekMinutes • جلسات الأسبوع: ${weekSessions.size}")
            ),
            note = note
        )
    }

    private fun focusStartStop(today: String, def: WidgetDefinition, note: String?): WidgetSnapshot {
        val sessionsToday = repo.sessionsSince(startOfDayMs(today)).count { it.state == "completed" }
        return WidgetSnapshot(
            widgetId = "focus-start-stop", title = def.name,
            headline = "جلسات اليوم: $sessionsToday",
            items = listOf(SnapshotItem("ابدأ جلسة تركيز من قسم «تركيز» في التطبيق")),
            note = note
        )
    }

    // ------------------------------------------------------------- عادات

    private fun todayHabits(instance: WidgetInstance, today: String, maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val habits = repo.habits().take(maxItems)
        return WidgetSnapshot(
            widgetId = "today-habits", title = def.name,
            headline = run {
                val done = habits.count { today in repo.habitDoneDays(it.id, today) }
                "$done من ${habits.size} عادة اليوم"
            },
            items = habits.map {
                val done = today in repo.habitDoneDays(it.id, today)
                SnapshotItem(it.name, SnapshotActionKind.TOGGLE_HABIT, it.id, done)
            },
            progress = if (habits.isEmpty()) null else habits.count { today in repo.habitDoneDays(it.id, today) }.toFloat() / habits.size,
            empty = habits.isEmpty(), emptyMessage = "لا توجد عادات بعد"
        )
    }

    private fun habitStreak(today: String, def: WidgetDefinition): WidgetSnapshot {
        val habits = repo.habits()
        var best = 0
        var bestName = ""
        for (habit in habits) {
            val days = repo.habitDoneDays(habit.id, LocalDate.now().minusDays(365).toString())
            var streak = 0
            var cursor = LocalDate.now()
            if (cursor.toString() !in days) cursor = cursor.minusDays(1)
            while (cursor.toString() in days) {
                streak++
                cursor = cursor.minusDays(1)
            }
            if (streak > best) {
                best = streak
                bestName = habit.name
            }
        }
        return WidgetSnapshot(
            widgetId = "habit-streak", title = def.name,
            headline = if (habits.isEmpty()) null else "$best يوم",
            items = if (habits.isEmpty()) emptyList() else listOf(SnapshotItem("أطول سلسلة: $bestName")),
            empty = habits.isEmpty(), emptyMessage = "لا توجد عادات بعد"
        )
    }

    private fun habitCompletion(today: String, def: WidgetDefinition): WidgetSnapshot {
        val habits = repo.habits()
        val done = habits.count { today in repo.habitDoneDays(it.id, today) }
        val pct = if (habits.isEmpty()) 0 else done * 100 / habits.size
        return WidgetSnapshot(
            widgetId = "habit-completion", title = def.name,
            headline = "$pct٪",
            progress = if (habits.isEmpty()) 0f else done.toFloat() / habits.size,
            items = listOf(SnapshotItem("$done من ${habits.size} عادة اليوم")),
            empty = habits.isEmpty(), emptyMessage = "لا توجد عادات بعد"
        )
    }

    private fun habitWeekly(today: String, def: WidgetDefinition): WidgetSnapshot {
        val habits = repo.habits()
        val items = (0..6).map { back ->
            val day = LocalDate.now().minusDays(back.toLong()).toString()
            val done = habits.count { day in repo.habitDoneDays(it.id, day) }
            SnapshotItem("${displayDay(day)}: $done/${habits.size}")
        }.reversed()
        return WidgetSnapshot(
            widgetId = "habit-weekly", title = def.name,
            items = items,
            empty = habits.isEmpty(), emptyMessage = "لا توجد عادات بعد"
        )
    }

    private fun goalsSnapshot(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val goals = repo.goals().filter { it.status == "active" }.take(maxItems)
        return WidgetSnapshot(
            widgetId = def.id, title = def.name,
            items = goals.map {
                val pct = if (it.target <= 0) 0 else (it.current * 100 / it.target).coerceIn(0, 100)
                SnapshotItem("${it.title} • $pct٪ (${it.current}/${it.target} ${it.unit})")
            },
            empty = goals.isEmpty(), emptyMessage = "لا توجد أهداف بعد"
        )
    }

    private fun goalCountdown(def: WidgetDefinition): WidgetSnapshot {
        val goals = repo.goals().filter { it.status == "active" && it.dueAt != null }
            .sortedBy { it.dueAt }
        val nearest = goals.firstOrNull()
        return WidgetSnapshot(
            widgetId = "goal-countdown", title = def.name,
            headline = nearest?.let {
                val days = daysUntil(it.dueAt!!)
                when {
                    days < 0 -> "انتهى الموعد"
                    days == 0L -> "الموعد اليوم"
                    else -> "$days يوم متبقٍ"
                }
            },
            items = nearest?.let { listOf(SnapshotItem(it.title)) } ?: emptyList(),
            empty = nearest == null, emptyMessage = "لا توجد أهداف بموعد بعد"
        )
    }

    private fun skillsProgress(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val skills = repo.skills().take(maxItems)
        return WidgetSnapshot(
            widgetId = "skills-progress", title = def.name,
            items = skills.map { SnapshotItem("${it.name} • مستوى ${it.level}/${it.targetLevel} • ${it.minutes} دقيقة") },
            empty = skills.isEmpty(), emptyMessage = "لا توجد مهارات بعد"
        )
    }

    // ------------------------------------------------------------- دراسة

    private fun studySessions(today: String, maxItems: Int, def: WidgetDefinition, note: String?): WidgetSnapshot {
        val sessions = repo.sessionsSince(startOfDayMs(today)).filter { it.state == "completed" }.take(maxItems)
        val tasksById = repo.tasks().associateBy { it.id }
        val subjects = repo.subjectsFull().associateBy { it.id }
        return WidgetSnapshot(
            widgetId = "study-sessions", title = def.name,
            items = sessions.map {
                val minutes = ((it.endsAt - it.startedAt) / 60000).coerceAtLeast(0)
                val subject = tasksById[it.taskId]?.subjectId?.let { sid -> subjects[sid]?.name }
                SnapshotItem("${formatTime(it.startedAt)} • $minutes دقيقة${subject?.let { " • $it" } ?: ""}")
            },
            empty = sessions.isEmpty(), emptyMessage = "لا توجد جلسات مذاكرة اليوم",
            note = note
        )
    }

    private fun studyHours(today: String, def: WidgetDefinition, note: String?): WidgetSnapshot {
        val dayStart = startOfDayMs(today)
        val weekStart = dayStart - 6L * 24 * 60 * 60 * 1000
        val todayMin = repo.sessionsSince(dayStart).filter { it.state == "completed" }
            .sumOf { ((it.endsAt - it.startedAt) / 60000).coerceAtLeast(0) }
        val weekMin = repo.sessionsSince(weekStart).filter { it.state == "completed" }
            .sumOf { ((it.endsAt - it.startedAt) / 60000).coerceAtLeast(0) }
        val hours = todayMin / 60
        val rem = todayMin % 60
        return WidgetSnapshot(
            widgetId = "study-hours", title = def.name,
            headline = if (hours > 0) "$hours ساعة $rem دقيقة" else "$todayMin دقيقة",
            items = listOf(SnapshotItem("هذا الأسبوع: $weekMin دقيقة")),
            note = note
        )
    }

    private fun studySchedule(maxItems: Int, today: String, def: WidgetDefinition): WidgetSnapshot {
        val events = repo.eventsFrom(startOfDayMs(today)).filter { it.kind == "study" }.take(maxItems)
        val subjects = repo.subjectsFull().associateBy { it.id }
        return WidgetSnapshot(
            widgetId = "study-schedule", title = def.name,
            items = events.map {
                val subject = it.subjectId?.let { id -> subjects[id]?.name }
                SnapshotItem("${formatTime(it.startsAt)} • ${it.title}${subject?.let { " • $it" } ?: ""}")
            },
            empty = events.isEmpty(), emptyMessage = "لا توجد محاضرات أو جلسات قادمة"
        )
    }

    private fun subjectProgress(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val subjects = repo.subjectsFull().take(maxItems)
        val weekStart = startOfDayMs(todayKey()) - 6L * 24 * 60 * 60 * 1000
        val sessions = repo.sessionsSince(weekStart)
        val tasksById = repo.tasks().associateBy { it.id }
        return WidgetSnapshot(
            widgetId = "subject-progress", title = def.name,
            items = subjects.map { subject ->
                val minutes = sessions.filter { tasksById[it.taskId]?.subjectId == subject.id }
                    .sumOf { ((it.endsAt - it.startedAt) / 60000).coerceAtLeast(0) }
                val goal = subject.goalMinutes
                val pct = if (goal <= 0) null else (minutes * 100 / goal).coerceIn(0, 100)
                SnapshotItem("${subject.name} • $minutes دقيقة هذا الأسبوع${pct?.let { " • $it٪ من الهدف" } ?: ""}")
            },
            empty = subjects.isEmpty(), emptyMessage = "لا توجد مواد بعد"
        )
    }

    private fun upcomingExams(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val exams = repo.examsFrom(System.currentTimeMillis()).take(maxItems)
        val subjects = repo.subjectsFull().associateBy { it.id }
        return WidgetSnapshot(
            widgetId = "upcoming-exams", title = def.name,
            items = exams.map {
                val days = daysUntil(it.at)
                val subject = subjects[it.subjectId]?.name
                SnapshotItem("${it.title}${subject?.let { " • $it" } ?: ""} • ${if (days == 0L) "اليوم" else "بعد $days يوم"}")
            },
            empty = exams.isEmpty(), emptyMessage = "لا توجد امتحانات قادمة"
        )
    }

    private fun lectureNext(today: String, def: WidgetDefinition): WidgetSnapshot {
        val next = repo.eventsFrom(startOfDayMs(today)).firstOrNull()
        return WidgetSnapshot(
            widgetId = "lecture-next", title = def.name,
            headline = next?.let { "${formatTime(it.startsAt)} • ${it.title}" },
            items = next?.let { listOf(SnapshotItem(it.title)) } ?: emptyList(),
            empty = next == null, emptyMessage = "لا توجد محاضرة قادمة"
        )
    }

    // ------------------------------------------------------------- إسلامية

    private fun tasbeehSnapshot(instance: WidgetInstance, today: String, def: WidgetDefinition): WidgetSnapshot {
        val dhikrKey = instance.setting("dhikr") ?: TasbeehDhikrs.DEFAULT_KEY
        val dhikr = TasbeehDhikrs.byKey(dhikrKey) ?: TasbeehDhikrs.all.first()
        val day = repo.tasbeehDay(today)
        val count = day.countFor(dhikr.key)
        val target = instance.setting("target")?.toIntOrNull()?.coerceIn(1, TasbeehCounter.MAX_TARGET)
            ?: day.targetFor(dhikr.key)
        return WidgetSnapshot(
            widgetId = "tasbeeh", title = def.name,
            headline = "$count / $target",
            progress = if (target <= 0) 0f else (count.toFloat() / target).coerceIn(0f, 1f),
            items = listOf(SnapshotItem(dhikr.text), SnapshotItem("مجموع اليوم: ${day.total} تسبيحة"))
        )
    }

    private fun wirdProgress(today: String, def: WidgetDefinition): WidgetSnapshot {
        val settings = repo.wirdSettings()
        val total = repo.wirdTotalPages()
        val logged = repo.wirdLogged(today)
        val nextPage = settings.nextPage(total)
        val span = (604 - settings.startPage + 1).coerceAtLeast(1)
        return WidgetSnapshot(
            widgetId = "quran-wird-progress", title = def.name,
            headline = "صفحة $nextPage من 604",
            progress = total.toFloat() / span,
            items = listOf(
                SnapshotItem("السورة: ${settings.surah} • ${settings.pagesPerDay} صفحات يوميًا"),
                SnapshotItem(if (logged) "سجّلت ورد اليوم ✓" else "لم تسجّل ورد اليوم بعد")
            )
        )
    }

    // ------------------------------------------------------------- شخصية

    private fun importantReminders(maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val reminders = repo.pendingReminders(System.currentTimeMillis()).take(maxItems)
        val tasks = repo.tasks().associateBy { it.id }
        return WidgetSnapshot(
            widgetId = "important-reminders", title = def.name,
            items = reminders.map {
                val taskTitle = tasks[it.taskId]?.title ?: "تذكير"
                SnapshotItem("${formatTime(it.fireAt)} • $taskTitle")
            },
            empty = reminders.isEmpty(), emptyMessage = "لا توجد تذكيرات قادمة"
        )
    }

    private fun healthToday(today: String, def: WidgetDefinition): WidgetSnapshot {
        val log = repo.healthLog(today)
        val entries = repo.calorieEntries(today)
        val calories = entries.sumOf { it.calories }
        return WidgetSnapshot(
            widgetId = "health-today", title = def.name,
            headline = if (log == null && entries.isEmpty()) null else "سعرات اليوم: $calories",
            items = listOfNotNull(
                log?.weight?.let { SnapshotItem("الوزن: $it كجم") },
                log?.let { SnapshotItem("ماء: ${it.waterCups} أكواب • رياضة: ${it.exerciseMinutes} دقيقة") },
                if (entries.isNotEmpty()) SnapshotItem("وجبات مسجلة: ${entries.size}") else null
            ),
            empty = log == null && entries.isEmpty(), emptyMessage = "لم تسجّل أي بيانات صحية اليوم"
        )
    }

    private fun moneyToday(today: String, def: WidgetDefinition): WidgetSnapshot {
        val month = today.take(7)
        val txs = repo.transactionsForMonth(month)
        val income = txs.filter { it.kind == "income" }.sumOf { it.amount }
        val expense = txs.filter { it.kind == "expense" }.sumOf { it.amount }
        val todayExpense = txs.filter { it.kind == "expense" && it.day == today }.sumOf { it.amount }
        return WidgetSnapshot(
            widgetId = "money-today", title = def.name,
            headline = "مصروف اليوم: ${"%.0f".format(todayExpense)}",
            items = listOf(
                SnapshotItem("دخل الشهر: ${"%.0f".format(income)}"),
                SnapshotItem("مصروف الشهر: ${"%.0f".format(expense)}")
            ),
            empty = txs.isEmpty(), emptyMessage = "لا توجد معاملات هذا الشهر"
        )
    }

    private fun moodToday(today: String, def: WidgetDefinition): WidgetSnapshot {
        val mood = repo.moodFor(today)
        val labels = listOf("سيئ جدًا", "سيئ", "عادي", "جيد", "ممتاز")
        return WidgetSnapshot(
            widgetId = "mood-today", title = def.name,
            headline = mood?.let { "${labels.getOrNull(it - 1) ?: "غير معروف"} ($it/5)" },
            items = listOf(
                SnapshotItem(
                    if (mood != null) "مزاج اليوم مسجّل" else "لم تسجّل مزاج اليوم بعد — سجّله من قسم «مزاجي»"
                )
            ),
            empty = mood == null, emptyMessage = "لم تسجّل مزاج اليوم بعد"
        )
    }

    private fun exerciseToday(today: String, maxItems: Int, def: WidgetDefinition): WidgetSnapshot {
        val logs = repo.exerciseLogsForDay(today).take(maxItems)
        val done = logs.count { it.done }
        return WidgetSnapshot(
            widgetId = "exercise-today", title = def.name,
            headline = if (logs.isEmpty()) null else "$done من ${logs.size} تمارين اليوم",
            items = logs.map { SnapshotItem("${it.exerciseId}${if (it.done) " ✓" else ""}") },
            empty = logs.isEmpty(), emptyMessage = "لا توجد تمارين مسجلة اليوم"
        )
    }

    // ------------------------------------------------------------- المرحلة 5
    // الأذكار والصلاة وآية اليوم والنية والمساعد ورسائل الفريق: كانت
    // «غير متاحة» في المرحلة 3، وأصبحت بيانات حقيقية في المرحلة 5
    // (QuranData + PrayerTimes + المخازن المحلية). رسائل الفريق تُقرأ
    // من ذاكرة الرسائل المحلية فقط — لا جلب شبكي داخل لقطة ويدجت.

    private fun adhkarSnapshot(today: String, def: WidgetDefinition): WidgetSnapshot {
        val progress = AdhkarProgress.default(SyncStore.dataDir())
        val done = progress.doneCount(today)
        val total = QuranData.adhkar.size
        val next = QuranData.adhkar.firstOrNull { progress.remaining(it, today) > 0 }
        return WidgetSnapshot(
            widgetId = def.id, title = def.name,
            headline = "$done من $total أذكار",
            progress = if (total == 0) 0f else done.toFloat() / total,
            items = listOfNotNull(
                next?.let { SnapshotItem(it.text.take(80)) },
                SnapshotItem("المصدر: ${QuranData.adhkarSource.ifBlank { "حصن المسلم" }}"),
            ),
            empty = total == 0, emptyMessage = "تعذّر تحميل الأذكار",
        )
    }

    private fun prayerSnapshot(today: String, def: WidgetDefinition): WidgetSnapshot {
        val store = DesktopPropsStore(java.io.File(SyncStore.dataDir(), "prayer.properties"))
        val lat = store.get("lat")?.toDoubleOrNull() ?: PrayerTimes.DEFAULT_LATITUDE
        val lon = store.get("lon")?.toDoubleOrNull() ?: PrayerTimes.DEFAULT_LONGITUDE
        val times = runCatching {
            PrayerTimes.compute(java.time.LocalDate.parse(today), lat, lon)
        }.getOrNull() ?: return WidgetSnapshot(def.id, def.name, empty = true, emptyMessage = "تعذّر حساب المواقيت")
        val now = java.time.LocalTime.now()
        val (nextName, nextTime) = times.nextPrayer(now)
        return WidgetSnapshot(
            widgetId = def.id, title = def.name,
            headline = "التالية: $nextName ${PrayerTimes.format(nextTime)}",
            items = times.all().map { (name, time) -> SnapshotItem("$name — ${PrayerTimes.format(time)}") },
        )
    }

    private fun ayahSnapshot(today: String, def: WidgetDefinition): WidgetSnapshot {
        val ayah = QuranData.ayahOfDay(java.time.LocalDate.parse(today))
            ?: return WidgetSnapshot(def.id, def.name, empty = true, emptyMessage = "تعذّر تحميل آية اليوم")
        return WidgetSnapshot(
            widgetId = def.id, title = def.name,
            headline = "سورة ${QuranData.surahName(ayah.surah)} — آية ${ayah.ayah}",
            items = listOf(SnapshotItem(ayah.text)),
        )
    }

    private fun intentionSnapshot(today: String, def: WidgetDefinition): WidgetSnapshot {
        val intention = DailyIntentionStore.default(SyncStore.dataDir()).get(today)
        return WidgetSnapshot(
            widgetId = def.id, title = def.name,
            items = listOf(
                SnapshotItem(if (intention.isBlank()) "لم تكتب نية اليوم بعد" else intention),
            ),
            empty = intention.isBlank(), emptyMessage = "لم تكتب نية اليوم بعد",
        )
    }

    private fun assistantSnapshot(today: String, def: WidgetDefinition): WidgetSnapshot {
        val pendingHabits = repo.habits().count { today !in repo.habitDoneDays(it.id, today) }
        val openTasks = repo.tasks().count { !it.isDone }
        return WidgetSnapshot(
            widgetId = def.id, title = def.name,
            headline = "لديك $openTasks مهام نشطة و$pendingHabits عادات متبقية",
            items = listOf(
                SnapshotItem("اسأل منظم: «أضف مهمة» أو «ما هي مهامي اليوم؟»"),
            ),
        )
    }

    private fun teamMessagesSnapshot(def: WidgetDefinition): WidgetSnapshot {
        val cached = DesktopPropsStore(java.io.File(SyncStore.dataDir(), "team-messages.properties"))
            .get("cache", "") ?: ""
        val messages = parseTeamMessages(cached)
        return WidgetSnapshot(
            widgetId = def.id, title = def.name,
            items = messages.take(3).map { SnapshotItem(it.title.ifBlank { it.body.take(60) }) },
            empty = messages.isEmpty(),
            emptyMessage = "لا توجد رسائل فريق محفوظة — حدّثها من قسم «رسائل الفريق»",
        )
    }

    // ------------------------------------------------------------- أدوات

    private fun unavailable(def: WidgetDefinition, reason: String): WidgetSnapshot =
        WidgetSnapshot(widgetId = def.id, title = def.name, empty = true, unavailableReason = reason)
}
