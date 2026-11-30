package com.focusstudy.poc

import androidx.datastore.preferences.core.preferencesOf
import com.focusstudy.poc.widget.GlanceWidgetCatalog
import com.focusstudy.poc.widget.nextRemainingAdhkarIndex
import com.focusstudy.poc.widget.resolveDhikrKey
import com.focusstudy.poc.widget.resolveFilter
import com.focusstudy.poc.widget.resolveMaxItems
import com.focusstudy.poc.widget.resolveMinutes
import com.focusstudy.poc.widget.resolveTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v36 Phase 4 — Glance widget catalog tests (pure JVM, no device).
 *
 * Guards the outside-the-app contract: every registry widget has exactly
 * one Glance receiver (so the launcher lists all 45 in the picker), every
 * widget's «فتح» action maps to a real AppRoot route, the dropped
 * hadith/dua/quote widgets stay out, and per-instance state resolves to
 * registry defaults (never a crash on unknown values).
 */
class GlanceWidgetCatalogTest {

    @Test
    fun everyRegistryWidgetHasAReceiver() {
        assertEquals(45, WidgetRegistry.all.size)
        for (def in WidgetRegistry.all) {
            val receiver = GlanceWidgetCatalog.receiverClassFor(def.id)
            assertNotNull("no Glance receiver for widget ${def.id}", receiver)
        }
    }

    @Test
    fun everyReceiverMapsBackToARegistryWidget() {
        for (id in GlanceWidgetCatalog.allIds) {
            assertNotNull("unknown widget id in catalog: $id", WidgetRegistry.byId(id))
        }
        assertEquals(45, GlanceWidgetCatalog.allIds.size)
    }

    @Test
    fun unknownWidgetIdHasNoReceiver() {
        assertNull(GlanceWidgetCatalog.receiverClassFor("hadith-of-day"))
        assertNull(GlanceWidgetCatalog.receiverClassFor("dua-of-day"))
        assertNull(GlanceWidgetCatalog.receiverClassFor("quote-of-day"))
        assertNull(GlanceWidgetCatalog.receiverClassFor("not-a-widget"))
    }

    @Test
    fun priorityWidgetsAreFirstInBuildOrderAndHaveReceivers() {
        assertEquals(
            listOf("tasbeeh", "today-tasks", "today-completion", "pomodoro", "adhkar-morning"),
            WidgetRegistry.priorityOrder
        )
        for (id in WidgetRegistry.priorityOrder) {
            assertNotNull(GlanceWidgetCatalog.receiverClassFor(id))
        }
    }

    @Test
    fun everyWidgetOpensARealAppRoute() {
        // widgetOpenRoute must map every widget to a route the app can open;
        // an unknown id falls back to "today", never a blank route.
        for (def in WidgetRegistry.all) {
            val route = widgetOpenRoute(def.id)
            assertTrue("blank route for ${def.id}", route.isNotBlank())
        }
        assertEquals("tasks", widgetOpenRoute("today-tasks"))
        assertEquals("tasbeeh", widgetOpenRoute("tasbeeh"))
        assertEquals("adhkar", widgetOpenRoute("adhkar-morning"))
        assertEquals("adhkar", widgetOpenRoute("adhkar-evening"))
        assertEquals("quran", widgetOpenRoute("quran-wird-progress"))
        assertEquals("quran", widgetOpenRoute("ayah-of-day"))
        assertEquals("prayer_times", widgetOpenRoute("prayer-times"))
        assertEquals("prayer_times", widgetOpenRoute("next-prayer-countdown"))
        assertEquals("life", widgetOpenRoute("today-habits"))
        assertEquals("assistant", widgetOpenRoute("assistant-quick"))
        assertEquals("messages", widgetOpenRoute("team-messages"))
        assertEquals("today", widgetOpenRoute("definitely-not-a-widget"))
    }

