package com.focusstudy.poc

import java.time.LocalDate
import java.time.ZoneId

/**
 * المرحلة 1 من مساعد مُنظِّم (v36) — عقل المساعد Assistant Core.
 *
 * طبقة رقيقة فوق المحرك الحالي ([AssistantEngine]) — لا تعيد كتابته:
 * المنسّق ([AssistantOrchestrator]) يدير دورة الطلب (تحقق ← سياق ← نية ←
 * إجابة أو تنفيذ ← تحقق من النتيجة من مصدر البيانات الفعلي ← إبلاغ صادق)،
 * والموجه ([IntentRouter]) يصنّف الطلب، وسجل الأدوات ([ToolRegistry])
 * قائمة سماح فقط، وبوابة الصلاحيات ([AssistantPermissionGate]) تفرض التأكيد قبل
 * أي إجراء مؤثر، ومزود الذكاء الاصطناعي واجهة فقط بلا مزود موصول.
 *
 * كل شيء هنا Kotlin نقي بلا Android وبلا شبكة وبلا أي نموذج خارجي:
 * الردود قواعد محلية، ولا تغادر أي بيانات الجهاز. لا جداول جديدة في
 * قاعدة البيانات (الفرع يبدأ من DB v18، وv19 موجود على مسار آخر —
 * أي جدول جديد كان سيتصادم عند الدمج).
 *
 * ملاحظات صريحة عن حدود هذه المرحلة:
 * - لا يوجد مسار إيقاف لجلسة تركيز شغالة أصلًا ([SessionEngine] جلساته
 *   مقفولة عمدًا حتى انتهاء وقتها، بلا دالة إيقاف عامة) — فطلب «وقّف
 *   جلسة التركيز» يُرفَض بشرح صادق بدل إيقاف وهمي.
 * - الحذف الجماعي («امسح كل مهام الأسبوع») لا يُنفَّذ أبدًا في هذه
 *   المرحلة: البوابة تطلب تأكيدًا وقائمة محددة بالاسم أولًا، ولا توجد
 *   أداة حذف جماعي مسجلة أصلًا.
 * - حارس عدم التكرار ([IdempotencyGuard]) في الذاكرة فقط لعمر الشاشة؛
 *   إعادة تشغيل العملية تصفّره، ويبقى حارس الإرسال في الشاشة والتحقق
 *   بإعادة القراءة هما الطبقتان الأخريان.
 */

/** تصنيف الطلب إلى عائلات: سؤال، تخطيط، إنشاء، تعديل، استعلام، تذكير، أو غير مدعوم. */
enum class AssistantRoute {
    QUESTION, PLAN, CREATE, EDIT, QUERY, REMINDER, UNSUPPORTED
}

/**
 * موجّه النية: يبني على المصنّف الحالي ([AssistantIntentClassifier] —
 * النوايا السبع) ويضيف أنماط الأوامر التنفيذية والتذكير والحذف الجماعي
 * وإيقاف التركيز. لا يخمّن عند الغموض: الغامض يبقى سؤالًا توضيحيًا
 * (المصنّف نفسه ينتج [ClassifiedIntent.Clarify]).
 */
object IntentRouter {

    // كل القوائم هنا بصيغة مطبَّعة (تطبيع AssistantEngine.normalizeArabic:
    // أ/إ/آ→ا، ة→ه، ى→ي، بلا تشكيل) لأن المقارنة تتم على النص المطبَّع —
    // صيغة «جلسة» مثلًا لا تطابق أبدًا بعد التطبيع («جلسه»).
    private val reminderVerbs = setOf("فكرني", "ذكرني")
    private val bulkDeleteWords = setOf("امسح كل", "احذف كل", "امسح جميع", "احذف جميع", "امسح كل مهام", "احذف كل مهام")
    private val stopFocusPhrases = setOf(
        "وقف جلسه", "اوقف جلسه", "انهي جلسه",
        "وقف التركيز", "اوقف التركيز"
    )
    private val bareAmbiguous = setOf(
        "خلصت", "خلصت كل حاجه", "خلصت اللي عليا", "خلصت كل اللي عليا",
        "تم", "تمام", "ابدا", "يلا", "يلا نبدا", "نبدا"
    )

