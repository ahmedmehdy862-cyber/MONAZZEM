package com.focusstudy.poc

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private fun todayDate(context: Context): LocalDate = LocalDate.now(AppTimeZone.zone(context))

/** موادي: countdown to the nearest upcoming exam. */
internal class ExamsWidget : CardWidget() {
    override val code = 106
    override fun content(context: Context): CardContent {
        val now = System.currentTimeMillis()
        val next = StudyDb.get(context).allExamsForSync().filter { it.at >= now }.minByOrNull { it.at }
            ?: return CardContent(title = "موادي", sub = "لا امتحان قادمًا", openSection = "subjects")
        val days = ChronoUnit.DAYS.between(todayDate(context), Instant.ofEpochMilli(next.at).atZone(AppTimeZone.zone(context)).toLocalDate()).toInt()
        val left = when {
            days <= 0 -> "اليوم"
            days == 1 -> "غدًا"
            days == 2 -> "بعد يومين"
            days <= 10 -> "بعد ${CardFormat.digits(days)} أيام"
            else -> "بعد ${CardFormat.digits(days)} يومًا"
        }
        return CardContent(title = "موادي", value = left, sub = next.title, openSection = "subjects")
    }
}

/** المزاج والماء: one button adds a cup, one cycles today's mood. Counts only, nothing else shown. */
internal class MoodWaterWidget : CardWidget() {
    override val code = 107
    private val faces = listOf("😞", "😕", "😐", "🙂", "😄")
    override fun content(context: Context): CardContent {
        val db = StudyDb.get(context)
        val day = todayDate(context).toString()
        val cups = db.healthLog(day)?.waterCups ?: 0
        val mood = db.moodLogsSince(day).firstOrNull { it.day == day }?.mood
        return CardContent(
            title = "الماء والمزاج",
            sub = if (cups == 0) "لا أكواب اليوم" else "أكواب اليوم: ${CardFormat.digits(cups)}",
            actions = listOf(
                CardAction("+ كوب", key = "water"),
                CardAction("المزاج ${mood?.let { faces.getOrNull(it - 1) } ?: "–"}", key = "mood")
            ),
            openSection = "life",
            compact = true
        )
    }

    override fun onAction(context: Context, key: String) {
        val db = StudyDb.get(context)
        val day = todayDate(context).toString()
        when (key) {
            "water" -> {
                val log = db.healthLog(day) ?: HealthLog(day = day)
                db.saveHealthLog(log.copy(waterCups = log.waterCups + 1))
            }
            "mood" -> {
                val current = db.moodLogsSince(day).firstOrNull { it.day == day }?.mood ?: 0
                db.logMood(day, if (current >= 5) 1 else current + 1)
            }
        }
    }
}

/** المصحف: where today's wird continues. */
internal class MushafWidget : CardWidget() {
    override val code = 108
    override fun content(context: Context): CardContent {
        val db = StudyDb.get(context)
        val total = runCatching { db.wirdTotalPages() }.getOrDefault(0)
        val settings = runCatching { WirdPlan.effective(context, db.wirdSettings(), total) }.getOrDefault(WirdSettings())
        val range = wirdRange(settings, total)
        return CardContent(
            title = "المصحف",
            value = if (range.completed) "ختمة كاملة" else "الصفحة ${CardFormat.digits(range.firstPage)}",
            sub = if (range.completed) "ما شاء الله، أكملت المصحف" else "سورة ${settings.surah}",
            openSection = "quran"
        )
    }
}

/** كورساتي: the first active course with its progress. */
internal class CoursesWidget : CardWidget() {
    override val code = 109
    override fun content(context: Context): CardContent {
        val course = StudyDb.get(context).courses().firstOrNull { it.status != "done" }
            ?: return CardContent(title = "كورساتي", sub = "لا كورس نشطًا", openSection = "courses")
        return CardContent(
            title = "كورساتي",
            value = CardFormat.percent(course.progress),
            sub = course.title,
            lines = listOf("أنجزت ${CardFormat.digits(course.lessonsDone)} من ${CardFormat.digits(course.lessonsTotal)} دروس"),
            openSection = "courses"
        )
    }
}

