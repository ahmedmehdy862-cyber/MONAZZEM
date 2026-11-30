package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 unit tests: editor operations, templates, multi-dashboard
 * switching and persistence round-trips — all through the Phase 2 engine
 * over the in-memory store (no Android framework needed).
 */
class DashboardEditorTest {

    private fun freshEngine(): PersonalizationEngine =
        PersonalizationEngine(InMemoryPersonalizationStore())

    @Test fun addRemoveReorderResizeHideUndo() {
        val engine = freshEngine()
        val id = engine.activeDashboard().id
        assertEquals(6, engine.activeDashboard().instances.size)

        val added = engine.addWidget(id, "today-completion", WidgetSize.SMALL)
        assertEquals(7, engine.activeDashboard().instances.size)
        assertEquals(WidgetSize.SMALL, added.size)

        // Resize to a supported size works; an unsupported size is refused.
        assertTrue(engine.resizeWidget(id, added.id, WidgetSize.MEDIUM))
        assertEquals(WidgetSize.MEDIUM, engine.activeDashboard().instances.first { it.id == added.id }.size)
        assertFalse(engine.resizeWidget(id, added.id, WidgetSize.TALL))
        assertEquals(WidgetSize.MEDIUM, engine.activeDashboard().instances.first { it.id == added.id }.size)

        // Hide keeps the instance stored (greyed out in the editor).
        assertTrue(engine.setWidgetVisible(id, added.id, false))
        val hidden = engine.activeDashboard().instances.first { it.id == added.id }
        assertFalse(hidden.visible)
        assertEquals(6, engine.activeDashboard().visibleInstances.size)

        // Move: the instance goes to the front and positions re-index 0..n.
        assertTrue(engine.moveWidget(id, added.id, 0))
        assertEquals(added.id, engine.activeDashboard().orderedInstances.first().id)
        assertEquals((0 until 7).toList(), engine.activeDashboard().orderedInstances.map { it.position })

        // Undo restores the state before the move (hidden, at the end).
        assertTrue(engine.undo())
        val restored = engine.activeDashboard().instances.first { it.id == added.id }
        assertFalse(restored.visible)
        assertEquals(6, restored.position)

        // Undo again restores visibility, then the resize, then removes the add.
        assertTrue(engine.undo())
        assertTrue(engine.activeDashboard().instances.first { it.id == added.id }.visible)
        assertTrue(engine.undo())
        assertEquals(WidgetSize.SMALL, engine.activeDashboard().instances.first { it.id == added.id }.size)
        assertTrue(engine.removeWidget(id, added.id))
        assertEquals(6, engine.activeDashboard().instances.size)
        assertTrue(engine.undo())
        assertEquals(7, engine.activeDashboard().instances.size)
    }

    @Test fun duplicateKeepsIndependentSettings() {
        val engine = freshEngine()
        val id = engine.activeDashboard().id
        val original = engine.activeDashboard().instances.first { it.widgetId == "today-tasks" }
        engine.updateWidgetSettings(id, original.id, mapOf("maxItems" to "3"))
        val copy = engine.duplicateWidget(id, original.id)
        assertNotNull(copy)
        assertEquals("3", copy!!.setting("maxItems"))
        assertTrue(copy.id != original.id)
        // Changing the copy does not touch the original.
        engine.updateWidgetSettings(id, copy.id, mapOf("maxItems" to "9"))
        assertEquals("3", engine.activeDashboard().instances.first { it.id == original.id }.setting("maxItems"))
        assertEquals("9", engine.activeDashboard().instances.first { it.id == copy.id }.setting("maxItems"))
    }

    @Test fun settingsAreSanitizedAgainstTheRegistry() {
        val engine = freshEngine()
        val id = engine.activeDashboard().id
        val instance = engine.activeDashboard().instances.first { it.widgetId == "today-tasks" }
        // Unknown keys dropped, bad choice falls back to default, number clamped.
        engine.updateWidgetSettings(
            id, instance.id,
            mapOf("filter" to "not-a-filter", "maxItems" to "99", "nope" to "x", "showCompleted" to "yes")
        )
        val updated = engine.activeDashboard().instances.first { it.id == instance.id }
        assertEquals("today", updated.setting("filter"))
        assertEquals("10", updated.setting("maxItems"))
        assertNull(updated.settings["nope"])
        assertEquals("false", updated.setting("showCompleted"))
    }

    @Test fun applyTemplateReplacesInstancesWithFreshIds() {
        val engine = freshEngine()
        val id = engine.activeDashboard().id
        val beforeIds = engine.activeDashboard().instances.map { it.id }.toSet()
        assertTrue(engine.applyTemplate(id, "worship"))
        val after = engine.activeDashboard()
        assertEquals(5, after.instances.size)
        assertTrue(after.instances.any { it.widgetId == "tasbeeh" })
        assertTrue(after.instances.any { it.widgetId == "ayah-of-day" })
        assertTrue(after.instances.none { it.id in beforeIds })
        assertFalse(engine.applyTemplate(id, "no-such-template"))
        assertEquals(5, engine.activeDashboard().instances.size)
    }

