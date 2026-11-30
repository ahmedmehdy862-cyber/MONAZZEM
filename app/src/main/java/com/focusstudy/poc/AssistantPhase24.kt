package com.focusstudy.poc

/**
 * المرحلتان 2 + 4 من مساعد مُنظِّم (v36) — الذاكرة والخصوصية + تجربة المحادثة.
 *
 * Kotlin نقي بلا Android وبلا شبكة وبلا جدول جديد في قاعدة البيانات
 * (الفرع على DB v18؛ أي جدول جديد كان سيتصادم مع v19 على مسار آخر):
 * - حالات المحادثة آلة حالات نقية يقودها المنسّق والشاشة فعلًا.
 * - استبعاد الفئات يُصفّر أقسام السياق قبل تحميلها في الرد — لا مجرد رفض
 *   السؤال بعد تحميل البيانات.
 * - تعقيم السجل: كلمة سر أو رمز أو مفتاح يُحذف من النسخة المحفوظة قبل
 *   الكتابة، ولا يُخزَّن أبدًا — والعرض في الجلسة وحدها يبقى كما كُتب.
 * - بطاقات نتائج صغيرة بروابط داخلية حقيقية، واقتراحات قابلة للتعديل
 *   قبل الإرسال، وشرح خصوصية صريح: لا شيء يغادر الجهاز.
 *
 * حدود صريحة:
 * - لا زر «إيقاف» وهمي أثناء التنفيذ: التنفيذ عملية ذرّية محلية فورية
 *   (استدعاء مستودع واحد + تحقق بإعادة القراءة)، فلا يوجد ما يُوقَف
 *   في منتصفه. الإيقاف الحقيقي الوحيد هو أثناء التفكير (تحميل السياق)
 *   وقبل بدء التنفيذ، وإيقاف الاستماع الصوتي — وكلاهما في الشاشة.
 * - إيقاف جلسة تركيز شغالة ما زال غير موصول (قرار تصميم مفتوح من
 *   المرحلة 3: جلسات SessionEngine مقفولة حتى انتهاء وقتها).
 * - دون إنترنت يعمل المحرك المحلي كاملًا من بيانات الجهاز؛ حالة
 *   «دون اتصال» لافتة صادقة فقط، لا خطأ شبكة مفتعلًا.
 */

/** حالات المحادثة — تُقاد من المنسّق والشاشة، لا من مؤقت شكلي. */
enum class AssistantConversationState(val label: String, val description: String) {
    IDLE("جاهز", "بانتظار رسالتك."),
    LISTENING("بستمع…", "الميكروفون شغال — اتكلم، واضغط تاني للإيقاف."),
    THINKING("بفكر…", "بحمّل بياناتك وبجهّز الرد — تقدر توقف قبل التنفيذ."),
    EXECUTING("بنفذ…", "بنفذ الإجراء المطلوب — عملية محلية سريعة."),
    SUCCESS("تم بنجاح", "اتنفذ الإجراء وتأكدت نتيجته من بياناتك."),
    NEEDS_CONFIRMATION("محتاج تأكيدك", "الإجراء ده مؤثر — أكّد أو ألغي من البطاقة."),
    ERROR("حصلت مشكلة", "ما اتنفذش الإجراء. جرّب تاني، أو نفذه من الشاشة نفسها."),
    OFFLINE("بدون إنترنت", "المساعد المحلي شغال من بيانات جهازك — ومفيش حاجة بتتبعت برّه.")
}

/**
 * آلة حالات المحادثة: انتقالات صريحة فقط، بلا قفزات.
 * - الإرسال: IDLE/OFFLINE/SUCCESS/ERROR ← THINKING.
 * - بدء التنفيذ: THINKING ← EXECUTING (مع اسم الإجراء الجاري).
 * - النتيجة: EXECUTING ← SUCCESS أو ERROR؛ وإلا ← IDLE.
 * - التأكيد: أي حالة ← NEEDS_CONFIRMATION، والإلغاء يعيدها IDLE بلا تنفيذ.
 * - دون اتصال: لافتة فقط — الإرسال مسموح دائمًا لأن المحرك محلي.
 */
