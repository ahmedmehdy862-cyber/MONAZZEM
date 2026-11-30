package com.focusstudy.poc

import android.content.Context
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Dashboard data — v36 Phase 3 (in-app Dashboard «تخصيص واجهتي»).
 *
 * [DashboardSnapshot] is everything the 45 widget renderers need, loaded once
 * from the real repositories/DB (tasks, habits, wird, health, money, mood,
 * tasbeeh, prayer times, goals, skills, subjects, events, sessions, notes,
 * reminders, team messages, daily intention, adhkar, Quran text). No
 * placeholder/demo data: an empty store renders the contract empty state
 * («لا توجد بيانات بعد» + open action), never invented content.
 *
 * The pure helpers here (task filtering, completion, streaks, ayah-of-day,
 * gallery filtering, widget→route mapping) are unit-tested without Android.
 * Nothing here touches sync — layouts and tasbeeh counts are LOCAL-ONLY (D-3).
 * No avatar/photo data is ever loaded here (photo safety hard rule).
 */

/** One loaded snapshot for every widget renderer on the dashboard. */
internal data class DashboardSnapshot(
    val today: String,
    val now: Long,
    val dayStart: Long,
    val dayEnd: Long,
    val weekStart: Long,
    val tasks: List<StudyTask> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val habitDoneToday: Set<Long> = emptySet(),
    /** Done days per habit (last 90 days) — streaks are computed from this. */
    val habitDoneDays: Map<Long, Set<String>> = emptyMap(),
    val wirdSettings: WirdSettings = WirdSettings(),
    val wirdLoggedToday: Boolean = false,
    val wirdTotalPages: Int = 0,
    val healthToday: HealthLog? = null,
    val transactionsToday: List<MoneyTransaction> = emptyList(),
    val transactionsMonth: List<MoneyTransaction> = emptyList(),
    val moodToday: Int? = null,
    val moodRecent: List<MoodLog> = emptyList(),
    val tasbeeh: TasbeehDayData = TasbeehDayData(day = ""),
    val prayersToday: List<PrayerMoment> = emptyList(),
    val nextPrayer: PrayerMoment? = null,
    val goals: List<Goal> = emptyList(),
    val skills: List<Skill> = emptyList(),
    val subjects: List<StudySubject> = emptyList(),
    val eventsToday: List<StudyEvent> = emptyList(),
    val eventsWeek: List<StudyEvent> = emptyList(),
    val activeSession: SessionRow? = null,
    val totalFocusedMinutes: Int = 0,
    val sessionsToday: List<FocusSessionMetric> = emptyList(),
    val sessionsWeek: List<FocusSessionMetric> = emptyList(),
    val completedThisWeek: Int = 0,
    val notes: List<Note> = emptyList(),
    val reminders: List<StoredReminder> = emptyList(),
    val teamMessages: List<TeamMessage> = emptyList(),
    val dailyIntention: String = "",
    val intentionStreak: Int = 0,
    val adhkarTotal: Int = 0,
    val adhkarMorningLeft: List<Int> = emptyList(),
    val adhkarEveningLeft: List<Int> = emptyList(),
    val ayahOfDay: QuranAyah? = null,
    val ayahSurahName: String = "",
    /** Exercises the person marked done today (exercise ids). */
    val exerciseDoneToday: List<ExerciseDone> = emptyList(),
    /** True when today is a planned exercise day (Sat/Mon/Wed). */
    val isExerciseDay: Boolean = false
) {
    // ------------------------------------------------------------ derived
    /** Tasks due today (or with no due date) that are not done/cancelled. */
    val todayOpenTasks: List<StudyTask>
        get() = filterTasks(tasks, "today", now, dayStart, dayEnd)

    val overdueTasks: List<StudyTask>
        get() = tasks.filter { it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED && (it.dueAt ?: Long.MAX_VALUE) < now }

    val doneTodayTasks: List<StudyTask>
        get() = tasks.filter { it.isDone && (it.completedAt ?: 0L) in dayStart..dayEnd }

    /** 0f..1f — done / (done + open) for tasks due today. */
    val todayCompletion: Float
        get() {
            val due = tasks.filter { (it.dueAt ?: Long.MAX_VALUE) in dayStart..dayEnd || it.isDone && (it.completedAt ?: 0L) in dayStart..dayEnd }
            if (due.isEmpty()) return 0f
            return due.count { it.isDone }.toFloat() / due.size
        }

    val nextTask: StudyTask?
        get() = tasks.filter { it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED }
            .minWithOrNull(compareBy({ it.dueAt ?: Long.MAX_VALUE }, { -it.priority.level }))

    val priorityTasks: List<StudyTask>
        get() = tasks.filter { it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED && it.priority.level >= TaskPriority.HIGH.level }
            .sortedWith(compareBy({ it.dueAt ?: Long.MAX_VALUE }, { -it.priority.level }))

    val habitsDoneCount: Int get() = habitDoneToday.size
    val habitsTotalCount: Int get() = habits.count { !it.archived }
    val habitsCompletion: Float
        get() = if (habitsTotalCount == 0) 0f else habitDoneToday.size.toFloat() / habitsTotalCount

    val focusMinutesToday: Int
        get() = sessionsToday.sumOf { ((it.endsAt - it.startedAt) / 60_000L).toInt().coerceAtLeast(0) }
    val focusMinutesWeek: Int
        get() = sessionsWeek.sumOf { ((it.endsAt - it.startedAt) / 60_000L).toInt().coerceAtLeast(0) }

    val moneyInToday: Double get() = transactionsToday.filter { it.kind == MoneyKind.INCOME }.sumOf { it.amount }
    val moneyOutToday: Double get() = transactionsToday.filter { it.kind == MoneyKind.EXPENSE }.sumOf { it.amount }
    val moneyInMonth: Double get() = transactionsMonth.filter { it.kind == MoneyKind.INCOME }.sumOf { it.amount }
    val moneyOutMonth: Double get() = transactionsMonth.filter { it.kind == MoneyKind.EXPENSE }.sumOf { it.amount }

    val adhkarMorningDone: Int get() = adhkarMorningLeft.count { it <= 0 }
    val adhkarEveningDone: Int get() = adhkarEveningLeft.count { it <= 0 }
}

