package com.focusstudy.poc

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * خطوة «أفكّرك امتى؟» المشتركة بعد قرار أحمد (2026-12-05): لا إزاحات ثابتة ولا افتراضي —
 * المستخدم يختار يوم التذكير ووقته بدقة، و«بدون تذكير» هو الحياد. التذكير يُخزن كوقت مطلق
 * في [GeneralReminderStore] مربوطًا برقم الموعد، فلو الموعد اتمسح أو اتنقل التذكير بيتمسح
 * أو بيتنقل معاه. التذكيرات المحفوظة قبل هذا التغيير كانت تُخزن وقتًا مطلقًا أصلًا،
 * فلا ترحيل عليها. المنطق هنا خالص (من غير Android) عشان يتختبر.
 */
internal object EventReminderPlan {

    private val displayFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", Locale.forLanguageTag("ar-EG")).arabicDigits()

    /** صيغة عرض موعد التذكير في الحوار وعلى بطاقة الموعد. */
    fun displayLabel(at: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(at).atZone(zone).format(displayFormat)

    /** التذكير لازم يكون لسه جاي وفي بداية الموعد أو قبلها (قرار مسجّل: التحقق محفوظ). */
    fun validate(reminderAt: Long, startsAt: Long, now: Long): Boolean =
        reminderAt in (now + 1)..startsAt

    /** نص الإشعار: «بعد ساعتين: …» حسب الفارق بين وقت التذكير وبداية الموعد. */
    fun text(title: String, reminderAt: Long, startsAt: Long): String {
        val diffMin = ((startsAt - reminderAt) / 60_000L).toInt().coerceAtLeast(0)
        if (diffMin <= 0) return "موعدك دلوقتي: $title"
        val span = when {
            diffMin % 1440 == 0 -> arabicCount(diffMin / 1440, "يوم", "يومين", "أيام")
            diffMin % 60 == 0 -> arabicCount(diffMin / 60, "ساعة", "ساعتين", "ساعات")
            else -> arabicCount(diffMin, "دقيقة", "دقيقتين", "دقائق")
        }
        return "بعد $span: $title"
    }

    /** «يوم / يومين / 3 أيام / 11 يومًا»... قواعد العدد العربية: مفرد، مثنى، 3-10 جمع، 11+ مفرد منصوب. */
    private fun arabicCount(n: Int, one: String, two: String, few: String): String = when {
        n == 1 -> one
        n == 2 -> two
        n in 3..10 -> "$n $few"
        else -> "$n ${one}ً"
    }
}
