package com.focusstudy.poc.desktop

/**
 * خصوصية وأمان محادثة المساعد على ويندوز (المرحلة 7، v36).
 *
 * مرآة لأندرويد حرفيًا — نفس الأنماط ونفس نص الاستبدال:
 * - معقّم أندرويد في AssistantPhase24.kt (المرحلتان 2+4):
 *   كلمة السر/كلمة المرور/password/token بأشكالها العربية والإنجليزية.
 * - أسرار أندرويد الإضافية في AssistantPhase7Security.kt (المرحلة 7):
 *   رموز Bearer وsk- وGitHub وAWS.
 *
 * القاعدة: أي نص محادثة يمرّ من هنا قبل الحفظ — فلا تُخزَّن كلمة سر
 * أو رمز أبدًا في السجل ولا في الحقائق المتعلَّمة، ولا يُسجَّل في
 * اللوجز (سطح المكتب لا يسجّل نص المحادثة أصلًا). التسمية نفسها
 * تبقى (ليفهم المستخدم أن شيئًا حُذف)، والقيمة تختفي.
 *
 * Kotlin نقي بلا شبكة — قابل للاختبار على JVM مباشرة.
 */
object AssistantHistorySanitizerDesktop {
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
        // «Bearer <token>» — رمز وصول HTTP (المجموعة الأولى هي التسمية فقط).
        Regex("(Bearer)\\s+[A-Za-z0-9._\\-]{10,}", RegexOption.IGNORE_CASE),
        // «sk-…» — 20 حرفًا فأكثر بعد البادئة.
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
 * حدود إدخال المحادثة على ويندوز — مرآة لأندرويد
 * (AssistantInputValidator في AssistantPhase7Security.kt).
 *
 * حد رسالة المحادثة واحد على المنصتين: 2000 حرف. يُفرَض في ثلاث
 * طبقات: حقل الإدخال في الواجهة (قصّ عند الكتابة)، ومدخل المحرك
 * (رفض برسالة عربية)، ومسار الحفظ في AssistantDesktopStore
 * (قصّ دفاعي لرسائل المستخدم).
 */
object AssistantChatLimits {
    /** حد رسالة المحادثة — نفسه في أندرويد (MAX_CHAT_CHARS). */
    const val MAX_CHAT_CHARS = 2000

    /** يزيل محارف التحكم (Cc) — نص مكوّن منها وحدها يصبح فارغًا. */
    fun stripControlChars(text: String): String =
        text.filter { !it.isISOControl() }

    /** رسالة صالحة للإرسال؟ null تعني صالحة؛ وإلا سبب الرفض بالعربية. */
    fun validateChatInput(text: String): String? {
        val clean = stripControlChars(text).trim()
        if (clean.isBlank()) return "اكتب رسالتك الأول."
        if (clean.length > MAX_CHAT_CHARS) {
            return "الرسالة طويلة — اختصرها لأقل من $MAX_CHAT_CHARS حرف عشان أقدر أفهم طلبك صح."
        }
        return null
    }
}