class AssistantConversationStateMachine {
    var state: AssistantConversationState = AssistantConversationState.IDLE
        private set
    /** اسم الإجراء الجاري تنفيذه، يُعرض أثناء EXECUTING فقط. */
    var executingActionLabel: String? = null
        private set
    var lastError: String? = null
        private set
    var offline: Boolean = false
        private set

    /** الحالة الفعلية المعروضة: دون اتصال + خمول = لافتة OFFLINE، لا خطأ. */
    fun effectiveState(): AssistantConversationState =
        if (offline && state == AssistantConversationState.IDLE) AssistantConversationState.OFFLINE
        else state

    /** الإرسال مسموح دائمًا — المحرك محلي ويعمل دون إنترنت. */
    fun canSend(): Boolean = true

    /**
     * الإيقاف الآمن ممكن فقط أثناء التفكير (تحميل السياق قبل أي تنفيذ).
     * أثناء التنفيذ لا زر إيقاف: العملية ذرّية محلية فورية، فإيقاف
     * وهمي كان سيكذب على المستخدم.
     */
    fun canStopSafely(): Boolean = state == AssistantConversationState.THINKING

    fun onSend() {
        state = AssistantConversationState.THINKING
        executingActionLabel = null
        lastError = null
    }

    fun onListeningChanged(listening: Boolean) {
        if (listening) {
            state = AssistantConversationState.LISTENING
        } else if (state == AssistantConversationState.LISTENING) {
            state = AssistantConversationState.IDLE
        }
    }

    fun onExecuting(actionLabel: String) {
        state = AssistantConversationState.EXECUTING
        executingActionLabel = actionLabel
    }

    fun onSuccess() {
        state = AssistantConversationState.SUCCESS
        executingActionLabel = null
        lastError = null
    }

    fun onNeedsConfirmation() {
        state = AssistantConversationState.NEEDS_CONFIRMATION
        executingActionLabel = null
    }

    fun onError(message: String) {
        state = AssistantConversationState.ERROR
        executingActionLabel = null
        lastError = message
    }

    /** إلغاء بطاقة تأكيد: يعيد الخمول بلا أي تنفيذ — يُختبَر بالمنسّق. */
    fun onCancelled() {
        state = AssistantConversationState.IDLE
        executingActionLabel = null
        lastError = null
    }

    fun onOfflineChanged(isOffline: Boolean) {
        offline = isOffline
    }

    fun reset() {
        state = AssistantConversationState.IDLE
        executingActionLabel = null
        lastError = null
    }
}

/** بطاقة نتيجة صغيرة بعد تنفيذ ناجح، برابط داخلي للشاشة ذات الصلة. */
data class AssistantResultCard(
    val kind: String, // "task" | "habit" | "focus" | "wird" | "general"
    val title: String,
    val subtitle: String,
    /** مسار التنقل الداخلي: "tasks" | "life" | "today" | "quran". */
    val deepLink: String,
    val deepLinkLabel: String
)

/** يبني بطاقة نتيجة من الفعل المنفَّذ — null للأفعال بلا شاشة هدف. */
fun resultCardFor(action: AssistantAction, verified: Boolean): AssistantResultCard? {
    val note = if (verified) "واتأكدت من بياناتك." else "بس مش قادر أتأكد من النتيجة دلوقتي — افتح الشاشة للتأكيد."
    return when (action) {
        is AssistantAction.AddTask -> AssistantResultCard(
            kind = "task", title = "مهمة «${action.title}»",
            subtitle = "اتضافت لمهامك $note",
            deepLink = "tasks", deepLinkLabel = "فتح مهامي"
        )
        is AssistantAction.CompleteTask -> AssistantResultCard(
            kind = "task", title = "مهمة «${action.title}»",
            subtitle = "اتعلمت كمنجزة $note",
            deepLink = "tasks", deepLinkLabel = "فتح مهامي"
        )
        is AssistantAction.EditTask -> AssistantResultCard(
            kind = "task", title = "مهمة «${action.title}»",
            subtitle = "اتعدلت $note",
            deepLink = "tasks", deepLinkLabel = "فتح مهامي"
        )
        is AssistantAction.PostponeTask -> AssistantResultCard(
            kind = "task", title = "مهمة «${action.title}»",
            subtitle = "اتأجلت $note",
            deepLink = "tasks", deepLinkLabel = "فتح مهامي"
        )
        is AssistantAction.DeleteTask -> AssistantResultCard(
            kind = "task", title = "مهمة «${action.title}»",
            subtitle = "اتحذفت $note",
            deepLink = "tasks", deepLinkLabel = "فتح مهامي"
        )
        is AssistantAction.SplitTask -> AssistantResultCard(
            kind = "task", title = "مهمة «${action.title}»",
            subtitle = "اتقسمت لـ ${action.subtaskTitles.size} مهام فرعية $note",
            deepLink = "tasks", deepLinkLabel = "فتح مهامي"
        )
        is AssistantAction.MarkHabitDone -> AssistantResultCard(
            kind = "habit", title = "عادة «${action.habitName}»",
            subtitle = "اتسجلت كمنجزة ليوم ${action.day} $note",
            deepLink = "life", deepLinkLabel = "فتح حياتي"
        )
        is AssistantAction.StartFocus -> AssistantResultCard(
            kind = "focus",
            title = action.taskTitle?.let { "جلسة تركيز: «$it»" } ?: "جلسة تركيز",
            subtitle = "بدأت لمدة ${action.minutes} دقيقة $note",
            deepLink = "today", deepLinkLabel = "فتح اليوم"
        )
        AssistantAction.LogWird -> AssistantResultCard(
            kind = "wird", title = "ورد اليوم",
            subtitle = "اتسجل $note",
            deepLink = "quran", deepLinkLabel = "فتح المصحف"
        )
        AssistantAction.OpenQuran -> null
        AssistantAction.OpenToday -> null
    }
}

