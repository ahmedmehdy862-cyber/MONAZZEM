package com.focusstudy.poc.desktop

/**
 * خيار إرسال سجل الصلاة مع المزامنة المشفّرة. مطفأ افتراضيًا: ما لم يفعّله المستخدم لا يُبنى
 * ولا يُرسل ولا يُسحب ولا يُطبَّق أي سجل صلاة. صيغة السلك مطابقة لأندرويد:
 * `slot:status:cg` مفصولة بفواصل، مرتبة بمفتاح الصلاة.
 */
internal object PrayerLogSyncDesktop {
    const val KEY = "pref_sync_prayer_log"

    /** نفس نص أندرويد (PrayerLogSyncText.SCREEN_NOTE_OFF) بعد موافقة أحمد. */
    const val SCREEN_NOTE_OFF = "سجل الصلاة محفوظ على هذا الجهاز فقط، ولا ينتقل إلى جهاز آخر إلا إن فعّلت إرساله مع المزامنة."

    fun isEnabled(repo: DesktopRepository): Boolean = repo.syncMeta(KEY) == "1"

    fun setEnabled(repo: DesktopRepository, on: Boolean) = repo.putSyncMeta(KEY, if (on) "1" else "0")

    fun encode(entries: Map<String, Pair<String, Boolean>>): String =
        entries.toSortedMap().entries.joinToString(",") { (slot, e) -> "$slot:${e.first}:${if (e.second) 1 else 0}" }

    fun decode(text: String): Map<String, Pair<String, Boolean>> {
        val out = LinkedHashMap<String, Pair<String, Boolean>>()
        for (part in text.split(',')) {
            val bits = part.split(':')
            if (bits.size != 3) continue
            out[bits[0]] = bits[1] to (bits[2] == "1")
        }
        return out
    }
}
