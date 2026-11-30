package com.focusstudy.poc.desktop

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.focusstudy.poc.desktop.db.MonazzemDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * اختبارات لوحة التحكم داخل التطبيق — v36 Phase 3 (Desktop).
 *
 * معرض (تصفية/بحث)، محرر (إضافة/حذف/نقل/تغيير حجم/تراجع)، قوالب
 * (تطبيق/حفظ)، لوحات متعددة (تبديل/حذف)، استمرارية عبر SQLDelight،
 * ومحتوى الويدجت من المستودعات الحقيقية. بلا Compose هنا: منطق
 * الواجهة مُستخرج في دوال خالصة (DashboardLogic) ومزوّد محتوى
 * (DesktopWidgetContentProvider) — الواجهة نفسها رقيقة فوقهما.
 */
class DashboardPhase3Test {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var repo: DesktopRepository
    private var idCounter = 0

    @Before
    fun setUp() {
        idCounter = 0
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        MonazzemDatabase.Schema.create(driver)
        repo = DesktopRepository(MonazzemDatabase(driver))
    }

    @After
    fun tearDown() {
        runCatching { driver.close() }
    }

    private fun engine(): PersonalizationEngine = PersonalizationEngine(
        store = InMemoryPersonalizationStore(),
        now = { 1000L },
        newId = { "inst-${++idCounter}" },
        newDashboardId = { "dash-${++idCounter}" }
    )

    private fun sqliteEngine(): PersonalizationEngine =
        PersonalizationEngine(SqlitePersonalizationStore(repo))

    // ------------------------------------------------------------- معرض

    @Test
    fun galleryFiltersByCategory() {
        val islamic = filterGallery(category = WidgetCategory.ISLAMIC)
        assertEquals(7, islamic.size)
        assertTrue(islamic.all { it.category == WidgetCategory.ISLAMIC })
        val study = filterGallery(category = WidgetCategory.STUDY)
        assertEquals(6, study.size)
        assertEquals(45, filterGallery().size)
    }

    @Test
    fun gallerySearchMatchesNameDescriptionAndId() {
        val byName = filterGallery(query = "التسبيح")
        assertEquals(listOf("tasbeeh"), byName.map { it.id })
        val byDescription = filterGallery(query = "بومودورو")
        assertEquals(listOf("pomodoro"), byDescription.map { it.id })
        val byId = filterGallery(query = "today-tasks")
        assertEquals(listOf("today-tasks"), byId.map { it.id })
        assertTrue(filterGallery(query = "   ").size == 45)
        assertTrue(filterGallery(query = "لا-يوجد-مثل-هذا").isEmpty())
        // البحث والفئة معًا: «مهام» داخل الإنتاجية فقط.
        val combined = filterGallery(query = "مهام", category = WidgetCategory.PRODUCTIVITY)
        assertTrue(combined.isNotEmpty())
        assertTrue(combined.all { it.category == WidgetCategory.PRODUCTIVITY })
    }

    @Test
    fun platformSupportLabelsDistinguishPhase5Timers() {
        // المرحلة 5 أكملت استمرارية المؤقت — ويدجتات التركيز جاهزة على ويندوز الآن.
        val pomodoro = platformSupport(WidgetRegistry.byId("pomodoro")!!)
        assertTrue(pomodoro.windowsReadyNow)
        assertTrue(pomodoro.windowsLabel.contains("سطح مكتب عائم"))
        assertTrue(pomodoro.androidLabel.contains("أندرويد"))
        for (id in listOf("current-focus-session", "task-time-left", "focus-start-stop", "study-sessions", "study-hours")) {
            assertTrue(platformSupport(WidgetRegistry.byId(id)!!).windowsReadyNow)
        }
        val tasks = platformSupport(WidgetRegistry.byId("today-tasks")!!)
        assertTrue(tasks.windowsReadyNow)
        assertTrue(tasks.windowsLabel.contains("سطح مكتب عائم"))
        val tasbeeh = platformSupport(WidgetRegistry.byId("tasbeeh")!!)
        assertTrue(tasbeeh.windowsReadyNow)
    }

