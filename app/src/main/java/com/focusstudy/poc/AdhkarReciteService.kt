package com.focusstudy.poc

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Listening mode for morning and evening adhkar: the app recites each dhikr aloud,
 * repeats it its full count, then moves to the next one — the count-along the person
 * hears is the same count the checklist tracks by hand. Playback keeps running with
 * the screen locked; the foreground notification carries pause/resume, previous,
 * next and stop, all handled in the background (the app opens only on a body tap,
 * which lands on the adhkar screen).
 *
 * The player lives in [AdhkarRecitePlayer]; the service only holds the foreground
 * state, the same split as [QuranAudioService]/[QuranAudioPlayer]. Listening does
 * not touch the manual checklist progress ([AdhkarProgressStore]) — hearing a dhikr
 * and tapping its counter stay separate acts.
 */
internal object AdhkarRecitePlayer {

    data class State(
        val morning: Boolean,
        val items: List<AdhkarItem>,
        val index: Int,
        val remaining: Int,
        val playing: Boolean,
        /** وضع «ردّد معي»: يتلو الذكر ثم ينتظر ردّك الصوتي (محليًا فقط) ويعدّ الردود. */
        val respond: Boolean = false,
        val listening: Boolean = false
    )

    var state: State? = null
        private set

    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    /** Application context of the active session, so the focus listener never needs a holder. */
    private var sessionContext: Context? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val context = sessionContext ?: return@OnAudioFocusChangeListener
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> stop(context)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> pause(context)
            AudioManager.AUDIOFOCUS_GAIN -> resume(context)
        }
    }

    /** Hooks for the screen that launched playback; set/cleared by that screen. */
    var onStateChanged: ((State?) -> Unit)? = null

    /** الرد الصوتي يحتاج التعرف المحلي وإذن الميكروفون؛ وإلا يبقى الاستماع العادي والعدّ باللمس. */
    fun canRespond(context: Context): Boolean =
        AssistantVoice.isOnDeviceAvailable(context) &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private var recognizer: AssistantSpeechRecognizer? = null
    private var listenGeneration = 0
    private var misses = 0
    private var silentCycles = 0
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    fun start(context: Context, morning: Boolean, items: List<AdhkarItem>, startIndex: Int, respond: Boolean = false) {
        sessionContext = context.applicationContext
        stopInternal(context)
        misses = 0
        silentCycles = 0
        val from = startIndex.coerceIn(0, items.lastIndex)
        state = State(morning, items, from, items[from].repeat, playing = true, respond = respond && canRespond(context))
        requestFocus(context)
        playCurrent(context)
        AdhkarReciteService.sync(context)
    }

    fun pause(context: Context) {
        stopListening()
        if (player?.isPlaying == true) player?.pause()
        state = state?.copy(playing = false, listening = false)
        AdhkarReciteService.sync(context)
        onStateChanged?.invoke(state)
    }

    fun resume(context: Context) {
        val s = state ?: return
        if (player != null && !s.playing) {
            requestFocus(context)
            misses = 0
            silentCycles = 0
            runCatching { player?.start() }
            state = s.copy(playing = true)
            AdhkarReciteService.sync(context)
            onStateChanged?.invoke(state)
        }
    }

    fun next(context: Context) = move(context, +1)
    fun previous(context: Context) = move(context, -1)

    private fun move(context: Context, delta: Int) {
        val s = state ?: return
        val target = (s.index + delta).coerceIn(0, s.items.lastIndex)
        if (target == s.index && delta > 0) { stop(context); return }
        state = s.copy(index = target, remaining = s.items[target].repeat, playing = true)
        releasePlayer()
        requestFocus(context)
        playCurrent(context)
        AdhkarReciteService.sync(context)
        onStateChanged?.invoke(state)
    }

    fun stop(context: Context) {
        stopInternal(context)
        AdhkarReciteService.drop(context)
        onStateChanged?.invoke(null)
    }

    private fun stopInternal(context: Context) {
        releasePlayer()
        abandonFocus(context)
        state = null
        sessionContext = null
    }

    private fun playCurrent(context: Context) {
        val s = state ?: return
        val item = s.items[s.index]
        val file = AdhkarAudio.localFile(context, AdhkarAudio.fileName(item.id, s.morning))
        if (!file.isFile) { stop(context); return }
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener { onClipDone(context) }
                setOnErrorListener { _, _, _ -> stop(context); true }
                prepare()
                start()
            }
        }.onFailure { stop(context) }.getOrNull()
    }

    /** One clip finished: count it, repeat the dhikr, or advance to the next one. */
    private fun onClipDone(context: Context) {
        val s = state ?: return
        if (s.respond) { listenForReply(context); return }
        if (s.remaining > 1) {
            state = s.copy(remaining = s.remaining - 1)
            runCatching { player?.seekTo(0); player?.start() }
            AdhkarReciteService.sync(context)
            onStateChanged?.invoke(state)
        } else if (s.index < s.items.lastIndex) {
            move(context, +1)
        } else {
            stop(context)
        }
    }

    private fun requestFocus(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = request
            am.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonFocus(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusListener)
        }
    }

    private fun stopListening() {
        listenGeneration++
        recognizer?.destroy()
        recognizer = null
    }

    /** Waits for the person's spoken reply after a clip; on-device recognition only. */
    private fun listenForReply(context: Context) {
        mainHandler.post {
            val s = state ?: return@post
            if (!s.playing || !s.respond) return@post
            stopListening()
            val generation = listenGeneration
            state = s.copy(listening = true)
            onStateChanged?.invoke(state)
            recognizer = AssistantSpeechRecognizer(
                context = context.applicationContext,
                onResult = { heard -> if (generation == listenGeneration) heardReply(context, heard) },
                onError = { if (generation == listenGeneration) missedReply(context) },
                onListeningChanged = {}
            ).also { it.start() }
        }
    }

    private fun heardReply(context: Context, heard: String) {
        val s = state ?: return
        val item = s.items[s.index]
        val counted = maxOf(
            DhikrMatcher.repeats(item.text, heard),
            if (DhikrMatcher.isReply(item.text, heard)) 1 else 0
        )
        if (counted == 0) { missedReply(context); return }
        misses = 0
        silentCycles = 0
        val left = s.remaining - counted
        stopListening()
        if (left > 0) {
            state = s.copy(remaining = left, listening = false)
            runCatching { player?.seekTo(0); player?.start() }
            AdhkarReciteService.sync(context)
            onStateChanged?.invoke(state)
        } else if (s.index < s.items.lastIndex) {
            move(context, +1)
        } else {
            stop(context)
        }
    }

    /** Nothing usable heard: listen once more, then repeat the clip, then pause after three silent rounds. */
    private fun missedReply(context: Context) {
        val s = state ?: return
        misses++
        if (misses < 2) { listenForReply(context); return }
        misses = 0
        silentCycles++
        stopListening()
        if (silentCycles >= 3) { pause(context); return }
        state = s.copy(listening = false)
        runCatching { player?.seekTo(0); player?.start() }
        onStateChanged?.invoke(state)
    }

    private fun releasePlayer() {
        stopListening()
        runCatching { player?.setOnCompletionListener(null) }
        runCatching { player?.release() }
        player = null
    }
}

