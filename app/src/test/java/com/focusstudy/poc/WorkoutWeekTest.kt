package com.focusstudy.poc

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutWeekTest {
    private val plan = workoutPlan(WorkoutPlace.GYM, FitnessGender.MALE)

    @Test
    fun weekStartsOnSaturday() {
        assertEquals(LocalDate.of(2026, 12, 5), WorkoutWeek.weekStart(LocalDate.of(2026, 12, 5)))
        assertEquals(LocalDate.of(2026, 12, 5), WorkoutWeek.weekStart(LocalDate.of(2026, 12, 6)))
        assertEquals(LocalDate.of(2026, 12, 5), WorkoutWeek.weekStart(LocalDate.of(2026, 12, 11)))
        assertEquals(LocalDate.of(2026, 12, 12), WorkoutWeek.weekStart(LocalDate.of(2026, 12, 12)))
    }

    @Test
    fun emptyWeekSuggestsFirstDay() {
        val s = WorkoutWeek.summarize(plan, emptyList(), LocalDate.of(2026, 12, 6))
        assertEquals(0, s.doneTotal)
        assertEquals(0, s.nextIndex)
        assertEquals(0, s.percent)
    }

    @Test
    fun planFollowsRealityNotCalendar() {
        // أنجز كل تمارين اليوم الأول يوم الأحد (لا يوم السبت): تُحسب، واليوم المقترح يصبح الثاني.
        val logs = plan.days[0].exercises.map { ExerciseDone("2026-12-06", it.id) }
        val s = WorkoutWeek.summarize(plan, logs, LocalDate.of(2026, 12, 6))
        assertTrue(s.days[0].complete)
        assertEquals(1, s.nextIndex)
        assertTrue(s.percent in 1..99)
    }

    @Test
    fun oldWeekLogsAreIgnoredAndFullWeekHasNoNext() {
        val old = plan.days[0].exercises.map { ExerciseDone("2026-12-04", it.id) }
        assertEquals(0, WorkoutWeek.summarize(plan, old, LocalDate.of(2026, 12, 6)).doneTotal)
        val all = plan.days.flatMap { d -> d.exercises.map { ExerciseDone("2026-12-07", it.id) } }
        val s = WorkoutWeek.summarize(plan, all, LocalDate.of(2026, 12, 9))
        assertNull(s.nextIndex)
        assertEquals(100, s.percent)
    }

    @Test
    fun reminderNamesFocusAndProgress() {
        val text = ExerciseReminderScheduler.exerciseDetail(LocalDate.of(2026, 12, 5), "صدر وكتف وتراي", 2, 15)
        assertTrue(text.contains("صدر وكتف وتراي"))
        assertTrue(text.contains("2 من 15"))
    }

    @Test
    fun restFormat() {
        assertEquals("1:30", WorkoutWeek.formatRest(90))
        assertEquals("0:05", WorkoutWeek.formatRest(5))
        assertEquals("0:00", WorkoutWeek.formatRest(-3))
    }
}
