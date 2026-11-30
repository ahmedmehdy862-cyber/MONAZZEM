package com.focusstudy.poc.desktop

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.focusstudy.poc.desktop.db.MonazzemDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * اختبارات مخزن التخصيص على SQLDelight — v36 Phase 2 (سطح المكتب).
 *
 * مرآة PersonalizationStoreTest في :app، على قاعدة في الذاكرة: جداول v19
 * الأربعة (tasbeeh_counts وdashboards وwidget_instances وtheme_settings)
 * تدور ذهابًا وإيابًا عبر DesktopRepository، والمحرك يعمل فوق مخزن
 * SQLite الحقيقي حتى النهاية. لا ترحيلات رقمية على سطح المكتب: Schema.create
 * يُنشئ الجداول الناقصة (CREATE TABLE IF NOT EXISTS) عند كل فتح، فإعادة
 * إنشائه على قاعدة موجودة تحفظ البيانات وتضيف الجداول الجديدة — وهذا
 * ما يثبته اختبار الإنشاء المتكرر هنا. محلي فقط (D-3): لا مزامنة هنا.
 */
class PersonalizationStoreTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var repo: DesktopRepository

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        MonazzemDatabase.Schema.create(driver)
        repo = DesktopRepository(MonazzemDatabase(driver))
    }

    @After
    fun tearDown() {
        runCatching { driver.close() }
    }

    @Test
    fun tasbeehPersistsAcrossReads() {
        val day = "2026-11-30"
        assertEquals(0, repo.tasbeehDay(day).total)
        assertEquals(1, repo.tasbeehIncrement("subhanallah", day, 33))
        assertEquals(2, repo.tasbeehIncrement("subhanallah", day, 33))
        assertEquals(1, repo.tasbeehIncrement("alhamdulillah", day, 33))
        val reloaded = repo.tasbeehDay(day)
        assertEquals(2, reloaded.countFor("subhanallah"))
        assertEquals(1, reloaded.countFor("alhamdulillah"))
        assertEquals(3, reloaded.total)
        assertEquals(33, reloaded.targetFor("subhanallah"))
        // الهدف الافتراضي يأتي من الذكر نفسه إن لم يُحفظ هدف.
        assertEquals(100, repo.tasbeehDay(day).targetFor("astaghfirullah"))
        // اليوم الجديد يبدأ من صفر، وبيانات الأمس تبقى في يومها.
        assertEquals(0, repo.tasbeehDay("2026-12-01").total)
        assertEquals(2, repo.tasbeehDay(day).countFor("subhanallah"))
    }

    @Test
    fun tasbeehDecrementNeverGoesBelowZeroAndResetWorks() {
        val day = "2026-11-30"
        assertEquals(0, repo.tasbeehDecrement("subhanallah", day))
        repo.tasbeehIncrement("subhanallah", day, 33)
        repo.tasbeehIncrement("subhanallah", day, 33)
        assertEquals(1, repo.tasbeehDecrement("subhanallah", day))
        repo.tasbeehReset("subhanallah", day)
        assertEquals(0, repo.tasbeehDay(day).countFor("subhanallah"))
        repo.tasbeehIncrement("alhamdulillah", day, 33)
        repo.tasbeehResetDay(day)
        assertEquals(0, repo.tasbeehDay(day).total)
    }

    @Test
    fun tasbeehRejectsUnknownDhikr() {
        try {
            repo.tasbeehIncrement("no-such-dhikr", "2026-11-30", 33)
            assertTrue("expected IllegalArgumentException", false)
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no-such-dhikr"))
        }
    }

    @Test
    fun dashboardsAndInstancesRoundTrip() {
        assertTrue(repo.dashboards().isEmpty())
        assertNull(repo.activeDashboardId())
        val layout = DashboardLayout(
            id = "main",
            name = "الرئيسية",
            instances = listOf(
                WidgetInstance("i1", "today-tasks", 0, WidgetSize.MEDIUM, true, mapOf("filter" to "today")),
                WidgetInstance("i2", "tasbeeh", 1, WidgetSize.SMALL, true, mapOf("dhikr" to "alhamdulillah")),
                WidgetInstance("i3", "pomodoro", 2, WidgetSize.SMALL, false)
            ),
            updatedAt = 1000L
        )
        repo.saveDashboard(layout)
        repo.setActiveDashboardId("main")
        assertEquals("main", repo.activeDashboardId())
        val loaded = repo.dashboards()
        assertEquals(1, loaded.size)
        assertEquals("الرئيسية", loaded.first().name)
        assertEquals(3, loaded.first().instances.size)
        assertEquals("today-tasks", loaded.first().instances[0].widgetId)
        assertEquals("today", loaded.first().instances[0].settings["filter"])
        assertEquals("alhamdulillah", loaded.first().instances[1].settings["dhikr"])
        assertFalse(loaded.first().instances[2].visible)
        // إعادة الحفظ تستبدل المثيلات بدل تكرارها.
        repo.saveDashboard(layout.copy(instances = layout.instances.take(1)))
        assertEquals(1, repo.dashboards().first().instances.size)
        repo.deleteDashboard("main")
        assertTrue(repo.dashboards().isEmpty())
    }

    @Test
    fun unknownWidgetInstanceIsDroppedOnLoad() {
        val layout = DashboardLayout(
            id = "main",
            name = "الرئيسية",
            instances = listOf(WidgetInstance("i1", "today-tasks", 0, WidgetSize.MEDIUM)),
            updatedAt = 1000L
        )
        repo.saveDashboard(layout)
        // صف خام لويدجت غير معروف (كأنه من نسخة أحدث) — يجب أن يُسقَط عند القراءة.
        MonazzemDatabase(driver).monazzemQueries.insertWidgetInstance(
            id = "i-future",
            dashboardId = "main",
            widgetId = "from-the-future",
            position = 1L,
            size = "large",
            visible = 1L,
            settings = "{}",
            updatedAt = 1000L
        )
        val loaded = repo.dashboards().first()
        assertEquals(1, loaded.instances.size)
        assertEquals("today-tasks", loaded.instances[0].widgetId)
    }

    @Test
    fun themeSettingsRoundTrip() {
        assertEquals("system", repo.themeSettings().themeKey)
        assertNull(repo.themeSettings().darkOverride)
        val saved = ThemeSettings(
            themeKey = "custom",
            darkOverride = true,
            accentArgb = 0xFF123456L,
            cornerRadiusDp = 12f,
            cardStyleKey = "glass",
            fontScale = 1.1f
        )
        repo.saveThemeSettings(saved)
        val loaded = repo.themeSettings()
        assertEquals("custom", loaded.themeKey)
        assertEquals(true, loaded.darkOverride)
        assertEquals(0xFF123456L, loaded.accentArgb)
        assertEquals(12f, loaded.cornerRadiusDp)
        assertEquals("glass", loaded.cardStyleKey)
        assertEquals(1.1f, loaded.fontScale)
        // الكتابة بالقيم الافتراضية تمسح التجاوزات.
        repo.saveThemeSettings(ThemeSettings())
        assertEquals("system", repo.themeSettings().themeKey)
        assertNull(repo.themeSettings().accentArgb)
    }

    @Test
    fun engineRunsOnTheSqliteStore() {
        val engine = PersonalizationEngine(SqlitePersonalizationStore(repo))
        assertEquals("main", engine.activeDashboard().id)
        assertEquals(6, engine.activeDashboard().instances.size)
        engine.addWidget("main", "tasbeeh", settings = mapOf("dhikr" to "alhamdulillah"))
        assertEquals(7, engine.activeDashboard().instances.size)
        assertTrue(engine.undo())
        assertEquals(6, engine.activeDashboard().instances.size)
        // حالة المحرك تبقى مع محرك جديد على نفس القاعدة.
        val reopened = PersonalizationEngine(SqlitePersonalizationStore(repo))
        assertEquals(6, reopened.activeDashboard().instances.size)
        assertEquals("main", reopened.activeDashboard().id)
    }

    @Test
    fun schemaCreateIsIdempotentAndPreservesExistingData() {
        // قاعدة موجودة ببيانات قديمة: إعادة Schema.create (كما يحدث عند كل
        // فتح للتطبيق) يجب ألا تمسح شيئًا، وأن تجعل جداول v19 جاهزة.
        val taskId = repo.addTask("مهمة قديمة", 30)
        MonazzemDatabase.Schema.create(driver)
        assertEquals("مهمة قديمة", repo.task(taskId)?.title)
        MonazzemDatabase.Schema.create(driver)
        assertEquals("مهمة قديمة", repo.task(taskId)?.title)
        assertEquals(1, repo.tasbeehIncrement("subhanallah", "2026-11-30", 33))
        assertTrue(repo.dashboards().isEmpty())
        assertEquals("system", repo.themeSettings().themeKey)
    }
}