/** Day boundaries in the app timezone, as epoch millis. */
fun dayBounds(date: LocalDate, zone: ZoneId): Pair<Long, Long> {
    val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    return start to end
}

/**
 * The `today-tasks` filter setting: "today" (due today or no due date),
 * "all" (every open task), "overdue" (past due, not done). Done/cancelled
 * tasks are excluded unless [includeDone] is set (showCompleted setting).
 */
fun filterTasks(
    tasks: List<StudyTask>,
    filter: String,
    now: Long,
    dayStart: Long,
    dayEnd: Long,
    includeDone: Boolean = false
): List<StudyTask> {
    val open = tasks.filter {
        it.status != TaskStatus.CANCELLED && (includeDone || it.status != TaskStatus.DONE)
    }
    val picked = when (filter) {
        "all" -> open
        "overdue" -> open.filter { (it.dueAt ?: Long.MAX_VALUE) < now }
        else -> open.filter { it.dueAt == null || it.dueAt in dayStart..dayEnd }
    }
    return picked.sortedWith(compareBy({ it.dueAt ?: Long.MAX_VALUE }, { -it.priority.level }))
}

/**
 * Current streak: consecutive days ending today (or yesterday when today is
 * not done yet) present in [doneDays]. Pure — unit-tested.
 */
fun habitStreakDays(doneDays: Set<String>, today: LocalDate): Int {
    var streak = 0
    var cursor = if (today.toString() in doneDays) today else today.minusDays(1)
    while (cursor.toString() in doneDays) {
        streak++
        cursor = cursor.minusDays(1)
    }
    return streak
}

