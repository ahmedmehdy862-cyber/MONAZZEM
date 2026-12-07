package com.focusstudy.poc

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

internal const val ACTION_EXERCISE_REMINDER = "com.focusstudy.poc.EXERCISE_REMINDER"

/**
 * تذكير التمارين اليومي — جديد في هذا الفرع.
 *
 * قبل هذا الفرع لم يكن للتمارين أي تذكير: خطط التمرين (4 خطط: جيم/بيتي ×
 * ذكر/أنثى، 3 أيام أسبوعيًا) موجودة في «حياتي» لكن لا شيء يذكّر بها. هذا
 * المجدول يذكّر في أيام الخطة فقط (السبت والاثنين والأربعاء في كل الخطط
 * الأربع)، في وقت قابل للضبط (افتراضي 18:00)، وينقلك النقر إلى «حياتي»
 * لتسجيل التمرين. إن سُجّل أي تمرين في اليوم فلا يُرسل التذكير أصلًا،
 * وإن تجاهله المستخدم تبدأ سلسلة المتابعة «الزنان» من المساعد.
 *
 * المحتوى لا يسمّي تركيز اليوم (صدر/رجلين…) عمدًا: مكان التمرين
 * (جيم/بيتي) اختيار لحظي في شاشة الصحة غير محفوظ، فتسمية تركيز مكان
 * واحد ستكون خاطئة لنصف المستخدمين. التذكير يسمّي اليوم والخطة فقط —
 * صحيح دائمًا — حتى يُحفظ المكان (تحسين موثّق في docs/assistant-learning.md).
 *
 * يمر عبر بوابة السياسة المشتركة ([NotificationDelivery]) مثل الورد،
 * ويُجدول عبر مسار الصيانة الموحد ([NotificationMaintenance.rescheduleAll]).
 */
internal data class ExerciseReminderSettings(
    val enabled: Boolean = true,
    val hour: Int = 18,
    val minute: Int = 0,
    /** أيام التذكير (0.35.2: يختارها المستخدم). الافتراضي أيام الخطة: السبت والاثنين والأربعاء. */
    val days: Set<DayOfWeek> = ExerciseReminderScheduler.PLAN_DAYS
)

internal object ExerciseReminderPrefs {
    private const val FILE = "exercise_reminder_preferences"
    private const val ENABLED = "enabled"
    private const val HOUR = "hour"
    private const val MINUTE = "minute"
    private const val DAYS = "days"

    fun load(context: Context): ExerciseReminderSettings {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return ExerciseReminderSettings(
            enabled = prefs.getBoolean(ENABLED, true),
            hour = prefs.getInt(HOUR, 18).coerceIn(0, 23),
            minute = prefs.getInt(MINUTE, 0).coerceIn(0, 59),
            days = parseDays(prefs.getString(DAYS, null))
        )
    }

    private const val PLACE = "place"

    /** مكان التمرين المحفوظ (جيم/منزل): يُختار مرة ويبقى، فيسمّي التذكير تركيز اليوم الصحيح. */
    fun loadPlace(context: Context): WorkoutPlace =
        WorkoutPlace.from(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(PLACE, null))

    fun savePlace(context: Context, place: WorkoutPlace) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(PLACE, place.key).apply()
    }

    fun save(context: Context, settings: ExerciseReminderSettings) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean(ENABLED, settings.enabled)
            .putInt(HOUR, settings.hour.coerceIn(0, 23))
            .putInt(MINUTE, settings.minute.coerceIn(0, 59))
            .putString(DAYS, settings.days.joinToString(",") { it.value.toString() })
            .apply()
    }

    /** "1,3,6" إلى أيام الأسبوع؛ غير المضبوط أو الفارغ أو التالف يعود لأيام الخطة. */
    fun parseDays(raw: String?): Set<DayOfWeek> {
        val parsed = raw.orEmpty().split(",").mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }.map { DayOfWeek.of(it) }.toSet()
        return if (parsed.isEmpty()) ExerciseReminderScheduler.PLAN_DAYS else parsed
    }
}

internal object ExerciseReminderScheduler {
    const val EXTRA_OPEN_LIFE = "com.focusstudy.poc.OPEN_LIFE"

    private const val REQUEST = 6711
    private const val DEFERRED_REQUEST = 6712
    private const val NOTIFICATION = 6713