    fun route(text: String, classified: ClassifiedIntent): AssistantRoute {
        val lower = AssistantEngine.normalizeArabic(text.trim().lowercase())
        if (isBulkDeleteRequest(text)) return AssistantRoute.EDIT
        // إيقاف التركيز ليس نية تنفيذية (STOP=(a) نهائي، أحمد 2026-11-30
        // 12:52 «الغي زر إيقاف جلسة التركيز» — الجلسات مقفولة حتى تنتهي):
        // يُوجَّه سؤالًا فيجيب المنسّق بشرح صادق، بلا تنفيذ. اختبار
        // التوجيه يجب ألا يؤكد EDIT هنا أبدًا.
        if (isStopFocusRequest(text)) return AssistantRoute.QUESTION
        when (classified) {
            ClassifiedIntent.AskDaySummary,
            ClassifiedIntent.AskMoney,
            is ClassifiedIntent.AskMemory -> return AssistantRoute.QUERY
            ClassifiedIntent.AskPlanAdvice -> return AssistantRoute.PLAN
            is ClassifiedIntent.ProposeTask -> return AssistantRoute.CREATE
            is ClassifiedIntent.Clarify -> return AssistantRoute.QUESTION
            ClassifiedIntent.PassThrough -> Unit
        }
        if (isReminderRequest(text)) return AssistantRoute.REMINDER
        if (lower.contains("قسم") && (lower.contains("علي") || lower.contains("الي"))) {
            // «قسّم مذاكرة المادة على 3 أيام»: طلب تقسيم/تخطيط، لا إنشاء مباشر —
            // التقسيم الفعلي إلى مهام فرعية عمل المرحلة 3، فلا يُنفَّذ هنا.
            return AssistantRoute.PLAN
        }
        val addVerbs = setOf("ضيف", "اضف", "أضيف", "أنشئ", "انشئ", "سجل")
        if (addVerbs.any { lower.contains(it) }) return AssistantRoute.CREATE
        if (lower.contains("جلسه")) {
            if (lower.contains("ابدا") || lower.contains("شغل") ||
                lower.contains("عايز") || lower.contains("عايزه")
            ) return AssistantRoute.CREATE
        }
        val editVerbs = setOf("اجل", "عدل", "احذف", "امسح", "خلصت مهمه")
        if (editVerbs.any { lower.contains(it) }) return AssistantRoute.EDIT
        if (lower.contains("خلص") && lower.contains("مهمه")) {
            return AssistantRoute.EDIT
        }
        if (lower.contains("عادات") || lower.contains("عاده") ||
            lower.contains("مهام") || lower.contains("مهامي") || lower.contains("مصحف") ||
            lower.contains("قران") || lower.contains("خطه اليوم") ||
            lower.contains("الصلاه") || lower.contains("صلاه") || lower.contains("ورد") ||
            lower.contains("فلوس") || lower.contains("مصاريف") || lower.contains("سعرات") ||
            lower.contains("النهارده") || lower.contains("ورايا")
        ) return AssistantRoute.QUERY
        if (lower.contains("؟") || lower.contains("?") || lower.contains("ايه") ||
            lower.contains("ازاي") || lower.contains("هل") || lower.contains("ليه") ||
            lower.contains("امتي") || lower.contains("صباح الخير") ||
            lower.contains("مساء الخير") || lower.contains("سلام") || lower.contains("اهلا") ||
            lower == "هاي" || lower == "هلا"
        ) return AssistantRoute.QUESTION
        return AssistantRoute.UNSUPPORTED
    }

    /** «فكرني أراجع المحاضرة بكرة الساعة 6» — تذكير يُنفَّذ كمهمة موقوتة. */
    fun isReminderRequest(text: String): Boolean {
        val lower = AssistantEngine.normalizeArabic(text.trim().lowercase())
        return reminderVerbs.any { lower.contains(it) }
    }

    /** حذف جماعي بلا قائمة محددة — لا يُنفَّذ أبدًا دون تأكيد صريح وقائمة بالأسماء. */
    fun isBulkDeleteRequest(text: String): Boolean {
        val lower = AssistantEngine.normalizeArabic(text.trim().lowercase())
        return bulkDeleteWords.any { lower.contains(it) }
    }

    /**
     * طلب إيقاف جلسة تركيز. لا توجد أداة إيقاف مسجلة (جلسات [SessionEngine]
     * مقفولة حتى انتهاء وقتها) — فيُرفَض بشرح صادق.
     */
    fun isStopFocusRequest(text: String): Boolean {
        val lower = AssistantEngine.normalizeArabic(text.trim().lowercase())
        return stopFocusPhrases.any { lower.contains(it) }
    }

    /** رسالة بلا موضوع واضح («خلصت»، «يلا») — تحتاج السياق الكامل للتوضيح الذكي. */
    fun isBareAmbiguous(text: String): Boolean {
        val lower = AssistantEngine.normalizeArabic(text.trim().lowercase())
        return lower in bareAmbiguous
    }

    /**
     * فئة البيانات التي يمسّها الطلب — لفرض استبعاد الفئات من إعدادات
     * الخصوصية ([AssistantSettings.excludedContextCategories]).
     */
    fun categoryFor(text: String): String {
        val lower = AssistantEngine.normalizeArabic(text.trim().lowercase())
        return when {
            lower.contains("فلوس") || lower.contains("مصاريف") || lower.contains("مصروفي") ||
                lower.contains("ميزانيه") || lower.contains("صرفت") -> "money"
            lower.contains("ورد") || lower.contains("قران") ||
                lower.contains("مصحف") -> "wird"
            lower.contains("عادات") || lower.contains("عاده") -> "habits"
            lower.contains("مزاج") -> "mood"
            lower.contains("سعرات") || lower.contains("وزن") || lower.contains("صحتي") ||
                lower.contains("صحه") -> "health"
            lower.contains("جلسه") || lower.contains("تركيز") -> "focus"
            lower.contains("صلاه") || lower.contains("الصلاه") -> "prayer"
            lower.contains("مهمه") || lower.contains("مهام") ||
                lower.contains("مهامي") -> "tasks"
            else -> "general"
        }
    }

    /** الاسم العربي المعروض لفئة بيانات في رسائل الاستبعاد. */
    fun categoryLabel(category: String): String = when (category) {
        "tasks" -> "المهام"
        "wird" -> "الورد"
        "money" -> "الفلوس"
        "habits" -> "العادات"
        "mood" -> "المزاج"
        "health" -> "الصحة"
        "focus" -> "التركيز"
        "prayer" -> "الصلاة"
        else -> "البيانات"
    }
}

