package com.focusstudy.poc.desktop

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Desktop counterpart of Android DhikrReminders + AdhkarCustomReminders: the three
 * spoken daily reminders (morning / evening / before sleep) anchored to prayer times
 * exactly like Android (Fajr+20m, Maghrib+10m, Isha+20m), plus a custom daily alarm
 * per dhikr that speaks that dhikr's own clip.
 *
 * Platform truth, stated plainly: a desktop app can only fire while it is running,
 * so a moment missed with the app closed fires on the next open if it is still within
 * 90 minutes; Android's exact alarms fire any time. Every fire happens once per day.
 */
object DhikrRemindersDesktop {

    private const val KEY_ENABLED = "pref_dhikr_enabled"
    private const val KEY_SOUND = "pref_dhikr_sound"
    private const val KEY_CUSTOM = "pref_dhikr_custom"
    private const val KEY_LAST = "pref_dhikr_last_"
    private const val CATCH_UP_WINDOW_MS = 90 * 60_000L

    const val MORNING = "morning"
    const val EVENING = "evening"
    const val NIGHT = "night"
    /** Sleep adhkar come an hour and a half after Isha, same as Android. */
    const val NIGHT_AFTER_ISHA_MINUTES = 90
    const val FRIDAY = "friday"
    /** Same margin around each prayer as Android (PRAYER_SPACING_MINUTES): no reminder inside it. */
    private const val PRAYER_MARGIN_MS = 15 * 60_000L

    /** Same titles and bodies as Android (DhikrReminders.kt). */
    private val TEXTS = mapOf(
        MORNING to ("أذكار الصباح" to "أصبحتَ في نعمة الله وعافيته. سبحان الله وبحمده، سبحان الله العظيم، ولا حول ولا قوة إلا بالله."),
        EVENING to ("أذكار المساء" to "أمسيتَ في نعمة الله وعافيته. اللهم بك أمسينا وبك أصبحنا، وبك نحيا وبك نموت وإليك النشور."),
        NIGHT to ("ذكر قبل النوم" to "باسم الله الذي لا يضر مع اسمه شيء في الأرض ولا في السماء، وهو السميع العليم."),
        FRIDAY to ("جمعة مباركة" to "اغتسل وتطيّب وبكّر إلى المسجد، وأكثر من الصلاة على النبي ﷺ، وتحيَّن ساعة الإجابة بالدعاء. (البخاري ٨٨١، مسلم ٨٥٠، أبو داود ١٠٤٧، البخاري ٩٣٥)")
    )

    /** Moves a time out of the ±15-minute window around any prayer (to prayer + 15 min). */
    internal fun clearOfPrayers(at: Long, prayers: List<Long>): Long {
        var t = at
        repeat(2) {
            val hit = prayers.firstOrNull { t >= it - PRAYER_MARGIN_MS && t < it + PRAYER_MARGIN_MS } ?: return t
            t = hit + PRAYER_MARGIN_MS
        }
        return t
    }

    private val REMINDER_FILES = mapOf(
        MORNING to "reminder_morning.mp3",
        EVENING to "reminder_evening.mp3",
        NIGHT to "reminder_sleep.mp3"
    )

    fun enabled(repo: DesktopRepository): Boolean = repo.syncMeta(KEY_ENABLED) != "0"
    fun setEnabled(repo: DesktopRepository, value: Boolean) = repo.putSyncMeta(KEY_ENABLED, if (value) "1" else "0")
    fun soundEnabled(repo: DesktopRepository): Boolean = repo.syncMeta(KEY_SOUND) != "0"
    fun setSoundEnabled(repo: DesktopRepository, value: Boolean) = repo.putSyncMeta(KEY_SOUND, if (value) "1" else "0")

    data class CustomAlarm(val itemId: Int, val minutesOfDay: Int)

    fun customAlarms(repo: DesktopRepository): List<CustomAlarm> =
        (repo.syncMeta(KEY_CUSTOM) ?: "").split(';').mapNotNull { part ->
            val id = part.substringBefore('=').toIntOrNull() ?: return@mapNotNull null
            val hm = part.substringAfter('=', "")
            val h = hm.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
            val m = hm.substringAfter(':', "").toIntOrNull() ?: return@mapNotNull null
            if (h !in 0..23 || m !in 0..59) return@mapNotNull null
            CustomAlarm(id, h * 60 + m)
        }

