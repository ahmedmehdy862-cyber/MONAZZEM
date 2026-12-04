package com.focusstudy.poc.desktop

import java.io.BufferedInputStream

/**
 * Which prayer, if any, should alert right now. A prayer alerts once, inside the first
 * [windowMillis] after its time, so a late wake-up still alerts but an old prayer never does.
 * [lastFired] is the key of the prayer that already alerted ("yyyy-MM-dd:index").
 */
/** Friday's midday prayer is الجمعة, not الظهر. */
internal fun prayerLabel(index: Int, date: java.time.LocalDate): String =
    if (index == 1 && date.dayOfWeek == java.time.DayOfWeek.FRIDAY) "الجمعة" else ALERT_PRAYER_NAMES[index]

internal data class DueAlert(val key: String, val name: String)

internal val ALERT_PRAYER_NAMES = listOf("الفجر", "الظهر", "العصر", "المغرب", "العشاء")

internal fun dueAlert(dayKey: String, times: List<Long>, now: Long, lastFired: String?, windowMillis: Long = 120_000L): DueAlert? {
    times.forEachIndexed { i, at ->
        if (now >= at && now < at + windowMillis) {
            val key = "$dayKey:$i"
            if (key != lastFired) return DueAlert(key, if (i == 1 && runCatching { java.time.LocalDate.parse(dayKey).dayOfWeek == java.time.DayOfWeek.FRIDAY }.getOrDefault(false)) "الجمعة" else ALERT_PRAYER_NAMES[i])
        }
    }
    return null
}

/** Plays the bundled adhan (the same file the Android app uses) on its own thread. */
object AdhanPlayer {
    @Volatile private var player: javazoom.jl.player.Player? = null

    val isPlaying: Boolean get() = player != null

    fun play() {
        stop()
        val stream = AdhanPlayer::class.java.getResourceAsStream("/adhan/makkah.mp3") ?: return
        Thread {
            runCatching {
                val p = javazoom.jl.player.Player(BufferedInputStream(stream))
                player = p
                p.play()
            }
            player = null
        }.apply { isDaemon = true; name = "adhan-player" }.start()
    }

    fun stop() {
        runCatching { player?.close() }
        player = null
    }
}
