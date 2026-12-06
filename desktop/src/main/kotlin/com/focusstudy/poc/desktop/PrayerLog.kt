package com.focusstudy.poc.desktop

import java.time.LocalDate

/**
 * سجل الصلوات: منطق خالص بلا أندرويد، فيُختبر وحده وتُنسخ نسخته إلى ويندوز بلا تعديل
 * (الحزمة فقط). التصميم من عندنا: خمس صلوات، وثلاث حالات، وعلامة جماعة اختيارية.
 */
enum class PrayerSlot(val key: String, val label: String) {
    FAJR("fajr", "الفجر"),
    DHUHR("dhuhr", "الظهر"),
    ASR("asr", "العصر"),
    MAGHRIB("maghrib", "المغرب"),
    ISHA("isha", "العشاء");

    companion object {
        fun fromKey(key: String): PrayerSlot? = entries.firstOrNull { it.key == key }
    }
}

enum class PrayerStatus(val key: String, val label: String) {
    ON_TIME("on_time", "في وقتها"),
    LATE("late", "متأخرة"),
    MISSED("missed", "فاتتني");

    companion object {
        fun fromKey(key: String): PrayerStatus? = entries.firstOrNull { it.key == key }
    }
}

/** تسجيل صلاة واحدة. [inCongregation] علامة اختيارية ولا تغيّر الحالة. */
data class PrayerEntry(val status: PrayerStatus, val inCongregation: Boolean = false)

typealias PrayerDayLog = Map<PrayerSlot, PrayerEntry>
typealias PrayerHistory = Map<LocalDate, PrayerDayLog>

/** ملخص يوم لرسم الحلقة: لكل صلاة حالتها أو null إن لم تُسجَّل بعد. */
data class DayRing(val date: LocalDate, val segments: List<PrayerStatus?>) {
    val loggedCount: Int get() = segments.count { it != null }
    val onTimeCount: Int get() = segments.count { it == PrayerStatus.ON_TIME }
    val missedCount: Int get() = segments.count { it == PrayerStatus.MISSED }
    /** اليوم «كامل» إن سُجّلت الخمس ولم تفتْ واحدة منها. */
    val isComplete: Boolean get() = loggedCount == 5 && missedCount == 0
}

object PrayerLogMath {
    fun ring(date: LocalDate, history: PrayerHistory): DayRing {
        val day = history[date].orEmpty()
        return DayRing(date, PrayerSlot.entries.map { day[it]?.status })
    }

    /** حلقات كل أيام الشهر (من اليوم الأول إلى الأخير) لرسم التقويم الشهري. */
    fun monthRings(year: Int, month: Int, history: PrayerHistory): List<DayRing> {
        val first = LocalDate.of(year, month, 1)
        return (0 until first.lengthOfMonth()).map { ring(first.plusDays(it.toLong()), history) }
    }

    /** عدد الأيام المتتالية الكاملة المنتهية عند [today] (اليوم نفسه يُحسب إن اكتمل). */
    fun fullDayStreak(today: LocalDate, history: PrayerHistory): Int {
        var day = if (ring(today, history).isComplete) today else today.minusDays(1)
        var streak = 0
        while (ring(day, history).isComplete) {
            streak++
            day = day.minusDays(1)
        }
        return streak
    }

    /** أيام متتالية سُجّلت فيها [slot] في وقتها. */
    fun slotOnTimeStreak(slot: PrayerSlot, today: LocalDate, history: PrayerHistory): Int {
        fun ok(d: LocalDate) = history[d]?.get(slot)?.status == PrayerStatus.ON_TIME
        var day = if (ok(today)) today else today.minusDays(1)
        var streak = 0
        while (ok(day)) {
            streak++
            day = day.minusDays(1)
        }
        return streak
    }

    fun totalOnTime(history: PrayerHistory): Int =
        history.values.sumOf { day -> day.values.count { it.status == PrayerStatus.ON_TIME } }

    fun totalInCongregation(history: PrayerHistory): Int =
        history.values.sumOf { day -> day.values.count { it.inCongregation && it.status != PrayerStatus.MISSED } }

    /** نسبة الصلوات في وقتها من المسجَّل في الشهر، أو null إن لم يُسجَّل شيء. */
    fun monthOnTimePercent(year: Int, month: Int, history: PrayerHistory): Int? {
        val rings = monthRings(year, month, history)
        val logged = rings.sumOf { it.loggedCount }
        if (logged == 0) return null
        return rings.sumOf { it.onTimeCount } * 100 / logged
    }
}

/** وسام: [progress] من [target] (يُقصّ عند الهدف)، و[earned] عند بلوغه. */
data class PrayerBadge(val id: String, val title: String, val hint: String, val progress: Int, val target: Int) {
    val earned: Boolean get() = progress >= target
}

object PrayerBadges {
    fun compute(today: LocalDate, history: PrayerHistory): List<PrayerBadge> {
        val fullStreak = PrayerLogMath.fullDayStreak(today, history)
        val fullDaysEver = history.keys.count { PrayerLogMath.ring(it, history).isComplete }
        val fajr = PrayerLogMath.slotOnTimeStreak(PrayerSlot.FAJR, today, history)
        val onTime = PrayerLogMath.totalOnTime(history)
        val congregation = PrayerLogMath.totalInCongregation(history)
        fun badge(id: String, title: String, hint: String, progress: Int, target: Int) =
            PrayerBadge(id, title, hint, progress.coerceAtMost(target), target)
        return listOf(
            badge("first_full_day", "أول يوم كامل", "سجّل الصلوات الخمس في يوم واحد دون فوات", fullDaysEver, 1),
            badge("full_streak_3", "ثلاثة أيام متتالية", "ثلاثة أيام كاملة متتالية", fullStreak, 3),
            badge("full_streak_7", "أسبوع كامل", "سبعة أيام كاملة متتالية", fullStreak, 7),
            badge("full_streak_30", "شهر كامل", "ثلاثون يومًا كاملة متتالية", fullStreak, 30),
            badge("fajr_7", "حافظ الفجر", "الفجر في وقته سبعة أيام متتالية", fajr, 7),
            badge("on_time_100", "مئة في وقتها", "مئة صلاة مسجَّلة في وقتها", onTime, 100),
            badge("congregation_20", "مع الجماعة", "عشرون صلاة مع الجماعة", congregation, 20)
        )
    }
}