/** أداة واحدة مسموح للمساعد باستدعائها — قائمة سماح، لا استدعاء حر. */
data class AssistantTool(
    val id: String,
    val displayName: String,
    val needsConfirmation: Boolean,
    val idempotent: Boolean,
    val destructive: Boolean
)

/**
 * سجل الأدوات: يغلّف دوال المستودعات القائمة فقط (§1.7 في خطة التدقيق).
 * أي فعل خارج هذه القائمة يُرفَض ولا يُنفَّذ أبدًا — ونص المحادثة أو
 * الملف الملصوق أو الذكريات بيانات فقط، لا تعليمات تنفيذ.
 */
object ToolRegistry {
    val ADD_TASK = AssistantTool("add_task", "إضافة مهمة", needsConfirmation = false, idempotent = true, destructive = false)
    val LOG_WIRD = AssistantTool("log_wird", "تسجيل ورد اليوم", needsConfirmation = false, idempotent = true, destructive = false)
    val START_FOCUS = AssistantTool("start_focus", "بدء جلسة تركيز", needsConfirmation = false, idempotent = true, destructive = false)
    val COMPLETE_TASK = AssistantTool("complete_task", "تعليم مهمة كمنجزة", needsConfirmation = true, idempotent = true, destructive = true)
    val EDIT_TASK = AssistantTool("edit_task", "تعديل مهمة", needsConfirmation = true, idempotent = true, destructive = false)
    val POSTPONE_TASK = AssistantTool("postpone_task", "تأجيل مهمة", needsConfirmation = false, idempotent = true, destructive = false)
    val DELETE_TASK = AssistantTool("delete_task", "حذف مهمة", needsConfirmation = true, idempotent = true, destructive = true)
    val SPLIT_TASK = AssistantTool("split_task", "تقسيم مهمة إلى مهام فرعية", needsConfirmation = true, idempotent = true, destructive = false)
    val MARK_HABIT_DONE = AssistantTool("mark_habit_done", "تسجيل عادة كمنجزة", needsConfirmation = false, idempotent = true, destructive = false)
    val OPEN_QURAN = AssistantTool("open_quran", "فتح المصحف", needsConfirmation = false, idempotent = false, destructive = false)
    val OPEN_TODAY = AssistantTool("open_today", "فتح خطة اليوم", needsConfirmation = false, idempotent = false, destructive = false)

    val ALL: List<AssistantTool> = listOf(ADD_TASK, LOG_WIRD, START_FOCUS, COMPLETE_TASK, EDIT_TASK, POSTPONE_TASK, DELETE_TASK, SPLIT_TASK, MARK_HABIT_DONE, OPEN_QURAN, OPEN_TODAY)

    /** يطابق فعل المحرك بأداة مسجلة، أو null إن لم يكن الفعل مسموحًا. */
    fun resolve(action: AssistantAction): AssistantTool? = when (action) {
        is AssistantAction.AddTask -> ADD_TASK
        AssistantAction.LogWird -> LOG_WIRD
        is AssistantAction.StartFocus -> START_FOCUS
        is AssistantAction.CompleteTask -> COMPLETE_TASK
        is AssistantAction.EditTask -> EDIT_TASK
        is AssistantAction.PostponeTask -> POSTPONE_TASK
        is AssistantAction.DeleteTask -> DELETE_TASK
        is AssistantAction.SplitTask -> SPLIT_TASK
        is AssistantAction.MarkHabitDone -> MARK_HABIT_DONE
        AssistantAction.OpenQuran -> OPEN_QURAN
        AssistantAction.OpenToday -> OPEN_TODAY
    }

    fun byId(id: String): AssistantTool? = ALL.firstOrNull { it.id == id }

    fun isRegistered(id: String): Boolean = byId(id) != null
}

/** قرار البوابة قبل أي تنفيذ. */
sealed class GateDecision {
    data object Allowed : GateDecision()
    data class NeedsConfirmation(val toolId: String, val title: String, val details: String) : GateDecision()
    data class Refused(val reason: String) : GateDecision()
}

/**
 * بوابة الصلاحيات: تأكيد قبل أي إجراء مؤثر أو غير قابل للتراجع بسهولة
 * (إكمال مهمة، حذف، تأجيل، أي إجراء جماعي)، ورفض للأوامر الغامضة
 * والحذف الجماعي بلا قائمة محددة. لا يُنفَّذ شيء مؤثر دون تأكيد صريح.
 */
object AssistantPermissionGate {

    fun evaluate(tool: AssistantTool, actionDescription: String, confirmed: Boolean): GateDecision {
        if (tool.needsConfirmation && !confirmed) {
            return GateDecision.NeedsConfirmation(
                toolId = tool.id,
                title = tool.displayName,
                details = "هـ$actionDescription — أكّد عشان أنفّذ، أو إلغي لو مش ده قصدك."
            )
        }
        return GateDecision.Allowed
    }