class AdhkarReciteService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> AdhkarRecitePlayer.pause(this)
            ACTION_RESUME -> AdhkarRecitePlayer.resume(this)
            ACTION_NEXT -> AdhkarRecitePlayer.next(this)
            ACTION_PREVIOUS -> AdhkarRecitePlayer.previous(this)
            ACTION_STOP -> {
                AdhkarRecitePlayer.stop(this)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val s = AdhkarRecitePlayer.state
        if (s == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        androidx.core.app.ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(s),
            if (s.respond && Build.VERSION.SDK_INT >= 30) {
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else if (Build.VERSION.SDK_INT >= 29) {
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else 0
        )
        return START_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun notification(s: AdhkarRecitePlayer.State): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "تلاوة الأذكار", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "أزرار التحكم في تلاوة الأذكار أثناء التشغيل"
                    setSound(null, null)
                }
            )
        }
        fun serviceAction(code: Int, action: String) = PendingIntent.getService(
            this, code, Intent(this, AdhkarReciteService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .putExtra(AdhkarWidget.EXTRA_OPEN_ADHKAR, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val period = if (s.morning) "أذكار الصباح" else "أذكار المساء"
        val status = if (!s.playing) "متوقف مؤقتًا" else "يُتلى الآن"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_focus)
            .setContentTitle(period)
            .setContentText(
                "ذكر ${QuranData.arabicDigits(s.index + 1)} من ${QuranData.arabicDigits(s.items.size)}" +
                    " · باقي ${QuranData.arabicDigits(s.remaining)} · $status"
            )
            .setContentIntent(openApp)
            .setOngoing(s.playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(0, "السابق", serviceAction(1, ACTION_PREVIOUS))
            .addAction(
                0, if (s.playing) "إيقاف مؤقت" else "استئناف",
                serviceAction(2, if (s.playing) ACTION_PAUSE else ACTION_RESUME)
            )
            .addAction(0, "التالي", serviceAction(3, ACTION_NEXT))
            .addAction(0, "إيقاف", serviceAction(4, ACTION_STOP))
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "adhkar_recite"
        private const val NOTIFICATION_ID = 6409
        const val ACTION_SYNC = "com.focusstudy.poc.ADHKAR_RECITE_SYNC"
        const val ACTION_PAUSE = "com.focusstudy.poc.ADHKAR_RECITE_PAUSE"
        const val ACTION_RESUME = "com.focusstudy.poc.ADHKAR_RECITE_RESUME"
        const val ACTION_NEXT = "com.focusstudy.poc.ADHKAR_RECITE_NEXT"
        const val ACTION_PREVIOUS = "com.focusstudy.poc.ADHKAR_RECITE_PREVIOUS"
        const val ACTION_STOP = "com.focusstudy.poc.ADHKAR_RECITE_STOP"

        fun sync(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context.applicationContext, AdhkarReciteService::class.java).setAction(ACTION_SYNC)
                )
            }
        }

        fun drop(context: Context) {
            runCatching {
                context.applicationContext.stopService(
                    Intent(context.applicationContext, AdhkarReciteService::class.java)
                )
            }
        }
    }
}

/** One-shot request from the assistant to start the adhkar session when the screen opens. */
internal object AdhkarPendingStart {
    @Volatile private var pending = false
    fun request() { pending = true }
    fun consume(): Boolean { val p = pending; pending = false; return p }
}
