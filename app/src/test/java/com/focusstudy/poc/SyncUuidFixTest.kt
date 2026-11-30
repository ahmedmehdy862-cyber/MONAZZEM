package com.focusstudy.poc

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * v36 sync fix (contract §1–§3): UUID record ids, the v19-sync migration, the
 * pull rewrite, and the two-device collision regression.
 *
 * Runs under Robolectric (no device needed) with the runtime pinned to SDK 35.
 * The live half — enable→push and register→push against the real /api/sync
 * with fresh test accounts — is SyncFixLiveProbeTest (androidTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncUuidFixTest {

    private lateinit var context: Context
    private lateinit var db: StudyDb

    private val uuidRegex =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        runCatching { StudyDb.resetForTest() }
        context.deleteDatabase("focus_study.db")
        db = StudyDb.get(context)
    }

    @After
    fun tearDown() {
        runCatching { StudyDb.resetForTest() }
    }

    private fun wipeDbForFreshDevice() {
        runCatching { StudyDb.resetForTest() }
        context.deleteDatabase("focus_study.db")
        db = StudyDb.get(context)
    }

    private fun taskRow(uuid: String) = StudyTask(
        id = 1L, title = "مهمة", plannedMinutes = 30, doneMinutes = 0,
        isDone = false, blockedPackages = emptySet(), createdAt = 100L,
        syncUuid = uuid
    )

    @Test
    fun newRowsGetUniqueUuids() {
        val first = db.insertTask("أولى", 30, emptySet())
        val second = db.insertTask("ثانية", 30, emptySet())
        val tasks = db.tasks()
        assertEquals(2, tasks.size)
        val uuids = tasks.map { it.syncUuid }
        assertTrue(uuids.all { it != null && uuidRegex.matches(it!!) })
        assertNotEquals(uuids[0], uuids[1])
        assertEquals(first, tasks.first { it.title == "أولى" }.id)

        val subjectId = db.insertSubject("فيزياء", "", 60)
        assertTrue(uuidRegex.matches(db.subjects().first { it.id == subjectId }.syncUuid!!))

        val habitId = db.addHabit("قراءة")
        assertTrue(uuidRegex.matches(db.allHabits().first { it.id == habitId }.syncUuid!!))

        db.addTransaction(MoneyKind.EXPENSE, 50.0, "طعام", "", "2026-11-30")
        assertTrue(uuidRegex.matches(db.allTransactions().single().syncUuid!!))

        db.addCalorieEntry("أرز", 200, "2026-11-30")
        assertTrue(uuidRegex.matches(db.allCalorieLogs().single().syncUuid!!))

        // Custom task types get a UUID-based id, never a millisecond timestamp.
        val typeId = db.addTaskType("مراجعة سريعة")
        assertTrue(typeId.startsWith("c_"))
        assertEquals(34, typeId.length)
        assertNotEquals("c_" + System.currentTimeMillis().toString(36), typeId)
    }

    @Test
    fun migrationBackfillsUuidsAndMapAndIsStable() {
        db.insertTask("قديمة", 30, emptySet())
        db.insertSubject("قديم", "", 30)
        // Simulate a pre-migration database: strip the UUIDs and the map.
        val writable = db.writableDatabase
        for (table in listOf("tasks", "subjects", "habits", "transactions", "calorie_logs")) {
            writable.execSQL("UPDATE $table SET sync_uuid = NULL")
        }
        writable.execSQL("DELETE FROM sync_id_map")
        assertNull(db.tasks().single().syncUuid)

        db.migrateToV19SyncUuids(writable)
        val afterFirst = db.tasks().single()
        assertNotNull(afterFirst.syncUuid)
        assertTrue(uuidRegex.matches(afterFirst.syncUuid!!))
        val map = db.syncIdRewriteMap()
        assertEquals(afterFirst.syncUuid, map["tasks:1"])
        assertEquals(db.subjects().single().syncUuid, map["subjects:1"])

        // Second run is a no-op: the same UUIDs survive (stable identity).
        db.migrateToV19SyncUuids(writable)
        assertEquals(afterFirst.syncUuid, db.tasks().single().syncUuid)
        assertEquals(map, db.syncIdRewriteMap())
    }

    @Test
    fun migrationMapsHabitLogsToDerivedUuids() {
        val habitId = db.addHabit("قراءة")
        db.setHabitDone(habitId, "2026-11-30", true)
        val writable = db.writableDatabase
        writable.execSQL("UPDATE habits SET sync_uuid = NULL")
        writable.execSQL("DELETE FROM sync_id_map")
        db.migrateToV19SyncUuids(writable)
        val habitUuid = db.allHabits().single().syncUuid!!
        assertEquals("$habitUuid:2026-11-30", db.syncIdRewriteMap()["habitLogs:$habitId:2026-11-30"])
    }

    @Test
    fun payloadUsesUuidsSoTwoDevicesWithSameRowNumbersNeverCollide() {
        // Two devices, same local row numbers, different tasks — the exact
        // live collision (run 46361449481: both were row 1, one overwrote the other).
        val uuidA = "11111111-1111-4111-8111-111111111111"
        val uuidB = "22222222-2222-4222-8222-222222222222"
        val builtA = SyncPayload.build(listOf(taskRow(uuidA)), emptyList(), emptyList(), emptyMap(), 1_000L)
        val builtB = SyncPayload.build(listOf(taskRow(uuidB).copy(title = "مهمة أخرى")), emptyList(), emptyList(), emptyMap(), 1_000L)
        val idA = builtA.data.getValue("tasks").single()["id"]
        val idB = builtB.data.getValue("tasks").single()["id"]
        assertEquals(uuidA, idA)
        assertEquals(uuidB, idB)
        assertNotEquals(idA, idB)
        // Stamps are keyed by UUID too: the two devices track different records.
        assertTrue(builtA.stamps.containsKey("tasks:$uuidA"))
        assertTrue(builtB.stamps.containsKey("tasks:$uuidB"))
    }

    @Test
    fun payloadSendsSubjectAndHabitReferencesAsUuids() {
        val subjectUuid = "33333333-3333-4333-8333-333333333333"
        val habitUuid = "44444444-4444-4444-8444-444444444444"
        val task = taskRow("55555555-5555-4555-8555-555555555555").copy(subjectId = 7L)
        val subject = StudySubject(
            id = 7L, semesterId = null, name = "فيزياء", color = 0, icon = "book",
            instructor = "", goalMinutes = 60, createdAt = 100L, nextExamAt = null,
            syncUuid = subjectUuid
        )
        val built = SyncPayload.build(
            tasks = listOf(task), subjects = listOf(subject), types = emptyList(),
            tracked = emptyMap(), now = 1_000L,
            life = LifeSyncSnapshot(
                habits = listOf(Habit(id = 9L, name = "قراءة", syncUuid = habitUuid)),
                habitLogs = listOf(HabitLogRow(habitId = 9L, day = "2026-11-30"))
            ),
            subjectUuidById = mapOf(7L to subjectUuid),
            habitUuidById = mapOf(9L to habitUuid)
        )
        assertEquals(subjectUuid, built.data.getValue("tasks").single()["subjectId"])
        assertEquals(subjectUuid, built.data.getValue("subjects").single()["id"])
        val log = built.data.getValue("habitLogs").single()
        assertEquals("$habitUuid:2026-11-30", log["id"])
        assertEquals(habitUuid, log["habitId"])
    }

    @Test
    fun rewriteIncomingMapsOldIdsAndDropsUnmappedNumericIds() {
        val uuid = "66666666-6666-4666-8666-666666666666"
        val incoming = mapOf(
            "tasks" to listOf(
                mapOf<String, Any>("id" to "1", "title" to "قديمة", "updatedAt" to 1_000L),
                mapOf<String, Any>("id" to "2", "title" to "لجهاز لم يهاجر", "updatedAt" to 1_000L),
                mapOf<String, Any>("id" to uuid, "title" to "جديدة", "updatedAt" to 1_000L)
            ),
            "wirdLogs" to listOf(
                mapOf<String, Any>("id" to "2026-11-30", "day" to "2026-11-30", "pages" to 2, "surah" to "البقرة", "updatedAt" to 1_000L)
            )
        )
        val rewritten = SyncApply.rewriteIncoming(incoming, mapOf("tasks:1" to uuid))
        val tasks = rewritten.getValue("tasks")
        // "1" is rewritten onto the UUID it already maps to; "2" (unmapped,
        // another device's pre-migration row) is dropped; the UUID passes.
        assertEquals(2, tasks.size)
        assertEquals(uuid, tasks[0]["id"])
        assertEquals(uuid, tasks[1]["id"])
        // Day-keyed ids are never dropped or rewritten.
        assertEquals("2026-11-30", rewritten.getValue("wirdLogs").single()["id"])
    }

    @Test
    fun twoFreshDevicesSameRowNumbersBothSurvivePull() {
        // Device A: one task, row 1.
        db.insertTask("مهمة الجهاز الأول", 30, emptySet())
        val deviceA = db.tasks().single()
        val payloadA = SyncPayload.build(
            listOf(deviceA), emptyList(), emptyList(), emptyMap(), 1_000L
        ).data

        // Device B: a fresh install — its own task is ALSO row 1.
        wipeDbForFreshDevice()
        db.insertTask("مهمة الجهاز الثاني", 45, emptySet())
        val deviceB = db.tasks().single()
        assertEquals(deviceA.id, deviceB.id) // same local row number: the old collision
        assertNotEquals(deviceA.syncUuid, deviceB.syncUuid)

        // B pulls A's snapshot: both tasks must exist afterwards, each under
        // its own UUID — the pre-fix code stored A's task under row id 1 and
        // B's pull deleted/overwrote its own task.
        val localBuilt = SyncPayload.build(
            listOf(deviceB), emptyList(), emptyList(), emptyMap(), 2_000L
        )
        val plan = SyncApply.plan(localBuilt.data, emptyMap(), payloadA)
        db.applySyncPlan(plan)
        val after = db.tasks()
        assertEquals(2, after.size)
        assertEquals(
            setOf("مهمة الجهاز الأول", "مهمة الجهاز الثاني"),
            after.map { it.title }.toSet()
        )
        assertEquals(
            setOf(deviceA.syncUuid, deviceB.syncUuid),
            after.map { it.syncUuid }.toSet()
        )
        // And the pulled task keeps A's UUID, not B's local row id.
        assertEquals(deviceA.syncUuid, after.first { it.title == "مهمة الجهاز الأول" }.syncUuid)
    }

    @Test
    fun pullResolvesSubjectReferenceToLocalRow() {
        val subjectUuid = "77777777-7777-4777-8777-777777777777"
        val taskUuid = "88888888-8888-4888-8888-888888888888"
        val incoming = mapOf(
            "subjects" to listOf(
                mapOf<String, Any>("id" to subjectUuid, "name" to "فيزياء", "updatedAt" to 1_000L)
            ),
            "tasks" to listOf(
                mapOf<String, Any>(
                    "id" to taskUuid, "title" to "مهمة بمادة", "minutes" to 30,
                    "category" to "study", "priority" to 1, "status" to "todo",
                    "recurrence" to "none", "subjectId" to subjectUuid, "updatedAt" to 1_000L
                )
            )
        )
        val plan = SyncApply.plan(emptyMap(), emptyMap(), incoming)
        db.applySyncPlan(plan)
        val subject = db.subjects().single()
        assertEquals(subjectUuid, subject.syncUuid)
        val task = db.tasks().single()
        assertEquals(taskUuid, task.syncUuid)
        assertEquals(subject.id, task.subjectId)
    }
}
