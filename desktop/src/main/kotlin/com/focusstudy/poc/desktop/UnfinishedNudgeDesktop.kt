package com.focusstudy.poc.desktop

import java.time.LocalDate

/**
 * Same behaviour as the Android UnfinishedNudge: started morning/evening adhkar that are not finished
 * get up to 3 reminders, every 10/30/60 minutes (default 30) after the last progress, in the character's
 * Egyptian style. Stops when finished, on a new day, or when switched off. Local only.
 */
object UnfinishedNudgeDesktop {
    val INTERVALS = listOf(10, 30, 60)
    const val DEFAULT_INTERVAL = 30
    const val MAX_NUDGES = 3
    const val KEY_ON = "pref_unf_on"
    const val KEY_INTERVAL = "pref_unf_interval"
    const val TITLE = "كمّل أذكارك"

    fun intervalOrDefault(minutes: Int?): Int = if (minutes != null && minutes in INTERVALS) minutes else DEFAULT_INTERVAL

    fun body(morning: Boolean, attempt: Int): String {
        val name = if (morning) "أذكار الصباح" else "أذكار المساء"
        return when (attempt.coerceAtLeast(1)) {
            1 -> "كمّل $name يا بطل، فاضل شوية"
            2 -> "$name لسه ما خلصتش يا بطل، كمّل"
            else -> "آخر تذكير يا بطل: كمّل $name وارتاح"
        }
    }

    /** Time to send? [baseMs] is the last progress (or last nudge) time. */
    fun due(enabled: Boolean, intervalMin: Int, started: Boolean, remaining: Int, attempts: Int, baseMs: Long, nowMs: Long): Boolean =
        enabled && started && remaining > 0 && attempts < MAX_NUDGES && nowMs - baseMs >= intervalMin * 60_000L

    /** Called from the tray loop every 30 s. */
    fun tick(repo: DesktopRepository, notify: (title: String, body: String) -> Unit, nowMs: Long = System.currentTimeMillis()) {
        val enabled = repo.syncMeta(KEY_ON) != "0"
        val interval = intervalOrDefault(repo.syncMeta(KEY_INTERVAL)?.toIntOrNull())
        val index = QuranAdhkarData.adhkar ?: return
        val date = LocalDate.now().toString()
        for ((slot, morning) in listOf("m" to true, "e" to false)) {
            val raw = repo.syncMeta("pref_adhkar_${slot}_$date")
            val stateKey = "pref_unf_state_$slot"
            val left = raw?.split(',')?.mapNotNull { it.toIntOrNull() }
            if (left == null || left.size != index.items.size) { repo.putSyncMeta(stateKey, ""); continue }
            val started = left != index.items.map { it.repeat }
            val remaining = left.sum()
            // state: date|attempts|baseMs|lastSeenProgress
            val st = repo.syncMeta(stateKey)?.split('|')
            var attempts = 0
            var base = nowMs
            if (st != null && st.size >= 4 && st[0] == date) {
                attempts = st[1].toIntOrNull() ?: 0
                base = st[2].toLongOrNull() ?: nowMs
                if (st[3] != raw) base = nowMs // progress moved: restart the wait
            }
            if (due(enabled, interval, started, remaining, attempts, base, nowMs)) {
                attempts += 1
                base = nowMs
                notify(TITLE, body(morning, attempts))
            }
            repo.putSyncMeta(stateKey, "$date|$attempts|$base|$raw")
        }
    }
}
