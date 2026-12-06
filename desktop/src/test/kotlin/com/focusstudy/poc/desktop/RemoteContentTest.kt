package com.focusstudy.poc.desktop

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RemoteContentTest {
    @After fun reset() { RemoteContent.apply(RemoteContentData()) }

    private fun doc(body: String) = """{"schema":1,"version":2,$body}"""

    @Test fun theFileInTheRepoIsValid() {
        val file = listOf("../remote/content.json", "remote/content.json").map(::File).first { it.isFile }
        assertNotNull(RemoteContent.parse(file.readText()))
    }

    @Test fun badSchemaIsRejected() {
        assertNull(RemoteContent.parse("""{"schema":2}"""))
        assertNull(RemoteContent.parse("nope"))
    }

    @Test fun quranEntriesNeedAllowedHostsAndKillWorks() {
        val d = RemoteContent.parse(doc(""""switches":{"tour":false,"x":false},"quran":{"reciters":[
            {"id":"new_one","nameAr":"قارئ جديد","base":"https://cdn.mp3quran.net/audio/x/r1/"},
            {"id":"bad","nameAr":"س","base":"https://evil.example.com/a/"}],
            "stations":[],"killed":["r_mix"]}"""))!!
        assertEquals(setOf("tour"), d.switchesOff)
        assertEquals(listOf("new_one"), d.reciters.map { it.id })
        RemoteContent.apply(d)
        assertNotNull(QuranAudioCatalog.reciter("new_one"))
        assertNull(QuranAudioCatalog.station("r_mix"))
    }

    @Test fun switchedOffSectionHidesAll() {
        RemoteContent.apply(RemoteContent.parse(doc(""""switches":{"quranAudio":false}"""))!!)
        assertTrue(QuranAudioCatalog.activeReciters().isEmpty())
    }
}
