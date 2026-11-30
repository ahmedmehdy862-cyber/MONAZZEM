package com.focusstudy.poc

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * SQLite personalization store tests — v36 Phase 2.
 *
 * A fresh v19 database (created by [StudyDb.onCreate]) round-trips tasbeeh
 * counts, dashboard layouts, widget instances and theme settings, and the
 * engine runs on top of the real SQLite store end to end.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PersonalizationStoreTest {

    private lateinit var context: Context
    private lateinit var db: StudyDb

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        StudyDb.resetForTest()
        context.deleteDatabase(DB_FILE)
        db = StudyDb.get(context)
    }

    @After
    fun tearDown() {
        runCatching { db.close() }
        StudyDb.resetForTest()
        runCatching { context.deleteDatabase(DB_FILE) }
    }

    @Test
    fun tasbeehPersistsAcrossReads() {
        val day = "2026-11-30"
        assertEquals(0, db.tasbeehDay(day).total)
        assertEquals(1, db.tasbeehIncrement("subhanallah", day, 33))
        assertEquals(2, db.tasbeehIncrement("subhanallah", day, 33))
        assertEquals(1, db.tasbeehIncrement("alhamdulillah", day, 33))
        val reloaded = db.tasbeehDay(day)
        assertEquals(2, reloaded.countFor("subhanallah"))
        assertEquals(1, reloaded.countFor("alhamdulillah"))
        assertEquals(3, reloaded.total)
        assertEquals(33, reloaded.targetFor("subhanallah"))
        // Defaults come from the phrase when no target was stored.
        assertEquals(100, db.tasbeehDay(day).targetFor("astaghfirullah"))
    }

    @Test
    fun tasbeehRejectsUnknownDhikr() {
        try {
            db.tasbeehIncrement("no-such-dhikr", "2026-11-30", 33)
            assertTrue("expected IllegalArgumentException", false)
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no-such-dhikr"))
        }
    }

    @Test
    fun dashboardsAndInstancesRoundTrip() {
        assertTrue(db.dashboards().isEmpty())
        assertNull(db.activeDashboardId())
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
        db.saveDashboard(layout)
        db.setActiveDashboardId("main")
        assertEquals("main", db.activeDashboardId())
        val loaded = db.dashboards()
        assertEquals(1, loaded.size)
        assertEquals("الرئيسية", loaded.first().name)
        assertEquals(3, loaded.first().instances.size)
        assertEquals("today-tasks", loaded.first().instances[0].widgetId)
        assertEquals("today", loaded.first().instances[0].settings["filter"])
        assertEquals("alhamdulillah", loaded.first().instances[1].settings["dhikr"])
        assertFalse(loaded.first().instances[2].visible)
        // Re-saving replaces the instances instead of duplicating them.
        db.saveDashboard(layout.copy(instances = layout.instances.take(1)))
        assertEquals(1, db.dashboards().first().instances.size)
        db.deleteDashboard("main")
        assertTrue(db.dashboards().isEmpty())
    }

    @Test
    fun themeSettingsRoundTrip() {
        assertEquals("system", db.themeSettings().themeKey)
        assertNull(db.themeSettings().darkOverride)
        val saved = ThemeSettings(
            themeKey = "custom",
            darkOverride = true,
            accentArgb = 0xFF123456L,
            cornerRadiusDp = 12f,
            cardStyleKey = "glass",
            fontScale = 1.1f
        )
        db.saveThemeSettings(saved)
        val loaded = db.themeSettings()
        assertEquals("custom", loaded.themeKey)
        assertEquals(true, loaded.darkOverride)
        assertEquals(0xFF123456L, loaded.accentArgb)
        assertEquals(12f, loaded.cornerRadiusDp)
        assertEquals("glass", loaded.cardStyleKey)
        assertEquals(1.1f, loaded.fontScale)
        // Overwriting with defaults clears the overrides.
        db.saveThemeSettings(ThemeSettings())
        assertEquals("system", db.themeSettings().themeKey)
        assertNull(db.themeSettings().accentArgb)
    }

    @Test
    fun engineRunsOnTheSqliteStore() {
        val engine = PersonalizationEngine(SqlitePersonalizationStore(db))
        assertEquals("main", engine.activeDashboard().id)
        assertEquals(6, engine.activeDashboard().instances.size)
        engine.addWidget("main", "tasbeeh", settings = mapOf("dhikr" to "alhamdulillah"))
        assertEquals(7, engine.activeDashboard().instances.size)
        assertTrue(engine.undo())
        assertEquals(6, engine.activeDashboard().instances.size)
        // The engine state survives a fresh engine on the same database.
        val reopened = PersonalizationEngine(SqlitePersonalizationStore(db))
        assertEquals(6, reopened.activeDashboard().instances.size)
        assertEquals("main", reopened.activeDashboard().id)
    }

    private companion object {
        const val DB_FILE = "focus_study.db"
    }
}
