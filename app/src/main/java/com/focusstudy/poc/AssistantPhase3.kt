package com.focusstudy.poc

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * المرحلة 3 من مساعد مُنظِّم (v36) — أفعال حقيقية.
 *
 * Kotlin نقي بلا Android وبلا شبكة: تحليل أوامر التعديل/التأجيل/الحذف/
 * التقسيم/العادات من نص المحادثة، وبناء خطط يوم/أسبوع من المهام
 * والأحداث الحقيقية مع كشف التعارضات. التنفيذ نفسه يتم عبر
 * [AssistantToolExecutor] والمستودعات القائمة — هذا الملف يقرر فقط
 * ماذا يُنفَّذ وبأي معاملات، ويتحقق المنسّق من النتيجة بإعادة القراءة.
 *
 * قواعد ثابتة:
 * - كل فعل يحدَّد بمعرّف داخلي (id) لا بالعنوان وحده — العنوان يُطابَق
 *   للعثور على المهمة، والتنفيذ يستخدم الـ id.
 * - لا حذف جماعي أبدًا: لا أداة له، ولا مسار في هذا الملف ينشئ واحدًا.
 * - الخطط اقتراحات فقط — لا تُنشئ مهامًا ولا تحجز وقتًا من نفسها.
 * - إيقاف جلسة التركيز غير موجود هنا عمدًا: جلسات [SessionEngine]
 *   مقفولة حتى انتهاء وقتها بلا مسار إيقاف عام (انظر تقرير المرحلة 3)؛
 *   طلب الإيقاف يُرفَض بشرح صادق في [AssistantOrchestrator].
 * - لا جداول جديدة (الفرع على DB v18).
 */

/** ملخص عادة يكفي لأفعال المساعد وعرض حالتها اليوم. */
data class HabitSummary(
    val id: Long,
    val name: String,
    val doneToday: Boolean,
    val streakDays: Int,
    val rate30d: Double
)

/** حالة جلسة تركيز شغالة — تُقرأ من [SessionEngine.active] في الشاشة. */
data class FocusStatusInfo(
    val taskTitle: String,
    val endsAtMillis: Long,
    val totalMinutes: Int,
    val remainingMinutes: Long,
    val elapsedMinutes: Long
)

/** خانة زمنية مقترحة لمهمة في خطة اليوم. */
data class PlannedSlot(
    val taskId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val minutes: Int
)

/** مهمة لم تجد وقتًا في الخطة، مع السبب الصريح. */
data class UnscheduledTask(
    val taskId: Long,
    val title: String,
    val reason: String
)

/** خطة يوم كاملة: خانات + غير مجدولة + تعارضات + فرضيات معلنة. */
data class AssistantDayPlan(
    val date: LocalDate,
    val slots: List<PlannedSlot>,
    val unscheduled: List<UnscheduledTask>,
    val conflicts: List<String>,
    val assumptions: List<String>,
    val availableMinutes: Int,
    val neededMinutes: Int
)

/** خطة أسبوع: توزيع المهام على الأيام + الأيام المثقلة + الفرضيات. */
data class AssistantWeekPlan(
    val weekStart: LocalDate,
    /** minutes per day, keyed by date. */
    val minutesPerDay: Map<LocalDate, Int>,
    val taskTitlesPerDay: Map<LocalDate, List<String>>,
    val overloadedDays: List<LocalDate>,
    val conflicts: List<String>,
    val assumptions: List<String>
)

/** سلسلة أيام متتالية تنتهي اليوم أو أمس + الأطول — من مجموعة أيام منجزة. */
object HabitStreaks {
    fun streaks(doneDays: Set<LocalDate>, today: LocalDate): Pair<Int, Int> {
        if (doneDays.isEmpty()) return 0 to 0
        var streak = 0
        var cursor = if (today in doneDays) today else today.minusDays(1)
        while (cursor in doneDays) {
            streak++
            cursor = cursor.minusDays(1)
        }
        var longest = 0
        var current = 0
        var previous: LocalDate? = null
        doneDays.sorted().forEach { day ->
            current = if (previous != null && day == previous!!.plusDays(1)) current + 1 else 1
            if (current > longest) longest = current
            previous = day
        }
        return streak to longest
    }
}

/** نتيجة تحليل نص المرحلة 3 — إما فعل، أو إجابة، أو توضيح، أو رفض، أو لا شيء. */
sealed class Phase3Parse {
    data object NotPhase3 : Phase3Parse()

    /** إجابة قراءة فقط (حالة تركيز، عادات اليوم، خطة) — بلا تنفيذ. */
    data class Answered(val text: String) : Phase3Parse()

    /** اسم غامض أو ناقص: سؤال بخيارات حقيقية من بيانات المستخدم. */
    data class Clarify(val question: String, val options: List<String>) : Phase3Parse()

