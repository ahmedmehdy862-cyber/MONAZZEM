package com.focusstudy.poc

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Personal adhkar alarms: the person picks a specific dhikr and a time of day, and the
 * app plays that dhikr's recitation once at that time every day, together with an
 * ordinary notification (which still passes through the shared delivery policy).
 *
 * Alarms live in one SharedPreferences list ([load]/[save]); each entry owns one
 * exact alarm. Delivery reschedules the next day, so reboot, date changes and app
 * launches all converge on the same plan via [rescheduleAll]. If the dhikr's clip is
 * not on the device yet, the reminder fires silently with the notification only — a
 * missing file never breaks the alarm chain.
 */
internal object AdhkarCustomReminders {

    data class Entry(val itemId: Int, val hour: Int, val minute: Int) {
        val key: String get() = "$itemId-$hour-$minute"
    }

    private const val FILE = "adhkar_custom_reminders"
    private const val ENTRIES = "entries"
    const val EXTRA_ITEM_ID = "adhkar_item_id"
    private const val REQUEST_BASE = 6600
    private const val NOTIFICATION_BASE = 6700

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): List<Entry> = runCatching {
        val raw = prefs(context).getString(ENTRIES, "[]") ?: "[]"
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Entry(o.getInt("id"), o.getInt("hour"), o.getInt("minute"))
        }
    }.getOrDefault(emptyList())

    private fun save(context: Context, entries: List<Entry>) {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(JSONObject().put("id", e.itemId).put("hour", e.hour).put("minute", e.minute))
        }
        prefs(context).edit().putString(ENTRIES, array.toString()).apply()
    }

    fun add(context: Context, entry: Entry) {
        val entries = load(context).filterNot { it.itemId == entry.itemId } + entry
        save(context, entries)
        schedule(context, entry)
    }

    fun remove(context: Context, itemId: Int) {
        val entries = load(context)
        entries.filter { it.itemId == itemId }.forEach { cancel(context, it) }
        save(context, entries.filterNot { it.itemId == itemId })
    }

    fun reminderFor(context: Context, itemId: Int): Entry? =
        load(context).firstOrNull { it.itemId == itemId }

    fun rescheduleAll(context: Context) = load(context).forEach { schedule(context, it) }

    private fun nextMillis(entry: Entry, now: Long = System.currentTimeMillis()): Long {
        val zone = ZoneId.systemDefault()
        val today = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
            .toLocalDate().atTime(entry.hour, entry.minute)
        val candidate = today.atZone(zone).toInstant().toEpochMilli()
        return if (candidate > now) candidate
        else today.plusDays(1).atZone(zone).toInstant().toEpochMilli()
    }

    private fun schedule(context: Context, entry: Entry) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AdhkarCustomReminderReceiver::class.java)
            .putExtra(EXTRA_ITEM_ID, entry.itemId)
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_BASE + entry.itemId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMillis(entry), pending)
        }
    }

    private fun cancel(context: Context, entry: Entry) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_BASE + entry.itemId,
            Intent(context, AdhkarCustomReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarm.cancel(pending)
    }

    /** One-shot spoken playback of a downloaded clip; releases itself on completion. */
    fun playClipOnce(context: Context, file: java.io.File) {
        if (!file.isFile) return
        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
            }
            player.setOnCompletionListener { it.release() }
            player.setOnErrorListener { mp, _, _ -> mp.release(); true }
            player.start()
        }
    }

    internal fun onFired(context: Context, itemId: Int) {
        // Reschedule tomorrow first: the chain must survive anything playback does.
        val entry = load(context).firstOrNull { it.itemId == itemId } ?: return
        schedule(context, entry)
        val item = QuranData.loadAdhkar(context)?.items?.firstOrNull { it.id == itemId } ?: return
        if (AppNotifications.canPost(context)) {
            val openApp = PendingIntent.getActivity(
                context,
                NOTIFICATION_BASE + itemId,
                Intent(context, MainActivity::class.java)
                    .putExtra(AdhkarWidget.EXTRA_OPEN_ADHKAR, true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = AppNotifications.builder(
                context = context,
                channel = AppNotifications.DHIKR,
                title = "حان وقت ذكرك",
                message = item.text.take(120),
                contentIntent = openApp
            ).build()
            AppNotifications.manager(context).notify(NOTIFICATION_BASE + itemId, notification)
        }
        val name = AdhkarAudio.fileName(itemId, morning = true)
        playClipOnce(context, AdhkarAudio.localFile(context, name))
    }
}

class AdhkarCustomReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val itemId = intent?.getIntExtra(AdhkarCustomReminders.EXTRA_ITEM_ID, -1) ?: -1
        if (itemId > 0) AdhkarCustomReminders.onFired(context, itemId)
    }
}
