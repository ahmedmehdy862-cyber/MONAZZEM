package com.focusstudy.poc

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * مراعاة المكالمة الجارية (0.35.0 — بأمر أحمد): صوت الأذان والإشعارات لا
 * تقطع مكالمة ولا تعلو عليها، ولا يصدر أي إشعار صوتًا/اهتزازًا أثناء مكالمة.
 *
 * الكشف بلا أي إذن جديد: `AudioManager.mode` — ‏`MODE_IN_CALL` للمكالمات
 * الهاتفية و`MODE_IN_COMMUNICATION` لمكالمات VoIP — فلا `TelephonyManager`
 * ولا `READ_PHONE_STATE`.
 *
 * القاعدة في ثلاثة مواضع:
 * - [AdhanPlaybackService]: لا يبدأ الأذان أثناء مكالمة؛ ينتظر انتهاءها
 *   (تفقّد كل ثانية) ويبدأ فورًا إن كان داخل نافذة الأذان ([CallAwareAdhanPolicy.ADHAN_WINDOW_MILLIS])،
 *   وإلا يظهر إشعار منبثق خفيف بلا صوت. ومكالمة تبدأ أثناء الأذان توقفه
 *   عبر فقدان تركيز الصوت ثم يُعاد بالقاعدة نفسها.
 * - [PrayerNotifications]: تنبيه الصلاة أثناء مكالمة يُنشر صامتًا تمامًا
 *   (قناة تشغيل الأذان الصامتة — بلا صوت ولا اهتزاز) وبلا نية ملء الشاشة،
 *   ويبدأ انتظار انتهاء المكالمة في خدمة الأذان.
 * - [NotificationDelivery]: تنبيهات الرفيق غير الحرجة تُؤجَّل 15 دقيقة
 *   أثناء مكالمة (سبب `IN_CALL` في [NotificationPolicy]).
 *
 * ما يحتاج جهازًا حقيقيًا (لا يثبته المحاكي): مكالمة فعلية — وضع
 * `AudioManager` لا يتغير بمكالمة محاكاة، وسماع أن الأذان توقف فعلًا عند
 * بدء مكالمة. المنطق الخالص ([CallAwareAdhanPolicy]) مغطى باختبارات وحدة.
 */
internal object CallAware {
    fun isInCall(audioManager: AudioManager): Boolean =
        audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION

    fun isInCall(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false
        return isInCall(audioManager)
    }
}

/** ماذا يحدث للأذان عند انتهاء المكالمة — منطق خالص بلا أندرويد، يُختبر بـ JUnit عادي. */
internal enum class AdhanAfterCall { PLAY_NOW, NOTIFY_ONLY }

internal object CallAwareAdhanPolicy {
    /**
     * نافذة الأذان: من وقته المجدول حتى 10 دقائق بعده. إن انتهت المكالمة داخل النافذة
     * يبدأ الأذان فورًا؛ وإن انتهت بعدها يظهر إشعار منبثق خفيف فقط بلا صوت.
     */
    const val ADHAN_WINDOW_MILLIS = 10 * 60 * 1000L

    /** تفقّد انتهاء المكالمة كل ثانية، فيبدأ الأذان بعد انتهائها بثانية أو أقل. */
    const val POLL_MILLIS = 1_000L

    /** حد أمان: لا ننتظر أكثر من 6 ساعات (مكالمة لا تنتهي أو وضع صوت عالق). */
    const val MAX_WAIT_MILLIS = 6 * 60 * 60 * 1000L

    /** لإشعارات الرفيق غير الحرجة أثناء المكالمة (سبب IN_CALL في NotificationPolicy). */
    const val DEFER_INTERVAL_MILLIS = 15 * 60 * 1000L

    fun windowEnd(scheduledAt: Long): Long = scheduledAt + ADHAN_WINDOW_MILLIS

    /** [now] لحظة انتهاء المكالمة، [scheduledAt] وقت الأذان المجدول. */
    fun afterCall(now: Long, scheduledAt: Long): AdhanAfterCall =
        if (now <= windowEnd(scheduledAt)) AdhanAfterCall.PLAY_NOW else AdhanAfterCall.NOTIFY_ONLY
}

internal object AdhanCallNotices {
    internal const val MISSED_NOTIFICATION_ID = 6302
    private const val CHANNEL_ID = "adhan_call_missed"

    /**
     * إشعار منبثق خفيف (heads-up) بلا صوت ولا اهتزاز: انتهت المكالمة بعد انقضاء نافذة الأذان،
     * فلا يُشغَّل الأذان.
     */
    fun postMissed(context: Context, name: String) {
        val manager = AppNotifications.manager(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "أذان فاتته مكالمة", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "إشعار خفيف بلا صوت حين تنتهي المكالمة بعد انقضاء وقت الأذان"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
                }
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle("فاتك أذان صلاة $name")
            .setContentText("كانت مكالمة جارية وقت الأذان، وانتهت بعد انقضاء وقته. حان وقت الصلاة.")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("كانت مكالمة جارية وقت الأذان، وانتهت بعد انقضاء وقته. حان وقت الصلاة.")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(null)
            .setVibrate(null)
            .setAutoCancel(true)
            .setShowWhen(true)
            .build()
        runCatching { manager.notify(MISSED_NOTIFICATION_ID, notification) }
    }
}

/**
 * إشعار صامت تمامًا (بلا صوت ولا اهتزاز) على قناة تشغيل الأذان — القناة
 * نفسها التي يبقي بها [AdhanPlaybackService] نفسه حيًا، واهتزازها معطّل
 * أصلًا (`ensurePlaybackChannel`). لا يُستخدم `AppNotifications.builder`
 * هنا عمدًا: فهو يستدعي `ensure()` التي تفعّل الاهتزاز على أي قناة.
 */
internal fun postSilentAdhanNotice(context: Context, id: Int, title: String, message: String) {
    AppNotifications.ensurePlaybackChannel(context)
    val notification = NotificationCompat.Builder(context, AppNotifications.ADHAN_PLAYBACK.id)
        .setSmallIcon(R.drawable.ic_stat_focus)
        .setContentTitle(title)
        .setContentText(message)
        .setStyle(NotificationCompat.BigTextStyle().bigText(message))
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setSound(null)
        .setVibrate(null)
        .setAutoCancel(true)
        .setShowWhen(true)
        .build()
    AppNotifications.manager(context).notify(id, notification)
}