    data class Refused(val reason: String) : Phase3Parse()

    /**
     * فعل تنفيذي جاهز. [confirmDetails] النص المعروض في بطاقة التأكيد
     * (قديم ← جديد، أو القائمة المفصلة للتقسيم/الحذف)، و[replyText]
     * نص النجاح بعد التحقق بإعادة القراءة.
     */
    data class Action(
        val action: AssistantAction,
        val confirmDetails: String,
        val replyText: String
    ) : Phase3Parse()
}

/**
 * محلّل أوامر المرحلة 3: يطابق الأفعال على نص مطبَّع
 * ([AssistantEngine.normalizeArabic]) وعلى لقطة المهام/العادات الحقيقية.
 * لا يخمّن: مهمة بلا اسم واضح أو باسم يطابق أكثر من مهمة تُرجَع توضيحًا.
 */
object AssistantPhase3Parser {

    private fun norm(text: String): String = AssistantEngine.normalizeArabic(text.trim().lowercase())

    /**
     * مطابقة الأفعال على مستوى التوكن لا النص الخام: «عاجلة» تحوي «اجل»
     * كجزء من الكلمة، فمطابقة نصية كانت تقرأ «عدّل الأولوية إلى عاجلة»
     * كطلب تأجيل. التوكن «اجل» وحده يعني فعل التأجيل.
     */
    private fun tokensOf(lower: String): Set<String> =
        lower.split(Regex("[\\s،,؛:]+")).filter { it.isNotBlank() }.toSet()

    private fun normalizeDigits(s: String): String {
        val sb = StringBuilder()
        for (ch in s) sb.append(
            when (ch) {
                in '٠'..'٩' -> ('0' + (ch - '٠'))
                in '۰'..'۹' -> ('0' + (ch - '۰'))
                else -> ch
            }
        )
        return sb.toString()
    }

    private fun findNumber(text: String): Int? =
        Regex("\\d+").find(normalizeDigits(text))?.value?.toIntOrNull()

    /** أطول عنوان مهمة يظهر في النص المطبَّع — null إن لم يظهر أي عنوان. */
    fun findTask(text: String, tasks: List<AssistantTaskRef>): AssistantTaskRef? {
        val lower = norm(text)
        return tasks
            .filter { lower.contains(norm(it.title)) }
            .maxByOrNull { it.title.length }
    }

    /** كل المهام التي يطابق عنوانها النص — للكشف عن الغموض. */
    fun matchingTasks(text: String, tasks: List<AssistantTaskRef>): List<AssistantTaskRef> {
        val lower = norm(text)
        return tasks.filter { lower.contains(norm(it.title)) }
    }

    private fun findHabit(text: String, habits: List<HabitSummary>): HabitSummary? {
        val lower = norm(text)
        return habits
            .filter { lower.contains(norm(it.name)) }
            .maxByOrNull { it.name.length }
    }

    /** موعد بالمللي من [QuickCaptureParser] — نهاية اليوم (23:59) إن ذُكر يوم بلا ساعة. */
    fun dueMillis(parsed: ParsedCapture, zone: ZoneId): Long? {
        val date = parsed.date ?: return null
        val time = if (parsed.hour != null) LocalTime.of(parsed.hour, parsed.minute) else LocalTime.of(23, 59)
        return LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli()
    }

    /**
     * «لبكرة» و«للخميس» توكن واحد في النص، فلا يطابقهما محلل التواريخ
     * («بكرة»/«الخميس» وحدهما) — تُفك البادئة قبل التحليل.
     */
    fun stripDatePrefixes(text: String): String {
        var out = text
        listOf(
            "لبكرة" to "بكرة", "لبكره" to "بكره", "لغدا" to "غدا",
            "للسبت" to "السبت", "للأحد" to "الأحد", "للاحد" to "الاحد",
            "للاثنين" to "الاثنين", "للإثنين" to "الإثنين",
            "للثلاثاء" to "الثلاثاء", "للأربعاء" to "الأربعاء", "للاربعاء" to "الاربعاء",
            "للخميس" to "الخميس", "للجمعة" to "الجمعة"
        ).forEach { (from, to) -> out = out.replace(from, to) }
        return out
    }

    private fun priorityFrom(text: String): Int? {
        val lower = norm(text)
        return when {
            lower.contains("عاجل") || lower.contains("عاجله") -> 3
            lower.contains("عالي") || lower.contains("عاليه") -> 2
            lower.contains("منخفض") || lower.contains("منخفضه") -> 0
            lower.contains("متوسط") || lower.contains("متوسطه") -> 1
            else -> null
        }
    }