/**
 * تعقيم سجل المحادثة قبل الحفظ: أي قيمة بعد «كلمة السر/كلمة المرور/
 * password/token/مفتاح» تُستبدل بـ «[محذوف]» — فلا تُخزَّن كلمة سر
 * أو رمز أبدًا في السجل، ولا في الذكريات عند الحفظ عبر [AssistantMemoryStore].
 * التسمية نفسها تبقى (ليفهم المستخدم أن شيئًا حُذف)، والقيمة تختفي.
 */
object AssistantHistorySanitizer {
    private val secretPatterns = listOf(
        // «كلمة السر: 1234» / «كلمة المرور = abc» / «password: x»
        Regex(
            "(كلمة\\s*(السر|المرور|مرور)|password|passwd|pwd|token|api[-_ ]?key|secret|رمز\\s*الدخول)\\s*[:=]\\s*\\S+",
            RegexOption.IGNORE_CASE
        ),
        // «كلمة السر 1234» بلا نقطتين — القيمة كلمة واحدة بعد التسمية.
        Regex("(كلمة\\s*السر)\\s+\\S+", RegexOption.IGNORE_CASE),
        // «كلمة المرور 1234» بلا نقطتين.
        Regex("(كلمة\\s*المرور)\\s+\\S+", RegexOption.IGNORE_CASE),
        // المرحلة 7 (v36): رموز وصول ومفاتيح — المجموعة الأولى هي التسمية
        // فقط (البادئة)، لا القيمة، حتى لا يتسرب الرمز في نص الاستبدال.
        // «Bearer abcdef…» — رمز وصول HTTP.
        Regex("(Bearer)\\s+[A-Za-z0-9._\\-]{10,}", RegexOption.IGNORE_CASE),
        // «sk-…» (نمط OpenAI) — 20 حرفًا فأكثر بعد البادئة.
        Regex("(sk-[A-Za-z0-9]{4})[A-Za-z0-9]{16,}", RegexOption.IGNORE_CASE),
        // رموز GitHub الكلاسيكية والحديثة (البادئة فقط هي المجموعة الأولى).
        Regex("((?:ghp_|gho_|github_pat_))[A-Za-z0-9_]{20,}", RegexOption.IGNORE_CASE),
        // معرّف مفتاح وصول AWS.
        Regex("(AKIA)[A-Z0-9]{16}", RegexOption.IGNORE_CASE)
    )

    fun sanitize(text: String): String {
        var out = text
        secretPatterns.forEach { pattern ->
            out = pattern.replace(out) { match ->
                val label = match.groupValues[1]
                "$label: [محذوف]"
            }
        }
        return out
    }

    /** true عندما يحتوي النص على نمط سرّ — للاختبار وللتحقق قبل الحفظ. */
    fun containsSensitive(text: String): Boolean =
        secretPatterns.any { it.containsMatchIn(text) }

