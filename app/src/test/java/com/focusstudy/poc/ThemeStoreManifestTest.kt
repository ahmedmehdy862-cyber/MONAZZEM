package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemeStoreManifestTest {

    private fun packJson(id: String, accent: String = "#57C8A8") = """
        {
          "id": "$id",
          "nameAr": "بحر",
          "version": 1,
          "notesAr": "ملاحظة",
          "dark": true,
          "colors": {
            "ink": "#062028", "navy": "#0A2E3A", "surface": "#0E3A48", "surfaceHigh": "#144858",
            "outline": "#2A6478", "textPrimary": "#F2FBFA", "textSecondary": "#C8E4E2",
            "textMuted": "#9ABEBC", "accent": "$accent"
          },
          "cornerScale": 1.0,
          "cutCorners": false,
          "scene": "none"
        }
    """.trimIndent()

    private fun indexJson(vararg packs: String) =
        """{"store": "monazzem-theme-store", "version": 1, "packs": [${packs.joinToString(",")}]}"""

    @Test
    fun parsesColorsWithAndWithoutAlpha() {
        assertEquals(0xFF57C8A8, ThemeStoreManifest.parseColor("#57C8A8"))
        assertEquals(0x8057C8A8, ThemeStoreManifest.parseColor("#8057C8A8"))
    }

    @Test
    fun parsesIndexAndPackFields() {
        val entries = ThemeStoreManifest.parseIndex(indexJson(packJson("bahr")))
        assertEquals(1, entries.size)
        val pack = entries[0].pack
        assertEquals("bahr", pack.id)
        assertEquals("بحر", pack.nameAr)
        assertEquals(0xFF062028, pack.ink)
        assertEquals(0xFFF2FBFA, pack.textPrimary)
        assertTrue(pack.dark)
    }

    @Test
    fun rejectsWrongStoreId() {
        val bad = indexJson(packJson("bahr")).replace("monazzem-theme-store", "other-store")
        val thrown = runCatching { ThemeStoreManifest.parseIndex(bad) }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test
    fun rejectsBuiltInIdsAndBadIds() {
        listOf("dawn", "default", "X", "a", "has space").forEach { id ->
            val thrown = runCatching { ThemeStoreManifest.parseIndex(indexJson(packJson(id))) }.exceptionOrNull()
            assertTrue("expected rejection for $id", thrown is IllegalArgumentException)
        }
    }

    @Test
    fun rejectsDuplicateIds() {
        val thrown = runCatching {
            ThemeStoreManifest.parseIndex(indexJson(packJson("bahr"), packJson("bahr")))
        }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test
    fun contrastGateCatchesLowContrastAccent() {
        val weak = packJson("bahr2", accent = "#0E3A48") // نفس لون السطح تقريبًا
        val entry = ThemeStoreManifest.parseIndex(indexJson(weak))[0]
        assertTrue(ThemeStoreManifest.gateProblems(entry).isNotEmpty())
        val good = ThemeStoreManifest.parseIndex(indexJson(packJson("bahr")))[0]
        assertTrue(ThemeStoreManifest.gateProblems(good).isEmpty())
    }

    @Test
    fun packJsonRoundTrips() {
        val entry = ThemeStoreManifest.parseIndex(indexJson(packJson("bahr")))[0]
        val text = ThemeStoreManifest.packToJson(entry)
        val back = ThemeStoreManifest.parsePack(org.json.JSONObject(text))
        assertEquals(entry.pack, back)
    }

    @Test
    fun everyPackInTheLiveFeedPassesTheContrastGate() {
        val feed = listOf("store/index.json", "../store/index.json").map { java.io.File(it) }.firstOrNull { it.exists() }
        assertTrue("store/index.json should exist in the repo", feed != null)
        val entries = ThemeStoreManifest.parseIndex(feed!!.readText(Charsets.UTF_8))
        assertTrue(entries.isNotEmpty())
        entries.forEach { entry ->
            assertTrue("${entry.pack.id}: ${ThemeStoreManifest.gateProblems(entry)}",
                ThemeStoreManifest.gateProblems(entry).isEmpty())
        }
    }
}
