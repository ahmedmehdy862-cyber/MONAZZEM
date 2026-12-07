package com.focusstudy.poc

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/**
 * تذكير بما بدأته ولم تُنهِه (طلب أحمد): بدأت أذكار الصباح أو المساء ولم تكملها، فيذكّرك منظم
 * بعد فترة تختارها (١٠ أو ٣٠ أو ٦٠ دقيقة، الافتراضي ٣٠) بصوت الشخصية، حتى ٣ مرات، ثم يتوقف.
 * يتوقف عند إتمام الأذكار أو انتهاء اليوم أو إطفاء الميزة. كله محلي، ويمر عبر بوابة الإشعارات
 * المشتركة (ساعات الهدوء، جلسة التركيز، الميزانية اليومية).
 */
internal object UnfinishedNudgePolicy {
    val INTERVALS = listOf(10, 30, 60)
    const val DEFAULT_INTERVAL = 30
    const val MAX_NUDGES = 3

    fun intervalOrDefault(minutes: Int): Int = if (minutes in INTERVALS) minutes else DEFAULT_INTERVAL

    /** هل نرسل تذكيرًا الآن؟ [remaining] مجموع العدّات المتبقية للفترة، [sameDay] لم ينتهِ يوم البدء. */
    fun shouldNudge(enabled: Boolean, attempts: Int, remaining: Int, sameDay: Boolean): Boolean =
        enabled && sameDay && remaining > 0 && attempts < MAX_NUDGES

    /** هل نجدول تذكيرًا آخر بعد هذا؟ */
    fun hasMore(attemptsAfter: Int): Boolean = attemptsAfter < MAX_NUDGES

    const val TITLE = "كمّل أذكارك"

    fun body(morning: Boolean, attempt: Int): String {
        val name = if (morning) "أذكار الصباح" else "أذكار المساء"
        return when (attempt.coerceAtLeast(1)) {
            1 -> "كمّل $name يا بطل، فاضل شوية"
            2 -> "$name لسه ما خلصتش يا بطل، كمّل"
            else -> "آخر تذكير يا بطل: كمّل $name وارتاح"
        }
    }
}

internal object UnfinishedNudgePrefs {
    private const val FILE = "unfinished_nudge"
    private const val KEY_ON = "enabled"
    private const val KEY_INTERVAL = "interval_min"

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun enabled(c: Context): Boolean = p(c).getBoolean(KEY_ON, true)
    fun interval(c: Context): Int =
        UnfinishedNudgePolicy.intervalOrDefault(p(c).getInt(KEY_INTERVAL, UnfinishedNudgePolicy.DEFAULT_INTERVAL))

    fun setEnabled(c: Context, on: Boolean) {
        p(c).edit().putBoolean(KEY_ON, on).apply()
        if (!on) UnfinishedNudgeScheduler.cancelAll(c)
    }

    fun setInterval(c: Context, minutes: Int) {
        p(c).edit().putInt(KEY_INTERVAL, UnfinishedNudgePolicy.intervalOrDefault(minutes)).apply()
    }

    // حالة كل فترة: يوم البدء وعدد التذكيرات المرسلة وموعد التالي.
    fun day(c: Context, slot: String): String? = p(c).getString("day_$slot", null)
    fun attempts(c: Context, slot: String): Int = p(c).getInt("att_$slot", 0)
    fun nextAt(c: Context, slot: String): Long = p(c).getLong("next_$slot", 0L)
    fun setState(c: Context, slot: String, day: String, attempts: Int, nextAt: Long) {
        p(c).edit().putString("day_$slot", day).putInt("att_$slot", attempts).putLong("next_$slot", nextAt).apply()
    }

    fun clear(c: Context, slot: String) {
        p(c).edit().remove("day_$slot").remove("att_$slot").remove("next_$slot").apply()
    }
}

internal object UnfinishedNudgeScheduler {
    const val ACTION_FIRE = "com.focusstudy.poc.UNFINISHED_NUDGE_FIRE"
    const val EXTRA_SLOT = "slot"
    const val SLOT_MORNING = "adhkar_morning"
    const val SLOT_EVENING = "adhkar_evening"
    private val SLOTS = listOf(SLOT_MORNING, SLOT_EVENING)
    private fun code(slot: String) = if (slot == SLOT_MORNING) 7311 else 7312
    private fun notifId(slot: String) = code(slot) + 100

    // نفس مفتاح اليوم الذي تستعمله شاشة الأذكار (توقيت الجهاز)، فيتطابق التاريخ المحفوظ.
    private fun today(): String = LocalDate.now().toString()

