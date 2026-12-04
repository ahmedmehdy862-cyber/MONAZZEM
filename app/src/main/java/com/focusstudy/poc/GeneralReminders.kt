package com.focusstudy.poc

import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

internal const val ACTION_GENERAL_REMINDER = "com.focusstudy.poc.GENERAL_REMINDER"

/**
 * تذكير عام: نص حر + وقت (+ تكرار يومي أو أسبوعي) بدون ربطه بمهمة. يُحفظ على الجهاز فقط
 * ويعمل بدون إنترنت. مَنبّه واحد يُضبط على أقرب تذكير، وعند إطلاقه تُرسل كل التذكيرات
 * المستحقة ثم يُضبط المنبّه التالي. يمر عبر بوابة الإشعارات المشتركة (مكالمة/جلسة تركيز تؤجله).
 */
internal data class GeneralReminder(
    val id: Long,
    val text: String,
    val at: Long,
    val repeat: String = REPEAT_NONE,
    /** رقم الموعد في التقويم لو التذكير تابع لموعد، وإلا 0. */
    val eventId: Long = 0L
) {
    companion object {
        const val REPEAT_NONE = "none"
        const val REPEAT_DAILY = "daily"
        const val REPEAT_WEEKLY = "weekly"
    }
}

/** منطق خالص قابل للاختبار. */
internal object GeneralReminderLogic {
    fun nextDue(items: List<GeneralReminder>): GeneralReminder? = items.minByOrNull { it.at }

    fun due(items: List<GeneralReminder>, now: Long): List<GeneralReminder> = items.filter { it.at <= now }

    /** الوقوع التالي بعد الإطلاق: null للتذكير لمرة واحدة. */
    fun advance(item: GeneralReminder, now: Long, zone: ZoneId): GeneralReminder? {
        val step = when (item.repeat) {
            GeneralReminder.REPEAT_DAILY -> 1L
            GeneralReminder.REPEAT_WEEKLY -> 7L
            else -> return null
        }
        var next = LocalDateTime.ofInstant(Instant.ofEpochMilli(item.at), zone)
        var guard = 0
        while (next.atZone(zone).toInstant().toEpochMilli() <= now && guard++ < 4000) next = next.plusDays(step)
        return item.copy(at = next.atZone(zone).toInstant().toEpochMilli())
    }
}

internal object GeneralReminderStore {
    private const val FILE = "general_reminders"
    private const val KEY = "items"
    private const val MAX_ITEMS = 100

    fun load(context: Context): List<GeneralReminder> {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map {
                val o = array.getJSONObject(it)
                GeneralReminder(o.getLong("id"), o.getString("text"), o.getLong("at"), o.optString("repeat", GeneralReminder.REPEAT_NONE), o.optLong("event", 0L))
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, items: List<GeneralReminder>) {
        val array = JSONArray()
        items.sortedBy { it.at }.take(MAX_ITEMS).forEach {
            array.put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at).put("repeat", it.repeat).put("event", it.eventId))
        }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    fun add(context: Context, text: String, at: Long, repeat: String): GeneralReminder? {
        val clean = text.trim().take(200)
        if (clean.isEmpty()) return null
        val item = GeneralReminder(System.currentTimeMillis(), clean, at, repeat)
        save(context, load(context) + item)
        GeneralReminderScheduler.schedule(context)
        return item
    }

    /** تذكير تابع لموعد: يتخزن برقم الموعد عشان يتمسح أو يتنقل معاه. */
    fun addForEvent(context: Context, eventId: Long, text: String, at: Long): GeneralReminder? {
        val clean = text.trim().take(200)
        if (clean.isEmpty() || eventId <= 0L) return null
        val item = GeneralReminder(System.nanoTime() / 1000L + eventId, clean, at, GeneralReminder.REPEAT_NONE, eventId)
        save(context, load(context).filterNot { it.eventId == eventId } + item)
        GeneralReminderScheduler.schedule(context)
        return item
    }

    fun forEvent(context: Context, eventId: Long): GeneralReminder? =
        if (eventId <= 0L) null else load(context).firstOrNull { it.eventId == eventId }

    fun removeForEvent(context: Context, eventId: Long) {
        if (eventId <= 0L) return
        save(context, load(context).filterNot { it.eventId == eventId })
        GeneralReminderScheduler.schedule(context)
    }

    fun remove(context: Context, id: Long) {
        save(context, load(context).filterNot { it.id == id })
        GeneralReminderScheduler.schedule(context)
    }
}

internal object GeneralReminderScheduler {
    private const val REQUEST = 6721
    private const val NOTIFICATION_BASE = 6730