    /** أيام خطة التمرين في كل الخطط الأربع: السبت والاثنين والأربعاء. */
    val PLAN_DAYS: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)

    fun isPlanDay(day: DayOfWeek, days: Set<DayOfWeek> = PLAN_DAYS): Boolean = day in days

    /** أقرب وقوع قادم لوقت (ساعة، دقيقة) في أحد [days] (الافتراضي أيام الخطة)، من الآن. */
    fun nextPlanOccurrence(
        hour: Int,
        minute: Int,
        now: Long,
        zone: ZoneId,
        days: Set<DayOfWeek> = PLAN_DAYS
    ): Long {
        var cursor = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
            .withHour(hour.coerceIn(0, 23))
            .withMinute(minute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)
        repeat(8) {
            if (cursor.dayOfWeek in days &&
                cursor.atZone(zone).toInstant().toEpochMilli() > now
            ) {
                return cursor.atZone(zone).toInstant().toEpochMilli()
            }
            cursor = cursor.plusDays(1)
        }
        return cursor.atZone(zone).toInstant().toEpochMilli()
    }

    fun schedule(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val settings = ExerciseReminderPrefs.load(app)
        val pending = PendingIntent.getBroadcast(
            app, REQUEST,
            Intent(app, ExerciseReminderReceiver::class.java).setAction(ACTION_EXERCISE_REMINDER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (!settings.enabled) {
            manager.cancel(pending)
            return
        }
        val now = System.currentTimeMillis()
        // 0.35.2: الوقت الذي يختاره المستخدم يُحترم كما هو. كان يُزاح بعد وقت صلاة
        // قريب فلا يصل التذكير في موعده؛ بوابة السياسة ما زالت تؤجّل وقت الصلاة نفسه.
        val at = nextPlanOccurrence(settings.hour, settings.minute, now, AppTimeZone.zone(app), settings.days)
        NotificationMaintenance.schedule(app, manager, at, pending, kind = "exercise")
    }

    private const val TEST_REQUEST = 6714
    const val EXTRA_TEST = "com.focusstudy.poc.EXERCISE_TEST"

    /**
     * اختبار المنبّه الحقيقي: ينبّه بعد [delayMs] عبر نفس مسار المنبّه (AlarmManager)
     * لا عبر زر إرسال فوري، فيكشف قتل الخلفية أو منع المنبّهات على الجهاز.
     * يتخطى بوابة السياسة عمدًا فهو يختبر وصول المنبّه لا قرار الإرسال.
     */
    fun scheduleAlarmTest(context: Context, delayMs: Long = 60_000L): Long {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val at = System.currentTimeMillis() + delayMs
        val pending = PendingIntent.getBroadcast(
            app, TEST_REQUEST,
            Intent(app, ExerciseReminderReceiver::class.java)
                .setAction(ACTION_EXERCISE_REMINDER)
                .putExtra(EXTRA_TEST, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        NotificationMaintenance.schedule(app, manager, at, pending, kind = "exercise")
        runCatching { StudyDb.get(app).logNotification("exercise", null, at, null, "alarm_test_scheduled") }
        return at
    }

    /** آخر ما سجّله مسار التذكير (سبب التأجيل أو التخطي أو الإرسال) للشرح في الإعدادات. */
    fun lastResult(context: Context): ExerciseReminderLogRow? =
        runCatching { StudyDb.get(context.applicationContext).lastNotificationLog("exercise", skipScheduled = true) }
            .getOrNull()

    fun notifyTest(context: Context) {
        notify(context, test = true)
    }

    fun notify(context: Context, test: Boolean = false, today: LocalDate? = null) {
        val app = context.applicationContext
        if (!AppNotifications.canPost(app)) return
        val now = System.currentTimeMillis()
        val zone = AppTimeZone.zone(app)
        val today = today ?: LocalDate.now(zone)
        val todayKey = today.toString()
        val db = StudyDb.get(app)
        if (!test) {
            runCatching { db.logNotification("exercise", null, now, null, "alarm_received") }
            if (!isPlanDay(today.dayOfWeek, ExerciseReminderPrefs.load(app).days)) {
                schedule(app)
                return
            }
            if (runCatching { db.exerciseLogsSince(todayKey) }.getOrDefault(emptyList()).isNotEmpty()) {
                // تمرين اليوم مسجَّل أصلًا: لا تذكير. السلسلة اليومية تستمر.
                runCatching { db.logNotification("exercise", null, now, null, "skipped_logged") }
                schedule(app)
                return
            }
            val week = weekSummary(app, today)
            if (week != null && week.nextIndex == null) {
                // اكتملت تمارين الأسبوع كلها: لا داعي للتذكير.
                runCatching { db.logNotification("exercise", null, now, null, "skipped_week_complete") }
                schedule(app)
                return
            }
        }
        if (test) {
            post(app, today, test = true)
            return
        }
        when (val decision = NotificationDelivery.decide(app, ExerciseReminderPrefs.load(app).enabled, now)) {
            ReminderDecision.Send -> {
                post(app, today, test = false)
                NotificationDelivery.logSent(app, "exercise", now, now)
                AssistantFollowUpScheduler.scheduleAfterPost(
                    app, FollowUpKind.EXERCISE, slot = "daily", day = todayKey,
                    detail = detailFor(app, today)
                )
                schedule(app)
            }
            is ReminderDecision.Defer -> {
                NotificationDelivery.logNotSent(app, "exercise", now, decision, now)
                scheduleDeferred(app, decision.until)
            }
            is ReminderDecision.Drop -> {
                NotificationDelivery.logNotSent(app, "exercise", now, decision, now)
                schedule(app)
            }
        }
    }

    private fun scheduleDeferred(context: Context, atMillis: Long) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        NotificationMaintenance.schedule(
            context, manager, atMillis,
            PendingIntent.getBroadcast(
                context, DEFERRED_REQUEST,
                Intent(context, ExerciseReminderReceiver::class.java).setAction(ACTION_EXERCISE_REMINDER),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ),
            kind = "exercise"
        )
    }

    /** ملخص أسبوع الخطة المحفوظة (المكان من التفضيلات، والجنس من ملف اللياقة)، أو null إن تعذّرت القراءة. */
    private fun weekSummary(context: Context, today: LocalDate): WorkoutWeek.Summary? = runCatching {
        val db = StudyDb.get(context)
        val plan = workoutPlan(ExerciseReminderPrefs.loadPlace(context), db.fitnessProfile().gender)
        WorkoutWeek.summarize(plan, db.exerciseLogsSince(WorkoutWeek.weekStart(today).toString()), today)
    }.getOrNull()

    /** يسمّي تركيز اليوم المقترح وتقدم الأسبوع، وإلا يعود للنص العام. */
    fun detailFor(context: Context, today: LocalDate): String {
        val summary = weekSummary(context, today)
        val next = summary?.next ?: return exerciseDetail(today)
        return exerciseDetail(today, next.day.focus, summary.doneTotal, summary.total)
    }

    /** نص التذكير: اليوم وترتيبه في الخطة، ومع [focus] يسمّي تركيز اليوم المقترح وتقدم الأسبوع. */
    fun exerciseDetail(today: LocalDate, focus: String? = null, done: Int = 0, total: Int = 0): String {
        val dayLabel = when (today.dayOfWeek) {
            DayOfWeek.SATURDAY -> "السبت"
            DayOfWeek.MONDAY -> "الاثنين"
            DayOfWeek.WEDNESDAY -> "الأربعاء"
            DayOfWeek.SUNDAY -> "الأحد"
            DayOfWeek.TUESDAY -> "الثلاثاء"
            DayOfWeek.THURSDAY -> "الخميس"
            DayOfWeek.FRIDAY -> "الجمعة"
        }
        if (focus != null) {
            return "النهاردة $dayLabel — تمرينك المقترح: $focus. أنجزت $done من $total تمرينًا هذا الأسبوع. افتح «حياتي» وسجّله."
        }
        if (today.dayOfWeek !in PLAN_DAYS) {
            return "النهاردة $dayLabel — وقت تمرينك. افتح «حياتي» وشوف تمرين النهاردة وسجّله."
        }
        return "النهاردة $dayLabel — يوم تمرينك (3 أيام في الأسبوع: السبت والاثنين والأربعاء). افتح «حياتي» وشوف تمرين النهاردة وسجّله."
    }

    private fun post(context: Context, today: LocalDate, test: Boolean) {
        val openLife = PendingIntent.getActivity(
            context, NOTIFICATION,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_LIFE, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (test) "هكذا يظهر تذكير التمارين" else "وقت التمرين 💪"
        val body = detailFor(context, today)
        val notification = AppNotifications.builder(
            context = context,
            channel = AppNotifications.DAILY,
            title = title,
            message = if (test) "$body (تجربة)" else body,
            contentIntent = openLife
        ).build()
        AppNotifications.manager(context).notify(NOTIFICATION, notification)
    }
}

class ExerciseReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_EXERCISE_REMINDER) return
        ExerciseReminderScheduler.notify(context, test = intent.getBooleanExtra(ExerciseReminderScheduler.EXTRA_TEST, false))
    }
}

/** صف من سجل الإشعارات: وقت ورمز النتيجة. */
internal data class ExerciseReminderLogRow(val atMillis: Long, val action: String)
