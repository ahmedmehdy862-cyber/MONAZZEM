package com.focusstudy.poc

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat

/**
 * Lets the person silence a playing adhan with the volume keys. On by default; a switch in the
 * notification centre turns it off.
 *
 * Two paths: while the alert screen is in front, the activity captures the key directly (reliable).
 * With the screen off or another app in front, the service watches for a volume change on the
 * stream it plays on. That path is best effort: the system gives no key event to a background
 * service, so a press that does not change the level (already at the maximum, pressing up) cannot be seen.
 */
internal object AdhanVolumeStop {
    private const val PREFS = "adhan_volume_stop"
    private const val KEY_ENABLED = "enabled"

    @Volatile var playing: Boolean = false

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /** True when this key press should stop the adhan (and has been handled). */
    fun handleKey(context: Context, keyCode: Int): Boolean {
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        if (!playing || !isEnabled(context)) return false
        AdhanPlaybackService.stop(context)
        return true
    }
}

/**
 * Background listener owned by the playback service. It ignores the volume changes the service makes
 * itself (the boost to maximum and the restore) and anything in the first moments of playback.
 */
internal class AdhanVolumeWatcher(
    private val context: Context,
    private val onVolumeKey: () -> Unit
) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var registered = false
    private var graceUntil = 0L
    private val last = HashMap<Int, Int>()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (SystemClock.elapsedRealtime() < graceUntil) {
                snapshot()
                return
            }
            val stream = intent.getIntExtra(EXTRA_STREAM, -1)
            if (stream != AudioManager.STREAM_ALARM && stream != AudioManager.STREAM_MUSIC) return
            val value = intent.getIntExtra(EXTRA_VALUE, -1)
            val previous = last[stream]
            last[stream] = value
            if (previous != null && value != previous) onVolumeKey()
        }
    }

    private fun snapshot() {
        runCatching {
            last[AudioManager.STREAM_ALARM] = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            last[AudioManager.STREAM_MUSIC] = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        }
    }

    fun start() {
        if (registered || !AdhanVolumeStop.isEnabled(context)) return
        graceUntil = SystemClock.elapsedRealtime() + GRACE_MS
        snapshot()
        runCatching {
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_EXPORTED
            )
            registered = true
        }
    }

    /** Call right after the service changes the volume itself, so that change is not read as a key. */
    fun ignoreNextChanges() {
        graceUntil = SystemClock.elapsedRealtime() + SELF_CHANGE_MS
    }

    fun stop() {
        if (!registered) return
        registered = false
        runCatching { context.unregisterReceiver(receiver) }
    }

    private companion object {
        const val ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_STREAM = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        const val GRACE_MS = 2_000L
        const val SELF_CHANGE_MS = 1_000L
    }
}