    private fun detailOf(id: Long, details: List<ContextProvider.TaskSummary>): ContextProvider.TaskSummary? =
        details.firstOrNull { it.id == id }

    fun parse(
        text: String,
        snapshot: AssistantSnapshot,
        taskDetails: List<ContextProvider.TaskSummary>,
        habits: List<HabitSummary>,
        focus: FocusStatusInfo?,
        events: List<StudyEvent>,
        today: LocalDate,
        zone: ZoneId,
        nowMillis: Long = System.currentTimeMillis()
    ): Phase3Parse {
        val lower = norm(text)
        val tokens = tokensOf(lower)
        val openTasks = snapshot.openTasks

        // --- استعلامات قراءة فقط أولًا (لا تنفيذ ولا تأكيد) ---
        // أمر فتح صريح («افتح/اعرض/وريني… خطة اليوم») ليس استعلام
        // خطة: يُترَك للمزود فينفّذ OpenToday ويفتح الشاشة فعلًا.
        // بدونه كان الفعل ميتًا — isDayPlanQuery يجيب بنص الخطة قبل
        // وصول المزود أبدًا (كشفها اختبار openQuranAndOpenToday...).
        if (isOpenTodayCommand(lower, tokens)) return Phase3Parse.NotPhase3
        if (isFocusStatusQuery(lower)) return Phase3Parse.Answered(focusStatusText(focus, nowMillis))
        if (isHabitsQuery(lower)) return Phase3Parse.Answered(habitsTodayText(habits))
        if (isWeekPlanQuery(lower)) {
            return Phase3Parse.Answered(
                AssistantPlanner.describeWeekPlan(
                    AssistantPlanner.buildWeekPlan(taskDetails, today, zone, nowMillis)
                )
            )
        }
        if (isDayPlanQuery(lower)) {
            val plan = AssistantPlanner.buildDayPlan(taskDetails, events, today, zone, nowMillis)
            return Phase3Parse.Answered(AssistantPlanner.describeDayPlan(plan, zone))
        }

        // --- حذف مهمة: تأكيد دائم، باسم واحد محدد فقط ---
        if ("احذف" in tokens || "امسح" in tokens) {
            if (IntentRouter.isBulkDeleteRequest(text)) return Phase3Parse.NotPhase3 // يتولاه المنسّق
            val matches = matchingTasks(text, openTasks)
            if (matches.isEmpty()) {
                return if (openTasks.isEmpty()) Phase3Parse.Refused("مفيش مهام مفتوحة أحذف منها — قائمة مهامك فاضية دلوقتي.")
                else Phase3Parse.Clarify(
                    "أنهي مهمة عايز تحذفها؟",
                    openTasks.take(5).map { it.title }
                )
            }
            if (matches.size > 1) {
                return Phase3Parse.Clarify("أنهي مهمة فيهم تقصد؟", matches.map { it.title })
            }
            val task = matches.first()
            return Phase3Parse.Action(
                action = AssistantAction.DeleteTask(task.id, task.title),
                confirmDetails = "حذف مهمة «${task.title}» نهائيًا — مش هتقدر ترجعها. أكّد عشان أنفّذ، أو إلغي لو مش ده قصدك.",
                replyText = "تم حذف مهمة «${task.title}»."
            )
        }

        // --- تأجيل مهمة ---
        if ("اجل" in tokens) {
            val matches = matchingTasks(text, openTasks)
            if (matches.isEmpty()) {
                return if (openTasks.isEmpty()) Phase3Parse.Refused("مفيش مهام مفتوحة أأجل منها.")
                else Phase3Parse.Clarify("أنهي مهمة عايز تأجلها؟", openTasks.take(5).map { it.title })
            }
            if (matches.size > 1) return Phase3Parse.Clarify("أنهي مهمة فيهم تقصد؟", matches.map { it.title })
            val task = matches.first()
            val parsed = QuickCaptureParser.parse(stripDatePrefixes(text), today)
            val newDue = dueMillis(parsed, zone)
                ?: LocalDateTime.of(today.plusDays(1), LocalTime.of(23, 59)).atZone(zone).toInstant().toEpochMilli()
            val oldDue = detailOf(task.id, taskDetails)?.dueAt
            val oldText = oldDue?.let { formatDayTime(it, zone) } ?: "بلا موعد"
            return Phase3Parse.Action(
                action = AssistantAction.PostponeTask(task.id, task.title, newDue),
                confirmDetails = "تأجيل مهمة «${task.title}» من $oldText إلى ${formatDayTime(newDue, zone)}.",
                replyText = "تم تأجيل مهمة «${task.title}» إلى ${formatDayTime(newDue, zone)}."
            )
        }

        // --- تقسيم مهمة/هدف إلى مهام فرعية: اقتراح أولًا، والتأكيد ينشئها ---
        if ("قسم" in tokens) {
            val matches = matchingTasks(text, openTasks)
            if (matches.isEmpty()) {
                return if (openTasks.isEmpty()) Phase3Parse.Refused("مفيش مهام مفتوحة أقسم منها — ضيف المهمة الأول وبعدين أقسمها.")
                else Phase3Parse.Clarify("أنهي مهمة عايز تقسمها؟", openTasks.take(5).map { it.title })
            }
            if (matches.size > 1) return Phase3Parse.Clarify("أنهي مهمة فيهم تقصد؟", matches.map { it.title })
            val task = matches.first()
            val parts = (findNumber(text) ?: 3).coerceIn(2, 7)
            val titles = (1..parts).map { i -> "${task.title} — الجزء $i من $parts" }
            val listed = titles.mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n")
            return Phase3Parse.Action(
                action = AssistantAction.SplitTask(task.id, task.title, titles),
                confirmDetails = "تقسيم مهمة «${task.title}» إلى $parts مهام فرعية:\n$listed\nأكّد عشان أنشئها، أو إلغي لو عايز تقسيم مختلف.",
                replyText = "تم تقسيم مهمة «${task.title}» إلى $parts مهام فرعية."
            )
        }

        // --- تعديل مهمة: عنوان/وصف/أولوية/موعد — يعرض القديم ← الجديد للتأكيد ---
        if ("عدل" in tokens || "غير" in tokens) {
            val matches = matchingTasks(text, openTasks)
            if (matches.isEmpty()) {
                return if (openTasks.isEmpty()) Phase3Parse.Refused("مفيش مهام مفتوحة أعدّل فيها.")
                else Phase3Parse.Clarify("أنهي مهمة عايز تعدّلها؟", openTasks.take(5).map { it.title })
            }
            if (matches.size > 1) return Phase3Parse.Clarify("أنهي مهمة فيهم تقصد؟", matches.map { it.title })
            val task = matches.first()
            val detail = detailOf(task.id, taskDetails)
            // العنوان الجديد يُستخرَج فقط عند ذكر العنوان صراحةً — وإلا
            // كانت «إلى عاجلة» في «عدّل أولوية مهمة X إلى عاجلة» تُقرَأ
            // عنوانًا جديدًا بالخطأ. ويُستخرَج من النص الأصلي (لا المطبَّع)
            // فتحافظ «مراجعة» على همزتها وتائها بدل «مراجعه».
            val newTitle = if (lower.contains("عنوان") || lower.contains("سمي") || lower.contains("خلي")) {
                extractValueFromOriginal(text, listOf("عنوانها", "سميها", "سمّيها", "خليها", "إلى", "الي"))
            } else null
            val newDescription = if (lower.contains("وصف")) {
                extractValueFromOriginal(text, listOf("وصفها", "الوصف"))
            } else null
            val newPriority = if (lower.contains("اولوي")) priorityFrom(text) else null
            val parsed = QuickCaptureParser.parse(stripDatePrefixes(text), today)
            val newDue = dueMillis(parsed, zone)
            if (newTitle == null && newDescription == null && newPriority == null && newDue == null) {
                return Phase3Parse.Clarify(
                    "إيه اللي عايز تغيّره في مهمة «${task.title}»؟ العنوان، الوصف، الأولوية، ولا الموعد؟",
                    listOf("غيّر العنوان", "غيّر الأولوية", "غيّر الموعد", "غيّر الوصف")
                )
            }
            val changes = ArrayList<String>()
            newTitle?.let { changes += "العنوان: «${task.title}» ← «$it»" }
            newDescription?.let { changes += "الوصف: «$it»" }
            newPriority?.let { changes += "الأولوية: ${TaskPriority.from(detail?.priorityLevel ?: 1).label} ← ${TaskPriority.from(it).label}" }
            newDue?.let { changes += "الموعد: ${detail?.dueAt?.let { d -> formatDayTime(d, zone) } ?: "بلا موعد"} ← ${formatDayTime(it, zone)}" }
            return Phase3Parse.Action(
                action = AssistantAction.EditTask(
                    taskId = task.id, title = task.title,
                    newTitle = newTitle, newDescription = newDescription,
                    newPriorityLevel = newPriority, newDueAt = newDue
                ),
                confirmDetails = "تعديل مهمة «${task.title}»:\n${changes.joinToString("\n")}\nأكّد عشان أنفّذ.",
                replyText = "تم تعديل مهمة «${task.title}»."
            )
        }

        // --- تسجيل عادة كمنجزة اليوم ---
        if ((lower.contains("عاده") || lower.contains("عادات")) &&
            (tokens.intersect(setOf("سجل", "عملت", "خلصت", "انجزت")).isNotEmpty())
        ) {
            val habit = findHabit(text, habits)
                ?: return if (habits.isEmpty()) Phase3Parse.Refused("مفيش عادات مسجلة لسه — ضيف عادة من «حياتي» الأول.")
                else Phase3Parse.Clarify("أنهي عادة تقصد؟", habits.map { it.name })
            if (habit.doneToday) {
                return Phase3Parse.Answered("عادة «${habit.name}» متسجلة كمنجزة النهارده أصلًا — سلسلتك ${habit.streakDays} يوم.")
            }
            return Phase3Parse.Action(
                action = AssistantAction.MarkHabitDone(habit.id, habit.name, today.toString()),
                confirmDetails = "تسجيل عادة «${habit.name}» كمنجزة النهارده.",
                replyText = "تم تسجيل عادة «${habit.name}» كمنجزة النهارده — سلسلتك بقت ${habit.streakDays + 1} يوم."
            )
        }

        return Phase3Parse.NotPhase3
    }