    @Test
    fun minSizeIsWithinRegistrySizes() {
        for (def in WidgetRegistry.all) {
            val (w, h) = GlanceWidgetCatalog.minSizeDp(def.id)
            assertTrue("minWidth too small for ${def.id}", w >= 110)
            assertTrue("minHeight too small for ${def.id}", h >= 110)
            val matches = def.sizes.any { it.minWidthDp == w && it.minHeightDp == h }
            assertTrue("min size not a registry size for ${def.id}", matches)
        }
        assertEquals(180 to 110, GlanceWidgetCatalog.minSizeDp("tasbeeh"))
        assertEquals(180 to 110, GlanceWidgetCatalog.minSizeDp("today-completion"))
    }

    @Test
    fun dhikrKeyResolvesToDefaultOnUnknown() {
        val empty = preferencesOf()
        assertEquals("subhanallah", resolveDhikrKey(empty))
        val stored = preferencesOf(GlanceWidgetCatalog.KEY_DHIKR to "alhamdulillah")
        assertEquals("alhamdulillah", resolveDhikrKey(stored))
        val bogus = preferencesOf(GlanceWidgetCatalog.KEY_DHIKR to "not-a-dhikr")
        assertEquals("subhanallah", resolveDhikrKey(bogus))
    }

    @Test
    fun targetResolvesToDhikrDefaultAndClamps() {
        val empty = preferencesOf()
        assertEquals(33, resolveTarget(empty, "subhanallah"))
        assertEquals(100, resolveTarget(empty, "astaghfirullah"))
        val stored = preferencesOf(GlanceWidgetCatalog.KEY_TARGET to 500)
        assertEquals(500, resolveTarget(stored, "subhanallah"))
        val huge = preferencesOf(GlanceWidgetCatalog.KEY_TARGET to 999_999_999)
        assertEquals(100000, resolveTarget(huge, "subhanallah"))
        val zero = preferencesOf(GlanceWidgetCatalog.KEY_TARGET to 0)
        assertEquals(1, resolveTarget(zero, "subhanallah"))
    }

    @Test
    fun filterResolvesToTodayOnUnknown() {
        assertEquals("today", resolveFilter(preferencesOf()))
        assertEquals("all", resolveFilter(preferencesOf(GlanceWidgetCatalog.KEY_FILTER to "all")))
        assertEquals("overdue", resolveFilter(preferencesOf(GlanceWidgetCatalog.KEY_FILTER to "overdue")))
        assertEquals("today", resolveFilter(preferencesOf(GlanceWidgetCatalog.KEY_FILTER to "bogus")))
    }

    @Test
    fun maxItemsClampsToRegistryRange() {
        assertEquals(5, resolveMaxItems(preferencesOf()))
        assertEquals(3, resolveMaxItems(preferencesOf(), 3))
        assertEquals(10, resolveMaxItems(preferencesOf(GlanceWidgetCatalog.KEY_MAX_ITEMS to 99)))
        assertEquals(1, resolveMaxItems(preferencesOf(GlanceWidgetCatalog.KEY_MAX_ITEMS to 0)))
    }

    @Test
    fun minutesClampsToRegistryRange() {
        assertEquals(25, resolveMinutes(preferencesOf()))
        assertEquals(120, resolveMinutes(preferencesOf(GlanceWidgetCatalog.KEY_MINUTES to 500)))
        assertEquals(5, resolveMinutes(preferencesOf(GlanceWidgetCatalog.KEY_MINUTES to 1)))
    }

    @Test
    fun nextRemainingAdhkarIndexFindsFirstRemaining() {
        assertEquals(0, nextRemainingAdhkarIndex(listOf(3, 2, 1), 0))
        assertEquals(2, nextRemainingAdhkarIndex(listOf(0, 0, 1), 0))
        assertEquals(1, nextRemainingAdhkarIndex(listOf(0, 2, 0), 2))
        assertEquals(-1, nextRemainingAdhkarIndex(listOf(0, 0, 0), 0))
        assertEquals(-1, nextRemainingAdhkarIndex(emptyList(), 0))
        // Wraps around to the start when nothing remains after the pointer.
        assertEquals(0, nextRemainingAdhkarIndex(listOf(1, 0, 0), 2))
    }
}
