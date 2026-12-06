package com.focusstudy.poc

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * تقدم الأسبوع في خطة التمارين: الخطة تتبع الواقع لا التقويم. الأسبوع يبدأ السبت
 * (كأيام الخطة). تمرين أنجزته في يوم غير يومه يُحسب لمكانه في الخطة، واليوم
 * المقترح هو أول يوم في الخطة لم تكتمل تمارينه، فلا يضيع يوم فاتك ولا تتكرر
 * تمارين أنجزتها. كل شيء يُحسب من سجل التمارين على الجهاز.
 */
internal object WorkoutWeek {
    data class DayProgress(val day: WorkoutDay, val done: Int, val total: Int) {
        val complete: Boolean get() = total > 0 && done >= total
    }

    data class Summary(
        val days: List<DayProgress>,
        val doneTotal: Int,
        val total: Int,
        /** أول يوم غير مكتمل، أو null إن اكتمل الأسبوع. */
        val nextIndex: Int?
    ) {
        val fraction: Float get() = if (total == 0) 0f else (doneTotal.toFloat() / total).coerceIn(0f, 1f)
        val next: DayProgress? get() = nextIndex?.let { days[it] }
        val percent: Int get() = (fraction * 100).toInt()
    }

    /** بداية الأسبوع: آخر سبت (اليوم نفسه إن كان سبتًا). */
    fun weekStart(today: LocalDate): LocalDate {
        val back = (today.dayOfWeek.value - DayOfWeek.SATURDAY.value + 7) % 7
        return today.minusDays(back.toLong())
    }

    fun summarize(plan: WorkoutPlan, logs: List<ExerciseDone>, today: LocalDate): Summary {
        val start = weekStart(today).toString()
        val end = today.toString()
        val doneIds = logs.filter { it.day >= start && it.day <= end }.map { it.exerciseId }.toSet()
        val days = plan.days.map { day ->
            DayProgress(day, day.exercises.count { it.id in doneIds }, day.exercises.size)
        }
        val next = days.indexOfFirst { !it.complete }.takeIf { it >= 0 }
        return Summary(days, days.sumOf { it.done }, days.sumOf { it.total }, next)
    }

    /** وقت الراحة كدقائق وثوانٍ، مثل 1:30. */
    fun formatRest(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }
}
