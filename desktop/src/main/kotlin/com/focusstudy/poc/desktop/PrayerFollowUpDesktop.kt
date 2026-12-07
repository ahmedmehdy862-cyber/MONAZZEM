package com.focusstudy.poc.desktop

import java.time.LocalDate

/**
 * تذكير تسجيل الصلاة على ويندوز: بعد ١٥ دقيقة من وقت الصلاة يظهر إشعار من أيقونة التطبيق،
 * وتظهر في قائمة الأيقونة أزرار التسجيل (في وقتها، متأخرة، فاتتني) ما دامت الصلاة غير مسجلة.
 * ملاحظة صريحة: إشعارات ويندوز هنا لا تحمل أزرارًا، فالأزرار في قائمة الأيقونة لا في الإشعار.
 */
internal object PrayerFollowUpDesktop {
    const val DELAY_MILLIS = 15 * 60_000L
    /** نافذة الإشعار بعد موعده، فالاستيقاظ المتأخر يُنبّه لكن صلاة قديمة لا تُنبّه. */
    const val WINDOW_MILLIS = 10 * 60_000L
    /** يبقى زر التسجيل في القائمة ساعتين ثم يختفي. */
    const val PENDING_MILLIS = 2 * 60 * 60_000L
    const val ENABLED_KEY = "pref_followup_enabled"

    data class Pending(val day: LocalDate, val index: Int, val name: String, val since: Long)

    fun title(name: String) = "هل صلّيت $name؟"
    fun body(name: String) = "سجّل صلاة $name من قائمة أيقونة مُنظِّم أو من سجل الصلاة."

    /** أرقام الصلوات التي حان تذكيرها الآن ولم يُرسل لها تذكير بعد. */
    fun due(dayKey: String, times: List<Long>, now: Long, notified: Set<String>): List<Int> =
        times.indices.filter { i ->
            val at = times[i] + DELAY_MILLIS
            now >= at && now < at + WINDOW_MILLIS && "$dayKey:$i" !in notified
        }

    fun stillPending(p: Pending, now: Long, logged: Boolean): Boolean = !logged && now - p.since < PENDING_MILLIS

    fun slotOf(index: Int): PrayerSlot = PrayerSlot.entries[index]
}