    /**
     * الحذف الجماعي: بلا تأكيد يُطلَب التأكيد أولًا؛ وبتأكيد بلا قائمة
     * محددة يُرفَض؛ وحتى بقائمة محددة لا تُنفَّذ دفعة واحدة في هذه
     * المرحلة (لا توجد أداة حذف جماعي مسجلة) — يُطلَب حذف كل مهمة باسمها.
     */
    fun evaluateBulkDelete(confirmed: Boolean, itemized: Boolean): GateDecision {
        if (!confirmed) {
            return GateDecision.NeedsConfirmation(
                toolId = "bulk_delete",
                title = "حذف جماعي",
                details = "الحذف الجماعي خطوة كبيرة ومش بتتراجع بسهولة. لو متأكد، حدّد المهام بالاسم واحدة واحدة — مقدرش أمسح «كل مهام الأسبوع» دفعة واحدة من غير قائمة واضحة."
            )
        }
        if (!itemized) {
            return GateDecision.Refused(
                "مقدرش أمسح كل مهام الأسبوع دفعة واحدة من غير قائمة محددة بالاسم. قولي أسماء المهام اللي عايز تمسحها، وهمسحها لك واحدة واحدة بعد تأكيد كل واحدة."
            )
        }
        return GateDecision.Refused(
            "الحذف الجماعي دفعة واحدة لسه مش مدعوم — حتى بقائمة. قولي اسم مهمة واحدة وأنا أمسحها لك بعد تأكيدك."
        )
    }
}

/**
 * حارس عدم التكرار: إعادة إرسال الطلب نفسه (نفس [requestId]) لا تنفّذ
 * الفعل مرة ثانية — تُعاد النتيجة المسجلة. في الذاكرة فقط لعمر الشاشة.
 */
class IdempotencyGuard {
    private val results = HashMap<String, OrchestratorOutcome>()
    private val inFlight = HashSet<String>()

    fun priorResult(requestId: String): OrchestratorOutcome? = results[requestId]

    /** يحجز الطلب للتنفيذ؛ false تعني أن الطلب قيد التنفيذ أو نُفِّذ من قبل. */
    fun claim(requestId: String): Boolean = inFlight.add(requestId)

    fun record(requestId: String, outcome: OrchestratorOutcome) {
        results[requestId] = outcome
        inFlight.remove(requestId)
    }

    fun release(requestId: String) {
        inFlight.remove(requestId)
    }
}

/**
 * صياغة الردود: عربية مصرية مختصرة وعملية، بلا حماس مصطنع، وبلا تكرار
 * اسم المستخدم، والخطط تُقدَّم كاقتراحات قابلة للتعديل — لا أوامر.
 * لا يدّعي نجاحًا لم يتحقق: الفشل أو عدم التأكد يُقالان صراحةً.
 */
object ResponseComposer {

    fun success(actionDescription: String): String = "تم: $actionDescription."

    fun executionFailed(actionDescription: String): String =
        "حاولت $actionDescription بس حصلت مشكلة، ومتأكدتش إنها اتنفذت. جرّب تاني من «مهامي»، ولو المشكلة اتكررت قولي."

    fun executedButUnverified(actionDescription: String): String =
        "نفذت $actionDescription، بس مش قادر أتأكد من النتيجة من مصدر البيانات دلوقتي. افتح «مهامي» للتأكيد قبل ما تعتمد عليها."

    fun needsConfirmation(details: String): String = details

    fun refused(reason: String): String = reason

    fun unsupported(): String =
        "دي لسه مش من الحاجات اللي بقدر أنفذها من المحادثة. أقدر أضيف مهمة، أعدّلها أو أأجلها أو أحذفها (بعد تأكيدك)، أقسمها لمهام فرعية، أسجّل ورد اليوم، أبدأ جلسة تركيز، أسجّل عادة كمنجزة، أعملك خطة يوم أو أسبوع، وأفتح المصحف أو خطة اليوم، وأعلّم مهمة كمنجزة بعد تأكيدك."

    fun invalidInput(): String = "اكتب رسالتك الأول — الرسالة الفاضية مفيهاش طلب أنفذه."

    fun inputTooLong(maxChars: Int): String =
        "الرسالة طويلة — اختصرها لأقل من $maxChars حرف عشان أقدر أفهم طلبك صح."

    fun planIntro(): String =
        "دي خطة مقترحة من بياناتك — عدّل فيها زي ما تحب، ومفيش حاجة هتتغير في مهامك إلا لو طلبت بنفسك."

    /** جلسات التركيز مقفولة عمدًا حتى انتهاء وقتها — بلا مسار إيقاف في التطبيق. */
    fun stopFocusUnavailable(): String =
        "جلسة التركيز شغالة ومقفولة لحد ما وقتها يخلص — التطبيق مفيهوش زر إيقاف للجلسة وهي شغالة، عشان كده مقدرش أوقفها من هنا. هتخلص لوحدها، وبعدها تقدر تبدأ جلسة جديدة."

    fun bulkDeleteNeedsList(): String =
        "مقدرش أمسح كل مهام الأسبوع دفعة واحدة. لو فيه مهام معينة عايز تمسحها، قولي أسماءها واحدة واحدة وهمسحها لك بعد تأكيدك على كل واحدة."

    fun providerUnavailable(): String =
        "مفيش مزود ذكاء اصطناعي متصل، والمساعد المحلي بيجاوب من بيانات التطبيق بس. لو سألت عن حاجة برّه بياناتك، هيقولك بصراحة إنه مش عارف — وده مقصود، مش عطل."
}