    // ------------------------------------------------------------- سحب

    @Test
    fun dragStepsConvertOffsetToPositions() {
        assertEquals(0, dragSteps(0f))
        assertEquals(0, dragSteps(95f))
        assertEquals(1, dragSteps(96f))
        assertEquals(2, dragSteps(250f))
        assertEquals(-1, dragSteps(-100f))
        assertEquals(-2, dragSteps(-200f))
        assertEquals(0, dragSteps(500f, stepDp = 0f))
    }

    @Test
    fun draggedPositionClampsToBounds() {
        val instances = listOf(
            WidgetInstance("a", "tasbeeh", 0, WidgetSize.SMALL),
            WidgetInstance("b", "tasbeeh", 1, WidgetSize.SMALL),
            WidgetInstance("c", "tasbeeh", 2, WidgetSize.SMALL)
        )
        assertEquals(1, draggedPosition(instances, "a", 1))
        assertEquals(0, draggedPosition(instances, "a", -5))
        assertEquals(2, draggedPosition(instances, "a", 99))
        assertNull(draggedPosition(instances, "a", 0))
        assertNull(draggedPosition(instances, "missing", 1))
    }

    // ------------------------------------------------------------- محرر

    @Test
    fun editorAddRemoveMoveResizeHideUndo() {
        val eng = engine()
        val active = eng.activeDashboard()
        assertEquals(6, active.instances.size)
        val added = eng.addWidget("main", "today-completion", WidgetSize.MEDIUM)
        assertEquals(7, eng.activeDashboard().instances.size)
        // تغيير حجم لحجم غير مدعوم يُرفض ويبقى الحجم القديم.
        assertFalse(eng.resizeWidget("main", added.id, WidgetSize.TALL))
        assertEquals(WidgetSize.MEDIUM, eng.activeDashboard().instances.last().size)
        assertTrue(eng.resizeWidget("main", added.id, WidgetSize.SMALL))
        assertEquals(WidgetSize.SMALL, eng.activeDashboard().instances.last().size)
        // نقل للأعلى ثم إخفاء ثم حذف ثم تراجع عن كل خطوة.
        assertTrue(eng.moveWidget("main", added.id, 0))
        assertEquals(added.id, eng.activeDashboard().orderedInstances.first().id)
        assertTrue(eng.setWidgetVisible("main", added.id, false))
        assertTrue(eng.activeDashboard().orderedInstances.first().visible.not())
        assertTrue(eng.removeWidget("main", added.id))
        assertEquals(6, eng.activeDashboard().instances.size)
        assertTrue(eng.undo())
        assertEquals(7, eng.activeDashboard().instances.size)
        assertTrue(eng.undo())
        assertTrue(eng.activeDashboard().orderedInstances.first().visible)
        assertTrue(eng.undo())
        assertEquals(added.id, eng.activeDashboard().orderedInstances.last().id)
    }

    @Test
    fun editorDuplicateKeepsIndependentSettings() {
        val eng = engine()
        val first = eng.activeDashboard().orderedInstances.first()
        eng.updateWidgetSettings("main", first.id, mapOf("maxItems" to "3"))
        val copy = eng.duplicateWidget("main", first.id)
        assertNotNull(copy)
        assertEquals("3", eng.dashboard("main")!!.instances.first { it.id == copy!!.id }.settings["maxItems"])
        eng.updateWidgetSettings("main", copy!!.id, mapOf("maxItems" to "9"))
        assertEquals("3", eng.dashboard("main")!!.instances.first { it.id == first.id }.settings["maxItems"])
        assertEquals("9", eng.dashboard("main")!!.instances.first { it.id == copy.id }.settings["maxItems"])
    }

    // ------------------------------------------------------------- قوالب

