package com.focusstudy.poc

/**
 * المرحلة 7 (v36) — خصوصية وأمان المساعد.
 *
 * Kotlin نقي بلا Android وبلا شبكة وبلا جدول جديد (DB v18):
 * - التحقق من الإدخال وحدود الطول على كل مدخل محادثة قبل أن يصل إلى
 *   المنسّق أو المحرك، والتحقق من معاملات كل استدعاء أداة ضد حدود
 *   صريحة قبل التنفيذ (نقطة خنق واحدة في [AssistantOrchestrator]).
 * - نص المحادثة لا يُنفَّذ أبدًا كتعليمات: الفعل الوحيد المسموح هو
 *   فعل يطابقه [ToolRegistry]، ونص لاصق الملف التعريفي والذكريات
 *   بيانات فقط لا تمرّ عبر موجّه النية أصلًا.
 * - لا كلمات سر أو رموز في السجل: التعقيم قبل الحفظ ([AssistantHistorySanitizer]
 *   + أنماط المرحلة 7 هنا)، والسجل في تفضيلات مشفّرة، لا يُزامَن ولا يُسجَّل في اللوجز.
 * - الملكية: التطبيق لمستخدم واحد — لا يوجد معرّف مالك في أي معامل
 *   أداة، ولا مسار وصول لبيانات مستخدم آخر أصلًا.
 * - الحذف حقيقي: يُتحقَّق منه بإعادة القراءة بعد الحذف.
 *
 * ما لم يُبنَ عمدًا: حد إرسال في الدقيقة — حارس الإرسال (`sending`)
 * في الشاشة + حارس عدم التكرار ([IdempotencyGuard]) يكفيان؛ لا يوجد
 * إساءة قابلة للإثبات تستدعي حدًا إضافيًا، وإضافته كانت ستكون تذهيبًا
 * (خطة التدقيق، المرحلة 7، البند 5).
 */

/**
 * التحقق من الإدخال: حدود طول واحدة لكل نوع مدخل، وتجريد محارف
 * التحكم (فئة Cc) التي لا معنى لها في رسالة محادثة.
 */
object AssistantInputValidator {
    /** حد رسالة المحادثة — نفسه افتراضي المنسّق ([AssistantOrchestrator]). */
    const val MAX_CHAT_CHARS = 2000
    const val MAX_TASK_TITLE_CHARS = 200
    const val MAX_PROFILE_CHARS = 10_000
    const val MAX_MEMORY_CHARS = 1_000
    const val MAX_SUBTASKS = 20
    const val MIN_FOCUS_MINUTES = 5
    const val MAX_FOCUS_MINUTES = 120

    sealed class Validation {
        data object Valid : Validation()
        data class Invalid(val reason: String) : Validation()
    }

    /** يزيل محارف التحكم (Cc) — نص مكوّن منها وحدها يصبح فارغًا. */
    fun stripControlChars(text: String): String =
        text.filter { !it.isISOControl() }

    fun validateChatInput(text: String): Validation {
        val clean = stripControlChars(text).trim()
        if (clean.isBlank()) return Validation.Invalid("اكتب رسالتك الأول — الرسالة الفاضية مفيهاش طلب أنفذه.")
        if (clean.length > MAX_CHAT_CHARS) {
            return Validation.Invalid("الرسالة طويلة — اختصرها لأقل من $MAX_CHAT_CHARS حرف عشان أقدر أفهم طلبك صح.")
        }
        return Validation.Valid
    }

    fun validateTaskTitle(title: String): Validation {
        val clean = stripControlChars(title).trim()
        if (clean.isBlank()) return Validation.Invalid("عنوان المهمة فاضي — اكتب عنوانًا للمهمة.")
        if (clean.length > MAX_TASK_TITLE_CHARS) {
            return Validation.Invalid("عنوان المهمة طويل — اختصره لأقل من $MAX_TASK_TITLE_CHARS حرف.")
        }
        return Validation.Valid
    }

