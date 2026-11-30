package com.focusstudy.poc

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Real migration test for DB v18 → v19: a database file created at version 18
 * with the pre-19 schema opens through [StudyDb] and must upgrade to v19 with
 * all existing rows intact — mirroring [DbMigrationV17ToV18Test].
 *
 * Runs under Robolectric (no device needed) with the runtime pinned to SDK 35.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DbMigrationV18ToV19Test {

    private lateinit var context: Context

    /** Minimal v18 seed: only the tables this test reads back, with the real v18 DDL. */
    private class V18SeedHelper(context: Context) :
        SQLiteOpenHelper(context, DB_FILE, null, 18) {

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE tasks(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "title TEXT NOT NULL, " +
                    "planned_minutes INTEGER NOT NULL, " +
                    "done_minutes INTEGER NOT NULL DEFAULT 0, " +
                    "is_done INTEGER NOT NULL DEFAULT 0, " +
                    "blocked_packages TEXT NOT NULL DEFAULT '', " +
                    "created_at INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE wird_settings(" +
                    "id INTEGER PRIMARY KEY, " +
                    "surah TEXT NOT NULL DEFAULT 'البقرة', " +
                    "start_page INTEGER NOT NULL DEFAULT 2, " +
                    "pages_per_day INTEGER NOT NULL DEFAULT 2)"
            )
            db.execSQL(
                "CREATE TABLE wird_logs(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "day TEXT NOT NULL, " +
                    "pages INTEGER NOT NULL, " +
                    "surah TEXT NOT NULL DEFAULT 'البقرة', " +
                    "logged_at INTEGER NOT NULL, " +
                    "UNIQUE(day))"
            )
            db.execSQL(
                "CREATE TABLE user_profile(" +
                    "id INTEGER PRIMARY KEY, " +
                    "name TEXT NOT NULL DEFAULT '', " +
                    "updated_at INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE assistant_memories(" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "text TEXT NOT NULL, " +
                    "category TEXT NOT NULL DEFAULT 'عام', " +
                    "source TEXT NOT NULL DEFAULT 'chat', " +
                    "confidence REAL NOT NULL DEFAULT 0.8, " +
                    "use_count INTEGER NOT NULL DEFAULT 0, " +
                    "created_at INTEGER NOT NULL, " +
                    "last_used_at INTEGER NOT NULL)"
            )
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        StudyDb.resetForTest()
        context.deleteDatabase(DB_FILE)
    }

    @After
    fun tearDown() {
        runCatching { StudyDb.get(context).close() }
        StudyDb.resetForTest()
        runCatching { context.deleteDatabase(DB_FILE) }
    }

    @Test
    fun v18DatabaseUpgradesToV19WithDataPreserved() {
        // 1) Seed a version-18 database with marker rows, then close it.
        val seed = V18SeedHelper(context)
        val writable = seed.writableDatabase
        writable.execSQL(
            "INSERT INTO tasks(title, planned_minutes, done_minutes, is_done, blocked_packages, created_at) " +
                "VALUES('مهمة محفوظة', 30, 0, 0, '', 1)"
        )
        writable.execSQL(
            "INSERT INTO wird_settings(id, surah, start_page, pages_per_day) VALUES(1, 'البقرة', 2, 2)"
        )
        writable.execSQL(
            "INSERT INTO wird_logs(day, pages, surah, logged_at) VALUES('2026-11-25', 2, 'البقرة', 1)"
        )
        writable.execSQL(
            "INSERT INTO user_profile(id, name, updated_at) VALUES(1, 'أحمد', 1)"
        )
        writable.execSQL(
            "INSERT INTO assistant_memories(text, category, source, confidence, use_count, created_at, last_used_at) " +
                "VALUES('بحب جلسات 45 دقيقة', 'روتين', 'chat', 0.8, 0, 1, 1)"
        )
        seed.close()

        // 2) Opening through StudyDb runs onUpgrade(18, 19) -> migrateToV19.
        val db = StudyDb.get(context)
        db.writableDatabase.close()

        // 3) The v19 tables exist and the v18 rows survived.
        assertTrue(hasTable("tasbeeh_counts"))
        assertTrue(hasTable("dashboards"))
        assertTrue(hasTable("widget_instances"))
        assertTrue(hasTable("theme_settings"))
        assertEquals(1, countRows("tasks"))
        assertEquals("مهمة محفوظة", taskTitle())
        assertEquals(WirdSettings("البقرة", 2, 2), db.wirdSettings())
        assertEquals(2, db.wirdTotalPages())
        assertEquals(1, countRows("assistant_memories"))

        // 4) The new tables work: tasbeeh round-trips on the migrated DB.
        val day = "2026-11-30"
        assertEquals(1, db.tasbeehIncrement("subhanallah", day, 33))
        assertEquals(2, db.tasbeehIncrement("subhanallah", day, 33))
        assertEquals(1, db.tasbeehDecrement("subhanallah", day))
        assertEquals(1, db.tasbeehDay(day).countFor("subhanallah"))
        assertEquals(33, db.tasbeehDay(day).targetFor("subhanallah"))
        db.tasbeehSetTarget("subhanallah", day, 100)
        assertEquals(100, db.tasbeehDay(day).targetFor("subhanallah"))
        db.tasbeehReset("subhanallah", day)
        assertEquals(0, db.tasbeehDay(day).countFor("subhanallah"))
        // A different day starts empty; yesterday's rows are untouched.
        assertEquals(0, db.tasbeehDay("2026-12-01").total)
        db.tasbeehIncrement("alhamdulillah", day, 33)
        db.tasbeehResetDay(day)
        assertEquals(0, db.tasbeehDay(day).total)
    }

    private fun hasTable(name: String): Boolean =
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB_FILE).path, null, SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ? LIMIT 1",
                arrayOf(name)
            ).use { it.moveToFirst() }
        }

    private fun countRows(table: String): Int =
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB_FILE).path, null, SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.rawQuery("SELECT COUNT(*) FROM $table", null)
                .use { if (it.moveToFirst()) it.getInt(0) else -1 }
        }

    private fun taskTitle(): String =
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB_FILE).path, null, SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.rawQuery("SELECT title FROM tasks LIMIT 1", null)
                .use { if (it.moveToFirst()) it.getString(0).orEmpty() else "" }
        }

    private companion object {
        const val DB_FILE = "focus_study.db"
    }
}
