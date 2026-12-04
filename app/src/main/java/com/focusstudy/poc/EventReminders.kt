package com.focusstudy.poc

/**
 * خطوة «أفكّرك امتى؟» المشتركة: أي موعد يتحفظ بتذكيره في نفس الخطوة. المنطق هنا خالص
 * (من غير Android) عشان يتختبر، والتذكير نفسه بيتخزن في [GeneralReminderStore] مربوطًا
 * برقم الموعد، فلو الموعد اتمسح أو اتنقل التذكير بيتمسح أو بيتنقل معاه.
 */
internal data class ReminderOffset(val minutes: Int, val label: String)

internal object EventReminderPlan {
    const val NONE = -1

    val offsets: List<ReminderOffset> = listOf(
        ReminderOffset(NONE, "بدون تذكير"),
        ReminderOffset(0, "في الموعد نفسه"),
        ReminderOffset(10, "قبله بـ 10 دقائق"),
        ReminderOffset(30, "قبله بنصف ساعة"),
        ReminderOffset(60, "قبله بساعة"),
        ReminderOffset(1440, "قبله بيوم")
    )

    /** الافتراضي: نص ساعة قبل الموعد، والامتحان يوم قبله. */
    fun defaultFor(kind: String): Int = if (kind == "امتحان") 1440 else 30

    /** وقت إطلاق التذكير، أو null لو «بدون تذكير» أو الوقت فات خلاص. */
    fun fireAt(startsAt: Long, minutes: Int, now: Long): Long? {
        if (minutes < 0) return null
        val at = startsAt - minutes * 60_000L
        return if (at > now) at else null
    }

    fun labelFor(minutes: Int): String =
        offsets.firstOrNull { it.minutes == minutes }?.label
            ?: if (minutes < 0) "بدون تذكير" else "قبله بـ $minutes دقيقة"

    /** نص الإشعار نفسه. */
    fun text(title: String, minutes: Int): String = when (minutes) {
        0 -> "موعدك دلوقتي: $title"
        10 -> "بعد 10 دقائق: $title"
        30 -> "بعد نصف ساعة: $title"
        60 -> "بعد ساعة: $title"
        1440 -> "بكرة: $title"
        else -> "بعد $minutes دقيقة: $title"
    }
}