    /** النص بعد أول كلمة مفتاحية تظهر في النص الأصلي — بلا الكلمة نفسها. */
    private fun extractValueFromOriginal(text: String, keywords: List<String>): String? {
        for (keyword in keywords) {
            val idx = text.indexOf(keyword)
            if (idx >= 0) {
                val rest = text.substring(idx + keyword.length).trim()
                    .trimStart(':', '：', '،', '-', ' ')
                if (rest.isNotBlank()) return rest
            }
        }
        return null
    }

    private fun isFocusStatusQuery(lower: String): Boolean {
        if (!lower.contains("جلسه") && !lower.contains("تركيز")) return false
        return lower.contains("فاضل") || lower.contains("باقي") || lower.contains("حاله") ||
            lower.contains("وضع") || lower.contains("ايه اخبار") || lower.contains("كام دقيقه") ||
            lower.contains("لسه شغاله") || lower.contains("شغاله ولا") || lower.contains("خلصت ولا")
    }

    private fun isHabitsQuery(lower: String): Boolean {
        if (!lower.contains("عاده") && !lower.contains("عادات")) return false
        // «عملت/خلصت عادة X» فعل تسجيل (يُفحَص في فرع تسجيل العادة أدناه)،
        // لا استعلام — فلا تظهر «عملت» هنا.
        return lower.contains("ايه") || lower.contains("لسه") || lower.contains("النهارده") ||
            lower.contains("فاضل") || lower.contains("ورايا") ||
            lower.contains("قولي") || lower.contains("اعرض")
    }

