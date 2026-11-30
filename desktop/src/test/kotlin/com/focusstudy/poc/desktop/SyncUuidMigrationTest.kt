package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager

/**
 * اختبارات ترحيل عمود `sync_uuid` (v36-sync-fixes (f)) — قاعدة حقيقية
 * في مجلد مؤقت.
 *
 * (1) صفوف جديدة تنال UUID عند الإنشاء، صيغة صحيحة، فريدة، ثابتة عبر
 * إعادة الفتح. (2) قاعدة قديمة (جداول بلا العمود، صف موجود) تنال
 * العمود + UUID مُملأ عند أول فتح، ويثبت في الفتح الثاني.
 */
class SyncUuidMigrationTest {

    private fun openDir(): File = Files.createTempDirectory("sync-uuid-test").toFile()

    @Test
    fun newRowsGetUuidAtCreation() {
        val dir = openDir()
        val repo = DesktopRepository(DesktopDatabase.open(dir))
        val taskId = repo.addTask("مهمة", 25)
        val habitId = repo.addHabit("عادة")
        val txId = repo.addTransaction("expense", 10.0, "طعام", "", "2026-11-30")
        val calId = repo.addCalorieEntry("تفاح", 95, "2026-11-30")

        val uuids = listOf(
            repo.taskSyncUuid(taskId),
            repo.habitSyncUuid(habitId),
            repo.transactionSyncUuid(txId),
            repo.calorieSyncUuid(calId),
        )
        for (uuid in uuids) {
            assertNotNull(uuid)
            assertTrue(SyncUuids.isUuid(uuid))
        }
        assertEquals(4, uuids.toSet().size)

        // إعادة الفتح: نفس القيم، لا توليد جديد.
        val reopened = DesktopRepository(DesktopDatabase.open(dir))
        assertEquals(uuids[0], reopened.taskSyncUuid(taskId))
        assertEquals(uuids[1], reopened.habitSyncUuid(habitId))
        assertEquals(uuids[2], reopened.transactionSyncUuid(txId))
        assertEquals(uuids[3], reopened.calorieSyncUuid(calId))
    }

    @Test
    fun taskTypeIdIsContractForm() {
        // عقد §1.3: "c_" + 32 حرف hex صغيرة من UUID جديد.
        val first = WindowsIds.taskTypeId()
        assertTrue(first.startsWith("c_"))
        assertEquals(34, first.length)
        assertTrue(first.drop(2).all { it in '0'..'9' || it in 'a'..'f' })
        assertNotEquals(first, WindowsIds.taskTypeId())
    }

    @Test
    fun legacyDbGetsColumnAndBackfill() {
        val dir = openDir()
        val dbFile = File(dir, "monazzem.db")
        // قاعدة «قديمة»: جدول tasks بلا عمود sync_uuid، وصف موجود.
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.executeUpdate(
                    "CREATE TABLE tasks(" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, " +
                        "planned_minutes INTEGER NOT NULL, done_minutes INTEGER NOT NULL DEFAULT 0, " +
                        "is_done INTEGER NOT NULL DEFAULT 0, blocked_packages TEXT NOT NULL DEFAULT '', " +
                        "created_at INTEGER NOT NULL, description TEXT NOT NULL DEFAULT '', " +
                        "category TEXT NOT NULL DEFAULT 'study', priority INTEGER NOT NULL DEFAULT 1, " +
                        "status TEXT NOT NULL DEFAULT 'todo', start_at INTEGER, due_at INTEGER, " +
                        "subject_id INTEGER, notes TEXT NOT NULL DEFAULT '', " +
                        "recurrence TEXT NOT NULL DEFAULT 'none', completed_at INTEGER, " +
                        "sort_order INTEGER NOT NULL DEFAULT 0, original_due_at INTEGER, " +
                        "type_id TEXT)"
                )
                stmt.executeUpdate(
                    "INSERT INTO tasks(id, title, planned_minutes, created_at) " +
                        "VALUES(-123, 'مهمة قديمة', 25, 1000)"
                )
            }
        }
        // أول فتح: يضيف العمود ويملأ UUID للصف القديم.
        val repo = DesktopRepository(DesktopDatabase.open(dir))
        val uuid = repo.taskSyncUuid(-123)
        assertNotNull(uuid)
        assertTrue(SyncUuids.isUuid(uuid))
        // الفتح الثاني idempotent: نفس القيمة.
        val reopened = DesktopRepository(DesktopDatabase.open(dir))
        assertEquals(uuid, reopened.taskSyncUuid(-123))
    }

    @Test
    fun legacyMigrationWritesIdMapAndHabitLogMap() {
        val dir = openDir()
        val dbFile = File(dir, "monazzem.db")
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.executeUpdate(
                    "CREATE TABLE habits(" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, " +
                        "created_at INTEGER NOT NULL, archived INTEGER NOT NULL DEFAULT 0)"
                )
                stmt.executeUpdate(
                    "CREATE TABLE habit_logs(" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT, habit_id INTEGER NOT NULL, " +
                        "day TEXT NOT NULL, done INTEGER NOT NULL DEFAULT 1, " +
                        "UNIQUE(habit_id, day))"
                )
                stmt.executeUpdate(
                    "INSERT INTO habits(id, name, created_at) VALUES(-456, 'عادة قديمة', 1000)"
                )
                stmt.executeUpdate(
                    "INSERT INTO habit_logs(habit_id, day) VALUES(-456, '2026-11-30')"
                )
            }
        }
        val repo = DesktopRepository(DesktopDatabase.open(dir))
        val habitUuid = repo.habitSyncUuid(-456)
        assertNotNull(habitUuid)
        assertTrue(SyncUuids.isUuid(habitUuid))
        // خريطة العادة نفسها + خريطة سجلها "<habitId>:<day>".
        assertEquals(habitUuid, repo.syncIdMapUuid("habits", "-456"))
        assertEquals(
            "$habitUuid:2026-11-30",
            repo.syncIdMapUuid("habitLogs", "-456:2026-11-30"),
        )
        // الفتح الثاني لا يضيف صفوف خريطة مكررة (INSERT OR REPLACE).
        DesktopDatabase.open(dir)
        assertEquals(habitUuid, repo.syncIdMapUuid("habits", "-456"))
    }

    @Test
    fun duplicateSyncUuidIsALoudFailure() {
        val dir = openDir()
        val repo = DesktopRepository(DesktopDatabase.open(dir))
        val firstId = repo.addTask("الأولى", 25)
        val uuid = repo.taskSyncUuid(firstId)
        assertNotNull(uuid)
        // الفهرس الفريد (عقد §1.4) يرفض UUID مكررًا بخطأ صريح.
        Class.forName("org.sqlite.JDBC")
        var failed = false
        DriverManager.getConnection("jdbc:sqlite:${File(dir, "monazzem.db").absolutePath}").use { conn ->
            conn.createStatement().use { stmt ->
                try {
                    stmt.executeUpdate(
                        "INSERT INTO tasks(title, planned_minutes, created_at, sync_uuid) " +
                            "VALUES('مكررة', 25, 1000, '$uuid')"
                    )
                } catch (e: java.sql.SQLException) {
                    // يجب أن يكون الفشل تحديدًا انتهاك القيد الفريد،
                    // لا خطأ آخر (كقفل قاعدة البيانات) يمرر الاختبار زورًا.
                    failed = (e.message ?: "").contains("UNIQUE constraint failed")
                }
            }
        }
        assertTrue(failed)
    }
}
