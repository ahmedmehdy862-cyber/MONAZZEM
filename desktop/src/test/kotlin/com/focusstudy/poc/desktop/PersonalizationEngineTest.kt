package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Engine tests — v36 Phase 2. Pure logic over the in-memory store: no
 * database, no device. Every rule in PersonalizationEngine is proven here.
 */
class PersonalizationEngineTest {

    private lateinit var engine: PersonalizationEngine
    private var idCounter = 0

    @Before
    fun setUp() {
        idCounter = 0
        engine = PersonalizationEngine(
            store = InMemoryPersonalizationStore(),
            now = { 1000L },
            newId = { "inst-${++idCounter}" },
            newDashboardId = { "dash-${++idCounter}" }
        )
    }

    @Test
    fun startsWithDefaultDashboard() {
        val dashboards = engine.dashboards()
        assertEquals(1, dashboards.size)
        assertEquals(PersonalizationDefaults.MAIN_DASHBOARD_ID, dashboards.first().id)
        assertEquals(PersonalizationDefaults.MAIN_DASHBOARD_NAME, dashboards.first().name)
        assertEquals(6, dashboards.first().instances.size)
        assertEquals("main", engine.activeDashboard().id)
        assertFalse(engine.canUndo())
    }

    @Test
    fun addWidgetRejectsUnknownWidget() {
        try {
            engine.addWidget("main", "no-such-widget")
            assertTrue("expected IllegalArgumentException", false)
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no-such-widget"))
        }
    }

    @Test
    fun addWidgetFallsBackToFirstSupportedSize() {
        val instance = engine.addWidget("main", "tasbeeh", size = WidgetSize.LARGE)
        // Tasbeeh supports SMALL + MEDIUM only; LARGE is not accepted.
        assertEquals(WidgetSize.SMALL, instance.size)
        assertEquals("tasbeeh", instance.widgetId)
        assertEquals(7, engine.activeDashboard().instances.size)
    }

    @Test
    fun addWidgetSanitizesSettings() {
        val instance = engine.addWidget(
            "main", "today-tasks",
            settings = mapOf(
                "filter" to "not-a-filter",
                "maxItems" to "99",
                "showCompleted" to "maybe",
                "unknownKey" to "x"
            )
        )
        // Bad choice -> default; number clamped to max 10; bad boolean dropped; unknown key dropped.
        assertEquals("today", instance.settings["filter"])
        assertEquals("10", instance.settings["maxItems"])
        assertNull(instance.settings["showCompleted"])
        assertNull(instance.settings["unknownKey"])
    }

    @Test
    fun twoInstancesOfOneWidgetHaveIndependentSettings() {
        val first = engine.addWidget("main", "today-tasks", settings = mapOf("filter" to "today"))
        val second = engine.addWidget("main", "today-tasks", settings = mapOf("filter" to "overdue"))
        assertTrue(first.id != second.id)
        assertEquals("today", first.settings["filter"])
        assertEquals("overdue", second.settings["filter"])
        engine.updateWidgetSettings("main", first.id, mapOf("filter" to "all"))
        val reloaded = engine.activeDashboard().instances.first { it.id == first.id }
        assertEquals("all", reloaded.settings["filter"])
        val untouched = engine.activeDashboard().instances.first { it.id == second.id }
        assertEquals("overdue", untouched.settings["filter"])
    }

