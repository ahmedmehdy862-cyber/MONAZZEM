package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Layout JSON codec tests — the cross-platform exchange shape (contract §Layout JSON). */
class PersonalizationJsonTest {

    private fun sampleLayout() = DashboardLayout(
        id = "main",
        name = "الرئيسية \"المخصصة\"",
        instances = listOf(
            WidgetInstance("i1", "today-tasks", 0, WidgetSize.MEDIUM, true, mapOf("filter" to "today", "maxItems" to "5")),
            WidgetInstance("i2", "tasbeeh", 1, WidgetSize.SMALL, false, mapOf("dhikr" to "subhanallah")),
            WidgetInstance("i3", "prayer-times", 2, WidgetSize.LARGE)
        ),
        updatedAt = 1735689600000L
    )

    @Test
    fun encodeDecodeRoundTrip() {
        val layout = sampleLayout()
        val json = PersonalizationJson.encodeLayout(layout)
        val decoded = PersonalizationJson.decodeLayout(json)
        assertNotNull(decoded)
        assertEquals(layout.id, decoded!!.id)
        assertEquals(layout.name, decoded.name)
        assertEquals(layout.updatedAt, decoded.updatedAt)
        assertEquals(3, decoded.instances.size)
        assertEquals("today-tasks", decoded.instances[0].widgetId)
        assertEquals(WidgetSize.MEDIUM, decoded.instances[0].size)
        assertEquals("today", decoded.instances[0].settings["filter"])
        assertEquals("5", decoded.instances[0].settings["maxItems"])
        assertEquals(false, decoded.instances[1].visible)
        assertEquals("subhanallah", decoded.instances[1].settings["dhikr"])
        assertTrue(decoded.instances[2].settings.isEmpty())
    }

    @Test
    fun malformedJsonDecodesToNull() {
        assertNull(PersonalizationJson.decodeLayout(""))
        assertNull(PersonalizationJson.decodeLayout("{not json"))
        assertNull(PersonalizationJson.decodeLayout("{\"version\":1}"))
        assertNull(PersonalizationJson.decodeLayout("[]"))
        assertNull(PersonalizationJson.decodeLayout("{\"version\":1,\"dashboardId\":\"\",\"name\":\"x\",\"instances\":[]}"))
    }

    @Test
    fun unsupportedVersionDecodesToNull() {
        assertNull(
            PersonalizationJson.decodeLayout(
                "{\"version\":99,\"dashboardId\":\"main\",\"name\":\"x\",\"instances\":[]}"
            )
        )
    }

    @Test
    fun unknownWidgetIsDroppedAndPositionsReindexed() {
        val decoded = PersonalizationJson.decodeLayout(
            "{\"version\":1,\"dashboardId\":\"main\",\"name\":\"x\",\"updatedAt\":0,\"instances\":[" +
                "{\"id\":\"a\",\"widgetId\":\"today-tasks\",\"position\":5,\"size\":\"medium\",\"visible\":true,\"settings\":{}}," +
                "{\"id\":\"b\",\"widgetId\":\"from-the-future\",\"position\":9,\"size\":\"large\",\"visible\":true,\"settings\":{}}," +
                "{\"id\":\"c\",\"widgetId\":\"tasbeeh\",\"position\":2,\"size\":\"huge\",\"visible\":true,\"settings\":{}}" +
                "]}"
        )
        assertNotNull(decoded)
        assertEquals(2, decoded!!.instances.size)
        assertEquals("today-tasks", decoded.instances[0].widgetId)
        assertEquals(0, decoded.instances[0].position)
        assertEquals("tasbeeh", decoded.instances[1].widgetId)
        assertEquals(1, decoded.instances[1].position)
        // Unknown size falls back to MEDIUM, it is not fatal.
        assertEquals(WidgetSize.MEDIUM, decoded.instances[1].size)
    }

    @Test
    fun settingsCodecRoundTripAndMalformedIsEmpty() {
        val settings = mapOf("filter" to "today", "note" to "سطر\nجديد \"مقتبس\"")
        val json = PersonalizationJson.encodeSettings(settings)
        assertEquals(settings, PersonalizationJson.decodeSettings(json))
        assertTrue(PersonalizationJson.decodeSettings("{bad").isEmpty())
        assertTrue(PersonalizationJson.decodeSettings(null).isEmpty())
        assertTrue(PersonalizationJson.decodeSettings("").isEmpty())
    }
}
