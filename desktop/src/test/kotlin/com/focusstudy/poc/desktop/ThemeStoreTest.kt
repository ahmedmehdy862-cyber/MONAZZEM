package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeStoreTest {
    @Test
    fun liveFeedParsesAndPassesTheContrastGate() {
        val f = listOf("store/index.json", "../store/index.json").map { java.io.File(it) }.firstOrNull { it.exists() }
        assertTrue("store/index.json missing", f != null)
        val entries = ThemeStoreManifest.parseIndex(f!!.readText(Charsets.UTF_8))
        assertTrue(entries.isNotEmpty())
        entries.forEach { assertTrue("${it.pack.id}: ${ThemeStoreManifest.gateProblems(it)}", ThemeStoreManifest.gateProblems(it).isEmpty()) }
    }

    @Test
    fun jsonMiniHandlesEscapesAndNesting() {
        val v = JsonMini.obj(JsonMini.parse("""{"a":[1,2.5,true,null],"b":{"c":"x\"y\u0041"}}"""))
        assertEquals(listOf<Any?>(1.0, 2.5, true, null), JsonMini.arr(v["a"]))
        assertEquals("x\"yA", JsonMini.str(JsonMini.obj(v["b"])["c"]))
    }

    @Test
    fun packRoundTrips() {
        val e = ThemeStoreManifest.parseIndex(java.io.File(listOf("store/index.json", "../store/index.json").first { java.io.File(it).exists() }).readText())[0]
        val back = ThemeStoreManifest.parsePack(JsonMini.obj(JsonMini.parse(ThemeStoreManifest.packToJson(e))))
        assertEquals(e.pack, back)
    }
}
