package com.focusstudy.poc

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * نتيجة أمر منفّذ من المحلل المحلي: فعل يُنفَّذ (أو null لسؤال توضيحي)
 * ونص الرد ورقاقات اختيارية.
 */
internal data class CommandResult(
    val action: AssistantAction?,
    val text: String,
    val chips: List<String> = emptyList()
)

/**
 * محلل أوامر محلي (بلا شبكة وبلا مفتاح) يوسّع ما يقدر عليه المساعد: العادات،
 * المزاج، المصروف والدخل، السعرات، تعديل المهام (تأجيل / إعادة تسمية / مسح بتأكيد)
 * وفتح أي شاشة. كل المطابقة على نص مطبَّع ([AssistantEngine.normalizeArabic]).
 * القواعد ضيقة عمدًا (أفعال ماضية وأسماء صريحة) حتى لا تخطف رسائل المهام العادية.
 */
internal object AssistantCommandParser {

    fun parse(
        originalLower: String,
        lower: String,
        snapshot: AssistantSnapshot,
        today: LocalDate,
        zone: ZoneId
    ): CommandResult? {
        confirmDelete(lower, snapshot)?.let { return it }
        startAdhkar(lower)?.let { return it }
        openScreen(lower)?.let { return it }
        addHabit(originalLower, lower, snapshot)?.let { return it }
        logMood(lower)?.let { return it }
        calories(originalLower, lower)?.let { return it }
        money(originalLower, lower)?.let { return it }
        taskEdits(originalLower, lower, snapshot, today, zone)?.let { return it }
        logHabit(lower, snapshot)?.let { return it }
        logLesson(lower, snapshot)?.let { return it }
        return null
    }

    // ---------- أدوات مشتركة ----------

