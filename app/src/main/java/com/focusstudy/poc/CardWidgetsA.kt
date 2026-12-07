package com.focusstudy.poc

import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/** Small shared helpers for the card widgets (pure, covered by unit tests). */
internal object CardFormat {
    fun digits(n: Int): String = QuranData.arabicDigits(n)

    /** «٣ مهام» with the right Arabic count form. */
    fun tasksLeft(n: Int): String = when (n) {
        0 -> "لا مهام مفتوحة"
        1 -> "مهمة واحدة"
        2 -> "مهمتان"
        in 3..10 -> "${digits(n)} مهام"
        else -> "${digits(n)} مهمة"
    }

    fun minutes(n: Int): String = when (n) {
        0 -> "لا دقائق بعد"
        1 -> "دقيقة واحدة"
        2 -> "دقيقتان"
        in 3..10 -> "${digits(n)} دقائق"
        else -> "${digits(n)} دقيقة"
    }

    fun percent(p: Float): String = "${digits((p * 100).toInt().coerceIn(0, 100))}٪"

    fun clock(millis: Long, zone: ZoneId): String = PrayerCalculator.format(millis, zone)
}

/** Order the prayer-log tile cycles through on a tap: none, في وقتها, متأخرة, فاتتني, none. */
internal object PrayerLogCycle {
    fun next(current: PrayerStatus?): PrayerStatus? = when (current) {
        null -> PrayerStatus.ON_TIME
        PrayerStatus.ON_TIME -> PrayerStatus.LATE
        PrayerStatus.LATE -> PrayerStatus.MISSED
        PrayerStatus.MISSED -> null
    }

    fun mark(status: PrayerStatus?): String = when (status) {
        null -> "–"
        PrayerStatus.ON_TIME -> "✓"
        PrayerStatus.LATE -> "◐"
        PrayerStatus.MISSED -> "✗"
    }
}

private fun today(context: Context): LocalDate = LocalDate.now(AppTimeZone.zone(context))

/** اليوم: open tasks, the next prayer, focus minutes so far. */
internal class TodayWidget : CardWidget() {
    override val code = 101
    override fun content(context: Context): CardContent {
        val zone = AppTimeZone.zone(context)
        val db = StudyDb.get(context)
        val open = db.tasks().count { !it.isDone }
        val start = today(context).atStartOfDay(zone).toInstant().toEpochMilli()
        val focus = db.finishedSessionsBetween(start, start + 86_400_000L).sumOf { ((it.endsAt - it.startedAt) / 60_000L).toInt() }
        val next = runCatching { PrayerCalculator.next(context) }.getOrNull()
        return CardContent(
            title = "اليوم",
            value = CardFormat.tasksLeft(open),
            sub = if (next != null) "الصلاة القادمة: ${next.name} ${CardFormat.clock(next.atMillis, zone)}" else "حدّد موقعك لمواقيت الصلاة",
            lines = listOf("التركيز اليوم: ${CardFormat.minutes(focus)}"),
            openSection = "today"
        )
    }
}

/** التقويم: the next three events with their times. */
internal class CalendarWidget : CardWidget() {
    override val code = 102
    override fun content(context: Context): CardContent {
        val zone = AppTimeZone.zone(context)
        val now = System.currentTimeMillis()
        val events = StudyDb.get(context).eventsBetween(now, now + 7 * 86_400_000L).sortedBy { it.startsAt }.take(3)
        val todayDate = today(context)
        val lines = events.map { e ->
            val d = java.time.Instant.ofEpochMilli(e.startsAt).atZone(zone).toLocalDate()
            val when_ = if (d == todayDate) "اليوم" else if (d == todayDate.plusDays(1)) "غدًا" else CardFormat.digits(d.dayOfMonth) + "/" + CardFormat.digits(d.monthValue)
            "$when_ ${CardFormat.clock(e.startsAt, zone)}  ${e.title}"
        }
        return CardContent(
            title = "التقويم",
            sub = if (events.isEmpty()) "لا أحداث في الأيام السبعة القادمة" else "",
            lines = lines,
            openSection = "calendar"
        )
    }
}

