package com.focusstudy.poc.desktop

/**
 * مُحلّل JSON صغير لسطح المكتب — org.json غير متاح خارج أندرويد، ولا نريد اعتمادًا جديدًا
 * لمجرد خلاصة المتجر (بند ٤). يكفي صيغة ملفات المتجر: كائنات ومصفوفات ونصوص وأرقام
 * وقيم منطقية وnull، بلا محاولة لتغطية ما هو أعم. كل استعلام عن خطأ يرمي
 * IllegalArgumentException برسالة واضحة.
 */
internal object JsonMini {

    fun parse(text: String): Any? = Parser(text).parseRoot()

    @Suppress("UNCHECKED_CAST")
    fun obj(value: Any?): Map<String, Any?> =
        value as? Map<String, Any?> ?: throw IllegalArgumentException("متوقع كائن JSON")

    @Suppress("UNCHECKED_CAST")
    fun arr(value: Any?): List<Any?> =
        value as? List<Any?> ?: throw IllegalArgumentException("متوقع مصفوفة JSON")

    fun str(value: Any?): String =
        value as? String ?: throw IllegalArgumentException("متوقع نص JSON")

    fun num(value: Any?): Double =
        (value as? Double) ?: throw IllegalArgumentException("متوقع رقم JSON")

    fun bool(value: Any?): Boolean =
        (value as? Boolean) ?: throw IllegalArgumentException("متوقع قيمة منطقية JSON")

    private class Parser(private val s: String) {
        private var i = 0

        fun parseRoot(): Any? {
            val v = value()
            ws()
            if (i != s.length) throw IllegalArgumentException("بقايا بعد نهاية JSON عند $i")
            return v
        }

        private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

        private fun expect(c: Char) {
            ws()
            if (i >= s.length || s[i] != c) throw IllegalArgumentException("متوقع '$c' عند $i")
            i++
        }

        private fun value(): Any? {
            ws()
            if (i >= s.length) throw IllegalArgumentException("نهاية مبكرة للنص")
            return when (s[i]) {
                '{' -> map()
                '[' -> list()
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) throw IllegalArgumentException("قيمة غير معروفة عند $i")
            i += word.length
            return v
        }

        private fun map(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            ws()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                ws()
                val key = string()
                expect(':')
                out[key] = value()
                ws()
                when {
                    i < s.length && s[i] == ',' -> i++
                    i < s.length && s[i] == '}' -> { i++; return out }
                    else -> throw IllegalArgumentException("متوقع , أو } عند $i")
                }
            }
        }

        private fun list(): List<Any?> {
            expect('[')
            val out = mutableListOf<Any?>()
            ws()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out += value()
                ws()
                when {
                    i < s.length && s[i] == ',' -> i++
                    i < s.length && s[i] == ']' -> { i++; return out }
                    else -> throw IllegalArgumentException("متوقع , أو ] عند $i")
                }
            }
        }

        private fun string(): String {
            ws()
            if (i >= s.length || s[i] != '"') throw IllegalArgumentException("متوقع نص عند $i")
            i++
            val out = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return out.toString()
                    '\\' -> {
                        if (i >= s.length) break
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw IllegalArgumentException("تهريب unicode ناقص عند $i")
                                out.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw IllegalArgumentException("تهريب غير معروف: \\$e")
                        }
                    }
                    else -> out.append(c)
                }
            }
            throw IllegalArgumentException("نص غير منتهٍ")
        }

        private fun number(): Double {
            ws()
            val start = i
            if (i < s.length && s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == 'e' || s[i] == 'E' || s[i] == '+' || s[i] == '-')) i++
            if (start == i) throw IllegalArgumentException("متوقع رقم عند $i")
            return s.substring(start, i).toDoubleOrNull()
                ?: throw IllegalArgumentException("رقم غير صالح عند $start")
        }
    }
}