    /** هل تغيّر النص بعد التعقيم؟ (أي هل حُذفت قيمة حساسة فعلًا؟) */
    fun wasSanitized(text: String): Boolean = sanitize(text) != text
}

/**
 * استبعاد فئات البيانات من التخصيص (المرحلة 2): يُصفّر أقسام اللقطة
 * المستبعدة قبل أن يراها المحرك أو الرد — فالفئة المستبعدة لا تُحمَّل
 * في السياق أصلًا، ولا تُستخدم في الاقتراحات ولا في الردود.
 * المنسّق يرفض أصلًا السؤال عن فئة مستبعدة؛ هذا هو الطبقة الثانية:
 * حتى الأسئلة العامة لا ترى بيانات الفئة.
 */
object AssistantContextExclusions {

    /** الفئات القابلة للاستبعاد من واجهة الخصوصية — المعرّف + التسمية العربية. */
    val EXCLUDABLE_CATEGORIES: List<Pair<String, String>> = listOf(
        "tasks" to "المهام",
        "wird" to "الورد",
        "money" to "الفلوس",
        "habits" to "العادات",
        "mood" to "المزاج",
        "health" to "الصحة",
        "focus" to "التركيز",
        "prayer" to "الصلاة"
    )

    fun labelFor(category: String): String =
        EXCLUDABLE_CATEGORIES.firstOrNull { it.first == category }?.second
            ?: IntentRouter.categoryLabel(category)

    /** يُصفّر أقسام اللقطة المستبعدة ويعيد لقطة جديدة — الأصل بلا تغيير. */
    fun applyExclusions(snapshot: AssistantSnapshot, excluded: Set<String>): AssistantSnapshot {
        if (excluded.isEmpty()) return snapshot
        var next = snapshot
        var ctx = snapshot.context
        var learned = ctx.learned
        var entries = ctx.profileEntries
        if ("tasks" in excluded) {
            next = next.copy(
                openTasksToday = 0, doneTasksToday = 0,
                nextTaskTitle = null, nextTaskDueText = null, openTasks = emptyList()
            )
            ctx = ctx.copy(overdueTasks = emptyList(), overdueCount = 0, mostDelayedCategory = null, delayedCategoryLateRate = 0.0)
            entries = entries.filter { it.key != "most_delayed_category" }
        }
        if ("wird" in excluded) {
            next = next.copy(wirdDoneToday = false, wirdTotalPages = 0, wirdNextPage = 0)
            ctx = ctx.copy(wirdStreakDays = 0, longestWirdStreakDays = 0)
            learned = learned.copy(wirdStreakDays = 0, longestWirdStreakDays = 0, wirdTotalDays = 0)
            entries = entries.filter { it.key != "best_wird_hour" && it.key != "wird_streak" }
        }
        if ("money" in excluded) {
            ctx = ctx.copy(spentToday = 0.0, spentMonth = 0.0, topExpenseCategory = null)
            learned = learned.copy(topExpenseCategory = null, avgDailySpend30d = 0.0)
        }
        if ("habits" in excluded) {
            next = next.copy(habitsDoneToday = 0, habitsTotal = 0)
            ctx = ctx.copy(habitRates = emptyMap(), habitNames = emptyMap(), habitsDoneTodayCount = 0, habitStreaks = emptyMap())
            learned = learned.copy(habitRates = emptyMap())
        }
        if ("mood" in excluded) {
            next = next.copy(moodToday = null)
            ctx = ctx.copy(moodToday = null, moodAvg7d = null)
            learned = learned.copy(moodAvg7d = null, moodOnFocusDaysAvg = null, moodOnNoFocusDaysAvg = null)
        }
        if ("health" in excluded) {
            next = next.copy(dailyCalorieTarget = null, caloriesToday = 0, exerciseDaysThisWeek = 0)
            ctx = ctx.copy(exerciseDays7d = 0)
            learned = learned.copy(exerciseDays7d = 0)
        }
        if ("focus" in excluded) {
            next = next.copy(focusActiveTaskTitle = null, focusActiveEndsAt = null)
            ctx = ctx.copy(focusMinutesToday = 0, focusSessionsToday = 0, focusMinutes7dAvg = 0.0)
            learned = learned.copy(bestFocusHours = emptyList(), bestWirdHour = learned.bestWirdHour, preferredFocusMinutes = null, focusMinutesPerDayAvg = 0.0)
            entries = entries.filter { it.key != "best_focus_hour" && it.key != "preferred_focus_minutes" }
        }
        if ("prayer" in excluded) {
            next = next.copy(nextPrayerName = null, nextPrayerTime = null)
        }
        ctx = ctx.copy(learned = learned, profileEntries = entries)
        return next.copy(context = ctx)
    }
}

