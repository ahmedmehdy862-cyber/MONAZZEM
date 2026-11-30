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
                status = it.status
            )
        }
        return ContextProvider.buildTasksSnapshot(summaries, userName, today, zone)
    }
}
