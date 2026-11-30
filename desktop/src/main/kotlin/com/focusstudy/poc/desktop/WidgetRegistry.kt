package com.focusstudy.poc.desktop

/**
 * Widget Registry — v36 Phase 2 (Core Engine).
 *
 * The single registry of every widget مُنظِّم can show, shared by Android and
 * Windows. Widget IDs are stable strings: the same ID means the same widget on
 * both platforms, and the desktop agent implements this exact registry without
 * asking. The registry is data, not UI: the Android Glance UI lands in Phase 4
 * and the Windows floating-widget UI in Phase 5, but both render these
 * definitions.
 *
 * OUTSIDE THE APP (Ahmed 2026-11-30 06:09): every widget in this registry is
 * an outside-the-app widget — on Android a real Home Screen widget added from
 * the launcher's widget picker, visible and usable on the home screen without
 * opening the app; on Windows a floating Desktop widget outside the app
 * window. A widget that only works inside the app does not belong here.
 *
 * Scope decisions (settled 2026-11-30):
 * - D-1 Arabic-only: every name/description/setting label here is Arabic.
 * - D-2 hadith / dua / quote widgets are DROPPED (no trusted source); they
 *   are not in this registry and must not be re-added without a source.
 * - D-3 tasbeeh / layout / theme data is LOCAL-ONLY: no widget here syncs
 *   its state across devices (the server whitelist has no such collection).
 * - No widget exposes app-blocking controls or credentials (§12 of the
 *   prompt): widgets must never bypass blocking, and no passwords or sync
 *   passphrases appear in a widget.
 *
 * Pure Kotlin: no Android imports, so the same file's contract can be read
 * (and unit-tested) without a device, and the desktop side can mirror it.
 */
enum class WidgetCategory(val key: String, val label: String) {
    PRODUCTIVITY("productivity", "الإنتاجية والمهام"),
    FOCUS("focus", "الوقت والتركيز"),
    HABITS("habits", "العادات والأهداف"),
    STUDY("study", "الدراسة"),
    ISLAMIC("islamic", "الإسلامية"),
    PERSONAL("personal", "الشخصية"),
    APP("app", "التطبيق")
}

/**
 * Nominal size on a 4-column dashboard grid (and, for the home screen, the
 * minimum cell size the widget asks the launcher for). The launcher and the
 * in-app editor may give a widget more room; they must never give it less
 * than [minWidthDp] x [minHeightDp].
 */