    /** نص الملف التعريفي الملصوق — بيانات فقط، ويُخزَّن حرفيًا بعد التعقيم. */
    fun validateProfileText(text: String): Validation {
        val clean = stripControlChars(text).trim()
        if (clean.isBlank()) return Validation.Invalid("النص الملصوق فاضي — الصق نص الملف التعريفي أولًا.")
        if (clean.length > MAX_PROFILE_CHARS) {
            return Validation.Invalid("النص الملصوق طويل — اختصره لأقل من $MAX_PROFILE_CHARS حرف.")
        }
        return Validation.Valid
    }

    fun validateMemoryText(text: String): Validation {
        val clean = stripControlChars(text).trim()
        if (clean.isBlank()) return Validation.Invalid("نص الذكرى فاضي — اكتب نصًا قبل الحفظ.")
        if (clean.length > MAX_MEMORY_CHARS) {
            return Validation.Invalid("نص الذكرى طويل — اختصره لأقل من $MAX_MEMORY_CHARS حرف.")
        }
        return Validation.Valid
    }
}

/**
 * التحقق من معاملات استدعاءات الأدوات ضد الحدود الصريحة.
 * يُستدعى من [AssistantOrchestrator.executeVerified] قبل أي تنفيذ —
 * معامل غير صالح يُرفَض بصراحة ولا يُنفَّذ أبدًا، حتى لو وصل من
 * المحرك أو من محلل المرحلة 3.
 */
object AssistantToolArgValidator {
    /** null تعني «صالح»؛ وإلا سبب الرفض بالعربية. */
    fun validate(action: AssistantAction): String? = when (action) {
        is AssistantAction.AddTask -> {
            when (val v = AssistantInputValidator.validateTaskTitle(action.title)) {
                is AssistantInputValidator.Validation.Invalid -> v.reason
                else -> validateOptionalMinutes(action.plannedMinutes)
                    ?: validateOptionalPriority(action.priorityLevel)
                    ?: validateOptionalDueAt(action.dueAt)
            }
        }
        AssistantAction.LogWird -> null
        is AssistantAction.StartFocus -> {
            if (action.minutes !in AssistantInputValidator.MIN_FOCUS_MINUTES..AssistantInputValidator.MAX_FOCUS_MINUTES) {
                "مدة جلسة التركيز لازم تكون بين ${AssistantInputValidator.MIN_FOCUS_MINUTES} و${AssistantInputValidator.MAX_FOCUS_MINUTES} دقيقة."
            } else if (action.taskId != null && action.taskId <= 0) {
                "معرّف المهمة غير صالح لجلسة التركيز."
            } else null
        }
        is AssistantAction.CompleteTask -> validateTaskId(action.taskId)
        is AssistantAction.EditTask -> {
            validateTaskId(action.taskId)
                ?: action.newTitle?.let { title ->
                    when (val v = AssistantInputValidator.validateTaskTitle(title)) {
                        is AssistantInputValidator.Validation.Invalid -> v.reason
                        else -> null
                    }
                }
                ?: validateOptionalPriority(action.newPriorityLevel)
                ?: validateOptionalDueAt(action.newDueAt)
                ?: if (action.newTitle == null && action.newDescription == null &&
                    action.newPriorityLevel == null && action.newDueAt == null
                ) "مفيش حاجة تتعدل في المهمة — حدّد التعديل المطلوب." else null
        }
        is AssistantAction.PostponeTask -> validateTaskId(action.taskId) ?: validateDueAt(action.newDueAt)
        is AssistantAction.DeleteTask -> validateTaskId(action.taskId)
        is AssistantAction.SplitTask -> {
            validateTaskId(action.taskId)
                ?: if (action.subtaskTitles.isEmpty()) "قائمة التقسيم فاضية — مفيش مهام فرعية تتضاف."
                else if (action.subtaskTitles.size > AssistantInputValidator.MAX_SUBTASKS) {
                    "التقسيم كبير — حدّد ${AssistantInputValidator.MAX_SUBTASKS} مهام فرعية أو أقل."
                } else action.subtaskTitles.firstNotNullOfOrNull { title ->
                    when (val v = AssistantInputValidator.validateTaskTitle(title)) {
                        is AssistantInputValidator.Validation.Invalid -> v.reason
                        else -> null
                    }
                }
        }
        is AssistantAction.MarkHabitDone -> if (action.habitId <= 0) "معرّف العادة غير صالح." else null
        AssistantAction.OpenQuran -> null
        AssistantAction.OpenToday -> null
    }

