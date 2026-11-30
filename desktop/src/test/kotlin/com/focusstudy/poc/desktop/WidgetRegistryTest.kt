package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry contract tests — v36 Phase 2.
 *
 * The registry is the shared contract with the desktop agent: IDs are frozen,
 * every widget is Arabic-only, the dropped hadith/dua/quote widgets stay out,
 * and every definition is complete enough to implement from.
 */
class WidgetRegistryTest {

    @Test
    fun registryHas45WidgetsWithUniqueStableIds() {
        assertEquals(45, WidgetRegistry.all.size)
        val ids = WidgetRegistry.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach { id ->
            assertTrue("bad id: $id", id.matches(Regex("[a-z0-9-]+")))
        }
    }

    @Test
    fun everyWidgetIsFullyDefinedInArabic() {
        WidgetRegistry.all.forEach { def ->
            assertTrue("empty name: ${def.id}", def.name.isNotBlank())
            assertTrue("empty description: ${def.id}", def.description.isNotBlank())
            assertTrue("empty iconKey: ${def.id}", def.iconKey.isNotBlank())
            assertTrue("no sizes: ${def.id}", def.sizes.isNotEmpty())
            assertTrue("no actions: ${def.id}", def.actions.isNotEmpty())
            assertTrue("no data source: ${def.id}", def.dataSources.isNotEmpty())
            assertTrue("empty android note: ${def.id}", def.androidNote.isNotBlank())
            assertTrue("empty windows note: ${def.id}", def.windowsNote.isNotBlank())
        }
    }

    @Test
    fun everyCategoryHasAtLeastOneWidget() {
        WidgetCategory.entries.forEach { category ->
            assertTrue("empty category: $category", WidgetRegistry.byCategory(category).isNotEmpty())
        }
    }

    @Test
    fun priorityWidgetsExistInBuildOrder() {
        assertEquals(
            listOf("tasbeeh", "today-tasks", "today-completion", "pomodoro", "adhkar-morning"),
            WidgetRegistry.priorityOrder
        )
        WidgetRegistry.priorityOrder.forEach { assertNotNull(WidgetRegistry.byId(it)) }
    }

    @Test
    fun droppedHadithDuaQuoteWidgetsAreAbsent() {
        // D-2: no trusted source — these must not come back without one.
        // Checked on IDs and on the exact widget names (a loose substring
        // check misfires: «أحدث» contains «حدث»).
        WidgetRegistry.all.forEach { def ->
            assertFalse("hadith widget present: ${def.id}", "hadith" in def.id)
            assertFalse("dua widget present: ${def.id}", "dua" in def.id)
            assertFalse("quote widget present: ${def.id}", "quote" in def.id)
            assertFalse("حديث اليوم present: ${def.id}", "حديث اليوم" in def.name)
            assertFalse("دعاء اليوم present: ${def.id}", "دعاء اليوم" in def.name)
            assertFalse("اقتباس اليوم present: ${def.id}", "اقتباس اليوم" in def.name)
            assertFalse("تحفيز present: ${def.id}", "تحفيز" in def.name)
        }
        assertNull(WidgetRegistry.byId("hadith-of-day"))
        assertNull(WidgetRegistry.byId("dua-of-day"))
        assertNull(WidgetRegistry.byId("quote-of-day"))
    }

    @Test
    fun everySettingDefaultIsValid() {
        WidgetRegistry.all.forEach { def ->
            def.settings.forEach { setting ->
                when (setting.type) {
                    SettingType.CHOICE -> assertTrue(
                        "bad choice default ${def.id}/${setting.key}",
                        setting.options.any { it.value == setting.defaultValue }
                    )
                    SettingType.NUMBER -> {
                        val value = setting.defaultValue.toIntOrNull()
                        assertNotNull("bad number default ${def.id}/${setting.key}", value)
                        assertTrue("number default out of range ${def.id}/${setting.key}", value!! in setting.minValue..setting.maxValue)
                    }
                    SettingType.BOOLEAN -> assertTrue(
                        "bad boolean default ${def.id}/${setting.key}",
                        setting.defaultValue == "true" || setting.defaultValue == "false"
                    )
                }
            }
        }
    }

    @Test
    fun tasbeehWidgetHasCounterActionsAndDhikrSetting() {
        val tasbeeh = WidgetRegistry.byId("tasbeeh")
        assertNotNull(tasbeeh)
        val kinds = tasbeeh!!.actions.map { it.kind }.toSet()
        assertTrue(WidgetActionKind.INCREMENT in kinds)
        assertTrue(WidgetActionKind.DECREMENT in kinds)
        assertTrue(WidgetActionKind.RESET in kinds)
        val dhikr = tasbeeh.settings.firstOrNull { it.key == "dhikr" }
        assertNotNull(dhikr)
        assertEquals(8, dhikr!!.options.size)
        assertEquals("tasbeeh_counts", tasbeeh.dataSources.single())
    }

    @Test
    fun searchFindsWidgetsByArabicName() {
        val found = WidgetRegistry.search("تسبيح")
        assertEquals(listOf("tasbeeh"), found.map { it.id })
        assertEquals(WidgetRegistry.all.size, WidgetRegistry.search("").size)
        assertTrue(WidgetRegistry.search("لا شيء بهذا الاسم").isEmpty())
    }

    @Test
    fun focusWidgetsReadyOnWindowsAfterPhase5() {
        // Phase 5 delivered focus-timer persistence (FocusTimer + props store),
        // so the six focus widgets are DEFINED on Windows now (was NEEDS_PHASE_5).
        listOf(
            "pomodoro", "current-focus-session", "task-time-left",
            "focus-start-stop", "study-sessions", "study-hours",
        ).forEach { id ->
            val def = WidgetRegistry.byId(id)
            assertNotNull(def)
            assertEquals(WidgetReadiness.DEFINED, def!!.windowsReadiness)
            assertEquals(WidgetReadiness.DEFINED, def.androidReadiness)
        }
    }
}