/** نطاق السياق الذي يُحمَّل للطلب — أقل قدر لازم فقط. */
enum class ContextScope { TASKS_ONLY, FULL }

/**
 * مزود السياق: يختار أقل نطاق لازم للطلب، ويبني لقطة مهام خفيفة من
 * قائمة مهام فقط (بلا قراءة ورد أو عادات أو فلوس أو مزاج). اللقطة
 * الكاملة ما زالت من [AssistantKnowledge.load] للأسئلة العامة.
 */
object ContextProvider {

    /** ملخص خفيف لمهمة، يكفي لبناء لقطة مهام بلا قراءة باقي الأقسام. */
    data class TaskSummary(
        val id: Long,
        val title: String,
        val dueAt: Long?,
        val isDone: Boolean,
        val status: TaskStatus,
        /** تفاصيل تحتاجها أفعال المرحلة 3 (تعديل/خطة) — بلا قراءة إضافية. */
        val description: String = "",
        val priorityLevel: Int = TaskPriority.MEDIUM.level,
        val plannedMinutes: Int = 30
    )

    fun scopeFor(text: String, route: AssistantRoute): ContextScope {
        if (IntentRouter.isBareAmbiguous(text)) return ContextScope.FULL
        return when (route) {
            AssistantRoute.CREATE, AssistantRoute.EDIT, AssistantRoute.QUERY ->
                if (IntentRouter.categoryFor(text) == "tasks") ContextScope.TASKS_ONLY else ContextScope.FULL
            else -> ContextScope.FULL
        }
    }

    /** يبني لقطة مهام من قائمة مهام فقط: أعداد اليوم والتالية والمتأخرة. */
    fun buildTasksSnapshot(
        tasks: List<TaskSummary>,
        userName: String,
        today: LocalDate,
        zone: ZoneId,
        nowMillis: Long = System.currentTimeMillis()
    ): AssistantSnapshot {
        val open = tasks.filter { !it.isDone && it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED }
        val sortedOpen = open.sortedBy { it.dueAt ?: Long.MAX_VALUE }
        val todaysTasks = tasks.filter { task ->
            task.dueAt?.let { due ->
                java.time.Instant.ofEpochMilli(due).atZone(zone).toLocalDate() == today
            } ?: false
        }
        val overdue = sortedOpen
            .filter { it.dueAt != null && it.dueAt < nowMillis }
            .map { AssistantTaskRef(it.id, it.title) }
        return AssistantSnapshot(
            userName = userName,
            openTasksToday = todaysTasks.count { !it.isDone && it.status != TaskStatus.DONE },
            doneTasksToday = todaysTasks.count { it.isDone || it.status == TaskStatus.DONE },
            nextTaskTitle = sortedOpen.firstOrNull()?.title,
            openTasks = sortedOpen.map { AssistantTaskRef(it.id, it.title) },
            context = AssistantContext(overdueTasks = overdue, overdueCount = overdue.size)
        )
    }
}

/**
 * سجل المحادثة وفق إعدادات الخصوصية: يُبنى على دوال تخزين تُمرَّر من
 * الشاشة ([AssistantStore] في التطبيق)، فيُختبَر هنا ببدائل وهمية.
 * عند إيقاف حفظ السجل لا تُكتَب صفوف جديدة — والسجل القديم يبقى حتى مسحه.
 */
class ConversationRepository(
    private val load: () -> List<AssistantChatMessage>,
    private val save: (List<AssistantChatMessage>) -> Unit,
    private val clear: () -> Unit
) {
    fun loadHistory(): List<AssistantChatMessage> = load()

    /**
     * يضيف رسالة لقائمة الجلسة، ويحفظها فقط إن كان حفظ السجل مفعّلًا.
     * يعيد القائمة الجديدة في كل الحالات (العرض لا يتوقف على الحفظ).
     * النسخة المحفوظة معقَّمة ([AssistantHistorySanitizer]): أي كلمة سر
     * أو رمز تُحذف قيمتها قبل الكتابة — ولا تُخزَّن أبدًا — بينما
     * تبقى رسالة الجلسة المعروضة كما كُتبت.
     */
    fun append(
        settings: AssistantSettings,
        messages: List<AssistantChatMessage>,
        message: AssistantChatMessage
    ): List<AssistantChatMessage> {
        val next = messages + message
        if (settings.historySavingEnabled) {
            save(next.map { it.copy(text = AssistantHistorySanitizer.sanitize(it.text)) })
        }
        return next
    }

    fun clearHistory() = clear()
}

/** طلب يُمرَّر لمزود ذكاء اصطناعي (محلي أو خارجي مستقبلي). */
data class ProviderRequest(
    val text: String,
    val snapshot: AssistantSnapshot,
    val settings: AssistantSettings,
    val facts: List<LearnedFact>,
    val profileText: String,
    val today: LocalDate,
    val zone: ZoneId
)

/**
 * واجهة مزود ذكاء اصطناعي اختياري — واجهة فقط في v36، بلا مزود موصول.
 * المحرك المحلي هو الافتراضي دائمًا؛ أي مزود خارجي مستقبلي يحتاج
 * موافقة منفصلة وتدفق موافقة صريحة، ولا يكسر المحرك المحلي أبدًا.
 * لا مفاتيح API في أي مكان، ولا ادعاء بوجود نموذج لغوي.
 */
