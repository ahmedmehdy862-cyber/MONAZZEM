package com.focusstudy.poc.desktop

/**
 * Personalization models — v36 Phase 2.
 *
 * Pure Kotlin data: a dashboard is an ordered list of widget *instances*.
 * Two instances of the same widget are independent — each has its own ID and
 * its own settings, so two «مهام اليوم» instances may show two different
 * lists. Layouts, instances and themes are LOCAL-ONLY (D-3): they are stored
 * in the local DB (v19) and never synced.
 */

/** One placed widget on one dashboard. */
data class WidgetInstance(
    val id: String,
    val widgetId: String,
    val position: Int,
    val size: WidgetSize,
    val visible: Boolean = true,
    val settings: Map<String, String> = emptyMap()
) {
    /** The effective setting value: the instance's own, else the registry default. */
    fun setting(key: String): String? {
        settings[key]?.let { return it }
        return WidgetRegistry.byId(widgetId)
            ?.settings?.firstOrNull { it.key == key }?.defaultValue
    }
}

/** One dashboard: a named, ordered list of widget instances. */
data class DashboardLayout(
    val id: String,
    val name: String,
    val instances: List<WidgetInstance> = emptyList(),
    val updatedAt: Long = 0L
) {
    /** Instances in display order, hidden ones last (the editor shows them greyed out). */
    val orderedInstances: List<WidgetInstance>
        get() = instances.sortedBy { it.position }

    val visibleInstances: List<WidgetInstance>
        get() = orderedInstances.filter { it.visible }
}

data class TemplateWidget(
    val widgetId: String,
    val size: WidgetSize,
    val settings: Map<String, String> = emptyMap()
)

data class DashboardTemplate(
    val id: String,
    val name: String,
    val description: String,
    val widgets: List<TemplateWidget>
)

/**
 * Built-in templates (prompt §6). A template is a starting point: applying
 * one replaces the dashboard's instances, and the user can then change
 * anything. The user's own template («قالب شخصي») is a saved dashboard
 * layout, stored like any other dashboard.
 */
object DashboardTemplates {
    val daily = DashboardTemplate(
        id = "daily", name = "يومي", description = "يومك في نظرة واحدة: المهام والصلاة والتسبيح.",
        widgets = listOf(
            TemplateWidget("today-tasks", WidgetSize.MEDIUM),
            TemplateWidget("next-prayer-countdown", WidgetSize.SMALL),
            TemplateWidget("tasbeeh", WidgetSize.SMALL),
            TemplateWidget("today-habits", WidgetSize.MEDIUM),
            TemplateWidget("daily-intention", WidgetSize.WIDE)
        )
    )
    val study = DashboardTemplate(
        id = "study", name = "دراستي", description = "للمذاكرة: الجلسات والمواد والامتحانات.",
        widgets = listOf(
            TemplateWidget("pomodoro", WidgetSize.MEDIUM),
            TemplateWidget("study-schedule", WidgetSize.MEDIUM),
            TemplateWidget("subject-progress", WidgetSize.MEDIUM),
            TemplateWidget("upcoming-exams", WidgetSize.MEDIUM),
            TemplateWidget("focus-stats", WidgetSize.WIDE)
        )
    )
    val productivity = DashboardTemplate(
        id = "productivity", name = "إنتاجيتي", description = "للإنجاز: المهام والأهداف والتقدم الأسبوعي.",
        widgets = listOf(
            TemplateWidget("today-tasks", WidgetSize.LARGE),
            TemplateWidget("today-completion", WidgetSize.SMALL),
            TemplateWidget("priority-tasks", WidgetSize.MEDIUM),
            TemplateWidget("personal-goals", WidgetSize.MEDIUM),
            TemplateWidget("weekly-progress", WidgetSize.WIDE)
        )
    )
    val worship = DashboardTemplate(
        id = "worship", name = "عبادتي", description = "للعبادة: الأذكار والورد والصلاة والتسبيح.",
        widgets = listOf(
            TemplateWidget("prayer-times", WidgetSize.MEDIUM),
            TemplateWidget("adhkar-morning", WidgetSize.MEDIUM),
            TemplateWidget("quran-wird-progress", WidgetSize.MEDIUM),
            TemplateWidget("tasbeeh", WidgetSize.SMALL),
            TemplateWidget("ayah-of-day", WidgetSize.WIDE)
        )
    )
    val minimal = DashboardTemplate(
        id = "minimal", name = "Minimal", description = "أقل ما يمكن: المهمة التالية والصلاة القادمة فقط.",
        widgets = listOf(
            TemplateWidget("next-task", WidgetSize.WIDE),
            TemplateWidget("next-prayer-countdown", WidgetSize.WIDE)
        )
    )

    val all: List<DashboardTemplate> = listOf(daily, study, productivity, worship, minimal)

    fun byId(id: String): DashboardTemplate? = all.firstOrNull { it.id == id }
}

/** The dashboard every fresh install starts with. */
object PersonalizationDefaults {
    const val MAIN_DASHBOARD_ID = "main"
    const val MAIN_DASHBOARD_NAME = "الرئيسية"

    fun defaultDashboard(now: Long = 0L): DashboardLayout = DashboardLayout(
        id = MAIN_DASHBOARD_ID,
        name = MAIN_DASHBOARD_NAME,
        instances = listOf(
            WidgetInstance("inst-today-tasks", "today-tasks", 0, WidgetSize.MEDIUM),
            WidgetInstance("inst-tasbeeh", "tasbeeh", 1, WidgetSize.SMALL),
            WidgetInstance("inst-prayer", "prayer-times", 2, WidgetSize.MEDIUM),
            WidgetInstance("inst-habits", "today-habits", 3, WidgetSize.MEDIUM),
            WidgetInstance("inst-wird", "quran-wird-progress", 4, WidgetSize.SMALL),
            WidgetInstance("inst-pomodoro", "pomodoro", 5, WidgetSize.SMALL)
        ),
        updatedAt = now
    )
}