    private fun isDayPlanQuery(lower: String): Boolean =
        (lower.contains("خطه") || lower.contains("خطط")) &&
            (lower.contains("اليوم") || lower.contains("النهارده") || lower.contains("بكره"))

    /**
     * أمر فتح صريح لشاشة «اليوم» — نفس أفعال الفتح في openTodayDecision
     * بالمحرك؛ يُستثنى من استعلام الخطة فيُترَك للمزود لينفّذ OpenToday.
     * «خطة اليوم» بلا فعل فتح تبقى استعلامًا يجيبه نص الخطة.
     */
    private fun isOpenTodayCommand(lower: String, tokens: Set<String>): Boolean {
        if (!lower.contains("خطه اليوم")) return false
        return setOf("افتح", "اعرض", "وريني", "هات", "شوف", "عرض", "اظهر").any { it in tokens }
    }

    private fun isWeekPlanQuery(lower: String): Boolean =
        (lower.contains("خطه") || lower.contains("خطط")) &&
            (lower.contains("الاسبوع") || lower.contains("الأسبوع"))

    /** حالة جلسة التركيز + اقتراح استراحة — من بيانات الجلسة الحقيقية فقط. */
    fun focusStatusText(focus: FocusStatusInfo?, nowMillis: Long): String {
        if (focus == null) {
            return "مفيش جلسة تركيز شغالة دلوقتي. لو حابب، قولي «ابدأ جلسة تركيز 25 دقيقة»."
        }
        val remaining = focus.remainingMinutes.coerceAtLeast(0)
        val base = "جلسة التركيز شغالة على مهمة «${focus.taskTitle}» — فاضل $remaining دقيقة من ${focus.totalMinutes} دقيقة."
        val breakNote = when {
            focus.elapsedMinutes >= 50 -> "لما تخلص، خد استراحة 10 دقايق قبل الجلسة اللي بعدها — عشان تركيزك ميفصلش."
            focus.elapsedMinutes >= 25 -> "انت مركز بقالك ${focus.elapsedMinutes} دقيقة — لما الجلسة تخلص خد استراحة قصيرة 5 دقايق."
            else -> "لسه في أول الجلسة — كمّل، ولو احتجت استراحة قولي بعد ما تخلص."
        }
        return "$base\n$breakNote"
    }