interface AssistantAiProvider {
    /** true عندما يعمل المزود على الجهاز بلا شبكة. */
    val isLocal: Boolean

    /** وصف عربي صريح لما هو هذا المزود وما حدوده — يُعرَض عند السؤال عنه. */
    fun describe(): String

    /** ينتج رد المحرك للطلب، أو null عندما يعجز المزود عن الرد. */
    fun reply(request: ProviderRequest): AssistantReply?
}

/** المزود المحلي: المحرك الحالي نفسه ([AssistantEngine]) — بلا شبكة وبلا نموذج. */
class LocalOnlyAssistantProvider(
    private val engineReply: (ProviderRequest) -> AssistantReply
) : AssistantAiProvider {
    override val isLocal: Boolean = true

    override fun describe(): String =
        "مساعد محلي على جهازك — قواعد من بيانات التطبيق، بدون إنترنت وبدون نموذج ذكاء اصطناعي خارجي."

    override fun reply(request: ProviderRequest): AssistantReply? = engineReply(request)
}

/** احتياطي عند غياب أي مزود: يشرح حدوده بدل ادعاء إجابة. */
class NoAiProvider : AssistantAiProvider {
    override val isLocal: Boolean = true

    override fun describe(): String =
        "مفيش مزود ذكاء اصطناعي متصل. المساعد المحلي شغال على جهازك، وبيجاوب من بيانات التطبيق بس — ولو سألت عن حاجة برّه بياناتك، هيقولك بصراحة إنه مش عارف."

    override fun reply(request: ProviderRequest): AssistantReply? = null
}

/** نتيجة تنفيذ أداة عبر المنفذ. */
sealed class ToolResult {
    /** نُفِّذ عبر المسار القائم. */
    data object Success : ToolResult()

    /** لم يُنفَّذ الفعل نفسه، بل فُتح مسار بديل (مثلًا إعداد الجلسة) — نصه يُعرَض كما هو. */
    data class Alternative(val message: String) : ToolResult()

    /** فشل التنفيذ. */
    data object Failure : ToolResult()
}

/**
 * منفذ الأدوات: يربط المنسّق بدوال الرد من MainActivity والمستودعات.
 * [verify] يعيد القراءة من مصدر البيانات الفعلي بعد التنفيذ — لا يُوثَق
 * بنجاح الاستدعاء وحده أبدًا.
 */
interface AssistantToolExecutor {
    suspend fun execute(action: AssistantAction): ToolResult
    suspend fun verify(action: AssistantAction): Boolean
}

/** طلب واحد يمر بدورة المنسّق كاملة. */
data class OrchestratorRequest(
    val text: String,
    val snapshot: AssistantSnapshot,
    val settings: AssistantSettings,
    val facts: List<LearnedFact> = emptyList(),
    val profileText: String = "",
    val today: LocalDate = LocalDate.now(),
    val zone: ZoneId = ZoneId.systemDefault(),
    /** معرّف يميّز هذا الإرسال؛ إعادة الإرسال بنفس المعرّف لا تعيد التنفيذ. */
    val requestId: String,
    /** الفعل الذي أكّده المستخدم من بطاقة تأكيد — null إن لم يؤكد شيئًا بعد. */
    val confirmedAction: AssistantAction? = null,
    /** تأكيد المستخدم على طلب حذف جماعي (بلا فعل محدد — لا توجد أداة حذف جماعي). */
    val confirmedBulk: Boolean = false,
    /** مدخلات المرحلة 3 (v36): تفاصيل المهام الكاملة للتحليل والخطط،
     * ملخصات العادات، حالة جلسة التركيز الشغالة، وأحداث التقويم —
     * تُحمَّل في الشاشة من المستودعات، وتُمرَّر هنا للاختبار النقي. */
    val taskDetails: List<ContextProvider.TaskSummary> = emptyList(),
    val habits: List<HabitSummary> = emptyList(),
    val focusStatus: FocusStatusInfo? = null,
    val events: List<StudyEvent> = emptyList()
)

/** نتيجة دورة المنسّق — ما تعرضه الشاشة فعلًا. */
sealed class OrchestratorOutcome {
    /** إجابة بلا تنفيذ (أو اقتراح مهمة/رقاقات توضيحية معها). */
    data class Answered(
        val text: String,
        val learnedFact: LearnedFact? = null,
        val usedMemoryId: Long? = null,
        val proposedTask: ProposedTask? = null,
        val chips: List<String> = emptyList()
    ) : OrchestratorOutcome()

    /** سؤال توضيحي بخيارات حقيقية من بيانات المستخدم. */
    data class Clarify(
        val question: String,
        val options: List<String>,
        val learnedFact: LearnedFact? = null
    ) : OrchestratorOutcome()

    /** إجراء مؤثر ينتظر تأكيد المستخدم — لم يُنفَّذ شيء بعد. */
    data class NeedsConfirmation(
        val toolId: String,
        val title: String,
        val details: String,
        /** الفعل المؤكد المنتظر — null للحذف الجماعي (لا فعل له). */
        val action: AssistantAction?,
        val requestId: String
    ) : OrchestratorOutcome()

