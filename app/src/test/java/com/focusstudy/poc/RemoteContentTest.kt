package com.focusstudy.poc

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** المحتوى البعيد يُقبل بتحقق صارم، وأي عنصر سيئ يسقط وحده. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemoteContentTest {

    @After fun reset() { RemoteContent.apply(RemoteContentData()) }

    private fun doc(body: String) = """{"schema":1,"version":2,$body}"""

    @Test fun theFileInTheRepoIsValid() {
        val file = listOf("../remote/content.json", "remote/content.json").map(::File).first { it.isFile }
        val data = RemoteContent.parse(file.readText())
        assertNotNull(data)
        assertTrue(data!!.switchesOff.isEmpty())
    }

    @Test fun wrongSchemaOrBrokenJsonIsRejected() {
        assertNull(RemoteContent.parse("""{"schema":2}"""))
        assertNull(RemoteContent.parse("not json"))
        assertNull(RemoteContent.parse(" ".repeat(RemoteContent.MAX_BYTES + 1)))
    }

    @Test fun switchesAcceptOnlyKnownKeys() {
        val d = RemoteContent.parse(doc(""""switches":{"quranAudio":false,"evil":false,"tour":true}"""))!!
        assertEquals(setOf("quranAudio"), d.switchesOff)
    }

    @Test fun quranEntriesNeedAllowedHttpsHosts() {
        val d = RemoteContent.parse(doc(""""quran":{"reciters":[
            {"id":"new_one","nameAr":"قارئ جديد","base":"https://cdn.mp3quran.net/audio/x/r1/"},
            {"id":"bad_host","nameAr":"س","base":"https://evil.example.com/a/"},
            {"id":"http_one","nameAr":"س","base":"http://cdn.mp3quran.net/a/"}],
          "stations":[{"id":"st_ok","nameAr":"إذاعة","url":"https://backup.qurango.net/radio/x"},
            {"id":"st_bad","nameAr":"إذاعة","url":"https://example.org/s"}],
          "killed":["r_mix","BAD ID"]}"""))!!
        assertEquals(listOf("new_one"), d.reciters.map { it.id })
        assertEquals(listOf("st_ok"), d.stations.map { it.id })
        assertEquals(setOf("r_mix"), d.killed)
        RemoteContent.apply(d)
        assertNotNull(QuranAudioCatalog.reciter("new_one"))
        assertNull(QuranAudioCatalog.station("r_mix"))
        assertTrue(QuranAudioCatalog.surahUrl("new_one", 1)!!.endsWith("001.mp3"))
    }

    @Test fun aSwitchedOffSectionHidesEverything() {
        RemoteContent.apply(RemoteContent.parse(doc(""""switches":{"quranAudio":false}"""))!!)
        assertTrue(QuranAudioCatalog.activeReciters().isEmpty())
        assertTrue(QuranAudioCatalog.activeStations().isEmpty())
        RemoteContent.apply(RemoteContentData())
        assertFalse(QuranAudioCatalog.activeReciters().isEmpty())
    }

    @Test fun remoteEntryWithBuiltInIdReplacesIt() {
        RemoteContent.apply(RemoteContent.parse(doc(""""quran":{"reciters":[
            {"id":"alafasy","nameAr":"مشاري العفاسي","base":"https://cdn.mp3quran.net/audio/moved/r1/"}]}"""))!!)
        assertEquals(QuranAudioCatalog.builtInReciters.size, QuranAudioCatalog.reciters.size)
        assertTrue(QuranAudioCatalog.surahUrl("alafasy", 2)!!.contains("/moved/"))
    }

    @Test fun phrasesNeedKnownPlaceholdersAndNoBannedWords() {
        assertTrue(RemoteContent.phraseOk("صباح الخير {name}، أمامنا {count} محطات."))
        assertFalse(RemoteContent.phraseOk("أهلًا {secret}"))
        assertFalse(RemoteContent.phraseOk("يا فاشل"))
        assertFalse(RemoteContent.phraseOk("x".repeat(161)))
        val d = RemoteContent.parse(doc(""""phrases":{"morning":["صباح النور {name}","يا فاشل"],"hard_day":["لن تظهر"]}"""))!!
        assertEquals(listOf("صباح النور {name}"), d.phrases[VoiceScene.MORNING])
        assertNull(d.phrases[VoiceScene.HARD_DAY])
    }

    @Test fun whatsNewNeedsIdDateTitleBody() {
        val d = RemoteContent.parse(doc(""""whatsNew":[
            {"id":"n_one","date":"2026-12-06","title":"تمارين جديدة","body":"أضفنا خطة تمارين أسبوعية."},
            {"id":"n_two","date":"6/12","title":"x","body":"y"},
            {"id":"n_three","date":"2026-12-06","title":"<b>x</b>","body":"y"}]"""))!!
        assertEquals(listOf("n_one"), d.whatsNew.map { it.id })
    }

    @Test fun workoutPlanNeedsGuidesAndThreeDays() {
        val plan = builtInWorkoutPlan(WorkoutPlace.HOME, FitnessGender.MALE)
        fun dayJson(i: Int) = plan.days[i].let { d ->
            val ex = d.exercises.take(2).joinToString(",") {
                """{"id":"${it.id}","name":"${it.name}","sets":${it.sets},"reps":"${it.reps}","restSec":${it.restSec}}"""
            }
            """{"dayLabel":"${d.dayLabel}","focus":"${d.focus}","exercises":[$ex]}"""
        }
        val good = """"workouts":{"plans":[{"place":"home","gender":"MALE","days":[${dayJson(0)},${dayJson(1)},${dayJson(2)}]}]}"""
        val d = RemoteContent.parse(doc(good))!!
        assertEquals(1, d.workouts.size)
        RemoteContent.apply(d)
        assertEquals(2, workoutPlan(WorkoutPlace.HOME, FitnessGender.MALE).days[0].exercises.size)
        assertEquals(72, allExercises().size)
        val noGuide = good.replace(plan.days[0].exercises[0].id, "not_an_exercise")
        assertTrue(RemoteContent.parse(doc(noGuide))!!.workouts.isEmpty())
        val twoDays = """"workouts":{"plans":[{"place":"home","gender":"MALE","days":[${dayJson(0)},${dayJson(1)}]}]}"""
        assertTrue(RemoteContent.parse(doc(twoDays))!!.workouts.isEmpty())
    }
}