/** Longest run of consecutive days in [doneDays] (anywhere in the set). */
fun longestStreakDays(doneDays: Set<String>): Int {
    if (doneDays.isEmpty()) return 0
    val sorted = doneDays.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sorted()
    var best = 1
    var run = 1
    for (i in 1 until sorted.size) {
        if (sorted[i] == sorted[i - 1].plusDays(1)) {
            run++
            if (run > best) best = run
        } else if (sorted[i] != sorted[i - 1]) {
            run = 1
        }
    }
    return best
}

/**
 * Ayah of the day — deterministic from the date: day-of-year cycles through
 * the 6236 ayahs of the bundled text, so the same day always shows the same
 * ayah on every device and no text is ever invented. Pure — unit-tested.
 */
fun ayahOfDay(dayOfYear: Int, ayahs: List<QuranAyah>): QuranAyah? {
    if (ayahs.isEmpty()) return null
    val index = ((dayOfYear - 1) % ayahs.size + ayahs.size) % ayahs.size
    return ayahs[index]
}

/** «س ٢٣ د» / «٤٥ د» style countdown text for a future moment. */
fun countdownText(targetMillis: Long, nowMillis: Long): String {
    val remaining = (targetMillis - nowMillis).coerceAtLeast(0)
    val totalMinutes = remaining / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "متبقٍ ${hours.toInt()} س ${minutes.toInt()} د" else "متبقٍ ${minutes.toInt()} د"
}

/** «٢٥ دقيقة» — minutes as Arabic text. */
fun minutesText(minutes: Int): String = when {
    minutes <= 0 -> "٠ دقيقة"
    minutes < 60 -> "$minutes دقيقة"
    else -> "${minutes / 60} س ${minutes % 60} د"
}

/** Money as «٨٥ ج.م» — plain amount, no invented currency conversion. */
fun moneyText(amount: Double): String {
    val whole = if (amount == kotlin.math.floor(amount)) amount.toLong().toString() else "%.2f".format(amount)
    return "$whole ج.م"
}

/** Gallery filtering: category + free-text search over name/description/id. */
fun galleryFilter(
    widgets: List<WidgetDefinition>,
    query: String,
    category: WidgetCategory?
): List<WidgetDefinition> {
    val q = query.trim()
    return widgets.filter { def ->
        (category == null || def.category == category) &&
            (q.isEmpty() || def.name.contains(q) || def.description.contains(q) || def.id.contains(q))
    }
}

/**
 * Exercise display name for an exercise id, looked up across all four
 * workout plans (place × gender) — the id alone does not carry its name.
 * Pure — unit-tested. Null when the id has no plan entry.
 */
fun exerciseNameById(id: String): String? {
    for (place in WorkoutPlace.entries) {
        for (gender in FitnessGender.entries) {
            val found = workoutPlan(place, gender).days
                .flatMap { it.exercises }
                .firstOrNull { it.id == id }
            if (found != null) return found.name
        }
    }
    return null
}

/** The app route a widget's «فتح» action opens (registry §5 mapping). */
fun widgetOpenRoute(widgetId: String): String = when (widgetId) {
    "today-tasks", "completed-tasks", "priority-tasks", "today-completion",
    "weekly-progress", "upcoming-deadlines", "overdue-tasks", "next-task" -> "tasks"
    "daily-goals", "personal-goals", "goal-countdown" -> "goals"
    "quick-notes" -> "notes"
    "pomodoro", "current-focus-session", "focus-start-stop", "task-time-left",
    "study-sessions", "study-hours" -> "planner"
    "today-schedule", "weekly-calendar", "study-schedule", "lecture-next" -> "calendar"
    "focus-stats" -> "analytics"
    "today-habits", "habit-streak", "habit-completion", "habit-weekly" -> "life"
    "skills-progress" -> "skills"
    "subject-progress", "upcoming-exams" -> "subjects"
    "tasbeeh" -> "tasbeeh"
    "adhkar-morning", "adhkar-evening" -> "adhkar"
    "prayer-times", "next-prayer-countdown" -> "prayer_times"
    "quran-wird-progress", "ayah-of-day" -> "quran"
    "important-reminders" -> "tasks"
    "health-today", "money-today", "mood-today", "exercise-today" -> "life"
    "daily-intention" -> "today"
    "assistant-quick" -> "assistant"
    "team-messages" -> "messages"
    else -> "today"
}