    /** نُفِّذ الفعل؛ [verified] false تعني أن إعادة القراءة لم تؤكد النتيجة.
     * [action] الفعل المنفَّذ — تبني الشاشة منه بطاقة نتيجة برابط داخلي. */
    data class Executed(val text: String, val verified: Boolean, val action: AssistantAction? = null) : OrchestratorOutcome()

    /** فشل التنفيذ أو تعذّر الرد — يُقال بصراحة، بلا نجاح وهمي. */
    data class Failed(val text: String) : OrchestratorOutcome()

    /** رُفض الطلب (غامض، أو مستبعد في الإعدادات، أو غير مدعوم) — مع السبب. */
    data class Refused(val text: String) : OrchestratorOutcome()
}

/**
 * منسّق المساعد: طبقة رقيقة فوق [AssistantEngine.reply] — يدير الدورة:
 * تحقق من الإدخال ← فحص الاستبعاد ← توجيه النية ← رد المحرك ←
 * بوابة الصلاحيات ← تنفيذ عبر المنفذ ← تحقق بإعادة القراءة ←
 * إبلاغ صادق. لا يعيد كتابة قواعد المحرك، ولا ينفّذ شيئًا خارج
 * [ToolRegistry]، ولا يعرض نجاحًا وهميًا.
 */
