package com.focusstudy.poc.desktop

/** What the day looks like right now. Plain numbers so the same rules run on Android and Windows. */
data class DaySignals(
    val doneYesterday: Int = 0,
    val doneToday: Int = 0,
    val dueToday: Int = 0,
    val overdue: Int = 0,
    val open: Int = 0,
    val streak: Int = 0,
    /** Nearest active course with a deadline: title, lessons left, days until due (negative = overdue). */
    val courseTitle: String? = null,
    val courseLessonsLeft: Int = 0,
    val courseDueDays: Int? = null,
)

/** Smart morning and evening messages: say something true about today, not a generic line. */
object SmartDay {
    private fun tasks(n: Int): String = when (n) {
        1 -> "مهمة واحدة"
        2 -> "مهمتين"
        in 3..10 -> "$n مهام"
        else -> "$n مهمة"
    }

    fun body(morning: Boolean, s: DaySignals, name: String, dayOfYear: Int): String {
        val who = name.trim().ifBlank { "يا بطل" }
        val lines = mutableListOf<String>()
        if (morning) {
            when {
                s.streak >= 3 -> lines += "سلسلتك ${dayCount(s.streak)}، ما تكسرهاش النهارده."
                s.doneYesterday > 0 -> lines += "أمس خلّصت ${tasks(s.doneYesterday)}، كمّل بنفس الإيقاع."
            }
            when {
                s.overdue > 0 -> lines += "فيه ${tasks(s.overdue)} متأخرة، ابدأ بأصغر واحدة."
                s.dueToday > 0 -> lines += "النهارده عندك ${tasks(s.dueToday)}. ابدأ بأخفّها."
                s.open > 0 -> lines += "مفيش حاجة مجدولة النهارده، اختار مهمة صغيرة من ${tasks(s.open)} مفتوحة."
                else -> lines += "اكتب مهمة واحدة تدّي يومك اتجاه."
            }
            courseLine(s, 3)?.let { lines += it }
        } else {
            when {
                s.doneToday > 0 && s.dueToday == 0 -> lines += "خلّصت ${tasks(s.doneToday)} النهارده. يوم حلو، ارتاح."
                s.doneToday > 0 -> lines += "خلّصت ${tasks(s.doneToday)} وفاضل ${tasks(s.dueToday)}. عشر دقايق تقفل واحدة."
                s.dueToday > 0 -> lines += "فاضل ${tasks(s.dueToday)} من النهارده. عشر دقايق تكفي تبدأ."
                else -> lines += "مفيش حاجة مستنياك الليلة. جهّز مهمة لبكرة وارتاح."
            }
            if (s.streak >= 3 && s.doneToday > 0) lines += "السلسلة وصلت ${dayCount(s.streak)}."
            courseLine(s, 2)?.let { lines += it }
        }
        return "$who، " + lines.joinToString(" ")
    }

    /** One course nudge when a deadline is close: the nearest active course inside [maxDays]. */
    private fun courseLine(s: DaySignals, maxDays: Int): String? {
        val title = s.courseTitle ?: return null
        val dueDays = s.courseDueDays ?: return null
        if (s.courseLessonsLeft <= 0 || dueDays > maxDays) return null
        val lessons = if (s.courseLessonsLeft == 1) "درس واحد" else "${lessonCount(s.courseLessonsLeft)}"
        val whenText = when {
            dueDays < 0 -> "عدّى ميعاده"
            dueDays == 0 -> "بيخلص النهارده"
            dueDays == 1 -> "بيخلص بكرة"
            else -> "بيخلص خلال $dueDays أيام"
        }
        return "كورس «$title» $whenText وفاضل فيه $lessons."
    }

    /** One gentle follow-up, only while it still helps; never after the work is done. */
    fun followUpDelayMinutes(morning: Boolean, s: DaySignals): Int? = when {
        s.doneToday > 0 -> null
        s.dueToday + s.overdue == 0 -> null
        morning -> 180
        else -> 90
    }

    fun followUpBody(morning: Boolean, s: DaySignals): String =
        if (morning) "لسه فيه ${tasks(s.dueToday + s.overdue)} مستنيين. خطوة صغيرة دلوقتي تكفي."
        else "قبل ما تنام: ${tasks(s.dueToday + s.overdue)} لسه مفتوحين. لو تعبان خلّيها لبكرة، من غير زعل."
}

/** Learns when the person actually opens the app and nudges the message hour toward it, slowly. */
object MessageLearning {
    fun suggestHour(openHours: List<Int>, current: Int, morning: Boolean): Int {
        val range = if (morning) 5..11 else 18..22
        val recent = openHours.filter { it in range }.takeLast(14)
        if (recent.size < 5) return current
        val median = recent.sorted()[recent.size / 2]
        val step = when {
            median > current -> 1
            median < current -> -1
            else -> 0
        }
        return (current + step).coerceIn(range)
    }
}