    @Test fun saveCurrentLayoutAsTemplateViaExportImport() {
        val engine = freshEngine()
        val id = engine.activeDashboard().id
        engine.addWidget(id, "mood-today", WidgetSize.SMALL)
        val json = engine.exportLayout(id)
        assertNotNull(json)
        val imported = engine.importLayout(json!!)
        assertNotNull(imported)
        engine.renameDashboard(imported!!.id, "قالب مزاجي")
        assertEquals("قالب مزاجي", engine.dashboard(imported.id)?.name)
        assertEquals(7, engine.dashboard(imported.id)?.instances?.size)
        assertTrue(engine.dashboard(imported.id)?.instances?.any { it.widgetId == "mood-today" } == true)
        // The imported dashboard has fresh ids — editing it never touches the original.
        assertTrue(engine.dashboard(imported.id)?.instances?.none { inst -> engine.activeDashboard().instances.any { it.id == inst.id } } == true)
        assertEquals(2, engine.dashboards().size)
    }

    @Test fun multiDashboardCreateSwitchRenameDelete() {
        val engine = freshEngine()
        val mainId = engine.activeDashboard().id
        val second = engine.createDashboard("دراستي")
        assertEquals(2, engine.dashboards().size)
        assertTrue(engine.switchDashboard(second.id))
        assertEquals(second.id, engine.activeDashboard().id)
        assertTrue(engine.renameDashboard(second.id, "المذاكرة"))
        assertEquals("المذاكرة", engine.dashboard(second.id)?.name)

        // Deleting the active dashboard switches to another one first.
        assertTrue(engine.deleteDashboard(second.id))
        assertEquals(mainId, engine.activeDashboard().id)
        assertEquals(1, engine.dashboards().size)

        // The last dashboard cannot be deleted.
        assertFalse(engine.deleteDashboard(mainId))
        assertEquals(1, engine.dashboards().size)
        assertFalse(engine.switchDashboard("no-such-dashboard"))
    }

    @Test fun restoreDefaultKeepsIdAndName() {
        val engine = freshEngine()
        val id = engine.activeDashboard().id
        engine.applyTemplate(id, "minimal")
        assertEquals(2, engine.activeDashboard().instances.size)
        assertTrue(engine.restoreDefault(id))
        val restored = engine.activeDashboard()
        assertEquals(id, restored.id)
        assertEquals("الرئيسية", restored.name)
        assertEquals(6, restored.instances.size)
        assertTrue(restored.instances.any { it.widgetId == "today-tasks" })
        assertTrue(restored.instances.any { it.widgetId == "tasbeeh" })
    }

    @Test fun persistenceRoundTripAcrossEngineInstances() {
        val store = InMemoryPersonalizationStore()
        val first = PersonalizationEngine(store)
        val id = first.activeDashboard().id
        first.addWidget(id, "habit-streak", WidgetSize.SMALL)
        first.applyTemplate(id, "daily")
        val second = first.createDashboard("ثانية")
        first.switchDashboard(second.id)

        // A fresh engine over the same store sees exactly the same state.
        val reloaded = PersonalizationEngine(store)
        assertEquals(2, reloaded.dashboards().size)
        assertEquals(second.id, reloaded.activeDashboard().id)
        val daily = reloaded.dashboard(id)!!
        assertEquals(5, daily.instances.size)
        assertTrue(daily.instances.any { it.widgetId == "tasbeeh" })

        // The layout JSON round-trips: encode → decode keeps every instance.
        val json = PersonalizationJson.encodeLayout(daily)
        val decoded = PersonalizationJson.decodeLayout(json)
        assertNotNull(decoded)
        assertEquals(daily.id, decoded!!.id)
        assertEquals(daily.instances.map { it.widgetId }, decoded.instances.map { it.widgetId })
        assertEquals(daily.instances.map { it.size }, decoded.instances.map { it.size })
    }

    @Test fun unknownWidgetAddIsRejectedAndUnknownSizeFallsBack() {
        val engine = freshEngine()
        val id = engine.activeDashboard().id
        try {
            engine.addWidget(id, "no-such-widget")
            assertTrue("unknown widget must be rejected", false)
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("no-such-widget"))
        }
        // A size the widget does not support falls back to its first size.
        val added = engine.addWidget(id, "tasbeeh", WidgetSize.LARGE)
        assertEquals(WidgetSize.SMALL, added.size)
    }

    @Test fun undoStackIsCappedAndEmptyUndoReturnsFalse() {
        val engine = freshEngine()
        assertFalse(engine.undo())
        val id = engine.activeDashboard().id
        repeat(PersonalizationEngine.MAX_UNDO + 5) { index ->
            engine.addWidget(id, "mood-today", WidgetSize.SMALL)
            engine.removeWidget(id, engine.activeDashboard().instances.last().id)
        }
        var undone = 0
        while (engine.undo()) undone++
        assertEquals(PersonalizationEngine.MAX_UNDO, undone)
    }
}
