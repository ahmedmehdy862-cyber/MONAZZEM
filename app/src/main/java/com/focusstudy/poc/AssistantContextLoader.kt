package com.focusstudy.poc

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/**
 * تحميل السياق الأدنى للطلبات المتركزة على المهام (المرحلة 1، v36):
 * يقرأ قائمة المهام فقط عبر [TaskRepository] ويبني لقطة مهام خفيفة
 * ([ContextProvider.buildTasksSnapshot]) — بلا قراءة ورد أو عادات أو
 * فلوس أو مزاج. الأسئلة العامة ما زالت تستخدم [AssistantKnowledge.load]
 * الكاملة.
 *
 * في ملف منفصل لأن هذه الدالة تحتاج Context (Android)، بينما منطق
 * الاختيار والبناء في [ContextProvider] نقي وقابل لاختبار JVM.
 */
internal object AssistantContextLoader {

    /** لقطة مهام فقط لمستخدم — تُستخدم عندما يختار [ContextProvider] نطاق TASKS_ONLY. */
    suspend fun loadTasksSnapshot(
        context: Context,
        userName: String,
        today: LocalDate,
        zone: ZoneId
    ): AssistantSnapshot {
        val tasks = runCatching { TaskRepository.get(context).tasks() }.getOrDefault(emptyList())
        val summaries = tasks.map {
            ContextProvider.TaskSummary(
                id = it.id,
                title = it.title,
                dueAt = it.dueAt,
                isDone = it.isDone,
                status = it.status,
                description = it.description,
                priorityLevel = it.priority.level,
                plannedMinutes = it.plannedMinutes
            )
        }
        return ContextProvider.buildTasksSnapshot(summaries, userName, today, zone)
    }

    /** مدخلات أفعال المرحلة 3 (v36) — تُمرَّر للمنسّق مع كل رسالة. */
    data class Phase3Inputs(
        val taskDetails: List<ContextProvider.TaskSummary>,
        val habits: List<HabitSummary>,
        val focusStatus: FocusStatusInfo?,
        val events: List<StudyEvent>
    )

    /**
     * يقرأ تفاصيل المهام الكاملة + العادات (مع السلاسل والإنجاز) +
     * جلسة التركيز الشغالة + أحداث 7 أيام للخطط — كلها قراءات محلية
     * من المستودعات القائمة، بلا كتابة وبلا شبكة.
     */
    suspend fun loadPhase3Inputs(
        context: Context,
        today: LocalDate,
        zone: ZoneId
    ): Phase3Inputs {
        val todayKey = today.toString()
        val tasks = runCatching { TaskRepository.get(context).tasks() }.getOrDefault(emptyList())
        val summaries = tasks.map {
            ContextProvider.TaskSummary(
                id = it.id,
                title = it.title,
                dueAt = it.dueAt,
                isDone = it.isDone,
                status = it.status,
                description = it.description,
                priorityLevel = it.priority.level,
                plannedMinutes = it.plannedMinutes
            )
        }
        val life = LifeRepository.get(context)
        val habits = runCatching { life.habits() }.getOrDefault(emptyList())
        val habitSummaries = habits.map { habit ->
            val days60 = runCatching {
                life.habitDoneDays(habit.id, today.minusDays(60).toString())
            }.getOrDefault(emptySet())
            val parsed = days60.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
            val (streak, _) = HabitStreaks.streaks(parsed, today)
            val days30 = parsed.count { !it.isBefore(today.minusDays(29)) }
            HabitSummary(
                id = habit.id,
                name = habit.name,
                doneToday = todayKey in days60,
                streakDays = streak,
                rate30d = days30 / 30.0
            )
        }
        val active = SessionEngine.active.value
        val focusStatus = active?.let {
            val now = System.currentTimeMillis()
            val remaining = ((it.endsAt - now) / 60_000L).coerceAtLeast(0L)
            val total = ((it.endsAt - it.startsAt) / 60_000L).toInt().coerceAtLeast(1)
            FocusStatusInfo(
                taskTitle = it.taskTitle,
                endsAtMillis = it.endsAt,
                totalMinutes = total,
                remainingMinutes = remaining,
                elapsedMinutes = (total - remaining).coerceAtLeast(0L)
            )
        }
        val dayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val weekEnd = today.plusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = runCatching {
            StudyEventRepository.get(context).eventsBetween(dayStart, weekEnd)
        }.getOrDefault(emptyList())
        return Phase3Inputs(summaries, habitSummaries, focusStatus, events)
    }
}
