package com.focusstudy.poc

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** On-disk store for downloaded recitations: one file per reciter and surah. */
internal object QuranAudioStore {
    private fun dir(context: Context, reciterId: String) =
        File(context.applicationContext.filesDir, "quran_audio/$reciterId")

    fun file(context: Context, reciterId: String, surah: Int): File =
        File(dir(context, reciterId), surah.toString().padStart(3, '0') + ".mp3")

    fun isDownloaded(context: Context, reciterId: String, surah: Int): Boolean =
        file(context, reciterId, surah).let { it.exists() && it.length() > 0 }

    fun sizeOnDisk(context: Context, reciterId: String): Long =
        dir(context, reciterId).listFiles()?.sumOf { it.length() } ?: 0L

    fun delete(context: Context, reciterId: String, surah: Int) {
        runCatching { file(context, reciterId, surah).delete() }
    }

    fun deleteAll(context: Context, reciterId: String) {
        runCatching { dir(context, reciterId).deleteRecursively() }
    }

    /** Size announced by the source host (HEAD), or -1 when it does not say. Only allowed URLs. */
    fun remoteSize(url: String): Long {
        if (!QuranAudioCatalog.isAllowedUrl(url)) return -1
        return runCatching {
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.requestMethod = "HEAD"
            c.connectTimeout = 8000
            c.readTimeout = 8000
            val n = c.contentLengthLong
            c.disconnect()
            n
        }.getOrDefault(-1L)
    }

    /** Downloads straight from the source host into a temp file, then renames. Returns true on success. */
    fun download(context: Context, reciterId: String, surah: Int, onProgress: (Float) -> Unit): Boolean {
        val url = QuranAudioCatalog.surahUrl(reciterId, surah) ?: return false
        if (!QuranAudioCatalog.isAllowedUrl(url)) return false
        val target = file(context, reciterId, surah)
        val tmp = File(target.parentFile, target.name + ".part")
        return runCatching {
            target.parentFile?.mkdirs()
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 10000
            c.readTimeout = 15000
            if (c.responseCode != 200) { c.disconnect(); return false }
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            c.disconnect()
            if (tmp.length() == 0L) { tmp.delete(); return false }
            tmp.renameTo(target)
        }.getOrElse { runCatching { tmp.delete() }; false }
    }
}

/**
 * One player for all Quran audio. It plays only files from [QuranAudioStore] or URLs that pass
 * [QuranAudioCatalog.isAllowedUrl], and stops when another app takes audio focus.
 */
internal object QuranAudioPlayer {
    var nowPlaying by mutableStateOf<String?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null

    /** [key] names the item in the UI; [source] is a local file path or an allowed https URL. */
    fun play(context: Context, key: String, source: String) {
        val isFile = !source.startsWith("http")
        if (!isFile && !QuranAudioCatalog.isAllowedUrl(source)) { failed = true; return }
        stop(context)
        failed = false
        val app = context.applicationContext
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop(app)
            }
            .build()
        if (am.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { failed = true; return }
        focus = request
        val mp = MediaPlayer()
        player = mp
        runCatching {
            mp.setAudioAttributes(attrs)
            mp.setDataSource(source)
            mp.setOnPreparedListener {
                it.start()
                isPlaying = true
                QuranAudioService.sync(app)
            }
            mp.setOnCompletionListener { stop(app) }
            mp.setOnErrorListener { _, _, _ -> failed = true; stop(app); true }
            nowPlaying = key
            mp.prepareAsync()
            // Foreground state now, so playback survives the screen going off (prepared or not).
            QuranAudioService.sync(app)
        }.onFailure { failed = true; stop(app) }
    }

    /** Pause keeps the audio focus and the notification; resume continues the same item. */
    fun pause(context: Context) {
        val mp = player ?: return
        if (!mp.isPlaying) return
        runCatching { mp.pause() }
        isPlaying = false
        QuranAudioService.sync(context)
    }

    fun resume(context: Context) {
        val mp = player ?: return
        if (nowPlaying == null || mp.isPlaying) return
        runCatching { mp.start() }
        isPlaying = true
        QuranAudioService.sync(context)
    }

    fun stop(context: Context) {
        runCatching { player?.release() }
        player = null
        focus?.let { f ->
            runCatching { (context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(f) }
        }
        focus = null
        isPlaying = false
        nowPlaying = null
        QuranAudioService.drop(context)
    }
}