    fun alarmFor(repo: DesktopRepository, itemId: Int): CustomAlarm? =
        customAlarms(repo).firstOrNull { it.itemId == itemId }

    fun setCustomAlarm(repo: DesktopRepository, itemId: Int, hour: Int, minute: Int) {
        val rest = customAlarms(repo).filterNot { it.itemId == itemId }
        saveCustom(repo, rest + CustomAlarm(itemId, hour * 60 + minute))
    }

    fun removeCustomAlarm(repo: DesktopRepository, itemId: Int) {
        saveCustom(repo, customAlarms(repo).filterNot { it.itemId == itemId })
    }

    private fun saveCustom(repo: DesktopRepository, alarms: List<CustomAlarm>) =
        repo.putSyncMeta(KEY_CUSTOM, alarms.joinToString(";") { "${it.itemId}=${it.minutesOfDay / 60}:${"%02d".format(it.minutesOfDay % 60)}" })

    /** Prayer-anchored fire times for today (millis), same anchors as Android. */
    private fun momentTimes(repo: DesktopRepository): Map<String, Long> {
        val zone = ZoneId.systemDefault()
        val date = LocalDate.now()
        val lat = repo.syncMeta("pref_prayer_lat")?.toDoubleOrNull() ?: 30.0444
        val lon = repo.syncMeta("pref_prayer_lon")?.toDoubleOrNull() ?: 31.2357
        val times = runCatching {
            desktopPrayerTimes(lat, lon, date, repo.syncMeta("pref_prayer_method") ?: "EGYPTIAN", repo.syncMeta("pref_prayer_hanafi") == "1")
        }.getOrNull() ?: return emptyMap()
        val out = linkedMapOf(
            MORNING to clearOfPrayers(times[0] + 20 * 60_000L, times),
            EVENING to clearOfPrayers(times[3] + 10 * 60_000L, times),
            NIGHT to clearOfPrayers(times[4] + NIGHT_AFTER_ISHA_MINUTES * 60_000L, times)
        )
        // Fridays only: 45 minutes after Fajr, same as Android.
        if (date.dayOfWeek == java.time.DayOfWeek.FRIDAY) out[FRIDAY] = clearOfPrayers(times[0] + 45 * 60_000L, times)
        return out
    }

    fun tick(repo: DesktopRepository, notify: (title: String, body: String) -> Unit) {
        if (!enabled(repo)) return
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toString()
        for ((key, at) in momentTimes(repo)) {
            if (now < at || now > at + CATCH_UP_WINDOW_MS) continue
            if (repo.syncMeta(KEY_LAST + key) == today) continue
            repo.putSyncMeta(KEY_LAST + key, today)
            val (title, body) = TEXTS.getValue(key)
            notify(title, body)
            if (soundEnabled(repo)) REMINDER_FILES[key]?.let { speak(it) }
        }
        // Custom alarms fire at their minute, or on open within the same catch-up window.
        val minsNow = LocalTime.now().hour * 60 + LocalTime.now().minute
        for (alarm in customAlarms(repo)) {
            if (repo.syncMeta("$KEY_LAST-custom-${alarm.itemId}") == today) continue
            val diff = minsNow - alarm.minutesOfDay
            if (diff < 0 || diff > 90) continue
            repo.putSyncMeta("$KEY_LAST-custom-${alarm.itemId}", today)
            val item = QuranAdhkarData.adhkar?.items?.firstOrNull { it.id == alarm.itemId } ?: continue
            notify("ذكر مجدول", item.text.take(80))
            if (soundEnabled(repo)) {
                val morning = LocalTime.now().hour < 15
                speak(AdhkarAudioDesktop.fileName(item.id, morning))
            }
        }
    }

    /** Downloads the clip if needed (verified), then plays it once on a daemon thread. */
    @Volatile private var speaking = false
    private fun speak(name: String) {
        if (speaking) return
        speaking = true
        Thread {
            try {
                val catalog = AdhkarAudioDesktop.fetchCatalog() ?: return@Thread
                val entry = catalog.files[name] ?: return@Thread
                if (!AdhkarAudioDesktop.download(entry)) return@Thread
                PcmAudio(AdhkarAudioDesktop.localFile(name)).playToEnd()
            } finally {
                speaking = false
            }
        }.apply { isDaemon = true; this.name = "dhikr-reminder-voice" }.start()
    }
}
