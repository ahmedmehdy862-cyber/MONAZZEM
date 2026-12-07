package com.focusstudy.poc

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The opt-in prayer log sync: off by default, one record per day, no deletions when switched off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrayerLogSyncTest {

    private lateinit var context: Context
    private lateinit var db: StudyDb

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        runCatching { StudyDb.get(context).close() }
        context.deleteDatabase("focus_study.db")
        PrayerLogSync.setEnabled(context, false)
        db = StudyDb.get(context)
    }

    @After fun tearDown() {
        runCatching { db.close() }
    }

    private val day = SyncPrayerDay("2026-12-07", mapOf("fajr" to ("on_time" to true), "asr" to ("late" to false)))

    private fun build(prayer: List<SyncPrayerDay>?, tracked: Map<String, SyncStamp>, now: Long) =
        SyncPayload.build(emptyList(), emptyList(), emptyList(), tracked, now, LifeSyncSnapshot(prayerLog = prayer))

    @Test fun codecRoundTrips() {
        val text = SyncPayload.encodePrayerLog(day.entries)
        assertEquals("asr:late:0,fajr:on_time:1", text)
        assertEquals(day.entries.toSortedMap(), SyncPayload.decodePrayerLog(text).toSortedMap())
        assertTrue(SyncPayload.decodePrayerLog("junk,a:b").isEmpty())
    }

    @Test fun offByDefaultAndNothingIsBuilt() {
        assertFalse(PrayerLogSync.isEnabled(context))
        assertEquals(null, db.prayerDaysIfOptedIn())
        db.setPrayerStatus(LocalDate.parse("2026-12-07"), PrayerSlot.FAJR, PrayerStatus.ON_TIME, true)
        assertEquals(null, db.prayerDaysIfOptedIn())
        assertTrue(build(null, emptyMap(), 1_000L).data.getValue("prayerLog").isEmpty())
    }

    @Test fun enabledBuildsOneRecordPerDayWithTheWireFields() {
        db.setPrayerStatus(LocalDate.parse("2026-12-07"), PrayerSlot.FAJR, PrayerStatus.ON_TIME, true)
        db.setPrayerStatus(LocalDate.parse("2026-12-07"), PrayerSlot.ASR, PrayerStatus.LATE, false)
        PrayerLogSync.setEnabled(context, true)
        assertTrue("switch should be on", PrayerLogSync.isEnabled(context))
        assertTrue("db sees switch", PrayerLogSync.isEnabled(db.javaClass.getDeclaredField("appContext").also { it.isAccessible = true }.get(db) as Context))
        val days = db.prayerDaysIfOptedIn()!!
        assertEquals(1, days.size)
        val rec = build(days, emptyMap(), 1_000L).data.getValue("prayerLog").single()
        assertEquals(setOf("id", "day", "log", "updatedAt"), rec.keys)
        assertEquals("asr:late:0,fajr:on_time:1", rec["log"])
        assertEquals("2026-12-07", rec["id"])
    }

    @Test fun switchingOffNeverSendsDeletions() {
        val on = build(listOf(day), emptyMap(), 1_000L)
        val off = build(null, on.stamps, 5_000L)
        assertTrue(off.data.getValue("prayerLog").isEmpty())
        assertTrue(off.stamps.containsKey("prayerLog:2026-12-07"))
        assertFalse(off.stamps.getValue("prayerLog:2026-12-07").deleted)
        // Switched on again with the same content: same stamp, still no tombstone.
        val again = build(listOf(day), off.stamps, 9_000L)
        assertEquals(1_000L, again.data.getValue("prayerLog").single()["updatedAt"])
    }

    @Test fun clearingTheLastSlotSendsADeletionWhenOn() {
        val on = build(listOf(day), emptyMap(), 1_000L)
        val next = build(emptyList(), on.stamps, 5_000L)
        val t = next.data.getValue("prayerLog").single()
        assertEquals(true, t["deleted"])
    }

    @Test fun pullIsIgnoredWhileOffAndAppliedWhenOn() {
        val rec = linkedMapOf<String, Any>("id" to "2026-12-07", "day" to "2026-12-07", "log" to "dhuhr:missed:0,isha:on_time:1", "updatedAt" to 200L)
        val incoming = mapOf("prayerLog" to listOf<Map<String, Any>>(rec))
        val off = SyncApply.plan(emptyMap(), emptyMap(), incoming, prayerLogEnabled = false)
        assertTrue(off.upserts.isEmpty())
        val on = SyncApply.plan(emptyMap(), emptyMap(), incoming, prayerLogEnabled = true)
        db.applySyncPlan(on)
        val h = db.prayerHistory(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31"))
        val d = h.getValue(LocalDate.parse("2026-12-07"))
        assertEquals(PrayerStatus.MISSED, d.getValue(PrayerSlot.DHUHR).status)
        assertEquals(PrayerEntry(PrayerStatus.ON_TIME, true), d.getValue(PrayerSlot.ISHA))
        // A tombstone for that day removes it.
        val gone = SyncApply.plan(emptyMap(), on.stamps, mapOf("prayerLog" to listOf<Map<String, Any>>(
            linkedMapOf("id" to "2026-12-07", "deleted" to true, "updatedAt" to 300L))), prayerLogEnabled = true)
        db.applySyncPlan(gone)
        assertTrue(db.prayerHistory(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-31")).isEmpty())
    }
}
