package com.focusstudy.poc

/**
 * مطابقة رد المستخدم الصوتي مع نص الذكر (للأذكار التفاعلية). نقية بلا أندرويد
 * كي تُختبر. التطبيع: حذف التشكيل والتطويل، توحيد الألف والياء والتاء المربوطة.
 * تسامح بسيط (فرق حرف واحد في الكلمات الطويلة) لأن المحرك قد يخطئ حرفًا.
 */
internal object DhikrMatcher {
    private val marks = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")

    fun normalize(text: String): String = marks.replace(text, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا')
        .replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
        .replace(Regex("\\s+"), " ").trim()

    private fun tokens(text: String) = normalize(text).split(' ').filter { it.isNotEmpty() }

    private fun close(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 4 || b.length < 4) return false
        return editDistance(a, b) <= 1
    }

    private fun editDistance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /** نسبة كلمات الذكر الموجودة في [heard] (0..1). تُستعمل أول 8 كلمات من الذكر الطويل. */
    fun score(dhikr: String, heard: String): Double {
        val want = tokens(dhikr).take(8)
        if (want.isEmpty()) return 0.0
        val got = tokens(heard)
        if (got.isEmpty()) return 0.0
        val pool = got.toMutableList()
        var hit = 0
        for (w in want) {
            val i = pool.indexOfFirst { close(w, it) }
            if (i >= 0) { hit++; pool.removeAt(i) }
        }
        return hit.toDouble() / want.size
    }

    /** يُحسب ردًّا صحيحًا إذا طابق 60% على الأقل من كلمات الذكر. */
    fun isReply(dhikr: String, heard: String, threshold: Double = 0.6): Boolean =
        score(dhikr, heard) >= threshold

    /** عدد مرات التكرار المسموعة داخل جملة واحدة (مثل «سبحان الله سبحان الله سبحان الله»). */
    fun repeats(dhikr: String, heard: String): Int {
        val want = tokens(dhikr).take(8)
        if (want.isEmpty()) return 0
        val got = tokens(heard)
        var count = 0
        var i = 0
        while (i + want.size <= got.size) {
            val ok = want.indices.all { close(want[it], got[i + it]) }
            if (ok) { count++; i += want.size } else i++
        }
        return count
    }
}