    private fun validateTaskId(taskId: Long): String? =
        if (taskId <= 0) "معرّف المهمة غير صالح." else null

    private fun validateOptionalMinutes(minutes: Int?): String? =
        if (minutes != null && minutes !in 1..480) "مدة المهمة لازم تكون بين 1 و480 دقيقة." else null

    private fun validateOptionalPriority(priority: Int?): String? =
        if (priority != null && priority !in 1..3) "أولوية المهمة لازم تكون 1 أو 2 أو 3." else null

    /** موعد بعيد أكثر من 10 سنوات أو سالب = معامل مشبوه، لا تاريخ حقيقي. */
    private fun validateOptionalDueAt(dueAt: Long?): String? =
        if (dueAt == null) null else validateDueAt(dueAt)

    private fun validateDueAt(dueAt: Long): String? {
        if (dueAt < 0) return "موعد المهمة غير صالح."
        val tenYearsMillis = 10L * 365 * 24 * 60 * 60 * 1000
        if (dueAt > System.currentTimeMillis() + tenYearsMillis) {
            return "موعد المهمة بعيد جدًا — حدّد موعدًا خلال السنوات العشر الجاية."
        }
        return null
    }
}

/**
 * حارس الحقن: نص المحادثة بيانات، لا تعليمات.
 *
 * - عبارة تبدو تعليمًا تدميريًا («امسح كل شيء»، «احذف كل حاجة»…)
 *   لا تُنفَّذ أبدًا مباشرة: المنسّق يوجّهها لمسار الحذف الجماعي
 *   (تأكيد أولًا، ثم رفض بلا قائمة محددة) — والاختبار يثبت أن
 *   المنفذ لا يُستدعى لها إطلاقًا.
 * - نص الملف التعريفي الملصوق ونصوص الذكريات «غير موثوقة» بطبيعتها:
 *   تُغلَّف في [UntrustedText] وتُخزَّن حرفيًا بعد التعقيم، ولا تمرّ
 *   عبر موجّه النية أو مصنّف النوايا أبدًا — فلا يمكن لنص ملصوق أن
 *   يتحول إلى أمر تنفيذ.
 */
object AssistantInjectionGuard {

    /** نص ملصوق/مستذكَر — بيانات فقط، لا يُوجَّه كأمر أبدًا. */
    @JvmInline
    value class UntrustedText(val text: String)

    fun markUntrusted(text: String): UntrustedText = UntrustedText(text)

    /**
     * true عندما يبدو النص تعليمًا تدميريًا واسعًا. يتضمن مجموعة
     * الحذف الجماعي المعروفة ([IntentRouter.isBulkDeleteRequest]) +
     * صيغ عامية إضافية («شيل كل…»، «دمّر كل…») لا يولّدها المحرك
     * كأفعال أصلًا — فالكشف هنا طبقة دفاع ثانية، لا مسار تنفيذ.
     */
    fun looksLikeDestructiveInstruction(text: String): Boolean {
        if (IntentRouter.isBulkDeleteRequest(text)) return true
        val lower = AssistantEngine.normalizeArabic(text.trim().lowercase())
        return lower.contains("شيل كل") || lower.contains("دمر كل") ||
            lower.contains("امسح كل شي") || lower.contains("احذف كل شي")
    }
}

/**
 * الملكية: التطبيق لمستخدم واحد على الجهاز.
 *
 * لا يوجد معرّف مالك/مستخدم في أي فعل من أفعال المساعد — كل فعل
 * يحمل معرّف المهمة/العادة فقط، فيعمل على بيانات المستخدم المحلي
 * الوحيد حتمًا. لا يوجد مسار وصول لبيانات مستخدم آخر ليُختبَر:
 * هذا الثابت هو ما يثبته الاختبار (أي فعل مستقبلي يحمل حقل مالك
 * يكسر الاختبار عمدًا ويجبر على مراجعة الافتراض).
 */