    internal fun westernDigits(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            sb.append(
                when (ch) {
                    in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                    in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                    '\u066B' -> '.'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    private val numberWords = mapOf(
        "عشره" to 10.0, "عشرين" to 20.0, "تلاتين" to 30.0, "ثلاثين" to 30.0, "اربعين" to 40.0,
        "خمسه" to 5.0, "خمسين" to 50.0, "ستين" to 60.0, "سبعين" to 70.0, "تمانين" to 80.0,
        "ثمانين" to 80.0, "تسعين" to 90.0, "ميه" to 100.0, "مايه" to 100.0, "ميتين" to 200.0,
        "تلتمايه" to 300.0, "الف" to 1000.0, "الفين" to 2000.0
    )

    /** أول رقم في النص (أرقام عربية أو غربية أو كلمة رقم شائعة)، أو null. */
    internal fun firstNumber(text: String): Double? {
        val digits = westernDigits(text)
        val match = Regex("(\\d+(?:[.,]\\d+)?)").find(digits)
        if (match != null) return match.value.replace(',', '.').toDoubleOrNull()
        for (token in text.split(Regex("\\s+"))) {
            numberWords[token]?.let { return it }
        }
        return null
    }

    private fun hasAny(lower: String, words: Collection<String>): Boolean = words.any { lower.contains(it) }

    private fun tokens(text: String): List<String> =
        text.split(Regex("[\\s،,.!؟?]+")).filter { it.isNotBlank() }

    private fun norm(text: String): String = AssistantEngine.normalizeArabic(text.lowercase())

    /** يزيل كلمات الأمر والكلمات الوظيفية ويبقي ما يصلح اسمًا. */
    private fun strip(text: String, words: Set<String>): String =
        tokens(text).filter { norm(it) !in words }.joinToString(" ").trim()

    /** المهام المفتوحة التي يطابق عنوانها كلام المستخدم، الأوضح أولًا. */
    internal fun matchTasks(lower: String, tasks: List<AssistantTaskRef>): List<AssistantTaskRef> {
        val full = tasks.filter { t ->
            val title = norm(t.title)
            title.length >= 2 && lower.contains(title)
        }
        if (full.isNotEmpty()) {
            val best = full.maxOf { norm(it.title).length }
            return full.filter { norm(it.title).length == best }
        }
        val scored = tasks.mapNotNull { t ->
            val words = tokens(norm(t.title)).filter { it.length >= 3 }
            if (words.isEmpty()) return@mapNotNull null
            val hits = words.count { lower.contains(it) }
            if (hits >= 1 && hits * 2 >= words.size) t to hits else null
        }
        if (scored.isEmpty()) return emptyList()
        val top = scored.maxOf { it.second }
        return scored.filter { it.second == top }.map { it.first }
    }

    private fun ambiguous(verb: String, candidates: List<AssistantTaskRef>): CommandResult =
        CommandResult(
            action = null,
            text = "أنهي مهمة تقصد؟",
            chips = candidates.take(4).map { "$verb ${it.title}" }
        )

    // ---------- فتح الشاشات ----------

    private val openVerbs = listOf("افتح", "وديني", "روح", "خدني", "فتح", "وريني", "ورني", "اعرض")

    private val screens = listOf(
        Triple(listOf("مواقيت الصلاه", "اوقات الصلاه", "مواعيد الصلاه", "مواقيت الصلاة"), "prayer_times", "مواقيت الصلاة"),
        Triple(listOf("التقويم", "الكالندر"), "calendar", "التقويم"),
        Triple(listOf("الاذكار", "اذكار"), "adhkar", "الأذكار"),
        Triple(listOf("اهدافي", "الاهداف"), "goals", "الأهداف"),
        Triple(listOf("حياتي", "العادات", "الصحه", "تتبع الفلوس"), "life", "حياتي"),
        Triple(listOf("الاعدادات", "التخصيص", "الإعدادات"), "settings", "الإعدادات"),
        Triple(listOf("الاشعارات", "الإشعارات"), "notifications", "الإشعارات"),
        Triple(listOf("التحديثات", "اخر نسخه", "تحديث التطبيق"), "updates", "التحديثات"),
        Triple(listOf("المهارات"), "skills", "المهارات"),
        Triple(listOf("مهامي", "قايمه المهام", "قائمه المهام"), "tasks", "مهامي")
    )

    /** «منظّم، ابدأ الأذكار»: يفتح الأذكار ويبدأ وضع «ردّد معي» (الصوت محليًا فقط، وإلا استماع عادي). */
    private fun startAdhkar(lower: String): CommandResult? {
        if (!lower.contains("اذكار")) return null
        if (!hasAny(lower, listOf("ابدا", "نبدا", "شغل", "يلا", "ردد", "سمعني"))) return null
        return CommandResult(
            AssistantAction.OpenScreen("adhkar_start", "الأذكار"),
            "يلا نبدأ الأذكار. هقرأ الذكر وانت رد عليّا، وأنا بعدّ ردودك."
        )
    }

    private fun openScreen(lower: String): CommandResult? {
        if (!hasAny(lower, openVerbs)) return null
        for ((keys, route, label) in screens) {
            if (keys.any { lower.contains(norm(it)) }) {
                return CommandResult(AssistantAction.OpenScreen(route, label), "فتحت لك «$label».")
            }
        }
        return null
    }

    // ---------- العادات ----------

    private val addVerbs = setOf("ضيف", "اضف", "اضيف", "ضيفي", "اعمل", "انشئ", "ابدا", "سجل", "حط")
    private val habitFillers = setOf("عاده", "جديده", "لي", "اسمها", "باسم", "عندي", "من", "فضلك")

    private fun addHabit(original: String, lower: String, snapshot: AssistantSnapshot): CommandResult? {
        if (!lower.contains("عاده") && !lower.contains("عادات")) return null
        val startsWithAdd = addVerbs.any { lower.startsWith(it) } || lower.startsWith("عايز عاده") || lower.startsWith("عايزه عاده")
        if (!startsWithAdd) return null
        if (hasAny(lower, listOf("امس", "الغي", "احذف"))) return null
        val name = strip(original, addVerbs + habitFillers + setOf("عايز", "عايزه", "اضافه", "جديد")).trim()
        if (name.length < 2) {
            return CommandResult(null, "اسم العادة إيه؟ مثلًا «ضيف عادة شرب مياه».")
        }
        val exists = snapshot.context.habitNames.values.any { norm(it) == norm(name) }
        if (exists) return CommandResult(null, "عندك عادة «$name» أصلًا.")
        return CommandResult(AssistantAction.AddHabit(name), "أضفت عادة «$name». هتلاقيها في «حياتي».")
    }

    private val doneVerbs = listOf("سجل", "خلصت", "عملت", "تمت", "انجزت", "اتممت", "خلصنا", "عملتها", "خلصتها")

    private fun logHabit(lower: String, snapshot: AssistantSnapshot): CommandResult? {
        val habits = snapshot.context.habitNames
        if (habits.isEmpty()) return null
        if (!hasAny(lower, doneVerbs)) return null
        val mentionsHabitWord = lower.contains("عاده")
        // لو الكلام ينطبق على مهمة مفتوحة، المهام لها أولوية (بلا كلمة «عادة»).
        if (!mentionsHabitWord && matchTasks(lower, snapshot.openTasks).isNotEmpty()) return null
        val matches = habits.filter { (_, name) ->
            val n = norm(name)
            n.length >= 2 && lower.contains(n)
        }
        if (matches.isEmpty()) {
            if (mentionsHabitWord) {
                return CommandResult(
                    null,
                    "أنهي عادة سجّلتها؟",
                    chips = habits.values.take(4).map { "سجلت عادة $it" }
                )
            }
            return null
        }
        if (matches.size > 1) {
            val best = matches.maxOf { norm(it.value).length }
            val top = matches.filter { norm(it.value).length == best }
            if (top.size > 1) {
                return CommandResult(null, "أنهي عادة؟", chips = top.values.take(4).map { "سجلت عادة $it" })
            }
            val (id, name) = top.entries.first()
            return CommandResult(AssistantAction.LogHabit(id, name), "سجّلت عادة «$name» النهاردة. كمّل كده!")
        }
        val (id, name) = matches.entries.first()
        return CommandResult(AssistantAction.LogHabit(id, name), "سجّلت عادة «$name» النهاردة. كمّل كده!")
    }

    // ---------- دروس الكورسات ----------

    private fun logLesson(lower: String, snapshot: AssistantSnapshot): CommandResult? {
        val trigger = (lower.contains("درس") || lower.contains("حصة") || lower.contains("حصه")) &&
            hasAny(lower, listOf("خلصت", "سجلت", "سجل", "اتفرجت", "ذاكرت", "خلص"))
        if (!trigger) return null
        val courses = snapshot.context.courseNames
        if (courses.isEmpty()) return CommandResult(null, "لسه ما عندكش كورسات. ضيف أول كورس من شاشة «كورساتي» وبعدين قول لي خلصت درس.")
        val matches = courses.filter { (_, name) ->
            val n = norm(name)
            n.isNotBlank() && (lower.contains(n) || n.split(" ").any { it.length > 2 && lower.contains(it) })
        }
        if (matches.size > 1) {
            return CommandResult(null, "أنهي كورس؟", chips = matches.values.take(4).map { "خلصت درس $it" })
        }
        val (id, name) = matches.entries.firstOrNull()
            ?: run {
                // No name mentioned: the nearest course is the natural default.
                if (snapshot.nextCourseId > 0 && snapshot.nextCourseTitle != null) {
                    return CommandResult(
                        AssistantAction.LogLesson(snapshot.nextCourseId, snapshot.nextCourseTitle),
                        "سجّلت درس في «${snapshot.nextCourseTitle}»."
                    )
                }
                return CommandResult(null, "درس في أنهي كورس؟", chips = courses.values.take(4).map { "خلصت درس $it" })
            }
        return CommandResult(AssistantAction.LogLesson(id, name), "سجّلت درس في «$name».")
    }

    // ---------- المزاج ----------

    private fun logMood(lower: String): CommandResult? {
        val trigger = lower.contains("مزاج") || lower.contains("حاسس") || lower.contains("حاسه ب")
        if (!trigger) return null
        if (lower.contains("ايه") || lower.contains("كام") || lower.contains("؟") || lower.contains("?")) {
            if (firstNumber(lower) == null) return null
        }
        val level: Int? = when {
            hasAny(lower, listOf("زفت", "وحش جدا", "سيء جدا", "سيئ جدا", "مكتئب", "مدمر")) -> 1
            hasAny(lower, listOf("مش كويس", "مش حلو", "مش تمام", "وحش", "سيء", "سيئ", "زعلان", "تعبان", "متضايق", "ضايق", "حزين")) -> 2
            hasAny(lower, listOf("نص نص", "عادي", "ماشي")) -> 3
            hasAny(lower, listOf("ممتاز", "رائع", "فل", "سعيد جدا", "مبسوط جدا", "احسن حاجه")) -> 5
            hasAny(lower, listOf("كويس", "حلو", "جيد", "تمام", "مبسوط", "راضي", "سعيد", "منبسط")) -> 4
            else -> {
                val n = firstNumber(lower)?.toInt()
                if (n != null && n in 1..5) n else null
            }
        }
        if (level == null) return null
        val label = listOf("", "سيئ جدًا", "سيئ", "عادي", "جيد", "ممتاز")[level]
        val reply = when {
            level <= 2 -> "سجّلت مزاجك النهاردة: $label. ربنا يعدّلها، لو عايز أرتّب لك يوم خفيف قولي."
            level == 3 -> "سجّلت مزاجك النهاردة: $label."
            else -> "سجّلت مزاجك النهاردة: $label. الله ينوّر!"
        }
        return CommandResult(AssistantAction.LogMood(level), reply)
    }

    // ---------- السعرات ----------

    private val eatVerbs = setOf("اكلت", "كلت", "تناولت", "شربت", "فطرت", "اتغديت", "اتعشيت", "اكلنا")

    private fun calories(original: String, lower: String): CommandResult? {
        if (!hasAny(lower, listOf("سعر", "كالوري", "كال ", "kcal"))) return null
        if (!eatVerbs.any { lower.contains(it) }) return null
        val digits = westernDigits(lower)
        val match = Regex("(\\d{1,5})\\s*(?:سعره|سعرات|سعر|كالوري|كال|kcal)").find(digits)
            ?: Regex("(?:سعره|سعرات|سعر|كالوري)\\s*(\\d{1,5})").find(digits)
            ?: return null
        val kcal = match.groupValues[1].toIntOrNull() ?: return null
        if (kcal !in 1..10000) return CommandResult(null, "السعرات لازم تكون بين 1 و10000.")
        val nameWords = eatVerbs + setOf(
            "حوالي", "تقريبا", "فيها", "فيه", "ب", "سعره", "سعرات", "سعر", "كالوري", "كال", "kcal", "وجبه", "من", "النهارده", "انا"
        )
        val cleaned = westernDigits(original).replace(Regex("\\d+"), " ")
        val name = strip(cleaned, nameWords).ifBlank { "وجبة" }.take(40)
        return CommandResult(
            AssistantAction.AddCalories(name, kcal),
            "سجّلت «$name» — $kcal سعرة النهاردة."
        )
    }

    // ---------- المصروف والدخل ----------

    private val expenseVerbs = listOf("صرفت", "دفعت", "اشتريت", "خسرت", "اتصرف", "خرجت فلوس", "دفعنا", "صرفنا")
    private val incomeVerbs = listOf("قبضت", "استلمت", "اتقبضت", "اتحول لي", "حولولي", "كسبت", "جالي")

    private fun money(original: String, lower: String): CommandResult? {
        val isExpense = hasAny(lower, expenseVerbs)
        val isIncome = hasAny(lower, incomeVerbs)
        if (!isExpense && !isIncome) return null
        if (hasAny(lower, listOf("سعر", "كالوري")) && eatVerbs.any { lower.contains(it) }) return null
        val amount = firstNumber(lower) ?: return null
        if (amount <= 0.0 || amount > 10_000_000.0) return CommandResult(null, "المبلغ ده مش منطقي، اكتبه تاني.")
        val income = isIncome && !isExpense
        val digits = westernDigits(original)
        val afterOn = Regex("(?:^|\\s)(?:على|عشان|في|لـ|ل)\\s+(.+)$").find(digits)?.groupValues?.get(1).orEmpty()
        val category = strip(
            afterOn.replace(Regex("\\d+(?:[.,]\\d+)?"), " "),
            setOf("جنيه", "جنيها", "ج", "egp", "مبلغ", "حوالي", "تقريبا", "النهارده", "ال")
        ).take(30).ifBlank { if (income) "دخل" else "عام" }
        val amountText = if (amount == amount.toLong().toDouble()) amount.toLong().toString() else amount.toString()
        val reply = if (income) {
            "سجّلت دخل $amountText جنيه ($category). هتلاقيه في «حياتي» ← فلوسي."
        } else {
            "سجّلت مصروف $amountText جنيه على $category. هتلاقيه في «حياتي» ← فلوسي."
        }
        return CommandResult(AssistantAction.AddMoney(income, amount, category, category), reply)
    }

    // ---------- تعديل المهام ----------

    private val postponeVerbs = listOf("اجل", "تاجيل", "ازاح", "غير موعد", "غيري موعد", "انقل موعد", "حرك موعد", "اجلي")
    private val deleteVerbs = listOf("امسح", "احذف", "شيل", "مسح", "الغي مهمه", "الغي المهمه")
    private val renameVerbs = listOf("غير اسم", "غيري اسم", "عدل اسم", "عدل مهمه", "سمي", "بدل اسم")

    private fun confirmDelete(lower: String, snapshot: AssistantSnapshot): CommandResult? {
        val prefix = "اكد مسح "
        if (!lower.startsWith(prefix)) return null
        val rest = lower.removePrefix(prefix).trim()
        val task = snapshot.openTasks.firstOrNull { norm(it.title) == rest }
            ?: return CommandResult(null, "ما لقيتش المهمة دي، يمكن اتمسحت أو اتغيّر اسمها.")
        return CommandResult(AssistantAction.DeleteTask(task.id, task.title), "مسحت المهمة «${task.title}».")
    }

    private fun taskEdits(
        original: String,
        lower: String,
        snapshot: AssistantSnapshot,
        today: LocalDate,
        zone: ZoneId
    ): CommandResult? {
        val tasks = snapshot.openTasks
        val isPostpone = hasAny(lower, postponeVerbs)
        val isDelete = hasAny(lower, deleteVerbs) && !lower.contains("ورد")
        val isRename = hasAny(lower, renameVerbs)
        if (!isPostpone && !isDelete && !isRename) return null
        // «امسح» كلمة عامة: لازم نطابق مهمة أو نذكر كلمة «مهمة» صراحة.
        val matched = matchTasks(lower, tasks)
        if (matched.isEmpty()) {
            if (isPostpone || lower.contains("مهمه")) {
                val verb = if (isPostpone) "أجّل" else if (isRename) "غيّر اسم" else "امسح"
                if (tasks.isEmpty()) return CommandResult(null, "مفيش مهام مفتوحة دلوقتي.")
                return CommandResult(null, "أنهي مهمة تقصد؟", chips = tasks.take(4).map { "$verb ${it.title}" })
            }
            return null
        }
        if (matched.size > 1) {
            val verb = if (isPostpone) "أجّل" else if (isRename) "غيّر اسم" else "امسح"
            return ambiguous(verb, matched)
        }
        val task = matched.first()
        if (isRename) {
            val split = Regex("\\s(?:الى|إلى|الي|إلي|ل)\\s+(.+)$").find(original) ?: return CommandResult(
                null,
                "قولي الاسم الجديد: «غيّر اسم مهمة ${task.title} إلى ...»."
            )
            val newTitle = split.groupValues[1].trim()
            if (newTitle.length < 2) return CommandResult(null, "الاسم الجديد قصير، اكتبه تاني.")
            return CommandResult(
                AssistantAction.RenameTask(task.id, task.title, newTitle),
                "غيّرت اسم المهمة من «${task.title}» إلى «$newTitle»."
            )
        }
        if (isDelete) {
            return CommandResult(
                action = null,
                text = "متأكد إنك عايز تمسح «${task.title}»؟ المسح مش بيترجع.",
                chips = listOf("أكّد مسح ${task.title}", "لأ، سيبها")
            )
        }
        // تأجيل
        val (date, hour, minute, label) = postponeTarget(original, lower, today)
        val time = if (hour != null) LocalTime.of(hour, minute) else LocalTime.of(23, 59)
        val dueAt = LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()
        val timeLabel = if (hour != null) " الساعة ${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}" else ""
        return CommandResult(
            AssistantAction.RescheduleTask(task.id, task.title, dueAt),
            "أجّلت «${task.title}» إلى $label$timeLabel."
        )
    }

    private data class Target(val date: LocalDate, val hour: Int?, val minute: Int, val label: String)

    private fun postponeTarget(original: String, lower: String, today: LocalDate): Target {
        val digits = westernDigits(lower)
        val parsed = runCatching { QuickCaptureParser.parse(original, today) }.getOrNull()
        val parsedDate: LocalDate? = parsed?.date
        val rel = Regex("بعد\\s+(\\d+)\\s+(يوم|ايام|اسبوع|اسابيع)").find(digits)
        var date: LocalDate? = null
        var label = ""
        when {
            lower.contains("بعد بكره") || lower.contains("بعد بكرة") || lower.contains("بعد يومين") || lower.contains("بعد غد") -> {
                date = today.plusDays(2); label = "بعد بكرة"
            }
            rel != null -> {
                val n = rel.groupValues[1].toLongOrNull() ?: 1L
                val days = if (rel.groupValues[2].startsWith("اسبوع") || rel.groupValues[2].startsWith("اسابيع")) n * 7 else n
                date = today.plusDays(days.coerceIn(1, 365)); label = "بعد $n ${rel.groupValues[2]}"
            }
            lower.contains("الاسبوع الجاي") || lower.contains("الاسبوع القادم") || lower.contains("الاسبوع الجاى") || lower.contains("اسبوع") && lower.contains("جاي") -> {
                date = today.plusDays(7); label = "الأسبوع الجاي"
            }
            parsedDate != null -> {
                date = parsedDate
                label = when (parsedDate) {
                    today -> "النهاردة"
                    today.plusDays(1) -> "بكرة"
                    else -> parsedDate.toString()
                }
            }
            lower.contains("النهارده") || lower.contains("انهارده") -> { date = today; label = "النهاردة" }
        }
        val finalDate = date ?: today.plusDays(1)
        if (date == null) label = "بكرة"
        return Target(finalDate, parsed?.hour, parsed?.minute ?: 0, label)
    }
}
