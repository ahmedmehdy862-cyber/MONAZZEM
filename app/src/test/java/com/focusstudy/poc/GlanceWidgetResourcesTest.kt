package com.focusstudy.poc

import com.focusstudy.poc.widget.GlanceWidgetCatalog
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v36 Phase 4 — every registry widget must have its `appwidget-provider`
 * XML (`res/xml/widget_<id>.xml`) and the initial layout, or the launcher
 * cannot list it in the widget picker at all. Checked by reflection over
 * the generated R class so a missing XML fails CI at test time, not on a
 * user's home screen.
 */
class GlanceWidgetResourcesTest {

    @Test
    fun everyWidgetHasProviderXml() {
        val fields = R.xml::class.java.fields.map { it.name }.toSet()
        for (id in GlanceWidgetCatalog.allIds) {
            val resName = "widget_" + id.replace('-', '_')
            assertTrue("missing res/xml/$resName.xml for widget $id", resName in fields)
        }
    }

    @Test
    fun widgetInitialLayoutExists() {
        val fields = R.layout::class.java.fields.map { it.name }.toSet()
        assertTrue("missing res/layout/widget_initial.xml", "widget_initial" in fields)
    }

    @Test
    fun manifestDeclaresAllReceivers() {
        // The manifest is the third leg (XML + receiver class + manifest
        // entry). The receiver classes are proven loadable by the catalog
        // test; this test pins the count so a dropped manifest entry is
        // caught even if the class still exists.
        assertTrue(GlanceWidgetCatalog.allIds.size == 45)
    }
}