    /** عادات اليوم: المنجزة والباقية + السلاسل + الإحصائيات + توزيع واقعي مقترح. */
    fun habitsTodayText(habits: List<HabitSummary>): String {
        if (habits.isEmpty()) return "مفيش عادات مسجلة لسه — ضيف عاداتك من «حياتي» الأول."
        val done = habits.filter { it.doneToday }
        val pending = habits.filter { !it.doneToday }
        val lines = StringBuilder()
        lines.append("عادات النهارده: ${done.size} من ${habits.size} منجزة.")
        if (pending.isNotEmpty()) {
            lines.append("\nلسه معملتهاش:\n")
            pending.forEach { lines.append("• ${it.name} (سلسلة ${it.streakDays} يوم، إنجاز آخر 30 يوم ${(it.rate30d * 100).toInt()}%)\n") }
        }
        if (done.isNotEmpty()) {
            lines.append("منجزة النهارده: ${done.joinToString("، ") { it.name }}.")
        }
        val best = habits.maxByOrNull { it.streakDays }
        if (best != null && best.streakDays > 0) {
            lines.append("\nأطول سلسلة عندك: «${best.name}» — ${best.streakDays} يوم.")
        }
        lines.append("\n${suggestHabitDistribution(habits)}")
        return lines.toString().trim()
    }

    /**
     * توزيع واقعي مقترح للعادات على اليوم — اقتراح نصي فقط، لا يغيّر شيئًا.
     * العادات الضعيفة (أقل من 50% آخر 30 يومًا) تُقترَح في أوقات ثابتة
     * صغيرة (صبح/بالليل) بدل كتلة واحدة كبيرة.
     */
    fun suggestHabitDistribution(habits: List<HabitSummary>): String {
        if (habits.isEmpty()) return ""
        val weak = habits.filter { it.rate30d < 0.5 }.sortedBy { it.rate30d }
        val strong = habits.filter { it.rate30d >= 0.5 }
        val sb = StringBuilder("توزيع مقترح للعادات: ")
        if (weak.isEmpty()) {
            sb.append("كل عاداتك ماشية كويس (فوق 50%) — وزّعها زي ما انت متعود: الصبح للعادات الخفيفة، وبالليل للباقي.")
        } else {
            sb.append("ابدأ بالعادات الأضعف وانت فايق الصبح — ")
            sb.append(weak.take(2).joinToString(" و ") { "«${it.name}»" })
            sb.append(" — وخلي العادات اللي ماشية كويس لبعد الضهر/بالليل: ")
            sb.append(if (strong.isEmpty()) "مفيش عادات قوية دلوقتي، ركّز على واحدة واحدة." else strong.take(3).joinToString("، ") { "«${it.name}»" })
            sb.append(" متجمعش كل العادات في وقت واحد — عادة واحدة في كل فترة أنجح من 5 ورا بعض.")
        }
        return sb.toString()
    }

    fun formatDayTime(millis: Long, zone: ZoneId): String {
        val dt = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()
        val dayName = when (dt.dayOfWeek) {
            java.time.DayOfWeek.SATURDAY -> "السبت"
            java.time.DayOfWeek.SUNDAY -> "الأحد"
            java.time.DayOfWeek.MONDAY -> "الاثنين"
            java.time.DayOfWeek.TUESDAY -> "الثلاثاء"
            java.time.DayOfWeek.WEDNESDAY -> "الأربعاء"
            java.time.DayOfWeek.THURSDAY -> "الخميس"
            java.time.DayOfWeek.FRIDAY -> "الجمعة"
            else -> ""
        }
        val hour12 = dt.hour % 12
        val hourShown = if (hour12 == 0) 12 else hour12
        val period = if (dt.hour < 12) "صباحًا" else "مساءً"
        return "$dayName ${dt.dayOfMonth}/${dt.monthValue} الساعة $hourShown:${
            dt.minute.toString().padStart(2, '0')
        } $period"
    }
}

/**
 * مخطط الخطط: يبني خطة اليوم من المهام المفتوحة + الأحداث الحقيقية،
 * ويكشف التعارضات (وقت غير كافٍ، تصادم مع حدث، مهمة مستحقة بلا وقت).
 * لا يحجز وقتًا ولا ينشئ مهامًا — الخطة نص مقترح فقط.
 */
object AssistantPlanner {

    /** يوم العمل الافتراضي: 9 صباحًا حتى 10 مساءً، بحد أقصى 6 ساعات مهام في اليوم. */
    const val DAY_START_HOUR = 9
    const val DAY_END_HOUR = 22
    const val MAX_PLAN_MINUTES_PER_DAY = 360