/** Human support labels for the gallery, from the registry readiness flags. */
fun platformSupportLabels(def: WidgetDefinition): List<String> {
    val labels = ArrayList<String>(2)
    labels += when (def.androidReadiness) {
        WidgetReadiness.DEFINED -> "أندرويد: ويدجت الشاشة الرئيسية (المرحلة 4)"
        WidgetReadiness.NEEDS_PHASE_5 -> "أندرويد: يحتاج متطلبًا من مرحلة لاحقة"
    }
    labels += when (def.windowsReadiness) {
        WidgetReadiness.DEFINED -> "ويندوز: ويدجت سطح مكتب عائم (المرحلة 5)"
        WidgetReadiness.NEEDS_PHASE_5 -> "ويندوز: يحتاج استمرارية المؤقت (المرحلة 5)"
    }
    return labels
}

/**
 * The assistant-quick line: derived from real data only — the first overdue
 * task, else the next task, else the wird, else a neutral prompt. Never an
 * invented suggestion.
 */
internal fun assistantQuickText(snapshot: DashboardSnapshot): String {
    snapshot.overdueTasks.firstOrNull()?.let {
        return "عندك مهمة متأخرة: «${it.title}» — نبدأ بيها؟"
    }
    snapshot.nextTask?.let {
        return "المهمة التالية: «${it.title}» — أجهّز لك جلسة؟"
    }
    if (!snapshot.wirdLoggedToday) {
        return "لسه ما سجّلتش ورد اليوم (${snapshot.wirdSettings.pagesPerDay} صفحات من ${snapshot.wirdSettings.surah}) — أسجّله؟"
    }
    val done = snapshot.doneTodayTasks.size
    return if (done > 0) "أنجزت $done ${if (done == 1) "مهمة" else "مهام"} اليوم — عاش! عايز إيه تاني؟"
    else "يومك فاضي لحد دلوقتي — تحب نرتّب المهام؟"
}