    private fun pending(app: Context) = PendingIntent.getBroadcast(
        app, REQUEST,
        Intent(app, GeneralReminderReceiver::class.java).setAction(ACTION_GENERAL_REMINDER),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val next = GeneralReminderLogic.nextDue(GeneralReminderStore.load(app))
        if (next == null) {
            manager.cancel(pending(app))
            return
        }
        // تذكير فاته الوقت والجهاز مغلق يُطلق بعد ثوانٍ بدل أن يضيع.
        val at = maxOf(next.at, System.currentTimeMillis() + 2_000L)
        NotificationMaintenance.schedule(app, manager, at, pending(app), kind = "general")
    }

    fun fire(context: Context) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val items = GeneralReminderStore.load(app)
        val due = GeneralReminderLogic.due(items, now)
        if (due.isEmpty()) {
            schedule(app)
            return
        }
        val decision = NotificationDelivery.decide(app, true, now)
        if (decision is ReminderDecision.Defer) {
            val manager = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            NotificationMaintenance.schedule(app, manager, maxOf(decision.until, now + 5_000L), pending(app), kind = "general")
            return
        }
        if (AppNotifications.canPost(app)) due.forEach { post(app, it) }
        val zone = AppTimeZone.zone(app)
        val dueIds = due.map { it.id }.toSet()
        val remaining = items.filterNot { it.id in dueIds } + due.mapNotNull { GeneralReminderLogic.advance(it, now, zone) }
        GeneralReminderStore.save(app, remaining)
        schedule(app)
    }

    private fun post(context: Context, item: GeneralReminder) {
        val open = PendingIntent.getActivity(
            context, NOTIFICATION_BASE,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = AppNotifications.builder(
            context = context,
            channel = AppNotifications.DAILY,
            title = "تذكير",
            message = item.text,
            contentIntent = open
        ).build()
        AppNotifications.manager(context).notify(NOTIFICATION_BASE + 1 + Math.floorMod(item.id, 1000L).toInt(), notification)
    }
}

class GeneralReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_GENERAL_REMINDER) return
        GeneralReminderScheduler.fire(context)
    }
}

@Composable
internal fun GeneralRemindersCard(context: Context) {
    var revision by remember { mutableStateOf(0) }
    val items = remember(revision) { GeneralReminderStore.load(context) }
    var text by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf(GeneralReminder.REPEAT_NONE) }
    val zone = AppTimeZone.zone(context)
    fun label(item: GeneralReminder): String {
        val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(item.at), zone)
        val rep = when (item.repeat) {
            GeneralReminder.REPEAT_DAILY -> " · يوميًا"
            GeneralReminder.REPEAT_WEEKLY -> " · أسبوعيًا"
            else -> ""
        }
        return "%04d/%02d/%02d  %02d:%02d%s".format(t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute, rep)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("تذكيراتي", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("تذكير بأي حاجة بنص حر ووقت، من غير ربطه بمهمة.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = text, onValueChange = { text = it.take(200) }, modifier = Modifier.fillMaxWidth(),
            label = { Text("نص التذكير") }, singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(repeat == GeneralReminder.REPEAT_NONE, { repeat = GeneralReminder.REPEAT_NONE }, { Text("مرة واحدة") })
            FilterChip(repeat == GeneralReminder.REPEAT_DAILY, { repeat = GeneralReminder.REPEAT_DAILY }, { Text("يوميًا") })
            FilterChip(repeat == GeneralReminder.REPEAT_WEEKLY, { repeat = GeneralReminder.REPEAT_WEEKLY }, { Text("أسبوعيًا") })
        }
        TextButton(
            enabled = text.isNotBlank(),
            onClick = {
                val now = LocalDateTime.now(zone)
                DatePickerDialog(context, { _, y, m, d ->
                    TimePickerDialog(context, { _, h, min ->
                        val at = LocalDateTime.of(y, m + 1, d, h, min).atZone(zone).toInstant().toEpochMilli()
                        GeneralReminderStore.add(context, text, at, repeat)
                        text = ""
                        revision++
                    }, now.hour, now.minute, true).show()
                }, now.year, now.monthValue - 1, now.dayOfMonth).show()
            }
        ) { Text("اختار الوقت وأضف التذكير") }
        items.sortedBy { it.at }.forEach { item ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.text, style = MaterialTheme.typography.bodyMedium)
                    Text(label(item), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { GeneralReminderStore.remove(context, item.id); revision++ }) { Text("حذف") }
            }
        }
    }
}