    @Test
    fun moveWidgetReordersAndRemoveWidgetReindexes() {
        val main = engine.activeDashboard()
        val firstId = main.orderedInstances[0].id
        assertTrue(engine.moveWidget("main", firstId, 3))
        val moved = engine.activeDashboard().orderedInstances
        assertEquals(firstId, moved[3].id)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), moved.map { it.position })
        assertTrue(engine.removeWidget("main", firstId))
        val after = engine.activeDashboard().orderedInstances
        assertEquals(5, after.size)
        assertEquals(listOf(0, 1, 2, 3, 4), after.map { it.position })
        assertFalse(engine.removeWidget("main", "missing"))
    }

    @Test
    fun resizeWidgetRejectsUnsupportedSize() {
        val instance = engine.activeDashboard().instances.first { it.widgetId == "tasbeeh" }
        assertFalse(engine.resizeWidget("main", instance.id, WidgetSize.LARGE))
        assertTrue(engine.resizeWidget("main", instance.id, WidgetSize.MEDIUM))
        assertFalse(engine.resizeWidget("main", "missing", WidgetSize.SMALL))
    }

    @Test
    fun hideWidgetKeepsItInTheDashboardButOutOfVisibleList() {
        val instance = engine.activeDashboard().instances.first { it.widgetId == "pomodoro" }
        assertTrue(engine.setWidgetVisible("main", instance.id, false))
        val dashboard = engine.activeDashboard()
        assertEquals(6, dashboard.instances.size)
        assertEquals(5, dashboard.visibleInstances.size)
        assertFalse(dashboard.visibleInstances.any { it.id == instance.id })
    }

    @Test
    fun duplicateWidgetCreatesIndependentCopy() {
        val instance = engine.activeDashboard().instances.first { it.widgetId == "today-tasks" }
        val copy = engine.duplicateWidget("main", instance.id)
        assertNotNull(copy)
        assertTrue(copy!!.id != instance.id)
        assertEquals(instance.widgetId, copy.widgetId)
        assertEquals(7, engine.activeDashboard().instances.size)
        assertNull(engine.duplicateWidget("main", "missing"))
    }

    @Test
    fun dashboardLifecycle() {
        val second = engine.createDashboard("دراستي")
        assertEquals(2, engine.dashboards().size)
        assertTrue(engine.switchDashboard(second.id))
        assertEquals(second.id, engine.activeDashboard().id)
        assertTrue(engine.renameDashboard(second.id, "مذاكرة"))
        assertEquals("مذاكرة", engine.dashboard(second.id)!!.name)
        assertTrue(engine.deleteDashboard(second.id))
        assertEquals(1, engine.dashboards().size)
        assertEquals("main", engine.activeDashboard().id)
        // The last dashboard cannot be deleted.
        assertFalse(engine.deleteDashboard("main"))
        assertEquals(1, engine.dashboards().size)
    }

    @Test
    fun applyTemplateReplacesInstances() {
        assertTrue(engine.applyTemplate("main", "worship"))
        val ids = engine.activeDashboard().orderedInstances.map { it.widgetId }
        assertEquals(
            listOf("prayer-times", "adhkar-morning", "quran-wird-progress", "tasbeeh", "ayah-of-day"),
            ids
        )
        assertFalse(engine.applyTemplate("main", "no-such-template"))
    }

    @Test
    fun restoreDefaultBringsBackDefaultInstances() {
        engine.removeWidget("main", engine.activeDashboard().orderedInstances[0].id)
        assertEquals(5, engine.activeDashboard().instances.size)
        assertTrue(engine.restoreDefault("main"))
        assertEquals(6, engine.activeDashboard().instances.size)
        assertEquals("today-tasks", engine.activeDashboard().orderedInstances[0].widgetId)
    }

    @Test
    fun undoRestoresStateBeforeMutation() {
        val before = engine.activeDashboard().instances.size
        engine.addWidget("main", "tasbeeh")
        assertEquals(before + 1, engine.activeDashboard().instances.size)
        assertTrue(engine.canUndo())
        assertTrue(engine.undo())
        assertEquals(before, engine.activeDashboard().instances.size)
        assertFalse(engine.canUndo())
        assertFalse(engine.undo())
    }

    @Test
    fun exportImportRoundTripCreatesNewDashboard() {
        val json = engine.exportLayout("main")
        assertNotNull(json)
        assertTrue(json!!.contains("\"dashboardId\":\"main\""))
        val imported = engine.importLayout(json)
        assertNotNull(imported)
        assertTrue(imported!!.id != "main")
        assertEquals(6, imported.instances.size)
        assertEquals(2, engine.dashboards().size)
        assertNull(engine.importLayout("{not json"))
        assertNull(engine.importLayout("{\"version\":99,\"dashboardId\":\"x\",\"name\":\"y\",\"instances\":[]}"))
    }

    @Test
    fun themeSaveLoadAndTokens() {
        assertEquals("system", engine.theme().themeKey)
        engine.saveTheme(ThemeSettings(themeKey = "rounded", darkOverride = true))
        assertEquals("rounded", engine.theme().themeKey)
        val tokens = engine.tokens(systemDark = false)
        assertEquals(28f, tokens.cardRadiusDp, 0.001f)
        assertTrue(tokens.isTextReadable())
    }
}