    private fun pending(c: Context, slot: String): PendingIntent = PendingIntent.getBroadcast(
        c, code(slot),
        Intent(c, UnfinishedNudgeReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_SLOT, slot),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun alarm(c: Context, slot: String, at: Long) {
        val manager = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        NotificationMaintenance.schedule(c, manager, at, pending(c, slot), kind = "unfinished")
    }

    /** تُستدعى كلما تغيّر تقدم الأذكار: بدأت ولم تكتمل (تبدأ أو تعيد ضبط المؤقت)، أو اكتملت (تلغي). */
    fun onProgress(context: Context, morning: Boolean, started: Boolean, remaining: Int, now: Long = System.currentTimeMillis()) {
        val c = context.applicationContext
        val slot = if (morning) SLOT_MORNING else SLOT_EVENING
        if (remaining <= 0 || !started || !UnfinishedNudgePrefs.enabled(c)) { cancel(c, slot); return }
        val day = today()
        val attempts = if (UnfinishedNudgePrefs.day(c, slot) == day) UnfinishedNudgePrefs.attempts(c, slot) else 0
        if (!UnfinishedNudgePolicy.hasMore(attempts)) return
        val at = now + UnfinishedNudgePrefs.interval(c) * 60_000L
        UnfinishedNudgePrefs.setState(c, slot, day, attempts, at)
        alarm(c, slot, at)
    }

    fun cancel(context: Context, slot: String) {
        val c = context.applicationContext
        runCatching { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, slot)) }
        UnfinishedNudgePrefs.clear(c, slot)
    }

    fun cancelAll(context: Context) { SLOTS.forEach { cancel(context, it) } }

    /** بعد إعادة الإقلاع: أعد جدولة ما كان نشطًا ليوم اليوم. */
    fun rescheduleActive(context: Context) {
        val c = context.applicationContext
        SLOTS.forEach { slot ->
            val day = UnfinishedNudgePrefs.day(c, slot) ?: return@forEach
            if (day != today() || !UnfinishedNudgePrefs.enabled(c)) { cancel(c, slot); return@forEach }
            alarm(c, slot, maxOf(UnfinishedNudgePrefs.nextAt(c, slot), System.currentTimeMillis() + 60_000L))
        }
    }

    private fun remainingFor(c: Context, morning: Boolean): Int {
        val size = runCatching { QuranData.loadAdhkar(c)?.items?.size ?: 0 }.getOrDefault(0)
        val saved = AdhkarProgressStore(c).load(today(), size) ?: return 0
        return (if (morning) saved.morning else saved.evening).sum()
    }

    fun fire(context: Context, slot: String) {
        val c = context.applicationContext
        if (slot !in SLOTS) return
        val morning = slot == SLOT_MORNING
        val sameDay = UnfinishedNudgePrefs.day(c, slot) == today()
        val attempts = UnfinishedNudgePrefs.attempts(c, slot)
        val remaining = if (sameDay) remainingFor(c, morning) else 0
        if (!UnfinishedNudgePolicy.shouldNudge(UnfinishedNudgePrefs.enabled(c), attempts, remaining, sameDay)) {
            cancel(c, slot)
            return
        }
        if (!AppNotifications.canPost(c)) return
        val now = System.currentTimeMillis()
        when (val decision = NotificationDelivery.decide(c, true, now)) {
            ReminderDecision.Send -> {
                post(c, slot, morning, attempts + 1)
                NotificationDelivery.logSent(c, "unfinished", now, now)
                val after = attempts + 1
                if (UnfinishedNudgePolicy.hasMore(after)) {
                    val at = now + UnfinishedNudgePrefs.interval(c) * 60_000L
                    UnfinishedNudgePrefs.setState(c, slot, today(), after, at)
                    alarm(c, slot, at)
                } else {
                    UnfinishedNudgePrefs.setState(c, slot, today(), after, 0L)
                }
            }
            is ReminderDecision.Defer -> {
                NotificationDelivery.logNotSent(c, "unfinished", now, decision, now)
                UnfinishedNudgePrefs.setState(c, slot, today(), attempts, decision.until)
                alarm(c, slot, decision.until)
            }
            is ReminderDecision.Drop -> {
                NotificationDelivery.logNotSent(c, "unfinished", now, decision, now)
                cancel(c, slot)
            }
        }
    }

    private fun post(c: Context, slot: String, morning: Boolean, attempt: Int) {
        val contentIntent = PendingIntent.getActivity(
            c, notifId(slot),
            Intent(c, MainActivity::class.java).apply {
                putExtra(AdhkarWidget.EXTRA_OPEN_ADHKAR, true)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = AppNotifications.builder(
            context = c,
            channel = AppNotifications.DAILY,
            title = UnfinishedNudgePolicy.TITLE,
            message = UnfinishedNudgePolicy.body(morning, attempt),
            contentIntent = contentIntent
        )
        AppNotifications.manager(c).notify(notifId(slot), builder.build())
    }
}

class UnfinishedNudgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != UnfinishedNudgeScheduler.ACTION_FIRE) return
        UnfinishedNudgeScheduler.fire(context, intent.getStringExtra(UnfinishedNudgeScheduler.EXTRA_SLOT).orEmpty())
    }
}

@Composable
internal fun UnfinishedNudgeCard(context: Context) {
    var on by remember { mutableStateOf(UnfinishedNudgePrefs.enabled(context)) }
    var interval by remember { mutableStateOf(UnfinishedNudgePrefs.interval(context)) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("كمّل اللي بدأته", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Switch(checked = on, onCheckedChange = { on = it; UnfinishedNudgePrefs.setEnabled(context, it) })
        }
        Text(
            "لو بدأت أذكار الصباح أو المساء وما كمّلتهاش، منظم يفكّرك بعد المدة اللي تختارها، حتى ٣ مرات وبعدها يبطّل. يبطّل لو خلّصت الأذكار أو خلص اليوم.",
            style = MaterialTheme.typography.bodySmall
        )
        if (on) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UnfinishedNudgePolicy.INTERVALS.forEach { m ->
                    FilterChip(
                        selected = interval == m,
                        onClick = { interval = m; UnfinishedNudgePrefs.setInterval(context, m) },
                        label = { Text(if (m == 60) "ساعة" else "$m دقيقة") }
                    )
                }
            }
        }
    }
}