enum class WidgetSize(
    val key: String,
    val label: String,
    val columns: Int,
    val rows: Int,
    val minWidthDp: Int,
    val minHeightDp: Int
) {
    SMALL("small", "صغير", 2, 1, 180, 110),
    MEDIUM("medium", "متوسط", 2, 2, 180, 180),
    LARGE("large", "كبير", 4, 2, 360, 180),
    WIDE("wide", "عريض", 4, 1, 360, 110),
    TALL("tall", "طويل", 2, 3, 180, 260);

    companion object {
        fun from(key: String?): WidgetSize = entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}

enum class SettingType(val key: String) {
    CHOICE("choice"),
    NUMBER("number"),
    BOOLEAN("boolean")
}

data class SettingOption(val value: String, val label: String)

data class WidgetSettingDef(
    val key: String,
    val label: String,
    val type: SettingType,
    val defaultValue: String,
    val options: List<SettingOption> = emptyList(),
    val minValue: Int = 0,
    val maxValue: Int = 0
)

enum class WidgetActionKind(val key: String) {
    OPEN("open"),
    INCREMENT("increment"),
    DECREMENT("decrement"),
    RESET("reset"),
    TOGGLE("toggle"),
    COMPLETE("complete"),
    START("start"),
    STOP("stop"),
    NEXT("next")
}

data class WidgetActionDef(val key: String, val label: String, val kind: WidgetActionKind)

/** Whether the widget's data is ready to be rendered on a platform. */
enum class WidgetReadiness(val key: String, val label: String) {
    /** Data exists (or is built in Phase 2); the widget UI lands in Phase 4 (Android) / Phase 5 (Windows). */
    DEFINED("defined", "معرّف — الواجهة في المرحلة التالية"),
    /** Data exists, but the platform needs a Phase 5 prerequisite first (see [WidgetDefinition.windowsNote]). */
    NEEDS_PHASE_5("needs_phase_5", "يحتاج متطلبًا من المرحلة 5")
}

data class WidgetDefinition(
    val id: String,
    val name: String,
    val description: String,
    /** Key the platform maps to its own icon (Android Material icon name / Windows glyph key). */
    val iconKey: String,
    val category: WidgetCategory,
    val sizes: Set<WidgetSize>,
    val settings: List<WidgetSettingDef> = emptyList(),
    val actions: List<WidgetActionDef> = listOf(WidgetActionDef("open", "فتح", WidgetActionKind.OPEN)),
    /** Data sources, by table/store name (e.g. "tasks", "tasbeeh_counts"). */
    val dataSources: List<String> = emptyList(),
    val androidReadiness: WidgetReadiness = WidgetReadiness.DEFINED,
    val windowsReadiness: WidgetReadiness = WidgetReadiness.DEFINED,
    /** Outside-the-app behaviour on Android (Glance home-screen widget). */
    val androidNote: String = "ويدجت شاشة رئيسية (Glance): يُضاف من منتقي الويدجت، يعرض البيانات ويتفاعل دون فتح التطبيق، ويُحدَّث عند تغيير البيانات.",
    /** Outside-the-app behaviour on Windows (floating Desktop widget). */
    val windowsNote: String = "ويدجت سطح مكتب عائم: نافذة مستقلة خارج نافذة التطبيق، قابلة للتحريك وتغيير الحجم، تحفظ موضعها.",
    /** What refreshes the widget outside the app (event-driven; never a blind poll). */
    val refreshTrigger: String = "تغيير البيانات في التطبيق"
)

/**
 * The registry itself. IDs are frozen once published: renaming an ID orphans
 * every saved dashboard instance that references it. Add new widgets by
 * appending a definition; never reuse an ID for a different widget.
 *
 * Build order (Ahmed 2026-11-30 06:06): tasbeeh, today-tasks, daily-progress
 * (today-completion), pomodoro, adhkar-* first; the rest follow. The five
 * priority widgets are the build order, not the limit — this registry covers
 * every feature in the app (see registry-contract.md §Feature→Widget).
 */
object WidgetRegistry {

    private fun filterSetting(default: String) = WidgetSettingDef(
        key = "filter", label = "التصفية", type = SettingType.CHOICE, defaultValue = default,
        options = listOf(
            SettingOption("today", "اليوم فقط"),
            SettingOption("all", "الكل"),
            SettingOption("overdue", "المتأخرة فقط")
        )
    )

    private fun maxItemsSetting(default: Int) = WidgetSettingDef(
        key = "maxItems", label = "أقصى عدد للعناصر", type = SettingType.NUMBER,
        defaultValue = default.toString(), minValue = 1, maxValue = 10
    )

    private fun showCompletedSetting() = WidgetSettingDef(
        key = "showCompleted", label = "إظهار المكتملة", type = SettingType.BOOLEAN, defaultValue = "false"
    )

    val all: List<WidgetDefinition> = listOf(
        // ---- A. الإنتاجية والمهام -------------------------------------------------
        WidgetDefinition(
            id = "today-tasks", name = "مهام اليوم", description = "مهام اليوم مع إكمالها من الويدجت نفسه.",
            iconKey = "checklist", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            settings = listOf(filterSetting("today"), maxItemsSetting(5), showCompletedSetting()),
            actions = listOf(
                WidgetActionDef("open", "فتح المهام", WidgetActionKind.OPEN),
                WidgetActionDef("complete", "إكمال مهمة", WidgetActionKind.COMPLETE)
            ),
            dataSources = listOf("tasks"),
            refreshTrigger = "إضافة مهمة أو إكمالها أو تعديلها، في أي جهة"
        ),
        WidgetDefinition(
            id = "completed-tasks", name = "المهام المكتملة", description = "ما أنجزته اليوم، وعدد المهام المكتملة.",
            iconKey = "check_circle", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("tasks"),
            refreshTrigger = "إكمال مهمة أو التراجع عن إكمالها"
        ),
        WidgetDefinition(
            id = "priority-tasks", name = "المهام ذات الأولوية", description = "المهام العاجلة والمهمة أولًا.",
            iconKey = "priority_high", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            actions = listOf(
                WidgetActionDef("open", "فتح المهام", WidgetActionKind.OPEN),
                WidgetActionDef("complete", "إكمال مهمة", WidgetActionKind.COMPLETE)
            ),
            dataSources = listOf("tasks"),
            refreshTrigger = "إضافة مهمة أو إكمالها أو تغيير أولويتها"
        ),
        WidgetDefinition(
            id = "today-completion", name = "نسبة إنجاز اليوم", description = "دائرة تقدّم مهام اليوم (المنجزة / الكل).",
            iconKey = "pie_chart", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            dataSources = listOf("tasks"),
            refreshTrigger = "إكمال مهمة أو إضافة مهمة جديدة"
        ),
        WidgetDefinition(
            id = "weekly-progress", name = "التقدم الأسبوعي", description = "إنجاز المهام ووقت التركيز خلال الأسبوع.",
            iconKey = "bar_chart", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.WIDE),
            dataSources = listOf("tasks", "sessions"),
            refreshTrigger = "إكمال مهمة أو إنهاء جلسة تركيز"
        ),
        WidgetDefinition(
            id = "upcoming-deadlines", name = "المواعيد النهائية القادمة", description = "أقرب المواعيد النهائية للمهام.",
            iconKey = "event", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("tasks"),
            refreshTrigger = "إضافة مهمة بموعد أو تغيير موعد"
        ),
        WidgetDefinition(
            id = "daily-goals", name = "الأهداف اليومية", description = "أهداف اليوم ونسبة تحقيق كل هدف.",
            iconKey = "flag", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("goals", "goal_links"),
            refreshTrigger = "تغيير تقدّم هدف مرتبط بمهمة أو مهارة"
        ),
        WidgetDefinition(
            id = "overdue-tasks", name = "المهام المتأخرة", description = "المهام التي تجاوزت موعدها ولم تُنجز.",
            iconKey = "alarm", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            actions = listOf(
                WidgetActionDef("open", "فتح المهام", WidgetActionKind.OPEN),
                WidgetActionDef("complete", "إكمال مهمة", WidgetActionKind.COMPLETE)
            ),
            dataSources = listOf("tasks"),
            refreshTrigger = "انتهاء موعد مهمة أو إكمالها"
        ),
        WidgetDefinition(
            id = "next-task", name = "المهمة التالية", description = "أقرب مهمة تالية مع زر بدء جلسة لها.",
            iconKey = "arrow_forward", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.WIDE),
            actions = listOf(
                WidgetActionDef("open", "فتح المهمة", WidgetActionKind.OPEN),
                WidgetActionDef("start", "بدء جلسة", WidgetActionKind.START)
            ),
            dataSources = listOf("tasks"),
            refreshTrigger = "إكمال المهمة الحالية أو إضافة مهمة أقرب"
        ),
        WidgetDefinition(
            id = "quick-notes", name = "الملاحظات السريعة", description = "أحدث ملاحظاتك الخاصة، مع كتابة ملاحظة سريعة.",
            iconKey = "note", category = WidgetCategory.PRODUCTIVITY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            settings = listOf(maxItemsSetting(3)),
            actions = listOf(
                WidgetActionDef("open", "فتح النوتة", WidgetActionKind.OPEN)
            ),
            dataSources = listOf("notes"),
            refreshTrigger = "إضافة ملاحظة أو تعديلها أو حذفها"
        ),
        // ---- B. الوقت والتركيز ---------------------------------------------------
        WidgetDefinition(
            id = "pomodoro", name = "مؤقت بومودورو", description = "مؤقت التركيز (25 دقيقة افتراضيًا) مع بدء وإيقاف.",
            iconKey = "timer", category = WidgetCategory.FOCUS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            settings = listOf(
                WidgetSettingDef("minutes", "مدة الجلسة (دقيقة)", SettingType.NUMBER, "25", minValue = 5, maxValue = 120)
            ),
            actions = listOf(
                WidgetActionDef("start", "بدء", WidgetActionKind.START),
                WidgetActionDef("stop", "إيقاف", WidgetActionKind.STOP)
            ),
            dataSources = listOf("sessions"),
            windowsReadiness = WidgetReadiness.NEEDS_PHASE_5,
            windowsNote = "ويدجت سطح مكتب عائم لمؤقت التركيز. يحتاج أولًا استمرارية مؤقت Windows عبر إعادة التشغيل (المرحلة 5)؛ مؤقت Windows الحالي في الذاكرة فقط.",
            refreshTrigger = "بدء جلسة أو إيقافها أو انتهاؤها — لا يوجد تحديث دوري بالثواني؛ الحالة تُدفع عند الحدث"
        ),
        WidgetDefinition(
            id = "current-focus-session", name = "جلسة التركيز الحالية", description = "الجلسة الجارية والوقت المتبقي فيها.",
            iconKey = "play_circle", category = WidgetCategory.FOCUS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.WIDE),
            actions = listOf(
                WidgetActionDef("stop", "إنهاء الجلسة", WidgetActionKind.STOP),
                WidgetActionDef("open", "فتح الجلسة", WidgetActionKind.OPEN)
            ),
            dataSources = listOf("sessions"),
            windowsReadiness = WidgetReadiness.NEEDS_PHASE_5,
            windowsNote = "ويدجت سطح مكتب عائم. يحتاج استمرارية مؤقت Windows عبر إعادة التشغيل (المرحلة 5).",
            refreshTrigger = "بدء جلسة أو إنهاؤها أو انتهاء وقتها"
        ),
        WidgetDefinition(
            id = "task-time-left", name = "الوقت المتبقي للمهمة", description = "الدقائق المتبقية من خطة المهمة المختارة.",
            iconKey = "hourglass_top", category = WidgetCategory.FOCUS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            settings = listOf(
                WidgetSettingDef("taskId", "المهمة", SettingType.CHOICE, "next",
                    options = listOf(SettingOption("next", "المهمة التالية تلقائيًا")))
            ),
            dataSources = listOf("tasks", "sessions"),
            windowsReadiness = WidgetReadiness.NEEDS_PHASE_5,
            windowsNote = "ويدجت سطح مكتب عائم. يحتاج استمرارية مؤقت Windows عبر إعادة التشغيل (المرحلة 5).",
            refreshTrigger = "بدء جلسة أو تسجيل دقائق تركيز"
        ),
        WidgetDefinition(
            id = "today-schedule", name = "جدول اليوم", description = "مواعيد وجلسات اليوم مرتبة زمنيًا.",
            iconKey = "today", category = WidgetCategory.FOCUS,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("events", "tasks"),
            refreshTrigger = "إضافة موعد أو جلسة أو تغييرهما"
        ),
        WidgetDefinition(
            id = "weekly-calendar", name = "التقويم الأسبوعي", description = "نظرة على الأسبوع: المواعيد والجلسات لكل يوم.",
            iconKey = "calendar_month", category = WidgetCategory.FOCUS,
            sizes = setOf(WidgetSize.LARGE, WidgetSize.WIDE),
            dataSources = listOf("events", "sessions"),
            refreshTrigger = "إضافة موعد أو جلسة أو تغييرهما"
        ),
        WidgetDefinition(
            id = "focus-stats", name = "إحصائيات وقت التركيز", description = "دقائق التركيز اليوم والأسبوع، وعدد الجلسات.",
            iconKey = "insights", category = WidgetCategory.FOCUS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.WIDE),
            dataSources = listOf("sessions", "tasks"),
            refreshTrigger = "إنهاء جلسة تركيز"
        ),
        WidgetDefinition(
            id = "focus-start-stop", name = "بدء / إيقاف جلسة التركيز", description = "زر سريع لبدء جلسة تركيز أو إيقاف الجارية.",
            iconKey = "play_arrow", category = WidgetCategory.FOCUS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.WIDE),
            actions = listOf(
                WidgetActionDef("start", "بدء جلسة", WidgetActionKind.START),
                WidgetActionDef("stop", "إيقاف الجلسة", WidgetActionKind.STOP)
            ),
            dataSources = listOf("sessions"),
            windowsReadiness = WidgetReadiness.NEEDS_PHASE_5,
            windowsNote = "ويدجت سطح مكتب عائم. يحتاج استمرارية مؤقت Windows عبر إعادة التشغيل (المرحلة 5). لا يقدّم حظر تطبيقات على Windows — الحظر Android فقط.",
            refreshTrigger = "بدء جلسة أو إيقافها"
        ),
        // ---- C. العادات والأهداف --------------------------------------------------
        WidgetDefinition(
            id = "today-habits", name = "عادات اليوم", description = "عادات اليوم مع وضع علامة الإنجاز من الويدجت.",
            iconKey = "favorite", category = WidgetCategory.HABITS,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            settings = listOf(maxItemsSetting(5)),
            actions = listOf(
                WidgetActionDef("open", "فتح العادات", WidgetActionKind.OPEN),
                WidgetActionDef("toggle", "تسجيل إنجاز عادة", WidgetActionKind.TOGGLE)
            ),
            dataSources = listOf("habits", "habit_logs"),
            refreshTrigger = "تسجيل عادة أو التراجع عنه، في أي جهة"
        ),
        WidgetDefinition(
            id = "habit-streak", name = "سلسلة الالتزام", description = "أطول سلسلة أيام متتالية لإنجاز العادات.",
            iconKey = "local_fire_department", category = WidgetCategory.HABITS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            settings = listOf(
                WidgetSettingDef("habitId", "العادة", SettingType.CHOICE, "all",
                    options = listOf(SettingOption("all", "كل العادات")))
            ),
            dataSources = listOf("habits", "habit_logs"),
            refreshTrigger = "تسجيل عادة لليوم"
        ),
        WidgetDefinition(
            id = "habit-completion", name = "نسبة إنجاز العادات", description = "نسبة عادات اليوم المنجزة.",
            iconKey = "donut_large", category = WidgetCategory.HABITS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            dataSources = listOf("habits", "habit_logs"),
            refreshTrigger = "تسجيل عادة أو التراجع عنه"
        ),
        WidgetDefinition(
            id = "habit-weekly", name = "التقدم الأسبوعي للعادات", description = "إنجاز العادات يومًا بيوم خلال الأسبوع.",
            iconKey = "view_week", category = WidgetCategory.HABITS,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.WIDE),
            dataSources = listOf("habits", "habit_logs"),
            refreshTrigger = "تسجيل عادة لليوم"
        ),
        WidgetDefinition(
            id = "personal-goals", name = "الأهداف الشخصية", description = "أهدافك بمقياسها ومهلتها ونسبة تحقيقها.",
            iconKey = "flag", category = WidgetCategory.HABITS,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("goals", "goal_links"),
            refreshTrigger = "تغيير تقدّم هدف"
        ),
        WidgetDefinition(
            id = "goal-countdown", name = "عداد الأيام حتى الموعد المستهدف", description = "الأيام المتبقية على موعد هدفك.",
            iconKey = "date_range", category = WidgetCategory.HABITS,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            settings = listOf(
                WidgetSettingDef("goalId", "الهدف", SettingType.CHOICE, "nearest",
                    options = listOf(SettingOption("nearest", "أقرب هدف تلقائيًا")))
            ),
            dataSources = listOf("goals"),
            refreshTrigger = "تغيير هدف أو موعده؛ يُعاد حسابه مع بداية كل يوم"
        ),
        WidgetDefinition(
            id = "skills-progress", name = "تقدّم المهارات", description = "مهاراتك ومستواها ودقائق التدريب عليها.",
            iconKey = "star", category = WidgetCategory.HABITS,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("skills"),
            refreshTrigger = "تسجيل دقائق تدريب أو تغيير مستوى مهارة"
        ),
        // ---- D. الدراسة -----------------------------------------------------------
        WidgetDefinition(
            id = "study-sessions", name = "جلسات المذاكرة", description = "جلسات المذاكرة اليوم ومدتها.",
            iconKey = "school", category = WidgetCategory.STUDY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("sessions", "subjects"),
            windowsReadiness = WidgetReadiness.NEEDS_PHASE_5,
            windowsNote = "ويدجت سطح مكتب عائم. سجل الجلسات على Windows يحتاج استمرارية المؤقت (المرحلة 5)؛ قراءة الجلسات المحفوظة تعمل.",
            refreshTrigger = "إنهاء جلسة مذاكرة"
        ),
        WidgetDefinition(
            id = "study-hours", name = "ساعات الدراسة", description = "ساعات الدراسة اليوم والأسبوع.",
            iconKey = "schedule", category = WidgetCategory.STUDY,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            dataSources = listOf("sessions"),
            windowsReadiness = WidgetReadiness.NEEDS_PHASE_5,
            windowsNote = "ويدجت سطح مكتب عائم. يحتاج استمرارية مؤقت Windows عبر إعادة التشغيل (المرحلة 5).",
            refreshTrigger = "إنهاء جلسة مذاكرة"
        ),
        WidgetDefinition(
            id = "study-schedule", name = "جدول الدراسة", description = "محاضرات وجلسات الدراسة القادمة.",
            iconKey = "event_note", category = WidgetCategory.STUDY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("events", "subjects"),
            refreshTrigger = "إضافة محاضرة أو جلسة أو تغييرهما"
        ),
        WidgetDefinition(
            id = "subject-progress", name = "التقدم في المواد", description = "موادك ونسبة التقدم في كل مادة.",
            iconKey = "book", category = WidgetCategory.STUDY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("subjects", "sessions", "tasks"),
            refreshTrigger = "إنهاء جلسة لمادة أو إكمال مهمة مرتبطة بها"
        ),
        WidgetDefinition(
            id = "upcoming-exams", name = "الامتحانات القادمة", description = "أقرب الامتحانات مع الأيام المتبقية.",
            iconKey = "quiz", category = WidgetCategory.STUDY,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("exams", "subjects"),
            refreshTrigger = "إضافة امتحان أو تغيير موعده؛ يُعاد حسابه مع بداية كل يوم"
        ),
        WidgetDefinition(
            id = "lecture-next", name = "المحاضرة التالية", description = "أقرب محاضرة قادمة ومكانها ووقتها.",
            iconKey = "co_present", category = WidgetCategory.STUDY,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.WIDE),
            dataSources = listOf("events", "subjects"),
            refreshTrigger = "إضافة محاضرة أو تغييرها"
        ),
        // ---- E. الإسلامية ----------------------------------------------------------
        WidgetDefinition(
            id = "tasbeeh", name = "عداد التسبيح", description = "عدّاد التسبيح: زد العدد من الويدجت نفسه.",
            iconKey = "refresh", category = WidgetCategory.ISLAMIC,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            settings = listOf(
                WidgetSettingDef("dhikr", "الذكر", SettingType.CHOICE, "subhanallah",
                    options = TasbeehDhikrs.all.map { SettingOption(it.key, it.text) }),
                WidgetSettingDef("target", "الهدف", SettingType.NUMBER, "100", minValue = 1, maxValue = 100000)
            ),
            actions = listOf(
                WidgetActionDef("increment", "تسبيحة", WidgetActionKind.INCREMENT),
                WidgetActionDef("decrement", "تراجع", WidgetActionKind.DECREMENT),
                WidgetActionDef("reset", "تصفير", WidgetActionKind.RESET),
                WidgetActionDef("open", "فتح العداد", WidgetActionKind.OPEN)
            ),
            dataSources = listOf("tasbeeh_counts"),
            refreshTrigger = "زيادة العدد من الويدجت أو من التطبيق — يتحدث الطرفان فورًا"
        ),
        WidgetDefinition(
            id = "adhkar-morning", name = "أذكار الصباح", description = "أذكار الصباح من حصن المسلم مع عدّاد الإنجاز.",
            iconKey = "wb_sunny", category = WidgetCategory.ISLAMIC,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            actions = listOf(
                WidgetActionDef("open", "فتح الأذكار", WidgetActionKind.OPEN),
                WidgetActionDef("next", "الذكر التالي", WidgetActionKind.NEXT),
                WidgetActionDef("complete", "إكمال ذكر", WidgetActionKind.COMPLETE)
            ),
            dataSources = listOf("adhkar_progress"),
            refreshTrigger = "إكمال ذكر أو الانتقال للتالي"
        ),
        WidgetDefinition(
            id = "adhkar-evening", name = "أذكار المساء", description = "أذكار المساء من حصن المسلم مع عدّاد الإنجاز.",
            iconKey = "nightlight", category = WidgetCategory.ISLAMIC,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.TALL),
            actions = listOf(
                WidgetActionDef("open", "فتح الأذكار", WidgetActionKind.OPEN),
                WidgetActionDef("next", "الذكر التالي", WidgetActionKind.NEXT),
                WidgetActionDef("complete", "إكمال ذكر", WidgetActionKind.COMPLETE)
            ),
            dataSources = listOf("adhkar_progress"),
            refreshTrigger = "إكمال ذكر أو الانتقال للتالي"
        ),
        WidgetDefinition(
            id = "prayer-times", name = "مواقيت الصلاة", description = "مواقيت الصلاة اليوم حسب موقعك وطريقة الحساب.",
            iconKey = "mosque", category = WidgetCategory.ISLAMIC,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(
                WidgetSettingDef("showNextOnly", "الصلاة القادمة فقط", SettingType.BOOLEAN, "false")
            ),
            dataSources = listOf("prayer_settings"),
            refreshTrigger = "تغيير الموقع أو طريقة الحساب؛ يُعاد حسابه مع بداية كل يوم"
        ),
        WidgetDefinition(
            id = "next-prayer-countdown", name = "العد التنازلي للصلاة القادمة", description = "الوقت المتبقي على الصلاة القادمة.",
            iconKey = "timer", category = WidgetCategory.ISLAMIC,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.WIDE),
            dataSources = listOf("prayer_settings"),
            refreshTrigger = "حساب المواقيت عند فتح الويدجت وبداية اليوم؛ العدّ نفسه يعرض آخر حالة محسوبة"
        ),
        WidgetDefinition(
            id = "quran-wird-progress", name = "تقدم الورد القرآني", description = "صفحات ورد اليوم وما أنجزته منها.",
            iconKey = "menu_book", category = WidgetCategory.ISLAMIC,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM, WidgetSize.WIDE),
            actions = listOf(
                WidgetActionDef("open", "فتح المصحف", WidgetActionKind.OPEN),
                WidgetActionDef("complete", "تسجيل ورد اليوم", WidgetActionKind.COMPLETE)
            ),
            dataSources = listOf("wird_settings", "wird_logs"),
            refreshTrigger = "تسجيل ورد اليوم أو تغيير إعدادات الورد"
        ),
        WidgetDefinition(
            id = "ayah-of-day", name = "آية اليوم", description = "آية مختارة لليوم من نص المصحف الموجود في التطبيق.",
            iconKey = "auto_stories", category = WidgetCategory.ISLAMIC,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE, WidgetSize.WIDE),
            dataSources = listOf("quran_text"),
            refreshTrigger = "بداية يوم جديد — اختيار حتمي من التاريخ، لا نصوص مخترعة"
        ),
        // ---- F. الشخصية -----------------------------------------------------------
        WidgetDefinition(
            id = "important-reminders", name = "تذكيرات مهمة", description = "أهم التذكيرات القادمة لمهامك.",
            iconKey = "notifications", category = WidgetCategory.PERSONAL,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(5)),
            dataSources = listOf("reminders", "tasks"),
            refreshTrigger = "إضافة تذكير أو تغييره"
        ),
        WidgetDefinition(
            id = "health-today", name = "صحتي اليوم", description = "سجل صحتك اليوم: النوم والخطوات والماء إن سُجّلت.",
            iconKey = "monitor_heart", category = WidgetCategory.PERSONAL,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            dataSources = listOf("health_logs"),
            refreshTrigger = "حفظ سجل صحي لليوم"
        ),
        WidgetDefinition(
            id = "money-today", name = "مالي اليوم", description = "مصروفات ودخل اليوم والشهر.",
            iconKey = "wallet", category = WidgetCategory.PERSONAL,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            dataSources = listOf("transactions"),
            refreshTrigger = "إضافة معاملة مالية"
        ),
        WidgetDefinition(
            id = "mood-today", name = "مزاجي اليوم", description = "مزاجك المسجّل اليوم مع تسجيل سريع.",
            iconKey = "mood", category = WidgetCategory.PERSONAL,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.MEDIUM),
            actions = listOf(
                WidgetActionDef("open", "فتح المزاج", WidgetActionKind.OPEN),
                WidgetActionDef("toggle", "تسجيل المزاج", WidgetActionKind.TOGGLE)
            ),
            dataSources = listOf("mood_logs"),
            refreshTrigger = "تسجيل مزاج اليوم"
        ),
        WidgetDefinition(
            id = "exercise-today", name = "رياضتي اليوم", description = "خطة تمارين اليوم وما سُجّل منها.",
            iconKey = "fitness_center", category = WidgetCategory.PERSONAL,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            settings = listOf(maxItemsSetting(3)),
            dataSources = listOf("exercise_logs", "fitness_profile"),
            refreshTrigger = "تسجيل تمرين"
        ),
        WidgetDefinition(
            id = "daily-intention", name = "نية اليوم", description = "جملة نيتك لليوم وسلسلة أيام النية.",
            iconKey = "lightbulb", category = WidgetCategory.PERSONAL,
            sizes = setOf(WidgetSize.SMALL, WidgetSize.WIDE),
            dataSources = listOf("daily_intention"),
            refreshTrigger = "حفظ نية جديدة لليوم"
        ),
        // ---- التطبيق ---------------------------------------------------------------
        WidgetDefinition(
            id = "assistant-quick", name = "مساعدي — سؤال سريع", description = "اسأل «منظم» سؤالًا سريعًا واعرض اقتراحه التالي.",
            iconKey = "smart_toy", category = WidgetCategory.APP,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            actions = listOf(
                WidgetActionDef("open", "فتح المساعد", WidgetActionKind.OPEN)
            ),
            dataSources = listOf("assistant_memories", "assistant_followups"),
            refreshTrigger = "اقتراح جديد من المساعد أو متابعة مستحقة"
        ),
        WidgetDefinition(
            id = "team-messages", name = "أحدث رسائل الفريق", description = "أحدث إعلان من الفريق دون تحديث التطبيق.",
            iconKey = "mail", category = WidgetCategory.APP,
            sizes = setOf(WidgetSize.MEDIUM, WidgetSize.LARGE),
            dataSources = listOf("team_messages"),
            refreshTrigger = "وصول رسالة فريق جديدة"
        )
    )

    /** Lookup by stable ID; null when the ID is unknown (never crash on it). */
    fun byId(id: String): WidgetDefinition? = all.firstOrNull { it.id == id }

    fun byCategory(category: WidgetCategory): List<WidgetDefinition> =
        all.filter { it.category == category }

    fun search(query: String): List<WidgetDefinition> {
        val q = query.trim()
        if (q.isEmpty()) return all
        return all.filter { it.name.contains(q) || it.description.contains(q) || it.id.contains(q) }
    }

    /** The five priority widgets, in build order (Ahmed 2026-11-30 06:06). */
    val priorityOrder: List<String> = listOf(
        "tasbeeh", "today-tasks", "today-completion", "pomodoro", "adhkar-morning"
    )

    init {
        require(all.map { it.id }.toSet().size == all.size) { "Widget IDs must be unique" }
        require(priorityOrder.all { byId(it) != null }) { "Priority widgets must exist in the registry" }
    }
}
