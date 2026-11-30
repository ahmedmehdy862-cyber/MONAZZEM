package com.focusstudy.poc.desktop

/**
 * منطق لوحة التحكم داخل التطبيق — v36 Phase 3 (Desktop).
 *
 * Pure Kotlin بلا Compose: معرض الويدجت (تصفية/بحث)، تسميات الدعم
 * لكل منصة، خطوات السحب لإعادة الترتيب، وحفظ/تطبيق القوالب الشخصية
 * فوق [PersonalizationEngine]. كل قاعدة هنا مغطاة باختبار وحدة
 * (DashboardPhase3Test) — لا منطق بلا اختبار.
 *
 * ملاحظة النطاق: هذه لوحة تحكم *داخل* نافذة التطبيق. الويدجت
 * الخارجية (ويدجت سطح المكتب العائمة على ويندوز، وويدجت الشاشة
 * الرئيسية على أندرويد) هي المرحلتان 4 و5 — لا يُدَّعى هنا أن لوحة
 * التحكم بديل عنها. بيانات اللوحة محلية فقط (D-3): لا مزامنة أبدًا.
 */

/** نتيجة تصفية المعرض: التعريفات المطابقة للفئة والبحث معًا. */
fun filterGallery(
    definitions: List<WidgetDefinition> = WidgetRegistry.all,
    query: String = "",
    category: WidgetCategory? = null
): List<WidgetDefinition> {
    val byCategory = if (category == null) definitions else definitions.filter { it.category == category }
    val q = query.trim()
    if (q.isEmpty()) return byCategory
    return byCategory.filter { it.name.contains(q) || it.description.contains(q) || it.id.contains(q) }
}

/** تسميات دعم المنصتين لويدجت واحد — تُعرض في المعرض قبل الإضافة. */
data class PlatformSupport(
    /** أندرويد: كل الويدجت الـ45 معرّفة؛ واجهة Glance في المرحلة 4. */
    val androidLabel: String,
    /** ويندوز: ويدجت سطح مكتب عائم في المرحلة 5؛ 6 ويدجت تحتاج استمرارية المؤقت أولًا. */
    val windowsLabel: String,
    /** هل يعمل الويدجت على ويندوز ببياناته الحالية (دون انتظار المرحلة 5)؟ */
    val windowsReadyNow: Boolean
)

fun platformSupport(def: WidgetDefinition): PlatformSupport {
    val android = "أندرويد: ويدجت شاشة رئيسية (المرحلة 4)"
    return if (def.windowsReadiness == WidgetReadiness.NEEDS_PHASE_5) {
        PlatformSupport(
            androidLabel = android,
            windowsLabel = "ويندوز: يحتاج استمرارية مؤقت التركيز (المرحلة 5)",
            windowsReadyNow = false
        )
    } else {
        PlatformSupport(
            androidLabel = android,
            windowsLabel = "ويندوز: ويدجت سطح مكتب عائم (المرحلة 5)",
            windowsReadyNow = true
        )
    }
}

/**
 * خطوات إعادة الترتيب من مسافة سحب بالفأرة: كل [stepDp] بكسل
 * (افتراضيًا ارتفاع بطاقة تقريبي) تنقل المثيل موضعًا واحدًا.
 * الإشارة تحفظ الاتجاه: سحب للأسفل موجب، وللأعلى سالب.
 */
fun dragSteps(offsetDp: Float, stepDp: Float = 96f): Int {
    if (stepDp <= 0f) return 0
    return (offsetDp / stepDp).toInt()
}

/** موضع جديد بعد سحب [instanceId] بمقدار [steps] من موضعه الحالي. */
fun draggedPosition(instances: List<WidgetInstance>, instanceId: String, steps: Int): Int? {
    val from = instances.indexOfFirst { it.id == instanceId }
    if (from < 0 || steps == 0) return null
    return (from + steps).coerceIn(0, instances.size - 1)
}

/**
 * تطبيق لوحة تحكم محفوظة كقالب على لوحة أخرى: تُستبدل مثيلات الهدف
 * بنسخ جديدة من مثيلات المصدر (معرّفات جديدة، نفس الويدجت والحجم
 * والإعدادات). القوالب المدمجة تستخدم [PersonalizationEngine.applyTemplate]
 * مباشرة؛ هذه الدالة للقوالب الشخصية (لوحة محفوظة).
 */
fun applyLayoutAsTemplate(
    engine: PersonalizationEngine,
    sourceDashboardId: String,
    targetDashboardId: String
): Boolean {
    val source = engine.dashboard(sourceDashboardId) ?: return false
    val target = engine.dashboard(targetDashboardId) ?: return false
    if (sourceDashboardId == targetDashboardId) return false
    for (instance in target.orderedInstances) {
        engine.removeWidget(targetDashboardId, instance.id)
    }
    for (instance in source.orderedInstances) {
        runCatching {
            engine.addWidget(targetDashboardId, instance.widgetId, instance.size, instance.settings)
        }
    }
    return true
}

/**
 * حفظ التخطيط الحالي كقالب شخصي: لوحة تحكم جديدة بالاسم المعطى تحمل
 * نسخة من مثيلات اللوحة النشطة. القالب الشخصي لوحة محفوظة مثل أي
 * لوحة — يُطبَّق لاحقًا بـ [applyLayoutAsTemplate].
 */
fun saveCurrentLayoutAsTemplate(
    engine: PersonalizationEngine,
    templateName: String
): DashboardLayout? {
    val name = templateName.trim()
    if (name.isBlank()) return null
    val active = engine.activeDashboard()
    val saved = engine.createDashboard(name)
    if (!applyLayoutAsTemplate(engine, active.id, saved.id)) {
        engine.deleteDashboard(saved.id)
        return null
    }
    return engine.dashboard(saved.id)
}