    fun buildDayPlan(
        tasks: List<ContextProvider.TaskSummary>,
        events: List<StudyEvent>,
        day: LocalDate,
        zone: ZoneId,
        nowMillis: Long
    ): AssistantDayPlan {
        val dayStart = day.atTime(DAY_START_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        val dayEnd = day.atTime(DAY_END_HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        val open = tasks.filter { !it.isDone && it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED }
        val candidates = open.sortedWith(
            compareByDescending<ContextProvider.TaskSummary> { it.priorityLevel }
                .thenBy { it.dueAt ?: Long.MAX_VALUE }
        )
        val needed = candidates.sumOf { durationOf(it) }
        val available = ((dayEnd - maxOf(nowMillis, dayStart)) / 60_000L).toInt().coerceAtLeast(0)
        val slots = ArrayList<PlannedSlot>()
        val unscheduled = ArrayList<UnscheduledTask>()
        val conflicts = ArrayList<String>()
        var cursor = maxOf(nowMillis, dayStart)
        for (task in candidates) {
            val durationMillis = durationOf(task) * 60_000L
            val start = ScheduleConflictDetector.nextAvailableStart(cursor, durationMillis, dayEnd, events)
            if (start == null) {
                unscheduled += UnscheduledTask(
                    task.id, task.title,
                    "لا يوجد وقت متاح اليوم بعد ${formatHour(cursor, zone)} — اليوم مشغول بالأحداث أو خلص وقته."
                )
                continue
            }
            slots += PlannedSlot(task.id, task.title, start, start + durationMillis, durationOf(task))
            cursor = start + durationMillis
        }
        if (needed > available) {
            conflicts += "المهام المفتوحة تحتاج $needed دقيقة، والمتاح من دلوقتي لحد 10 مساءً $available دقيقة بس — " +
                "في ${unscheduled.size} مهمة مش هتلحق اليوم، راجع أولوياتك أو أجّل منها."
        }
        if (unscheduled.isNotEmpty()) {
            conflicts += "في ${unscheduled.size} مهمة لم تجد خانة زمنية اليوم (الأحداث شغلت الوقت أو اليوم خلص) — وزّعها على أيام تانية بدل حجز وقت فوق حدث."
        }
        val dueTodayUnscheduled = unscheduled.filter { u ->
            candidates.firstOrNull { it.id == u.taskId }?.dueAt?.let { due ->
                java.time.Instant.ofEpochMilli(due).atZone(zone).toLocalDate() == day
            } == true
        }
        if (dueTodayUnscheduled.isNotEmpty()) {
            conflicts += "مهام مستحقة النهارده بلا وقت متاح: ${dueTodayUnscheduled.joinToString("، ") { "«${it.title}»" }} — أجّل موعدها أو قلّل مدتها."
        }
        val assumptions = listOf(
            "يوم العمل من 9 صباحًا حتى 10 مساءً.",
            "كل مهمة بلا مدة محددة محسوبة 30 دقيقة.",
            "المتأخرة والأعلى أولوية أولًا، والخانات تتخطى أحداث التقويم الحقيقية — مفيش خانة محجوزة فوق حدث.",
            "دي خطة مقترحة — مفيش حاجة اتغيرت في مهامك، وعدّل فيها زي ما تحب."
        )
        return AssistantDayPlan(day, slots, unscheduled, conflicts, assumptions, available, needed)
    }

    fun describeDayPlan(plan: AssistantDayPlan, zone: ZoneId): String {
        val sb = StringBuilder()
        sb.append("خطة اليوم المقترحة (${plan.date.dayOfMonth}/${plan.date.monthValue}):\n")
        if (plan.slots.isEmpty()) {
            sb.append("مفيش مهام مفتوحة تتجدول النهارده.")
        } else {
            plan.slots.forEach { slot ->
                sb.append("• ${formatHour(slot.startMillis, zone)}–${formatHour(slot.endMillis, zone)}: ${slot.title} (${slot.minutes} دقيقة)\n")
            }
        }
        if (plan.unscheduled.isNotEmpty()) {
            sb.append("مش هتلحق النهارده:\n")
            plan.unscheduled.forEach { sb.append("• ${it.title} — ${it.reason}\n") }
        }
        if (plan.conflicts.isNotEmpty()) {
            sb.append("تعارضات لازم تنتبه لها:\n")
            plan.conflicts.forEach { sb.append("• $it\n") }
        }
        sb.append("الفرضيات:\n")
        plan.assumptions.forEach { sb.append("• $it\n") }
        return sb.toString().trim()
    }

    fun buildWeekPlan(
        tasks: List<ContextProvider.TaskSummary>,
        weekStart: LocalDate,
        zone: ZoneId,
        nowMillis: Long
    ): AssistantWeekPlan {
        val open = tasks.filter { !it.isDone && it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED }
        val days = (0..6).map { weekStart.plusDays(it.toLong()) }
        val minutesPerDay = HashMap<LocalDate, Int>()
        val titlesPerDay = HashMap<LocalDate, MutableList<String>>()
        days.forEach { minutesPerDay[it] = 0; titlesPerDay[it] = ArrayList() }
        val undated = ArrayList<ContextProvider.TaskSummary>()
        for (task in open) {
            val dueDay = task.dueAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            if (dueDay != null && dueDay in days) {
                minutesPerDay[dueDay] = minutesPerDay.getValue(dueDay) + durationOf(task)
                titlesPerDay.getValue(dueDay) += task.title
            } else {
                undated += task
            }
        }
        // المهام بلا موعد: وزّعها على الأيام الأخف، يوم ورا يوم.
        var dayIdx = 0
        for (task in undated.sortedByDescending { it.priorityLevel }) {
            val lightest = days.minByOrNull { minutesPerDay.getValue(it) } ?: days[dayIdx % 7]
            minutesPerDay[lightest] = minutesPerDay.getValue(lightest) + durationOf(task)
            titlesPerDay.getValue(lightest) += task.title
            dayIdx++
        }
        val overloaded = days.filter { minutesPerDay.getValue(it) > MAX_PLAN_MINUTES_PER_DAY }
        val conflicts = ArrayList<String>()
        overloaded.forEach { day ->
            conflicts += "يوم ${day.dayOfMonth}/${day.monthValue} مثقل: ${minutesPerDay.getValue(day)} دقيقة مهام (الحد الواقعي $MAX_PLAN_MINUTES_PER_DAY) — أجّل مهمة منه ليوم أخف."
        }
        val overdueCount = open.count { it.dueAt != null && it.dueAt < nowMillis }
        if (overdueCount > 0) conflicts += "في $overdueCount مهمة متأخرة عن موعدها أصلًا — خلّصها قبل أي جديد."
        val assumptions = listOf(
            "المهام المستحقة في يومها، والمهام بلا موعد موزعة على الأيام الأخف.",
            "الحد الواقعي لليوم $MAX_PLAN_MINUTES_PER_DAY دقيقة مهام (6 ساعات) — فوقه اليوم مثقل.",
            "دي خطة مقترحة — مفيش حاجة اتغيرت في مهامك."
        )
        return AssistantWeekPlan(weekStart, minutesPerDay, titlesPerDay, overloaded, conflicts, assumptions)
    }

    fun describeWeekPlan(plan: AssistantWeekPlan): String {
        val dayNames = mapOf(
            java.time.DayOfWeek.SATURDAY to "السبت", java.time.DayOfWeek.SUNDAY to "الأحد",
            java.time.DayOfWeek.MONDAY to "الاثنين", java.time.DayOfWeek.TUESDAY to "الثلاثاء",
            java.time.DayOfWeek.WEDNESDAY to "الأربعاء", java.time.DayOfWeek.THURSDAY to "الخميس",
            java.time.DayOfWeek.FRIDAY to "الجمعة"
        )
        val sb = StringBuilder("خطة الأسبوع المقترحة (من ${plan.weekStart.dayOfMonth}/${plan.weekStart.monthValue}):\n")
        plan.minutesPerDay.entries.sortedBy { it.key }.forEach { (day, minutes) ->
            val titles = plan.taskTitlesPerDay[day].orEmpty()
            val mark = if (day in plan.overloadedDays) " — مثقل!" else ""
            sb.append("• ${dayNames[day.dayOfWeek]} ${day.dayOfMonth}/${day.monthValue}: $minutes دقيقة$mark")
            if (titles.isNotEmpty()) sb.append(" — ${titles.joinToString("، ")}")
            sb.append("\n")
        }
        if (plan.conflicts.isNotEmpty()) {
            sb.append("تعارضات:\n")
            plan.conflicts.forEach { sb.append("• $it\n") }
        }
        sb.append("الفرضيات:\n")
        plan.assumptions.forEach { sb.append("• $it\n") }
        return sb.toString().trim()
    }

    private fun durationOf(task: ContextProvider.TaskSummary): Int =
        if (task.plannedMinutes <= 0) 30 else task.plannedMinutes.coerceIn(15, 120)

    private fun formatHour(millis: Long, zone: ZoneId): String {
        val t = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalTime()
        val hour12 = t.hour % 12
        val shown = if (hour12 == 0) 12 else hour12
        val period = if (t.hour < 12) "ص" else "م"
        return "$shown:${t.minute.toString().padStart(2, '0')} $period"
    }
}