    @Test
    fun applyEachBuiltInTemplate() {
        val eng = engine()
        val expected = mapOf(
            "daily" to listOf("today-tasks", "next-prayer-countdown", "tasbeeh", "today-habits", "daily-intention"),
            "study" to listOf("pomodoro", "study-schedule", "subject-progress", "upcoming-exams", "focus-stats"),
            "productivity" to listOf("today-tasks", "today-completion", "priority-tasks", "personal-goals", "weekly-progress"),
            "worship" to listOf("prayer-times", "adhkar-morning", "quran-wird-progress", "tasbeeh", "ayah-of-day"),
            "minimal" to listOf("next-task", "next-prayer-countdown")
        )
        for ((templateId, widgetIds) in expected) {
            assertTrue(eng.applyTemplate("main", templateId))
            assertEquals(widgetIds, eng.activeDashboard().orderedInstances.map { it.widgetId })
        }
        assertFalse(eng.applyTemplate("main", "no-such-template"))
        // التراجع يعيد التخطيط السابق لآخر قالب طُبّق (عبادتي — قبل Minimal).
        assertTrue(eng.undo())
        assertEquals(listOf("prayer-times", "adhkar-morning", "quran-wird-progress", "tasbeeh", "ayah-of-day"),
            eng.activeDashboard().orderedInstances.map { it.widgetId })
    }

    @Test
    fun saveCurrentLayoutAsTemplateAndApplyIt() {
        val eng = engine()
        eng.addWidget("main", "today-completion", WidgetSize.SMALL, mapOf())
        val saved = saveCurrentLayoutAsTemplate(eng, "قالب اختبار")
        assertNotNull(saved)
        assertEquals("قالب اختبار", saved!!.name)
        assertEquals(7, saved.instances.size)
        assertEquals("today-completion", saved.instances.last().widgetId)
        // تطبيق القالب المحفوظ على لوحة جديدة فارغة.
        val other = eng.createDashboard("لوحة ثانية")
        assertTrue(applyLayoutAsTemplate(eng, saved.id, other.id))
        assertEquals(7, eng.dashboard(other.id)!!.instances.size)
        assertEquals(
            eng.dashboard(saved.id)!!.instances.map { it.widgetId },
            eng.dashboard(other.id)!!.instances.map { it.widgetId }
        )
        // معرّفات المثيلات جديدة مستقلة، لا نفس المعرفات.
        assertTrue(
            eng.dashboard(saved.id)!!.instances.map { it.id }.toSet()
                .intersect(eng.dashboard(other.id)!!.instances.map { it.id }.toSet()).isEmpty()
        )
        assertNull(saveCurrentLayoutAsTemplate(eng, "   "))
        assertFalse(applyLayoutAsTemplate(eng, "missing", other.id))
        assertFalse(applyLayoutAsTemplate(eng, saved.id, saved.id))
    }

    // ------------------------------------------------------------- لوحات متعددة

    @Test
    fun multiDashboardSwitchDeleteAndRename() {
        val eng = engine()
        val second = eng.createDashboard("دراستي")
        val third = eng.createDashboard("عبادتي")
        assertEquals(3, eng.dashboards().size)
        assertTrue(eng.switchDashboard(second.id))
        assertEquals(second.id, eng.activeDashboard().id)
        assertFalse(eng.switchDashboard("missing"))
        assertTrue(eng.renameDashboard(third.id, "عبادتي الجديدة"))
        assertEquals("عبادتي الجديدة", eng.dashboard(third.id)!!.name)
        // حذف النشطة يبدّل إلى لوحة أخرى أولًا.
        assertTrue(eng.deleteDashboard(second.id))
        assertEquals(2, eng.dashboards().size)
        assertTrue(eng.activeDashboard().id != second.id)
        assertTrue(eng.deleteDashboard(third.id))
        // حذف الأخيرة مرفوض: تبقى لوحة واحدة دائمًا.
        assertFalse(eng.deleteDashboard("main"))
        assertEquals(1, eng.dashboards().size)
    }

