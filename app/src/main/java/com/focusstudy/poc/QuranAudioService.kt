package com.focusstudy.poc

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Keeps Quran audio alive with the screen off and gives lock-screen controls
 * (pause/resume/stop) through a media notification. The player itself stays in
 * [QuranAudioPlayer]; this service only holds the foreground state, so playback
 * continues when the app is backgrounded, exactly like any recitation app.
 */
class QuranAudioService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> QuranAudioPlayer.pause(this)
            ACTION_RESUME -> QuranAudioPlayer.resume(this)
            ACTION_STOP -> {
                QuranAudioPlayer.stop(this)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val title = QuranAudioPlayer.nowPlaying
        if (title == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(title, QuranAudioPlayer.isPlaying))
        return START_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun notification(title: String, playing: Boolean): android.app.Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تشغيل القرآن", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "أزرار التحكم في التلاوة أثناء التشغيل"
                    setSound(null, null)
                }
            )
        }
        fun serviceAction(code: Int, action: String) = PendingIntent.getService(
            this, code, Intent(this, QuranAudioService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle(title)
            .setContentText(if (playing) "يُشغَّل الآن" else "متوقف مؤقتًا")
            .setContentIntent(openApp)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(
                0, if (playing) "إيقاف مؤقت" else "استئناف",
                serviceAction(1, if (playing) ACTION_PAUSE else ACTION_RESUME)
            )
            .addAction(0, "إيقاف", serviceAction(2, ACTION_STOP))
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "quran_playback"
        private const val NOTIFICATION_ID = 5301
        const val ACTION_SYNC = "com.focusstudy.poc.QURAN_SYNC"
        const val ACTION_PAUSE = "com.focusstudy.poc.QURAN_PAUSE"
        const val ACTION_RESUME = "com.focusstudy.poc.QURAN_RESUME"
        const val ACTION_STOP = "com.focusstudy.poc.QURAN_STOP"

        /** Refreshes the foreground state and the media notification after any player change. */
        fun sync(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, QuranAudioService::class.java).setAction(ACTION_SYNC)
                )
            }
        }

        /** Drops the foreground state entirely (playback stopped). */
        fun drop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, QuranAudioService::class.java)
                )
            }
        }
    }
}