/** سجل الصلاة: today's five prayers as buttons; a tap cycles the status. Stays on the device. */
internal class PrayerLogWidget : CardWidget() {
    override val code = 103
    override fun content(context: Context): CardContent {
        val day = today(context)
        val log = StudyDb.get(context).prayerHistory(day, day)[day].orEmpty()
        val logged = log.size
        return CardContent(
            title = "سجل الصلاة",
            value = "${CardFormat.digits(logged)} من ${CardFormat.digits(5)}",
            sub = "اضغط على الصلاة لتغيير حالتها: ✓ في وقتها، ◐ متأخرة، ✗ فاتتني",
            actions = PrayerSlot.entries.map { slot ->
                CardAction("${slot.label} ${PrayerLogCycle.mark(log[slot]?.status)}", key = "cycle:${slot.key}")
            },
            openSection = "prayer_log"
        )
    }

    override fun onAction(context: Context, key: String) {
        val slot = PrayerSlot.fromKey(key.removePrefix("cycle:")) ?: return
        val db = StudyDb.get(context)
        val day = today(context)
        val current = db.prayerHistory(day, day)[day]?.get(slot)
        val next = PrayerLogCycle.next(current?.status)
        if (next == null) db.clearPrayerStatus(day, slot)
        else db.setPrayerStatus(day, slot, next, current?.inCongregation == true)
    }
}

/** عاداتي: up to five of today's habits as tap-to-tick buttons. */
internal class HabitsWidget : CardWidget() {
    override val code = 104
    override fun content(context: Context): CardContent {
        val db = StudyDb.get(context)
        val day = today(context).toString()
        val habits = db.habits().filter { !it.archived }
        val done = db.allHabitLogs().filter { it.day == day }.map { it.habitId }.toSet()
        return CardContent(
            title = "عاداتي",
            value = if (habits.isEmpty()) "" else "${CardFormat.digits(habits.count { it.id in done })} من ${CardFormat.digits(habits.size)}",
            sub = if (habits.isEmpty()) "أضف عادة من قسم حياتي" else if (habits.size > 5) "تظهر أول خمس عادات. افتح التطبيق لبقيتها." else "اضغط على العادة لتأشيرها",
            actions = habits.take(5).map { h -> CardAction((if (h.id in done) "✓ " else "") + h.name, key = "habit:${h.id}") },
            openSection = "life"
        )
    }

    override fun onAction(context: Context, key: String) {
        val id = key.removePrefix("habit:").toLongOrNull() ?: return
        val db = StudyDb.get(context)
        val day = today(context).toString()
        val isDone = db.allHabitLogs().any { it.habitId == id && it.day == day }
        db.setHabitDone(id, day, !isDone)
    }
}

/** أهدافي: progress of the first active goal. */
internal class GoalsWidget : CardWidget() {
    override val code = 105
    override fun content(context: Context): CardContent {
        val zone = AppTimeZone.zone(context)
        val goal = StudyDb.get(context).goals().firstOrNull { it.status == "active" }
            ?: return CardContent(title = "أهدافي", sub = "لا هدف نشطًا. أضف هدفًا من قسم أهدافي.", openSection = "goals")
        val due = goal.dueAt?.let { d ->
            val date = java.time.Instant.ofEpochMilli(d).atZone(zone).toLocalDate()
            val days = java.time.temporal.ChronoUnit.DAYS.between(today(context), date).toInt()
            when {
                days < 0 -> "انتهت المهلة"
                days == 0 -> "المهلة اليوم"
                days == 1 -> "تبقّى يوم واحد"
                days == 2 -> "تبقّى يومان"
                days <= 10 -> "تبقّت ${CardFormat.digits(days)} أيام"
                else -> "تبقّى ${CardFormat.digits(days)} يومًا"
            }
        }.orEmpty()
        return CardContent(
            title = "أهدافي",
            value = CardFormat.percent(goal.progress),
            sub = goal.title,
            lines = listOfNotNull("${CardFormat.digits(goal.current)} من ${CardFormat.digits(goal.target)} ${goal.unit}", due.ifBlank { null }),
            openSection = "goals"
        )
    }
}