    // ------------------------------------------------------------- استمرارية

    @Test
    fun persistenceRoundTripAcrossEngineReloads() {
        val eng1 = sqliteEngine()
        assertEquals("main", eng1.activeDashboard().id)
        // «المهام المكتملة» تدعم الحجم الصغير ولها إعداد maxItems (خلاف
        // «نسبة إنجاز اليوم» التي بلا إعدادات — يُسقَط maxItems فيها).
        val added = eng1.addWidget("main", "completed-tasks", WidgetSize.SMALL)
        eng1.updateWidgetSettings("main", added.id, mapOf("maxItems" to "7"))
        eng1.setWidgetVisible("main", "inst-pomodoro", false)
        eng1.moveWidget("main", added.id, 0)
        val second = eng1.createDashboard("لوحة الحفظ")
        eng1.addWidget(second.id, "tasbeeh", WidgetSize.SMALL, mapOf("dhikr" to "alhamdulillah", "target" to "33"))
        eng1.switchDashboard(second.id)
        eng1.saveTheme(ThemeSettings(themeKey = "dark"))

        val eng2 = PersonalizationEngine(SqlitePersonalizationStore(repo))
        assertEquals(second.id, eng2.activeDashboard().id)
        assertEquals(2, eng2.dashboards().size)
        val main = eng2.dashboard("main")!!
        assertEquals(7, main.instances.size)
        assertEquals(added.id, main.orderedInstances.first().id)
        assertEquals("7", main.orderedInstances.first().settings["maxItems"])
        assertEquals(WidgetSize.SMALL, main.orderedInstances.first().size)
        assertFalse(main.instances.first { it.id == "inst-pomodoro" }.visible)
        val reloadedSecond = eng2.dashboard(second.id)!!
        assertEquals(1, reloadedSecond.instances.size)
        assertEquals("tasbeeh", reloadedSecond.instances.first().widgetId)
        assertEquals("alhamdulillah", reloadedSecond.instances.first().settings["dhikr"])
        assertEquals("33", reloadedSecond.instances.first().settings["target"])
        assertEquals("dark", eng2.theme().themeKey)
        // إعادة الفتح مرة ثالثة تثبت أن المحفوظ ثابت لا يتغير بإعادة التحميل.
        val eng3 = PersonalizationEngine(SqlitePersonalizationStore(repo))
        assertEquals(7, eng3.dashboard("main")!!.instances.size)
    }

    // ------------------------------------------------------------- محتوى حقيقي