/** Loads one full snapshot from the real stores (IO dispatcher). */
internal object DashboardDataLoader {
    suspend fun load(context: Context): DashboardSnapshot = withContext(Dispatchers.IO) {
        val zone = AppTimeZone.zone(context)
        val todayDate = LocalDate.now(zone)
        val today = todayDate.toString()
        val now = System.currentTimeMillis()
        val (dayStart, dayEnd) = dayBounds(todayDate, zone)
        val weekStartDate = todayDate.with(DayOfWeek.SATURDAY)
        val (weekStart, _) = dayBounds(weekStartDate, zone)
        val monthPrefix = today.substring(0, 7)
        val db = StudyDb.get(context)
        val tasks = runCatching { TaskRepository.get(context).tasks() }.getOrDefault(emptyList())
        val life = LifeRepository.get(context)
        val habits = runCatching { life.habits() }.getOrDefault(emptyList())
        val since90 = todayDate.minusDays(90).toString()
        val doneDays = HashMap<Long, Set<String>>()
        val doneToday = HashSet<Long>()
        for (habit in habits) {
            val days = runCatching { life.habitDoneDays(habit.id, since90) }.getOrDefault(emptySet())
            doneDays[habit.id] = days
            if (today in days) doneToday += habit.id
        }
        val wirdSettings = runCatching { life.wirdSettings() }.getOrDefault(WirdSettings())
        val adhkarIndex = runCatching { QuranData.loadAdhkar(context) }.getOrNull()
        val adhkarSaved = runCatching {
            AdhkarProgressStore(context).load(today, adhkarIndex?.items?.size ?: 0)
        }.getOrNull()
        val quranIndex = runCatching { QuranData.loadIndex(context) }.getOrNull()
        val ayah = ayahOfDay(todayDate.dayOfYear, quranIndex?.ayahs ?: emptyList())
        val ayahSurah = if (ayah != null && quranIndex != null) quranIndex.surahs.getOrNull(ayah.surah - 1)?.name ?: "" else ""
        val prayers = runCatching { PrayerCalculator.today(context) }.getOrDefault(emptyList())
        val nextPrayer = runCatching { PrayerCalculator.next(context, now) }.getOrNull()
        val sessionsWeek = runCatching { db.finishedSessionsBetween(weekStart, now) }.getOrDefault(emptyList())
        val sessionsToday = sessionsWeek.filter { it.startedAt in dayStart..dayEnd }
        val monthTx = runCatching { life.transactionsForMonth(monthPrefix) }.getOrDefault(emptyList())
        DashboardSnapshot(
            today = today,
            now = now,
            dayStart = dayStart,
            dayEnd = dayEnd,
            weekStart = weekStart,
            tasks = tasks,
            habits = habits,
            habitDoneToday = doneToday,
            habitDoneDays = doneDays,
            wirdSettings = wirdSettings,
            wirdLoggedToday = runCatching { life.wirdLoggedToday(today) }.getOrDefault(false),
            wirdTotalPages = runCatching { life.wirdTotalPages() }.getOrDefault(0),
            healthToday = runCatching { life.healthLog(today) }.getOrNull(),
            transactionsToday = monthTx.filter { it.day == today },
            transactionsMonth = monthTx,
            moodToday = runCatching { life.moodFor(today) }.getOrNull(),
            moodRecent = runCatching { life.moodLogsSince(todayDate.minusDays(7).toString()) }.getOrDefault(emptyList()),
            tasbeeh = runCatching { db.tasbeehDay(today) }.getOrDefault(TasbeehDayData(day = today)),
            prayersToday = prayers,
            nextPrayer = nextPrayer,
            goals = runCatching { db.goals() }.getOrDefault(emptyList()),
            skills = runCatching { db.skills() }.getOrDefault(emptyList()),
            subjects = runCatching { db.subjects() }.getOrDefault(emptyList()),
            eventsToday = runCatching { db.eventsBetween(dayStart, dayEnd) }.getOrDefault(emptyList()),
            eventsWeek = runCatching { db.eventsBetween(weekStart, dayEnd + 6 * 86_400_000L) }.getOrDefault(emptyList()),
            activeSession = runCatching { db.activeSession() }.getOrNull(),
            totalFocusedMinutes = runCatching { db.totalFocusedMinutes() }.getOrDefault(0),
            sessionsToday = sessionsToday,
            sessionsWeek = sessionsWeek,
            completedThisWeek = runCatching { db.completedTasksBetween(weekStart, now) }.getOrDefault(0),
            notes = runCatching { db.notes() }.getOrDefault(emptyList()),
            reminders = runCatching { db.pendingReminders() }.getOrDefault(emptyList()),
            teamMessages = runCatching { TeamMessages.cached(context) }.getOrDefault(emptyList()),
            dailyIntention = runCatching { DailyIntentions.of(context, todayDate) }.getOrDefault(""),
            intentionStreak = runCatching { DailyIntentions.streak(context, todayDate) }.getOrDefault(0),
            adhkarTotal = adhkarIndex?.items?.size ?: 0,
            adhkarMorningLeft = adhkarSaved?.morning ?: emptyList(),
            adhkarEveningLeft = adhkarSaved?.evening ?: emptyList(),
            ayahOfDay = ayah,
            ayahSurahName = ayahSurah,
            exerciseDoneToday = runCatching { life.exerciseLogsSince(today) }.getOrDefault(emptyList()),
            isExerciseDay = todayDate.dayOfWeek in ExerciseReminderScheduler.PLAN_DAYS
        )
    }
}
