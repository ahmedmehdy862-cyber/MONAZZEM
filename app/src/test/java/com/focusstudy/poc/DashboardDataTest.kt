package com.focusstudy.poc

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 unit tests: the pure dashboard helpers (task filtering, completion,
 * streaks, ayah-of-day, gallery filtering, widget→route mapping, support
 * labels, assistant line, formatting). No Android framework needed.
 */
class DashboardDataTest {

    private val dayStart = 1_700_000_000_000L
    private val dayEnd = dayStart + 86_400_000L - 1
    private val now = dayStart + 10 * 3_600_000L

    private fun task(
        id: Long,
        title: String = "مهمة",
        dueAt: Long? = null,
        status: TaskStatus = TaskStatus.TODO,
        priority: TaskPriority = TaskPriority.MEDIUM,
        isDone: Boolean = false,
        completedAt: Long? = null
    ) = StudyTask(
        id = id, title = title, plannedMinutes = 30, doneMinutes = 0,
        isDone = isDone, blockedPackages = emptySet(), createdAt = dayStart,
        priority = priority, status = status, dueAt = dueAt, completedAt = completedAt
    )

    @Test fun filterTasksTodayKeepsDueTodayAndUndated() {
        val tasks = listOf(
            task(1, "اليوم", dueAt = dayStart + 3_600_000L),
            task(2, "غدًا", dueAt = dayEnd + 3_600_000L),
            task(3, "بلا موعد"),
            task(4, "منجزة اليوم", dueAt = dayStart + 3_600_000L, status = TaskStatus.DONE, isDone = true, completedAt = dayStart + 2_000_000L)
        )
        val result = filterTasks(tasks, "today", now, dayStart, dayEnd)
        assertEquals(listOf(1L, 3L), result.map { it.id })
    }

    @Test fun filterTasksOverdueOnlyPastDue() {
        val tasks = listOf(
            task(1, "متأخرة", dueAt = dayStart - 3_600_000L),
            task(2, "لاحقة", dueAt = dayEnd + 3_600_000L),
            task(3, "بلا موعد")
        )
        assertEquals(listOf(1L), filterTasks(tasks, "overdue", now, dayStart, dayEnd).map { it.id })
    }

    @Test fun filterTasksAllKeepsOpenOnlyByDefault() {
        val tasks = listOf(
            task(1, "مفتوحة"),
            task(2, "منجزة", status = TaskStatus.DONE, isDone = true),
            task(3, "ملغاة", status = TaskStatus.CANCELLED)
        )
        assertEquals(listOf(1L), filterTasks(tasks, "all", now, dayStart, dayEnd).map { it.id })
        assertEquals(listOf(1L, 2L), filterTasks(tasks, "all", now, dayStart, dayEnd, includeDone = true).map { it.id })
    }

    @Test fun filterTasksSortsByDueThenPriority() {
        val tasks = listOf(
            task(1, "متأخرة الأولوية", dueAt = dayStart + 5_000_000L, priority = TaskPriority.LOW),
            task(2, "أقرب", dueAt = dayStart + 1_000_000L, priority = TaskPriority.LOW),
            task(3, "نفس الموعد عاجلة", dueAt = dayStart + 1_000_000L, priority = TaskPriority.URGENT)
        )
        assertEquals(listOf(3L, 2L, 1L), filterTasks(tasks, "all", now, dayStart, dayEnd).map { it.id })
    }

    @Test fun snapshotTodayCompletionAndNextTask() {
        val snapshot = DashboardSnapshot(
            today = "2026-11-30", now = now, dayStart = dayStart, dayEnd = dayEnd,
            weekStart = dayStart - 2 * 86_400_000L,
            tasks = listOf(
                task(1, "منجزة", dueAt = dayStart + 1_000_000L, status = TaskStatus.DONE, isDone = true, completedAt = dayStart + 2_000_000L),
                task(2, "مفتوحة", dueAt = dayStart + 12 * 3_600_000L),
                task(3, "غدًا", dueAt = dayEnd + 1_000_000L)
            )
        )
        assertEquals(0.5f, snapshot.todayCompletion, 0.001f)
        assertEquals(2L, snapshot.nextTask?.id)
        assertEquals(listOf(2L), snapshot.todayOpenTasks.map { it.id })
        assertEquals(emptyList<Long>(), snapshot.overdueTasks.map { it.id })
    }

    @Test fun snapshotOverdueTasks() {
        val snapshot = DashboardSnapshot(
            today = "2026-11-30", now = now, dayStart = dayStart, dayEnd = dayEnd,
            weekStart = dayStart,
            tasks = listOf(task(1, "متأخرة", dueAt = dayStart - 1_000L), task(2, "لاحقة", dueAt = dayStart + 12 * 3_600_000L))
        )
        assertEquals(listOf(1L), snapshot.overdueTasks.map { it.id })
        // The overdue task is the most urgent one, so it is the next task.
        assertEquals(1L, snapshot.nextTask?.id)
    }

    @Test fun habitStreakCountsConsecutiveDaysEndingToday() {
        val today = LocalDate.parse("2026-11-30")
        assertEquals(3, habitStreakDays(setOf("2026-11-30", "2026-11-29", "2026-11-28", "2026-11-26"), today))
        // Today not done yet: the streak ends yesterday.
        assertEquals(2, habitStreakDays(setOf("2026-11-29", "2026-11-28"), today))
        assertEquals(0, habitStreakDays(emptySet(), today))
    }

