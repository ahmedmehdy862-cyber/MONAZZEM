package com.focusstudy.poc

/** A course the person takes (online or at university): lessons done out of total, with a deadline. */
data class Course(
    val id: Long,
    val title: String,
    val provider: String = "",
    val kind: String = "online",
    val lessonsTotal: Int = 1,
    val lessonsDone: Int = 0,
    val dueAt: Long? = null,
    val goalId: Long? = null,
    val status: String = "active",
    val createdAt: Long = 0L
) {
    val progress: Float get() = if (lessonsTotal <= 0) 0f else (lessonsDone.toFloat() / lessonsTotal).coerceIn(0f, 1f)
    val isDone: Boolean get() = status == "done" || lessonsDone >= lessonsTotal

    companion object {
        val kinds = listOf("online" to "أونلاين", "university" to "جامعة", "other" to "أخرى")
        fun kindLabel(key: String): String = kinds.firstOrNull { it.first == key }?.second ?: "أخرى"
        fun cleanKind(key: String?): String = kinds.firstOrNull { it.first == key }?.first ?: "other"

        /** Lessons per day needed to finish by the deadline, or null without a deadline or when finished. */
        fun lessonsPerDay(course: Course, nowMillis: Long): Double? {
            val due = course.dueAt ?: return null
            val left = (course.lessonsTotal - course.lessonsDone).coerceAtLeast(0)
            if (left == 0) return null
            val days = ((due - nowMillis) / 86_400_000.0).coerceAtLeast(1.0)
            return left / days
        }
    }
}
