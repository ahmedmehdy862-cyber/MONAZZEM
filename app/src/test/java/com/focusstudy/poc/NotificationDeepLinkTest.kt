package com.focusstudy.poc

import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * v36 notifications fix — unit-level proof (Robolectric, no emulator needed).
 *
 * 1. The new bundled tone is a real WAV, ~2.6s, longer than the old 1.02s chime.
 * 2. The dhikr + daily channels default to the new tone; every other channel
 *    keeps its old default (prayer channels untouched, adhan voice untouched).
 * 3. The admin-dashboard choice still wins when published: "chime" gives the
 *    old chime, "silent" gives no sound, "default" gives the new tone.
 * 4. The new deep-link extras exist, are distinct, and the navigation counters
 *    they drive actually move.
 *
 * The end-to-end proof (post a real notification, tap it in the shade, land on
 * the screen, back to Home) lives in NotificationDeepLinkQaTest (androidTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationDeepLinkTest {

    private fun appContext(): Context = RuntimeEnvironment.getApplication()

    /** Minimal RIFF/WAVE duration reader — no media framework needed. */
    private fun wavDurationMillis(context: Context, resId: Int): Long {
        val bytes = context.resources.openRawResource(resId).readBytes()
        assertTrue("not a RIFF/WAVE file", bytes.size > 44 &&
            bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "RIFF" &&
            bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII) == "WAVE")
        fun u16(at: Int): Int = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
        fun u32(at: Int): Long = (u16(at).toLong() or (u16(at + 2).toLong() shl 16))
        val sampleRate = u32(24)
        val channels = u16(22).toLong()
        val bits = u16(34).toLong()
        // The "data" chunk follows the fmt chunk; scan for it instead of assuming offset 36.
        var at = 12
        var dataBytes = -1L
        while (at + 8 <= bytes.size) {
            val id = bytes.copyOfRange(at, at + 4).toString(Charsets.US_ASCII)
            val size = u32(at + 4)
            if (id == "data") { dataBytes = size; break }
            at += 8 + size.toInt()
        }
        assertTrue("no data chunk in wav", dataBytes > 0)
        val bytesPerSecond = sampleRate * channels * bits / 8
        return dataBytes * 1000 / bytesPerSecond
    }

    @Test
    fun gentleToneIsLongerThanChime() {
        val ctx = appContext()
        val gentle = wavDurationMillis(ctx, R.raw.notification_gentle)
        val chime = wavDurationMillis(ctx, R.raw.notification_chime)
        assertTrue("gentle tone should be 2-3s, was ${gentle}ms", gentle in 2000..3000)
        assertTrue("chime should stay ~1s, was ${chime}ms", chime in 800..1300)
        assertTrue("gentle tone ($gentle ms) must exceed the chime ($chime ms)", gentle > chime)
    }

    @Test
    fun dhikrAndDailyDefaultToGentleToneOthersUnchanged() {
        assertEquals(R.raw.notification_gentle, AppNotifications.DHIKR.soundRes)
        assertEquals(R.raw.notification_gentle, AppNotifications.DAILY.soundRes)
        assertEquals(R.raw.notification_chime, AppNotifications.TASK.soundRes)
        assertEquals(R.raw.notification_chime, AppNotifications.EXAM.soundRes)
        assertEquals(R.raw.notification_chime, AppNotifications.TEAM.soundRes)
        assertEquals(R.raw.notification_chime, AppNotifications.UPDATE.soundRes)
        assertEquals(R.raw.notification_chime, AppNotifications.PRAYER_BEFORE.soundRes)
        assertEquals(R.raw.adhan_local, AppNotifications.PRAYER_AT.soundRes)
    }

    private fun channelSound(context: Context, channel: AlertChannel): Uri? {
        // A re-created channel keeps its first sound, and re-creating a
        // deleted one restores the old channel with its old settings (both
        // the Robolectric shadow and real Android behave this way) — so the
        // only way to observe a freshly created channel is to reset the
        // shadow's channel state first. This tests that the cached admin
        // choice determines the sound at creation time.
        org.robolectric.shadows.ShadowNotificationManager.reset()
        AppNotifications.ensure(context, channel)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return manager.getNotificationChannel(channel.id)?.sound
    }

    @Test
    fun adminChoiceStillWinsOverNewDefault() {
        val ctx = appContext()
        // No admin choice published: the channel carries the new gentle tone.
        assertEquals(
            AppNotifications.soundUri(ctx, R.raw.notification_gentle),
            channelSound(ctx, AppNotifications.DHIKR)
        )
        // Admin publishes "chime" for dhikr: the old short chime comes back.
        NotificationSounds.cache(ctx, """{"sounds":{"dhikr":"chime"}}""")
        assertEquals("chime", NotificationSounds.choice(ctx, NotificationSounds.DHIKR))
        assertEquals(
            AppNotifications.soundUri(ctx, R.raw.notification_chime),
            channelSound(ctx, AppNotifications.DHIKR)
        )
        // Admin publishes "silent": no sound at all.
        NotificationSounds.cache(ctx, """{"sounds":{"dhikr":"silent"}}""")
        assertEquals("silent", NotificationSounds.choice(ctx, NotificationSounds.DHIKR))
        assertNull(channelSound(ctx, AppNotifications.DHIKR))
        // Admin publishes "default" again: the gentle tone returns.
        NotificationSounds.cache(ctx, """{"sounds":{"dhikr":"default"}}""")
        assertEquals("default", NotificationSounds.choice(ctx, NotificationSounds.DHIKR))
        assertEquals(
            AppNotifications.soundUri(ctx, R.raw.notification_gentle),
            channelSound(ctx, AppNotifications.DHIKR)
        )
        // A choice for one key must not leak into another key.
        assertEquals(
            AppNotifications.soundUri(ctx, R.raw.notification_gentle),
            channelSound(ctx, AppNotifications.DAILY)
        )
    }

    @Test
    fun adminChoiceContractKeysAndValuesUnchanged() {
        assertEquals(
            listOf("prayer", "task", "exam", "team", "update", "daily", "dhikr"),
            NotificationSounds.keys
        )
        val parsed = NotificationSounds.parse("""{"sounds":{"prayer":"adhan","task":"system","dhikr":"silent","daily":"chime"}}""")
        assertEquals("adhan", parsed["prayer"])
        assertEquals("system", parsed["task"])
        assertEquals("silent", parsed["dhikr"])
        assertEquals("chime", parsed["daily"])
        // An unknown value is never stored (the key is dropped, not kept as "gentle");
        // a key the dashboard does not send resolves to "default" via choice().
        val unknown = NotificationSounds.parse("""{"sounds":{"dhikr":"gentle"}}""")
        assertNull(unknown["dhikr"])
        assertEquals("default", unknown["task"])
        assertEquals("default", NotificationSounds.choice(appContext(), NotificationSounds.DHIKR))
        assertNotNull(NotificationSounds.DEFAULT)
    }

    @Test
    fun jsonObjectParsesUnderRobolectric() {
        val parsed = try {
            org.json.JSONObject("{\"sounds\":{\"dhikr\":\"chime\"}}")
                .optJSONObject("sounds")?.optString("dhikr")
        } catch (e: Throwable) {
            "THREW " + e.javaClass.name + ": " + e.message
        }
        assertEquals("chime", parsed)
    }

    @Test
    fun parseStepsDiagnostic() {
        // Replicates NotificationSounds.parse step by step: the contract test
        // sees parse() return an empty map while JSONObject alone parses fine,
        // so this names the exact step that diverges under Robolectric.
        val raw = """{"sounds":{"prayer":"adhan","task":"system","dhikr":"silent","daily":"chime"}}"""
        val root = org.json.JSONObject(raw)
        assertTrue("root has no sounds object", root.has("sounds"))
        val source = root.optJSONObject("sounds") ?: root
        assertEquals("adhan", source.optString("prayer", "default"))
        val value = source.optString("prayer", "default").trim().lowercase()
        assertEquals("adhan", value)
        assertTrue("adhan not in allowed", value in setOf("default", "chime", "adhan", "system", "silent"))
        val built = buildMap<String, String> {
            NotificationSounds.keys.forEach { key ->
                val v = source.optString(key, "default").trim().lowercase()
                if (v in setOf("default", "chime", "adhan", "system", "silent")) put(key, v)
            }
        }
        assertEquals("adhan", built["prayer"])
        assertEquals("adhan", NotificationSounds.parse(raw)["prayer"])
    }

    @Test
    fun deepLinkExtrasAreDistinct() {
        val extras = setOf(
            EXTRA_OPEN_ADHKAR,
            TeamNotifier.EXTRA_OPEN_MESSAGES,
            ReminderEngine.EXTRA_OPEN_EXAMS,
            EXTRA_OPEN_PRAYER_TIMES
        )
        assertEquals(4, extras.size)
        extras.forEach { assertTrue(it.startsWith("com.focusstudy.poc.OPEN_")) }
    }

    @Test
    fun navigationRequestsMoveTheirCounters() {
        val beforeAdhkar = NotificationNavigation.openAdhkarRequest
        NotificationNavigation.requestAdhkar()
        assertEquals(beforeAdhkar + 1, NotificationNavigation.openAdhkarRequest)
        val beforeMessages = NotificationNavigation.openMessagesRequest
        NotificationNavigation.requestMessages()
        assertEquals(beforeMessages + 1, NotificationNavigation.openMessagesRequest)
        val beforeSubjects = NotificationNavigation.openSubjectsRequest
        NotificationNavigation.requestSubjects()
        assertEquals(beforeSubjects + 1, NotificationNavigation.openSubjectsRequest)
        val beforePrayer = NotificationNavigation.openPrayerTimesRequest
        NotificationNavigation.requestPrayerTimes()
        assertEquals(beforePrayer + 1, NotificationNavigation.openPrayerTimesRequest)
    }
}
