package com.focusstudy.poc.desktop

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Tiny key-value view so the smart-message logic is testable without a database. */
interface MetaStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

/** The repository-backed store used by the app. */
class RepoMetaStore(private val repo: DesktopRepository) : MetaStore {
    override fun get(key: String): String? = repo.syncMeta(key)
    override fun put(key: String, value: String) {
        repo.putSyncMeta(key, value)
    }
}

/**
 * رسائل الصباح والمساء الذكية على ويندوز — نفس قواعد أندرويد بالضبط (SmartDay):
 * رسالة واحدة لكل فترة، ومتابعة واحدة كحد أقصى ما دام الشغل مفتوحًا، وساعة الإرسال
 * تتعلم من ساعات فتح التطبيق عبر MessageLearning وتُثبَّت على اختيار المستخدم.
 * تُرسل عبر صينية النظام؛ التطبيق لا يُفتح إلا من نافذته.
 */
object SmartMessages {
    const val DEFAULT_MORNING_HOUR = 8
    const val DEFAULT_EVENING_HOUR = 20
    const val KEY_ENABLED_MORNING = "smart_morning_enabled"
    const val KEY_ENABLED_EVENING = "smart_evening_enabled"
    private const val KEY_HOURS = "smart_open_hours"
    private const val KEY_BASE_MORNING = "smart_base_morning"
    private const val KEY_BASE_EVENING = "smart_base_evening"
    private const val KEY_LEARNED_MORNING = "smart_learned_morning"
    private const val KEY_LEARNED_EVENING = "smart_learned_evening"
    private const val KEY_FIRED_MORNING = "smart_fired_morning"
    private const val KEY_FIRED_EVENING = "smart_fired_evening"
    private const val KEY_FOLLOW_AT = "smart_follow_at"
    private const val KEY_FOLLOW_MORNING = "smart_follow_morning"
    private const val MAX_RECORDED = 60

    /** A missed message stays missed: firing hours late at night would read as a bug, not a nudge. */
    private const val FIRE_WINDOW_MILLIS = 3 * 3_600_000L

    fun enabled(store: MetaStore, morning: Boolean): Boolean =
        store.get(if (morning) KEY_ENABLED_MORNING else KEY_ENABLED_EVENING) != "0"

    fun setEnabled(store: MetaStore, morning: Boolean, on: Boolean) =
        store.put(if (morning) KEY_ENABLED_MORNING else KEY_ENABLED_EVENING, if (on) "1" else "0")

    /** Records one app open; a repeat of the last recorded hour is ignored, so it is safe to call often. */
    fun recordOpen(store: MetaStore, hour: Int) {
        val recorded = hours(store)
        if (recorded.lastOrNull() == hour) return
        store.put(KEY_HOURS, (recorded + hour).takeLast(MAX_RECORDED).joinToString(","))
    }

    fun hours(store: MetaStore): List<Int> =
        (store.get(KEY_HOURS) ?: "").split(',').mapNotNull { it.toIntOrNull() }

    /** The learned hour without moving it: anchors to the user's pick when it changed. */
    fun peekHour(store: MetaStore, configured: Int, morning: Boolean): Int {
        val baseKey = if (morning) KEY_BASE_MORNING else KEY_BASE_EVENING
        val learnedKey = if (morning) KEY_LEARNED_MORNING else KEY_LEARNED_EVENING
        if (store.get(baseKey)?.toIntOrNull() != configured) {
            store.put(baseKey, configured.toString())
            store.put(learnedKey, configured.toString())
            return configured
        }
        return store.get(learnedKey)?.toIntOrNull() ?: configured
    }

    /** One learning step, taken when a message actually fires so the hour moves at most once a day. */
    private fun stepHour(store: MetaStore, morning: Boolean, hours: List<Int>) {
        val learnedKey = if (morning) KEY_LEARNED_MORNING else KEY_LEARNED_EVENING
        val learned = store.get(learnedKey)?.toIntOrNull() ?: return
        val next = MessageLearning.suggestHour(hours, learned, morning)
        if (next != learned) store.put(learnedKey, next.toString())
    }