class AssistantOrchestrator(
    private val executor: AssistantToolExecutor,
    private val guard: IdempotencyGuard = IdempotencyGuard(),
    private val maxInputChars: Int = AssistantInputValidator.MAX_CHAT_CHARS
) {

    suspend fun handle(request: OrchestratorRequest, provider: AssistantAiProvider): OrchestratorOutcome {
        val clean = AssistantInputValidator.stripControlChars(request.text).trim()
        if (clean.isBlank()) return OrchestratorOutcome.Refused(ResponseComposer.invalidInput())
        if (clean.length > maxInputChars) {
            return OrchestratorOutcome.Refused(ResponseComposer.inputTooLong(maxInputChars))
        }
        guard.priorResult(request.requestId)?.let { return it }

        val category = IntentRouter.categoryFor(clean)
        if (category in request.settings.excludedContextCategories) {
            return OrchestratorOutcome.Refused(
                "حسب إعداداتك، مش بستخدم بيانات «${IntentRouter.categoryLabel(category)}» في الردود. " +
                    "لو حابب أستخدمها، شيل الاستبعاد من إعدادات المساعد."
            )
        }

        val classified = AssistantIntentClassifier.classify(
            AssistantEngine.normalizeArabic(clean), request.snapshot, request.today, request.zone
        )
        val route = IntentRouter.route(clean, classified)

        if (route == AssistantRoute.EDIT && IntentRouter.isBulkDeleteRequest(clean)) {
            return when (val gate = AssistantPermissionGate.evaluateBulkDelete(request.confirmedBulk, itemized = false)) {
                is GateDecision.NeedsConfirmation -> OrchestratorOutcome.NeedsConfirmation(
                    toolId = gate.toolId, title = gate.title, details = gate.details,
                    action = null, requestId = request.requestId
                )
                is GateDecision.Refused -> OrchestratorOutcome.Refused(gate.reason)
                GateDecision.Allowed -> OrchestratorOutcome.Refused(ResponseComposer.bulkDeleteNeedsList())
            }
        }
        // إيقاف التركيز: شرح صادق بلا تنفيذ (STOP=(a) نهائي، أحمد
        // 2026-11-30 12:52). الفحص بلا شرط على المسار — العبارة
        // تُوجَّه QUESTION (ليست نية تنفيذية)، فيُعترَض عليها هنا قبل
        // محلل المرحلة 3 والمزود.
        if (IntentRouter.isStopFocusRequest(clean)) {
            return OrchestratorOutcome.Refused(ResponseComposer.stopFocusUnavailable())
        }

        // --- المرحلة 3 (v36): أفعال حقيقية قبل رد المحرك العام ---
        // المحلل يعمل على اللقطة + مدخلات المرحلة 3؛ أي فعل يمر بالبوابة
        // والتنفيذ والتحقق بإعادة القراءة مثل أفعال المحرك تمامًا.
        // نص غامض بلا اسم مهمة واضح يُرجَع توضيحًا بخيارات حقيقية.
        val phase3 = AssistantPhase3Parser.parse(
            clean, request.snapshot, request.taskDetails, request.habits,
            request.focusStatus, request.events, request.today, request.zone
        )
        when (phase3) {
            is Phase3Parse.Answered -> return OrchestratorOutcome.Answered(text = phase3.text)
            is Phase3Parse.Clarify -> return OrchestratorOutcome.Clarify(
                question = phase3.question, options = phase3.options
            )
            is Phase3Parse.Refused -> return OrchestratorOutcome.Refused(phase3.reason)
            is Phase3Parse.Action -> {
                val action = phase3.action
                val tool = ToolRegistry.resolve(action)
                    ?: return OrchestratorOutcome.Refused(ResponseComposer.unsupported())
                when (val gate = AssistantPermissionGate.evaluate(tool, phase3.confirmDetails, confirmed = request.confirmedAction == action)) {
                    is GateDecision.NeedsConfirmation -> return OrchestratorOutcome.NeedsConfirmation(
                        toolId = gate.toolId, title = gate.title, details = gate.details,
                        action = action, requestId = request.requestId
                    )
                    is GateDecision.Refused -> return OrchestratorOutcome.Refused(gate.reason)
                    GateDecision.Allowed -> Unit
                }
                return executeVerified(action, phase3.replyText, request)
            }
            Phase3Parse.NotPhase3 -> Unit
        }

        val reply = provider.reply(
            ProviderRequest(
                text = clean, snapshot = request.snapshot, settings = request.settings,
                facts = request.facts, profileText = request.profileText,
                today = request.today, zone = request.zone
            )
        ) ?: return OrchestratorOutcome.Failed(ResponseComposer.providerUnavailable())

        if (reply.proposedTask != null) {
            return OrchestratorOutcome.Answered(
                text = reply.text, learnedFact = reply.learnedFact,
                usedMemoryId = reply.usedMemoryId, proposedTask = reply.proposedTask
            )
        }
        if (reply.chips.isNotEmpty()) {
            return OrchestratorOutcome.Clarify(
                question = reply.text, options = reply.chips, learnedFact = reply.learnedFact
            )
        }
        val action = reply.action
            ?: return OrchestratorOutcome.Answered(
                text = reply.text, learnedFact = reply.learnedFact, usedMemoryId = reply.usedMemoryId
            )

        val tool = ToolRegistry.resolve(action)
            ?: return OrchestratorOutcome.Refused(ResponseComposer.unsupported())
        val description = describeAction(action)
        when (val gate = AssistantPermissionGate.evaluate(tool, description, confirmed = request.confirmedAction == action)) {
            is GateDecision.NeedsConfirmation -> return OrchestratorOutcome.NeedsConfirmation(
                toolId = gate.toolId, title = gate.title, details = gate.details,
                action = action, requestId = request.requestId
            )
            is GateDecision.Refused -> return OrchestratorOutcome.Refused(gate.reason)
            GateDecision.Allowed -> Unit
        }

        return executeVerified(action, reply.text, request)
    }

    /**
     * ينفّذ فعلًا واحدًا (من المحرك أو من محلل المرحلة 3) عبر المنفذ،
     * ويتحقق بإعادة القراءة من مصدر البيانات الفعلي، ويُسجّل النتيجة
     * في حارس عدم التكرار. الفشل أو عدم التحقق يُقالان بصراحة.
     */
    private suspend fun executeVerified(
        action: AssistantAction,
        replyText: String,
        request: OrchestratorRequest
    ): OrchestratorOutcome {
        // المرحلة 7 (v36): معاملات غير صالحة لا تُنفَّذ أبدًا — نقطة
        // الخنق الوحيدة قبل المنفذ، سواء جاء الفعل من المحرك أو من
        // محلل المرحلة 3 أو من بطاقة تأكيد.
        AssistantToolArgValidator.validate(action)?.let { reason ->
            return OrchestratorOutcome.Refused("مش هقدر أنفذ الإجراء ده: $reason")
        }
        if (!guard.claim(request.requestId)) {
            return guard.priorResult(request.requestId)
                ?: OrchestratorOutcome.Refused("الطلب ده اتنفذ قبل كده — مش هنفذه تاني.")
        }
        val description = describeAction(action)
        val outcome: OrchestratorOutcome = try {
            when (val result = executor.execute(action)) {
                ToolResult.Success -> {
                    val verified = runCatching { executor.verify(action) }.getOrDefault(false)
                    if (verified) {
                        OrchestratorOutcome.Executed(text = replyText, verified = true, action = action)
                    } else {
                        OrchestratorOutcome.Executed(
                            text = ResponseComposer.executedButUnverified(description), verified = false,
                            action = action
                        )
                    }
                }
                is ToolResult.Alternative -> OrchestratorOutcome.Answered(text = result.message)
                ToolResult.Failure -> OrchestratorOutcome.Failed(
                    ResponseComposer.executionFailed(description)
                )
            }
        } catch (e: Exception) {
            guard.release(request.requestId)
            return OrchestratorOutcome.Failed(ResponseComposer.executionFailed(description))
        }
        guard.record(request.requestId, outcome)
        return outcome
    }

    /** وصف عربي للفعل يُعرَض قبل التأكيد وفي رسائل النجاح/الفشل. */
    fun describeAction(action: AssistantAction): String = when (action) {
        is AssistantAction.AddTask -> "إضافة مهمة «${action.title}»"
        AssistantAction.LogWird -> "تسجيل ورد اليوم"
        is AssistantAction.StartFocus -> {
            val target = action.taskTitle?.let { " لمهمة «$it»" }.orEmpty()
            "بدء جلسة تركيز ${action.minutes} دقيقة$target"
        }
        is AssistantAction.CompleteTask -> "تعليم مهمة «${action.title}» كمنجزة"
        is AssistantAction.EditTask -> "تعديل مهمة «${action.title}»"
        is AssistantAction.PostponeTask -> "تأجيل مهمة «${action.title}»"
        is AssistantAction.DeleteTask -> "حذف مهمة «${action.title}»"
        is AssistantAction.SplitTask -> "تقسيم مهمة «${action.title}» إلى ${action.subtaskTitles.size} مهام فرعية"
        is AssistantAction.MarkHabitDone -> "تسجيل عادة «${action.habitName}» كمنجزة"
        AssistantAction.OpenQuran -> "فتح المصحف"
        AssistantAction.OpenToday -> "فتح خطة اليوم"
    }
}