    @Test fun longestStreakFindsBestRunAnywhere() {
        assertEquals(3, longestStreakDays(setOf("2026-11-01", "2026-11-02", "2026-11-03", "2026-11-10")))
        assertEquals(1, longestStreakDays(setOf("2026-11-10")))
        assertEquals(0, longestStreakDays(emptySet()))
    }

    @Test fun ayahOfDayIsDeterministicAndWraps() {
        val ayahs = (1..10).map { QuranAyah(1, it, "آية $it") }
        assertEquals(1, ayahOfDay(1, ayahs)?.ayah)
        assertEquals(5, ayahOfDay(5, ayahs)?.ayah)
        assertEquals(1, ayahOfDay(11, ayahs)?.ayah)
        assertEquals(5, ayahOfDay(5, ayahs)?.ayah)
        assertNull(ayahOfDay(1, emptyList()))
    }

    @Test fun galleryFilterByQueryAndCategory() {
        val byName = galleryFilter(WidgetRegistry.all, "تسبيح", null)
        assertTrue(byName.any { it.id == "tasbeeh" })
        val islamic = galleryFilter(WidgetRegistry.all, "", WidgetCategory.ISLAMIC)
        assertTrue(islamic.isNotEmpty())
        assertTrue(islamic.all { it.category == WidgetCategory.ISLAMIC })
        val combined = galleryFilter(WidgetRegistry.all, "صلاة", WidgetCategory.ISLAMIC)
        assertTrue(combined.any { it.id == "prayer-times" })
        assertTrue(combined.all { it.category == WidgetCategory.ISLAMIC })
        assertEquals(45, galleryFilter(WidgetRegistry.all, "", null).size)
        assertTrue(galleryFilter(WidgetRegistry.all, "نص غير موجود أبدًا", null).isEmpty())
    }

    @Test fun widgetOpenRouteMapping() {
        assertEquals("tasks", widgetOpenRoute("today-tasks"))
        assertEquals("tasbeeh", widgetOpenRoute("tasbeeh"))
        assertEquals("adhkar", widgetOpenRoute("adhkar-morning"))
        assertEquals("quran", widgetOpenRoute("ayah-of-day"))
        assertEquals("life", widgetOpenRoute("mood-today"))
        assertEquals("assistant", widgetOpenRoute("assistant-quick"))
        assertEquals("messages", widgetOpenRoute("team-messages"))
        assertEquals("planner", widgetOpenRoute("pomodoro"))
        assertEquals("today", widgetOpenRoute("unknown-widget-id"))
    }

    @Test fun platformSupportLabelsCoverBothPlatforms() {
        val pomodoro = WidgetRegistry.byId("pomodoro")!!
        val labels = platformSupportLabels(pomodoro)
        assertEquals(2, labels.size)
        assertTrue(labels.any { it.startsWith("أندرويد") })
        assertTrue(labels.any { it.contains("المرحلة 5") })
        val tasks = WidgetRegistry.byId("today-tasks")!!
        val taskLabels = platformSupportLabels(tasks)
        assertTrue(taskLabels.any { it.contains("الشاشة الرئيسية") })
        assertTrue(taskLabels.any { it.contains("سطح مكتب عائم") })
    }

    @Test fun assistantQuickTextPrefersOverdueThenNextThenWird() {
        val base = DashboardSnapshot(today = "2026-11-30", now = now, dayStart = dayStart, dayEnd = dayEnd, weekStart = dayStart)
        val overdue = base.copy(tasks = listOf(task(1, "مراجعة", dueAt = dayStart - 1_000L)))
        assertTrue(assistantQuickText(overdue).contains("متأخرة"))
        val next = base.copy(tasks = listOf(task(2, "مذاكرة", dueAt = dayStart + 26 * 3_600_000L)))
        assertTrue(assistantQuickText(next).contains("المهمة التالية"))
        val wird = base.copy(wirdLoggedToday = false)
        assertTrue(assistantQuickText(wird).contains("ورد"))
        val empty = base.copy(wirdLoggedToday = true)
        assertTrue(assistantQuickText(empty).contains("فاضي"))
    }

    @Test fun formattingHelpers() {
        assertEquals("متبقٍ 1 س 30 د", countdownText(now + 90 * 60_000L, now))
        assertEquals("متبقٍ 45 د", countdownText(now + 45 * 60_000L, now))
        assertEquals("متبقٍ 0 د", countdownText(now - 1_000L, now))
        assertEquals("45 دقيقة", minutesText(45))
        assertEquals("1 س 30 د", minutesText(90))
        assertEquals("85 ج.م", moneyText(85.0))
    }

    @Test fun exerciseNameByIdFindsRealName() {
        assertEquals("بنش مستوٍ بالبار", exerciseNameById("gym_m_a1"))
        assertNull(exerciseNameById("no-such-exercise"))
    }

    @Test fun everyWidgetHasArabicNameAndSizesAndActions() {
        WidgetRegistry.all.forEach { def ->
            assertTrue("empty name: ${def.id}", def.name.isNotBlank())
            assertTrue("empty description: ${def.id}", def.description.isNotBlank())
            assertTrue("no sizes: ${def.id}", def.sizes.isNotEmpty())
            assertTrue("no actions: ${def.id}", def.actions.isNotEmpty())
            assertFalse("english in name: ${def.id}", def.name.any { it in 'a'..'z' || it in 'A'..'Z' })
        }
        assertEquals(45, WidgetRegistry.all.size)
    }
}