    /** نفس حساب أندرويد حرفيًا: منجز أمس واليوم، مستحق اليوم، فائت، مفتوح، وسلسلة الأيام. */
    fun signalsFromTasks(
        tasks: List<DesktopTask>,
        today: LocalDate,
        zone: ZoneId,
        courses: List<DesktopCourse> = emptyList(),
    ): DaySignals {
        fun doneOn(day: LocalDate) = tasks.count { t ->
            t.completedAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == day } == true
        }
        val open = tasks.count { !it.isDone && it.status != "done" && it.status != "cancelled" }
        val dueToday = tasks.count { t ->
            !t.isDone && t.status != "done" && t.status != "cancelled" &&
                t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() == today } == true
        }
        val overdue = tasks.count { t ->
            !t.isDone && t.status != "done" && t.status != "cancelled" &&
                t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().isBefore(today) } == true
        }
        var streak = 0
        var day = today.minusDays(1)
        while (streak < 100 && doneOn(day) > 0) { streak++; day = day.minusDays(1) }
        if (doneOn(today) > 0) streak++
        val nearest = courses
            .filter { it.status != "done" && it.lessonsDone < it.lessonsTotal && it.dueAt != null }
            .minByOrNull { it.dueAt!! }
        val courseDueDays = nearest?.dueAt?.let {
            java.time.temporal.ChronoUnit.DAYS.between(
                today,
                Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
            ).toInt()
        }
        return DaySignals(
            doneOn(today.minusDays(1)), doneOn(today), dueToday, overdue, open, streak,
            courseTitle = nearest?.title,
            courseLessonsLeft = nearest?.let { (it.lessonsTotal - it.lessonsDone).coerceAtLeast(0) } ?: 0,
            courseDueDays = courseDueDays
        )
    }

    /**
     * الفحص الدوري (كل نصف دقيقة من Main): يسجّل ساعة الاستخدام، يرسل رسالة الفترة في
     * ساعتها المتعلَّمة مرة واحدة في اليوم، ثم المتابعة المعلّقة عند حلول موعدها.
     */
    fun tick(
        store: MetaStore,
        tasks: List<DesktopTask>,
        send: (title: String, body: String) -> Unit,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        courses: List<DesktopCourse> = emptyList(),
    ) {
        recordOpen(store, Instant.ofEpochMilli(nowMillis).atZone(zone).hour)
        // The date comes from the passed instant, never the wall clock: tests pin a
        // fixed day, and a midnight-straddling tick must stay inside its own day.
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val dayKey = today.toString()

        // A pending follow-up fires once, and only while it still helps.
        store.get(KEY_FOLLOW_AT)?.toLongOrNull()?.let { at ->
            if (nowMillis >= at) {
                val morning = store.get(KEY_FOLLOW_MORNING) == "1"
                store.put(KEY_FOLLOW_AT, "")
                val s = signalsFromTasks(tasks, today, zone, courses)
                if (SmartDay.followUpDelayMinutes(morning, s) != null) {
                    send(if (morning) "خطوة صغيرة" else "قبل النوم", SmartDay.followUpBody(morning, s))
                }
            }
        }

        for (morning in listOf(true, false)) {
            if (!enabled(store, morning)) continue
            val firedKey = if (morning) KEY_FIRED_MORNING else KEY_FIRED_EVENING
            if (store.get(firedKey) == dayKey) continue
            val target = peekHour(
                store,
                if (morning) DEFAULT_MORNING_HOUR else DEFAULT_EVENING_HOUR,
                morning
            )
            val at = today.atTime(target, 0).atZone(zone).toInstant().toEpochMilli()
            if (nowMillis < at || nowMillis >= at + FIRE_WINDOW_MILLIS) continue
            val s = signalsFromTasks(tasks, today, zone, courses)
            send(
                if (morning) "صباح الخير ☀️" else "مساء التقدم 🌙",
                SmartDay.body(morning, s, "", today.dayOfYear)
            )
            store.put(firedKey, dayKey)
            stepHour(store, morning, hours(store))
            SmartDay.followUpDelayMinutes(morning, s)?.let { delay ->
                store.put(KEY_FOLLOW_AT, (nowMillis + delay * 60_000L).toString())
                store.put(KEY_FOLLOW_MORNING, if (morning) "1" else "0")
            }
        }
    }
}
