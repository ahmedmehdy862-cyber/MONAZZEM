package com.focusstudy.poc

/**
 * The exact words the notifications use, kept pure so they can be checked by a unit test
 * instead of a phone. Counts go through [taskCount] so Arabic reads correctly at 1, 2, 3 and 11.
 */
internal object ReminderCopy {

    fun taskNudge(name: String, total: Int, overdue: Int, nextTitle: String, dayOfYear: Int = 0): String {
        val waiting = taskCountWith(total, "عندك")
        val greeting = if (name.isBlank()) waiting else "يا $name، $waiting"
        val opener = when {
            overdue > 0 -> "منها ${overdueCount(overdue)} — نبدأ بأصغر واحدة."
            total == 1 -> "واحدة بس، والخطوة الأولى أقرب مما تتخيل."
            else -> "أقرب خطوة: $nextTitle"
        }
        // سطر من رصيد التذكير المصري بلا تكرار (يُضاف حين لا يوجد متأخر حتى يبقى الإشعار قصيرًا).
        val hardDay = MessagePool.specialTaskClosing(overdue)
        val closing = when {
            hardDay != null -> " " + MessagePool.render(MessagePool.pick(hardDay, dayOfYear), name)
            overdue == 0 && total > 1 -> " " + MessagePool.render(MessagePool.pick(MessagePool.reminders, dayOfYear), name)
            else -> ""
        }
        return "$greeting. $opener$closing"
    }

    fun encouragement(name: String, morning: Boolean, dueToday: Int, open: Int, dayOfYear: Int): String {
        val opening = when {
            dueToday > 0 && morning -> taskCountWith(dueToday, "مهام اليوم جاهزة:") + ". ابدأ بأخفّها عشان تمسك الإيقاع."
            dueToday > 0 -> taskCountWith(dueToday, "فاضل لليوم") + ". عشر دقايق دلوقتي وتقفل واحدة."
            open > 0 && morning -> taskCountWith(open, "مفيش حاجة مجدولة النهاردة، وعندك") + " مفتوحة. اختار واحدة صغيرة."
            morning -> "لسه مفيش مهام. مهمة واحدة تكفي يبقى ليومك اتجاه."
            else -> "مفيش حاجة مستنياك الليلة. اكتب مهمة لبكرة وإنت مرتاح."
        }
        val pool = if (morning) MessagePool.morning else MessagePool.evening
        return "${MessagePool.render(MessagePool.pick(pool, dayOfYear), name)} — $opening"
    }

    private fun overdueCount(count: Int): String = when {
        count == 1 -> "مهمة واحدة متأخرة"
        count == 2 -> "مهمتان متأخرتان"
        count in 3..10 -> "$count مهام متأخرة"
        else -> "$count مهمة متأخرة"
    }
}