/** عمليات نقية على قائمة الذكريات المعروضة — تُختبَر بلا قاعدة بيانات. */
object AssistantMemoryListOps {
    fun deleteById(memories: List<AssistantMemoryRow>, id: Long): List<AssistantMemoryRow> =
        memories.filter { it.id != id }

    /** تعديل نص ذكرى: نص فارغ = بلا تغيير (لا تُحفظ ذكرى فارغة أبدًا). */
    fun editText(memories: List<AssistantMemoryRow>, id: Long, newText: String): List<AssistantMemoryRow> {
        val clean = newText.trim()
        if (clean.isBlank()) return memories
        return memories.map { if (it.id == id) it.copy(text = clean) else it }
    }

    fun clearAll(): List<AssistantMemoryRow> = emptyList()
}

/** اقتراح سريع قابل للتعديل قبل الإرسال: تحضير، وتأكيد بعد التعديل. */
object AssistantSuggestionEditor {
    /** النص الجاهز للتعديل في حقل الإدخال — كما هو، بلا قصّ للمعنى. */
    fun prepare(sendText: String): String = sendText.trim()

    /**
     * تأكيد الإرسال بعد التعديل: null تعني «لا ترسل شيئًا» (الحقل الفارغ
     * بعد التعديل لا يُرسل)، وإلا النص المعدَّل مقصوص الأطراف.
     */
    fun confirmEdit(original: String, edited: String): String? {
        val clean = edited.trim()
        if (clean.isBlank()) return null
        return clean
    }

    fun isChanged(original: String, edited: String): Boolean =
        original.trim() != edited.trim()
}

/** نصوص شرح الخصوصية المعروضة في الواجهة — صريحة بلا مواربة. */
object AssistantPrivacyExplainer {
    const val STORED_LOCALLY: String =
        "إيه اللي بيتخزن؟ على جهازك بس، ومفيش نسخة تانية في أي مكان: " +
            "إعدادات المساعد واسمك ونبرتك، والحقائق اللي اتعلمتها منك، وملفك التعريفي، " +
            "وسجل المحادثة (آخر 200 رسالة)، والذكريات وأنماط سلوكك في قاعدة بيانات التطبيق على جهازك. " +
            "الإعدادات والحقائق والسجل في تفضيلات مشفّرة على الجهاز؛ والذكريات في قاعدة البيانات المحلية."
    const val LEAVES_DEVICE: String =
        "إيه اللي بيطلع برّه جهازك؟ ولا حاجة. المساعد محلي بالكامل: بلا إنترنت، وبلا مزود " +
            "ذكاء اصطناعي متصل، وبلا حساب سحابي، وبلا تتبع أو تحليلات. بيانات المساعد مش من ضمن " +
            "المزامنة أصلًا — لا المهام ولا غيرها من بيانات المساعد بتترفع للسيرفر."
    const val HOW_TO_DELETE: String =
        "إزاي تمسح كل حاجة؟ من نفس الصفحة دي: «مسح سجل المحادثة» بيمسح الرسائل المحفوظة، " +
            "و«مسح كل الذكريات» بيمسح الذكريات المحفوظة، وحذف الملف التعريفي والحقائق بيمسحهم " +
            "من التفضيلات، و«مسح كل بيانات المساعد» بيعمل ده كله مرة واحدة — وبعد كل مسح بنعيد " +
            "القراءة من التخزين للتأكد إن الحاجة اتمسحت فعلًا، مش بس اتخفت من الشاشة."
    const val NO_SENSITIVE_INFERENCE: String =
        "المساعد مش بيستنتج عنك صفات حساسة، ومش بيخزن كلمات سر أو رموز أو مفاتيح — " +
            "ولو كتبت كلمة سر في المحادثة بالغلط، بتتحذف من النسخة المحفوظة قبل التخزين."
}
