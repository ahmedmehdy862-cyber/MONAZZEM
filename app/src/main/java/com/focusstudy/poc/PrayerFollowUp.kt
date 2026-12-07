package com.focusstudy.poc

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.time.Instant
import java.time.LocalDate

/**
 * تذكير تسجيل الصلاة بعد ١٥ دقيقة من وقتها: إشعار هادئ بثلاثة أزرار (في وقتها، متأخرة، فاتتني).
 * بلا شبكة. لا يظهر إن سُجّلت الصلاة أصلًا، ويُطفأ بالكامل من إعدادات الإشعارات.
 */
internal object PrayerFollowUp {
    const val ACTION_LOG = "com.focusstudy.poc.PRAYER_LOG_ACTION"
    const val EXTRA_SLOT = "slot"
    const val EXTRA_DAY = "day"
    const val EXTRA_STATUS = "status"
    const val EXTRA_NOTIFICATION = "notification_id"
    private const val BASE_NOTIFICATION = 6400
    private const val BASE_REQUEST = 6420

    fun notificationId(slot: PrayerSlot): Int = BASE_NOTIFICATION + slot.ordinal

    /** نص الإشعار بالفصحى المبسطة؛ منطق خالص للاختبار. */
    fun title(prayerName: String): String = "هل صلّيت $prayerName؟"
    fun body(prayerName: String): String = "سجّل صلاة $prayerName الآن في سجل الصلاة."

    /** هل يُنشر التذكير؟ لا إن كان معطّلًا أو كانت الصلاة مسجّلة. */
    fun shouldPost(enabled: Boolean, alreadyLogged: Boolean, test: Boolean): Boolean =
        test || (enabled && !alreadyLogged)

    fun post(context: Context, key: String, prayerAt: Long, test: Boolean) {
        val app = context.applicationContext
        val slot = PrayerSlot.fromKey(key) ?: return
        val enabled = PrayerAlertPrefs.load(app).followUpEnabled && PrayerPrefs.enabled(app)
        val zone = AppTimeZone.zone(app)
        val day: LocalDate = Instant.ofEpochMilli(prayerAt).atZone(zone).toLocalDate()
        val logged = runCatching { StudyDb.get(app).prayerHistory(day, day)[day]?.containsKey(slot) == true }
            .getOrDefault(false)
        if (!shouldPost(enabled, logged, test)) return
        AppNotifications.ensure(app, AppNotifications.DAILY)
        if (!AppNotifications.canPost(app)) return
        val name = PrayerSlot.entries.first { it == slot }.label
        val open = PendingIntent.getActivity(
            app, BASE_REQUEST + slot.ordinal * 10,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = AppNotifications.builder(
            context = app,
            channel = AppNotifications.DAILY,
            title = title(name),
            message = body(name),
            contentIntent = open
        )
        PrayerStatus.entries.forEachIndexed { i, status ->
            builder.addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_stat_focus,
                    status.label,
                    PendingIntent.getBroadcast(
                        app, BASE_REQUEST + slot.ordinal * 10 + 1 + i,
                        Intent(app, PrayerLogActionReceiver::class.java)
                            .setAction(ACTION_LOG)
                            .putExtra(EXTRA_SLOT, slot.key)
                            .putExtra(EXTRA_DAY, day.toString())
                            .putExtra(EXTRA_STATUS, status.key)
                            .putExtra(EXTRA_NOTIFICATION, notificationId(slot)),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                ).build()
            )
        }
        AppNotifications.manager(app).notify(notificationId(slot), builder.build())
    }

    /** معاينة من الإعدادات: تعرض تذكير الصلاة القادمة (أو الفجر) حتى لو سُجّلت. */
    fun postTest(context: Context) {
        val next = runCatching { PrayerCalculator.next(context) }.getOrNull()
        val key = PrayerAccuracy.keyFor(next?.name ?: PrayerAccuracy.NAMES.first())
        post(context, key, next?.atMillis ?: System.currentTimeMillis(), test = true)
    }
}

/** يستقبل ضغطة زر التسجيل من الإشعار، يحفظها محليًا، ويزيل الإشعار. */
class PrayerLogActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != PrayerFollowUp.ACTION_LOG) return
        val slot = PrayerSlot.fromKey(intent.getStringExtra(PrayerFollowUp.EXTRA_SLOT).orEmpty()) ?: return
        val status = PrayerStatus.fromKey(intent.getStringExtra(PrayerFollowUp.EXTRA_STATUS).orEmpty()) ?: return
        val day = runCatching { LocalDate.parse(intent.getStringExtra(PrayerFollowUp.EXTRA_DAY)) }.getOrNull() ?: return
        val notificationId = intent.getIntExtra(PrayerFollowUp.EXTRA_NOTIFICATION, PrayerFollowUp.notificationId(slot))
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                StudyDb.get(app).setPrayerStatus(day, slot, status, congregation = false)
                AppNotifications.manager(app).cancel(notificationId)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