/** مهاراتي: the most recently practiced skill, with its level and practice minutes. */
internal class SkillsWidget : CardWidget() {
    override val code = 110
    override fun content(context: Context): CardContent {
        val skill = StudyDb.get(context).skills().maxByOrNull { it.lastPracticedAt }
            ?: return CardContent(title = "مهاراتي", sub = "أضف مهارة لتتابع تقدمها", openSection = "skills")
        return CardContent(
            title = "مهاراتي",
            value = "المستوى ${CardFormat.digits(skill.level)}",
            sub = skill.name,
            lines = listOf(if (skill.minutes == 0) "لم تتدرب بعد" else "التدريب: ${CardFormat.minutes(skill.minutes)}"),
            openSection = "skills"
        )
    }
}

/** نوتة: a button that opens the notes screen. No note text is ever shown on the home screen. */
internal class NotesWidget : CardWidget() {
    override val code = 111
    override fun content(context: Context): CardContent = CardContent(
        title = "نوتة",
        sub = "ملاحظاتك محفوظة على جهازك",
        actions = listOf(CardAction("+ ملاحظة", section = "notes")),
        openSection = "notes"
    )
}

/** إحصاءاتي: focus minutes for the last 7 days as a small text bar chart. */
internal class StatsWidget : CardWidget() {
    override val code = 112
    override fun content(context: Context): CardContent {
        val zone = AppTimeZone.zone(context)
        val db = StudyDb.get(context)
        val today = todayDate(context)
        val perDay = (6 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            db.finishedSessionsBetween(start, start + 86_400_000L).sumOf { ((it.endsAt - it.startedAt) / 60_000L).toInt() }
        }
        val max = (perDay.maxOrNull() ?: 0).coerceAtLeast(1)
        val bars = perDay.joinToString("") { m -> "▁▂▃▄▅▆▇█"[((m.toFloat() / max) * 7).toInt().coerceIn(0, 7)].toString() }
        val total = perDay.sum()
        return CardContent(
            title = "إحصاءاتي",
            value = CardFormat.minutes(total),
            sub = "التركيز في آخر سبعة أيام",
            lines = listOf(if (total == 0) "" else bars),
            openSection = "analytics"
        )
    }
}

/** تركيز: a button that opens the task list to start a focus session. */
internal class FocusWidget : CardWidget() {
    override val code = 113
    override fun content(context: Context): CardContent {
        val zone = AppTimeZone.zone(context)
        val start = todayDate(context).atStartOfDay(zone).toInstant().toEpochMilli()
        val mins = StudyDb.get(context).finishedSessionsBetween(start, start + 86_400_000L).sumOf { ((it.endsAt - it.startedAt) / 60_000L).toInt() }
        return CardContent(
            title = "تركيز",
            sub = if (mins == 0) "لا تركيز بعد اليوم" else "اليوم: ${CardFormat.minutes(mins)}",
            actions = listOf(CardAction("ابدأ جلسة", section = "tasks")),
            openSection = "tasks"
        )
    }
}

/** مساعدي: a button that opens the assistant. */
internal class AssistantWidget : CardWidget() {
    override val code = 114
    override fun content(context: Context): CardContent = CardContent(
        title = "مساعدي",
        sub = "اسأل أو اطلب",
        actions = listOf(CardAction("اسأل", section = "assistant")),
        openSection = "assistant",
        compact = true
    )
}

/** استماع للقرآن: opens the audio screen. The app does not store a last-played surah yet. */
internal class QuranListenWidget : CardWidget() {
    override val code = 115
    override fun content(context: Context): CardContent = CardContent(
        title = "استماع للقرآن",
        sub = "اختر القارئ والسورة",
        actions = listOf(CardAction("استماع", section = "quran_audio")),
        openSection = "quran_audio",
        compact = true
    )
}

/** الخطة: today's planned study blocks (the same planner the app uses), up to four lines. */
internal class PlanWidget : CardWidget() {
    override val code = 116
    override fun content(context: Context): CardContent {
        val today = todayDate(context)
        val goal = FocusPreferences.load(context).dailyGoalMinutes
        val blocks = StudyPlanner.createWeek(StudyDb.get(context).tasks(), today, goal).filter { it.date == today }
        return CardContent(
            title = "الخطة",
            value = if (blocks.isEmpty()) "" else "${CardFormat.digits(blocks.size)} ${if (blocks.size in 3..10) "كتل" else "كتلة"} اليوم",
            sub = if (blocks.isEmpty()) "لا كتل مخططة اليوم" else "",
            lines = blocks.take(4).map { "${it.task.title}، ${CardFormat.minutes(it.minutes)}" },
            openSection = "planner"
        )
    }
}
