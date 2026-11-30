package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * اختبارات إعادة كتابة الـ pull عبر `sync_id_map` (عقد §1.5) —
 * على مستوى [SyncApply.plan] مباشرةً، بلا شبكة:
 *
 * - معرّف رقمي بلا خريطة يُسقط (جهاز لم يرحّل بعد).
 * - معرّف رقمي له خريطة يُعتمد تحت UUID.
 * - UUID مجهول يُطبَّق عاديًا (سجل جديد من جهاز مهاجر).
 * - مرجع مادة مجهول يُسقط المرجع لا السجل؛ ومرجع عادة مجهول يُسقط السجل.
 */
class PullRewriteTest {

    private fun openRepo(): DesktopRepository {
        val dir = Files.createTempDirectory("pull-rewrite-test").toFile()
        return DesktopRepository(DesktopDatabase.open(dir))
    }

    private fun taskRecord(id: String, title: String, updatedAt: Long = 2_000L) =
        SyncRecord(
            id = id, title = title, minutes = 25, category = "study",
            priority = 1, status = "todo", recurrence = "none", updatedAt = updatedAt,
        )

    @Test
    fun unmappedNumericIdIsSkipped() {
        val repo = openRepo()
        val incoming = SyncData(tasks = listOf(taskRecord("1", "رقمي قديم")))
        val plan = SyncApply.plan(repo, emptyMap(), incoming)
        assertTrue((plan.upserts["tasks"] ?: emptyList()).isEmpty())
        assertTrue((plan.deletes["tasks"] ?: emptyList()).isEmpty())
        assertTrue(plan.stamps.isEmpty())
    }

    @Test
    fun mappedNumericIdIsAdoptedUnderUuid() {
        val repo = openRepo()
        val localId = repo.addTask("مهمة محلية", 25)
        val uuid = repo.taskSyncUuid(localId)!!
        // محاكاة جهاز آخر ما زال يرسل المعرّف الرقمي القديم لهذا السجل.
        repo.putSyncIdMap("tasks", "1", uuid)
        val incoming = SyncData(tasks = listOf(taskRecord("1", "مهمة محلية")))
        val plan = SyncApply.plan(repo, emptyMap(), incoming)
        // نفس المحتوى: يُعتمد الختم تحت مفتاح UUID بلا كتابة.
        assertTrue((plan.upserts["tasks"] ?: emptyList()).isEmpty())
        assertTrue(plan.stamps.containsKey("tasks:$uuid"))
    }

    @Test
    fun unknownUuidIsAppliedNormally() {
        val repo = openRepo()
        val uuid = SyncUuids.newUuid()
        val incoming = SyncData(tasks = listOf(taskRecord(uuid, "وارد جديد")))
        val plan = SyncApply.plan(repo, emptyMap(), incoming)
        assertEquals(1, plan.upserts["tasks"]?.size)
        SyncApply.execute(repo, plan)
        val tasks = repo.tasks()
        assertEquals(1, tasks.size)
        assertEquals(uuid, tasks[0].syncUuid)
        assertEquals("وارد جديد", tasks[0].title)
    }

    @Test
    fun unknownSubjectUuidDropsReferenceNotRecord() {
        val repo = openRepo()
        val taskUuid = SyncUuids.newUuid()
        val subjectUuid = SyncUuids.newUuid()
        val incoming = SyncData(
            tasks = listOf(taskRecord(taskUuid, "مهمة بمادة مجهولة").copy(subjectId = subjectUuid))
        )
        val plan = SyncApply.plan(repo, emptyMap(), incoming)
        assertEquals(1, plan.upserts["tasks"]?.size)
        SyncApply.execute(repo, plan)
        val task = repo.tasks().single()
        assertNull(task.subjectId)
    }

    @Test
    fun unknownHabitUuidSkipsLog() {
        val repo = openRepo()
        val habitUuid = SyncUuids.newUuid()
        val incoming = SyncData(
            habitLogs = listOf(
                SyncRecord(
                    id = "$habitUuid:2026-11-30", habitId = habitUuid,
                    day = "2026-11-30", updatedAt = 2_000L,
                )
            )
        )
        val plan = SyncApply.plan(repo, emptyMap(), incoming)
        assertTrue((plan.upserts["habitLogs"] ?: emptyList()).isEmpty())
    }

    @Test
    fun mappedNumericHabitLogIsAdopted() {
        val repo = openRepo()
        val habitId = repo.addHabit("عادة محلية")
        val habitUuid = repo.habitSyncUuid(habitId)!!
        repo.setHabitDone(habitId, "2026-11-30", true)
        repo.putSyncIdMap("habitLogs", "$habitId:2026-11-30", "$habitUuid:2026-11-30")
        val incoming = SyncData(
            habitLogs = listOf(
                SyncRecord(
                    id = "$habitId:2026-11-30", habitId = habitId.toString(),
                    day = "2026-11-30", updatedAt = 2_000L,
                )
            )
        )
        val plan = SyncApply.plan(repo, emptyMap(), incoming)
        assertTrue((plan.upserts["habitLogs"] ?: emptyList()).isEmpty())
        assertTrue(plan.stamps.containsKey("habitLogs:$habitUuid:2026-11-30"))
    }
}