    @Test
    fun widgetSnapshotsUseRealRepositoryData() {
        val today = todayKey()
        val taskA = repo.addTask("مهمة اختبار ألف", 25)
        val taskB = repo.addTask("مهمة اختبار باء", 30)
        repo.setTaskDone(taskB, true)
        val habitId = repo.addHabit("عادة اختبار")
        repo.setHabitDone(habitId, today, true)
        repo.logWird(today, 2, "البقرة")
        repo.tasbeehIncrement("subhanallah", today, 33)
        repo.tasbeehIncrement("subhanallah", today, 33)
        repo.logMood(today, 4)
        repo.addTransaction("expense", 50.0, "طعام", "", today)
        val now = System.currentTimeMillis()
        repo.logFocusSession(0L, now - 25 * 60 * 1000, now, "completed")

        val provider = DesktopWidgetContentProvider(repo)
        val tasks = provider.snapshot(WidgetInstance("i1", "today-tasks", 0, WidgetSize.MEDIUM), today)
        assertTrue(tasks.items.any { it.text.contains("مهمة اختبار ألف") })
        assertFalse(tasks.items.any { it.text.contains("مهمة اختبار باء") })
        assertTrue(tasks.headline!!.contains("1 متبقية"))
        val completion = provider.snapshot(WidgetInstance("i2", "today-completion", 0, WidgetSize.SMALL), today)
        assertEquals("50٪", completion.headline)
        val habits = provider.snapshot(WidgetInstance("i3", "today-habits", 0, WidgetSize.MEDIUM), today)
        assertTrue(habits.items.any { it.text == "عادة اختبار" && it.done })
        val tasbeeh = provider.snapshot(
            WidgetInstance("i4", "tasbeeh", 0, WidgetSize.SMALL, true, mapOf("dhikr" to "subhanallah", "target" to "33")),
            today
        )
        assertEquals("2 / 33", tasbeeh.headline)
        val wird = provider.snapshot(WidgetInstance("i5", "quran-wird-progress", 0, WidgetSize.SMALL), today)
        assertTrue(wird.items.any { it.text.contains("سجّلت ورد اليوم") })
        val mood = provider.snapshot(WidgetInstance("i6", "mood-today", 0, WidgetSize.SMALL), today)
        assertTrue(mood.headline!!.contains("جيد"))
        val money = provider.snapshot(WidgetInstance("i7", "money-today", 0, WidgetSize.SMALL), today)
        assertTrue(money.items.any { it.text.contains("50") })
        val stats = provider.snapshot(WidgetInstance("i8", "focus-stats", 0, WidgetSize.MEDIUM), today)
        assertTrue(stats.items.any { it.text.contains("جلسات اليوم: 1") })
        // إكمال مهمة من اللقطة يكتب في المستودع فعلًا.
        val item = tasks.items.first { it.text.contains("مهمة اختبار ألف") }
        assertEquals(taskA, item.actionId)
        provider.setTaskDone(taskA, true)
        assertTrue(repo.task(taskA)!!.isDone)
    }

    @Test
    fun widgetSnapshotsAreHonestlyEmptyWithoutData() {
        val today = todayKey()
        val provider = DesktopWidgetContentProvider(repo)
        for (widgetId in listOf("today-tasks", "today-habits", "completed-tasks", "quick-notes", "personal-goals", "skills-progress")) {
            val snapshot = provider.snapshot(WidgetInstance("i", widgetId, 0, WidgetSize.MEDIUM), today)
            assertTrue("$widgetId should be empty", snapshot.empty)
            assertTrue(snapshot.items.isEmpty())
            assertNull(snapshot.unavailableReason)
        }
        // المرحلة 5: الأذكار والصلاة وآية اليوم والمساعد أصبحت بيانات حقيقية
        // (كانت «غير متاحة» مع سبب صريح في المرحلة 3).
        val prayer = provider.snapshot(WidgetInstance("i", "prayer-times", 0, WidgetSize.MEDIUM), today)
        assertFalse(prayer.empty)
        assertTrue(prayer.headline!!.contains("التالية:"))
        assertTrue(prayer.items.isNotEmpty())
        val ayah = provider.snapshot(WidgetInstance("i", "ayah-of-day", 0, WidgetSize.MEDIUM), today)
        assertFalse(ayah.empty)
        assertTrue(ayah.items.isNotEmpty())
        val adhkar = provider.snapshot(WidgetInstance("i", "adhkar-morning", 0, WidgetSize.MEDIUM), today)
        assertFalse(adhkar.empty)
        assertEquals("0 من 24 أذكار", adhkar.headline)
        val assistant = provider.snapshot(WidgetInstance("i", "assistant-quick", 0, WidgetSize.MEDIUM), today)
        assertFalse(assistant.empty)
        assertTrue(assistant.headline!!.contains("مهام نشطة"))
        // ويدجت التركيز: المرحلة 5 أكملت استمرارية المؤقت — بلا ملاحظة بعد.
        val pomodoro = provider.snapshot(WidgetInstance("i", "pomodoro", 0, WidgetSize.SMALL), today)
        assertNull(pomodoro.note)
        assertEquals("25 دقيقة", pomodoro.headline)
    }

    @Test
    fun allThemesStayReadableForDashboard() {
        assertTrue(ThemeTokens.allThemesReadable(false))
        assertTrue(ThemeTokens.allThemesReadable(true))
    }
}