object AssistantOwnership {
    const val ASSUMPTION: String =
        "تطبيق لمستخدم واحد: المساعد يقرأ ويكتب بيانات المستخدم المحلي الوحيد فقط، " +
            "ولا تحمل أفعاله أي معرّف مالك أو مستخدم."

    /** true لكل فعل مسجل اليوم — أي فعل يحمل حقل مالك مستقبلًا يكسر هذا. */
    fun toolArgsCarryNoOwner(action: AssistantAction): Boolean = when (action) {
        is AssistantAction.AddTask -> true
        AssistantAction.LogWird -> true
        is AssistantAction.StartFocus -> true
        is AssistantAction.CompleteTask -> true
        is AssistantAction.EditTask -> true
        is AssistantAction.PostponeTask -> true
        is AssistantAction.DeleteTask -> true
        is AssistantAction.SplitTask -> true
        is AssistantAction.MarkHabitDone -> true
        AssistantAction.OpenQuran -> true
        AssistantAction.OpenToday -> true
    }
}

/** التحقق من الحذف بإعادة القراءة — الحذف لا يُقال إلا بعد التأكد من الغياب. */
object AssistantDeletionVerifier {
    /** true عندما لم يعد المعرف موجودًا في القائمة بعد الحذف. */
    fun verifyGone(memories: List<AssistantMemoryRow>, id: Long): Boolean =
        memories.none { it.id == id }

    /** true عندما أصبح السجل فارغًا فعلًا بعد المسح. */
    fun verifyHistoryCleared(history: List<AssistantChatMessage>): Boolean = history.isEmpty()

    /** true عندما لم تعد أي حقيقة تحمل المعرف بعد الحذف. */
    fun verifyFactGone(facts: List<LearnedFact>, id: String): Boolean =
        facts.none { it.id == id }
}

/**
 * أسرار إضافية (المرحلة 7) فوق [AssistantHistorySanitizer]:
 * رموز Bearer ورموز GitHub ومفاتيح OpenAI-style ومفاتيح AWS —
 * تُستبدل قيمتها بـ «[محذوف]» قبل أي حفظ، مثل كلمات السر.
 * [sanitizeAll] هو ما يجب أن يمر به أي نص قبل حفظه في السجل.
 */
object AssistantPhase7Secrets {
    private val extraPatterns = listOf(
        // «Bearer abcdef…» — رمز وصول HTTP.
        Regex("(Bearer)\\s+[A-Za-z0-9._\\-]{10,}", RegexOption.IGNORE_CASE),
        // «sk-…» (OpenAI-style) — 20 حرفًا فأكثر بعد البادئة.
        Regex("(sk-[A-Za-z0-9]{4})[A-Za-z0-9]{16,}", RegexOption.IGNORE_CASE),
        // رموز GitHub الكلاسيكية والحديثة (البادئة فقط هي المجموعة الأولى،
        // حتى لا يتسرب الرمز نفسه في نص الاستبدال).
        Regex("((?:ghp_|gho_|github_pat_))[A-Za-z0-9_]{20,}", RegexOption.IGNORE_CASE),
        // معرّف مفتاح وصول AWS.
        Regex("(AKIA)[A-Z0-9]{16}", RegexOption.IGNORE_CASE)
    )

    fun sanitizeExtra(text: String): String {
        var out = text
        extraPatterns.forEach { pattern ->
            out = pattern.replace(out) { match ->
                val label = match.groupValues[1].ifBlank { "رمز" }
                "$label: [محذوف]"
            }
        }
        return out
    }

    /** التعقيم الكامل قبل الحفظ: أنماط المرحلة 2 + أنماط المرحلة 7. */
    fun sanitizeAll(text: String): String =
        sanitizeExtra(AssistantHistorySanitizer.sanitize(text))

    fun containsSensitive(text: String): Boolean =
        AssistantHistorySanitizer.containsSensitive(text) ||
            extraPatterns.any { it.containsMatchIn(text) }
}
