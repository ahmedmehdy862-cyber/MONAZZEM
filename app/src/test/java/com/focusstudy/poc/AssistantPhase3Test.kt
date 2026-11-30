package com.focusstudy.poc

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات المرحلة 3 (v36) — أفعال المساعد الحقيقية: تعديل/تأجيل/حذف
 * مهمة، تقسيم إلى مهام فرعية، تسجيل عادة، حالة التركيز، خطط يوم/أسبوع
 * مع كشف التعارضات، ورفض إيقاف التركيز والحذف الجماعي.
 *
 * كلها JVM نقية: المنفذ الوهمي ينفّذ على مخزن وهمي في الذاكرة ويتحقق
 * بإعادة القراءة منه — فيحاكي «المهمة تظهر/تختفي في قائمة المهام
 * الحقيقية» على مستوى المنسّق (قاعدة البيانات الحقيقية Android فقط،
 * وتُغطَّى ببوابة المحاكي).
 */
class AssistantPhase3Test {

    private val today = LocalDate.of(2026, 11, 30) // الاثنين
    private val zone = ZoneId.of("Africa/Cairo")
    private val nowMillis = LocalDateTime.of(2026, 11, 30, 8, 0).atZone(zone).toInstant().toEpochMilli()
    private val tomorrowEnd = LocalDateTime.of(2026, 12, 1, 23, 59).atZone(zone).toInstant().toEpochMilli()

    /** مهمة وهمية بكل حقولها — نسخة مصغرة من StudyTask في المخزن الوهمي. */
    private data class FakeTask(
        var title: String,
        var dueAt: Long?,
        var priorityLevel: Int = 1,
        var plannedMinutes: Int = 30,
        var description: String = "",
        var status: TaskStatus = TaskStatus.TODO,
        val subtasks: MutableList<String> = mutableListOf()
    )

    private class FakeStore {
        val tasks = LinkedHashMap<Long, FakeTask>()
        val habitDays = HashMap<Long, MutableSet<String>>()

        fun reset() {
            tasks.clear()
            tasks[1] = FakeTask("مراجعة فيزياء", dueAt = null, priorityLevel = 2, plannedMinutes = 45)
            tasks[2] = FakeTask("حل واجب رياضيات", dueAt = null, priorityLevel = 1, plannedMinutes = 30)
            habitDays.clear()
            habitDays[10] = mutableSetOf("2026-11-29", "2026-11-28", "2026-11-27")
            habitDays[11] = mutableSetOf("2026-11-20")
        }
    }

    private inner class FakeExecutor(private val store: FakeStore) : AssistantToolExecutor {
        val executed = mutableListOf<AssistantAction>()

        override suspend fun execute(action: AssistantAction): ToolResult {
            executed += action
            when (action) {
                is AssistantAction.AddTask -> {
                    store.tasks[99] = FakeTask(action.title, action.dueAt, action.priorityLevel ?: 1, action.plannedMinutes ?: 30)
                }
                is AssistantAction.CompleteTask -> {
                    store.tasks[action.taskId]?.status = TaskStatus.DONE
                }
                is AssistantAction.EditTask -> {
                    val task = store.tasks[action.taskId] ?: return ToolResult.Failure
                    action.newTitle?.let { task.title = it }
                    action.newDescription?.let { task.description = it }
                    action.newPriorityLevel?.let { task.priorityLevel = it }
                    action.newDueAt?.let { task.dueAt = it }
                }
                is AssistantAction.PostponeTask -> {
                    val task = store.tasks[action.taskId] ?: return ToolResult.Failure
                    task.dueAt = action.newDueAt
                }
                is AssistantAction.DeleteTask -> {
                    if (store.tasks.remove(action.taskId) == null) return ToolResult.Failure
                }
                is AssistantAction.SplitTask -> {
                    val task = store.tasks[action.taskId] ?: return ToolResult.Failure
                    task.subtasks += action.subtaskTitles
                }
                is AssistantAction.MarkHabitDone -> {
                    store.habitDays.getOrPut(action.habitId) { mutableSetOf() } += action.day
                }
                else -> Unit
            }
            return ToolResult.Success
        }

        override suspend fun verify(action: AssistantAction): Boolean = when (action) {
            is AssistantAction.AddTask -> store.tasks.values.any { it.title == action.title }
            is AssistantAction.CompleteTask -> store.tasks[action.taskId]?.status == TaskStatus.DONE
            is AssistantAction.EditTask -> {
                val task = store.tasks[action.taskId] ?: return false
                (action.newTitle == null || task.title == action.newTitle) &&
                    (action.newDescription == null || task.description == action.newDescription) &&
                    (action.newPriorityLevel == null || task.priorityLevel == action.newPriorityLevel) &&
                    (action.newDueAt == null || task.dueAt == action.newDueAt)
            }
            is AssistantAction.PostponeTask -> store.tasks[action.taskId]?.dueAt == action.newDueAt
            is AssistantAction.DeleteTask -> store.tasks[action.taskId] == null
            is AssistantAction.SplitTask -> {
                val task = store.tasks[action.taskId] ?: return false
                action.subtaskTitles.all { it in task.subtasks }
            }
            is AssistantAction.MarkHabitDone -> store.habitDays[action.habitId]?.contains(action.day) == true
            else -> true
        }
    }

    private fun snapshot(store: FakeStore) = AssistantSnapshot(
        userName = "أحمد",
        openTasks = store.tasks.filter { it.value.status != TaskStatus.DONE }.map { AssistantTaskRef(it.key, it.value.title) },
        nextTaskTitle = "مراجعة فيزياء"
    )

    private fun taskDetails(store: FakeStore) = store.tasks.map { (id, task) ->
        ContextProvider.TaskSummary(
            id = id, title = task.title, dueAt = task.dueAt,
            isDone = task.status == TaskStatus.DONE, status = task.status,
            description = task.description, priorityLevel = task.priorityLevel,
            plannedMinutes = task.plannedMinutes
        )
    }

    private fun habits(): List<HabitSummary> = listOf(
        HabitSummary(10, "قراءة", doneToday = false, streakDays = 3, rate30d = 0.8),
        HabitSummary(11, "رياضة", doneToday = false, streakDays = 0, rate30d = 0.1)
    )

    private fun localProvider() = LocalOnlyAssistantProvider { req ->
        AssistantEngine.reply(req.text, req.snapshot, req.settings, req.facts, req.profileText, req.today, req.zone)
    }

    private fun run(
        text: String,
        store: FakeStore,
        executor: FakeExecutor,
        requestId: String = "test-p3-1",
        confirmedAction: AssistantAction? = null,
        focus: FocusStatusInfo? = null,
        events: List<StudyEvent> = emptyList()
    ): OrchestratorOutcome = runBlocking {
        AssistantOrchestrator(executor).handle(
            OrchestratorRequest(
                text = text, snapshot = snapshot(store), settings = AssistantSettings(),
                today = today, zone = zone, requestId = requestId,
                confirmedAction = confirmedAction,
                taskDetails = taskDetails(store), habits = habits(),
                focusStatus = focus, events = events
            ),
            localProvider()
        )
    }

    // --- تعديل مهمة ---

    @Test fun editTaskNeedsConfirmationShowingOldToNew() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("عدّل مهمة مراجعة فيزياء خلي عنوانها مراجعة كيمياء", store, executor)
        assertTrue(outcome is OrchestratorOutcome.NeedsConfirmation)
        val pending = outcome as OrchestratorOutcome.NeedsConfirmation
        assertEquals("edit_task", pending.toolId)
        assertTrue(pending.details.contains("مراجعة فيزياء"))
        assertTrue(pending.details.contains("مراجعة كيمياء"))
        assertTrue(executor.executed.isEmpty())
        assertEquals("مراجعة فيزياء", store.tasks[1]?.title)
    }

    @Test fun editTaskExecutesAfterConfirmationAndReadBackVerifies() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("عدّل مهمة مراجعة فيزياء خلي عنوانها مراجعة كيمياء", store, executor)
            as OrchestratorOutcome.NeedsConfirmation
        val outcome = run(
            "عدّل مهمة مراجعة فيزياء خلي عنوانها مراجعة كيمياء", store, executor,
            requestId = pending.requestId, confirmedAction = pending.action
        )
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertEquals("مراجعة كيمياء", store.tasks[1]?.title)
    }

    @Test fun editPriorityOnlyDoesNotTouchTitle() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("عدّل أولوية مهمة مراجعة فيزياء إلى عاجلة", store, executor)
            as OrchestratorOutcome.NeedsConfirmation
        val action = pending.action as AssistantAction.EditTask
        assertEquals(null, action.newTitle)
        assertEquals(3, action.newPriorityLevel)
        val outcome = run(
            "عدّل أولوية مهمة مراجعة فيزياء إلى عاجلة", store, executor,
            requestId = pending.requestId, confirmedAction = pending.action
        )
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertEquals(3, store.tasks[1]?.priorityLevel)
        assertEquals("مراجعة فيزياء", store.tasks[1]?.title)
    }

    @Test fun editWithoutClearTargetAsksClarification() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("عدّل مهمة مراجعة فيزياء", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Clarify)
        assertTrue(executor.executed.isEmpty())
    }

    @Test fun editUnknownTaskAsksWhichTask() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("عدّل مهمة مذاكرة أحياء خلي عنوانها مذاكرة كيمياء", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Clarify)
        assertTrue((outcome as OrchestratorOutcome.Clarify).options.contains("مراجعة فيزياء"))
        assertTrue(executor.executed.isEmpty())
    }

    // --- تأجيل مهمة ---

    @Test fun postponeTaskToTomorrowExecutesDirectly() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("أجّل مهمة مراجعة فيزياء لبكرة", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertEquals(tomorrowEnd, store.tasks[1]?.dueAt)
    }

    @Test fun postponeTaskToNamedWeekday() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("أجّل مهمة حل واجب رياضيات للخميس", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        // الخميس التالي لـ 2026-11-30 (الاثنين) هو 2026-12-03.
        val expected = LocalDateTime.of(2026, 12, 3, 23, 59).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, store.tasks[2]?.dueAt)
    }

    // --- حذف مهمة ---

    @Test fun deleteTaskNeedsConfirmationAndDisappearsFromList() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("احذف مهمة حل واجب رياضيات", store, executor)
            as OrchestratorOutcome.NeedsConfirmation
        assertEquals("delete_task", pending.toolId)
        assertTrue(store.tasks.containsKey(2L))
        val outcome = run(
            "احذف مهمة حل واجب رياضيات", store, executor,
            requestId = pending.requestId, confirmedAction = pending.action
        )
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertFalse(store.tasks.containsKey(2L))
        assertEquals(1, store.tasks.size)
    }

    @Test fun deleteTaskWithoutConfirmationExecutesNothing() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        run("احذف مهمة حل واجب رياضيات", store, executor)
        assertTrue(executor.executed.isEmpty())
        assertTrue(store.tasks.containsKey(2L))
    }

    @Test fun deleteVagueTaskAsksWhichOne() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("احذف مهمة", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Clarify)
        assertTrue(executor.executed.isEmpty())
    }

    // --- تقسيم مهمة ---

    @Test fun splitTaskProposesFirstThenCreatesSubtasksOnConfirm() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("قسّم مهمة مراجعة فيزياء على 3 أيام", store, executor)
            as OrchestratorOutcome.NeedsConfirmation
        assertEquals("split_task", pending.toolId)
        assertTrue(pending.details.contains("الجزء 1 من 3"))
        assertTrue(pending.details.contains("الجزء 3 من 3"))
        assertTrue(store.tasks[1]?.subtasks.isNullOrEmpty())
        val outcome = run(
            "قسّم مهمة مراجعة فيزياء على 3 أيام", store, executor,
            requestId = pending.requestId, confirmedAction = pending.action
        )
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertEquals(3, store.tasks[1]?.subtasks?.size)
    }

    // --- إكمال مهمة (انحدار: البوابة ما زالت تطلب تأكيدًا) ---

    @Test fun completeTaskStillNeedsConfirmation() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("خلصت مهمة مراجعة فيزياء", store, executor)
        // المحرك ينتج CompleteTask؛ البوابة تطلب تأكيدًا قبل التنفيذ.
        if (outcome is OrchestratorOutcome.NeedsConfirmation) {
            assertEquals("complete_task", outcome.toolId)
            assertTrue(executor.executed.isEmpty())
        } else {
            // إن غيّر المحرك صياغة الرد، يجب ألا يكون التنفيذ تم دون تأكيد.
            assertTrue(outcome is OrchestratorOutcome.Clarify || outcome is OrchestratorOutcome.Answered)
            assertTrue(executor.executed.isEmpty())
        }
    }

    // --- عادات ---

    @Test fun markHabitDoneUpdatesRealStatistics() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("سجّل عادة قراءة", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertTrue(store.habitDays[10]?.contains("2026-11-30") == true)
    }

    @Test fun markAlreadyDoneHabitSaysSoWithoutReExecuting() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val habitsDone = listOf(HabitSummary(10, "قراءة", doneToday = true, streakDays = 4, rate30d = 0.9))
        val outcome = runBlocking {
            AssistantOrchestrator(executor).handle(
                OrchestratorRequest(
                    text = "سجّل عادة قراءة", snapshot = snapshot(store),
                    settings = AssistantSettings(), today = today, zone = zone,
                    requestId = "test-p3-habit-done", taskDetails = taskDetails(store),
                    habits = habitsDone
                ),
                localProvider()
            )
        }
        assertTrue(outcome is OrchestratorOutcome.Answered)
        assertTrue(executor.executed.isEmpty())
        assertFalse(store.habitDays[10]?.contains("2026-11-30") == true)
    }

    @Test fun habitsTodayQueryListsPendingAndStreaks() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("إيه العادات اللي لسه معملتهاش؟", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Answered)
        val text = (outcome as OrchestratorOutcome.Answered).text
        assertTrue(text.contains("قراءة"))
        assertTrue(text.contains("رياضة"))
        assertTrue(text.contains("سلسلة 3 يوم"))
        assertTrue(executor.executed.isEmpty())
    }

    @Test fun habitStreakComputation() {
        val days = setOf(
            LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 29), LocalDate.of(2026, 11, 28),
            LocalDate.of(2026, 11, 25), LocalDate.of(2026, 11, 24)
        )
        val (streak, longest) = HabitStreaks.streaks(days, today)
        assertEquals(3, streak)
        assertEquals(3, longest)
        val (streak2, _) = HabitStreaks.streaks(emptySet(), today)
        assertEquals(0, streak2)
    }

    // --- تركيز: حالة + رفض الإيقاف ---

    @Test fun focusStatusQueryShowsRemainingTimeAndBreakProposal() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val focus = FocusStatusInfo(
            taskTitle = "مراجعة فيزياء", endsAtMillis = nowMillis + 15 * 60_000L,
            totalMinutes = 45, remainingMinutes = 15, elapsedMinutes = 30
        )
        val outcome = run("فاضل قد إيه في جلسة التركيز؟", store, executor, focus = focus)
        assertTrue(outcome is OrchestratorOutcome.Answered)
        val text = (outcome as OrchestratorOutcome.Answered).text
        assertTrue(text.contains("15 دقيقة"))
        assertTrue(text.contains("مراجعة فيزياء"))
        assertTrue(text.contains("استراحة"))
        assertTrue(executor.executed.isEmpty())
    }

    @Test fun focusStatusQueryWithNoSessionIsHonest() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("فاضل قد إيه في جلسة التركيز؟", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Answered)
        assertTrue((outcome as OrchestratorOutcome.Answered).text.contains("مفيش جلسة تركيز شغالة"))
    }

    @Test fun stopFocusRequestIsRefusedHonestly() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("وقّف جلسة التركيز", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Refused)
        assertTrue((outcome as OrchestratorOutcome.Refused).text.contains("مقفولة"))
        assertTrue(executor.executed.isEmpty())
    }

    // --- حذف جماعي: مرفوض دائمًا، ولا أداة له ---

    @Test fun bulkDeleteIsRefusedAndHasNoRegisteredTool() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("امسح كل مهام الأسبوع", store, executor)
        assertTrue(outcome is OrchestratorOutcome.NeedsConfirmation || outcome is OrchestratorOutcome.Refused)
        assertTrue(executor.executed.isEmpty())
        assertFalse(ToolRegistry.isRegistered("bulk_delete"))
        assertEquals(null, ToolRegistry.byId("bulk_delete"))
    }

    // --- خطط: يوم/أسبوع + تعارضات ---

    @Test fun dayPlanReflectsRealTasksAndDeadlines() {
        val store = FakeStore().also { it.reset() }
        store.tasks[1]?.dueAt = LocalDateTime.of(2026, 11, 30, 18, 0).atZone(zone).toInstant().toEpochMilli()
        val executor = FakeExecutor(store)
        val outcome = run("اعملي خطة اليوم", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Answered)
        val text = (outcome as OrchestratorOutcome.Answered).text
        assertTrue(text.contains("مراجعة فيزياء"))
        assertTrue(text.contains("حل واجب رياضيات"))
        assertTrue(text.contains("الفرضيات"))
        assertTrue(executor.executed.isEmpty())
        // الخطة اقتراح فقط: لا مهام جديدة ولا تغيير في المواعيد.
        assertEquals(2, store.tasks.size)
        assertEquals(null, store.tasks[2]?.dueAt)
    }

    @Test fun openTodayCommandIsNotSwallowedByDayPlanQuery() {
        val store = FakeStore().also { it.reset() }
        // أمر فتح صريح: Phase3 يتنحى (NotPhase3) فينفّذ المزود OpenToday.
        // قبل الإصلاح كان isDayPlanQuery يبتلع «افتح خطة اليوم» ويجيب
        // بنص الخطة، فلم يصل المزود أبدًا — فعل ميت.
        val open = AssistantPhase3Parser.parse(
            "افتح خطة اليوم", snapshot(store), taskDetails(store), habits(),
            null, emptyList(), today, zone, nowMillis
        )
        assertTrue(open is Phase3Parse.NotPhase3)
        // وسؤال بلا فعل فتح يبقى استعلام خطة يجيبه نص الخطة.
        val question = AssistantPhase3Parser.parse(
            "إيه خطة اليوم؟", snapshot(store), taskDetails(store), habits(),
            null, emptyList(), today, zone, nowMillis
        )
        assertTrue(question is Phase3Parse.Answered)
        assertTrue((question as Phase3Parse.Answered).text.contains("مراجعة فيزياء"))
    }

    @Test fun dayPlanSkipsRealCalendarEventsAndReportsOverload() {
        val store = FakeStore().also { it.reset() }
        // 3 مهام ثقيلة (120 دقيقة لكل منها) + حدث يحتل الصباح كله.
        store.tasks[1]?.plannedMinutes = 120
        store.tasks[2]?.plannedMinutes = 120
        store.tasks[3] = FakeTask("مراجعة كيمياء", dueAt = null, priorityLevel = 3, plannedMinutes = 120)
        val eventStart = LocalDateTime.of(2026, 11, 30, 9, 0).atZone(zone).toInstant().toEpochMilli()
        val eventEnd = LocalDateTime.of(2026, 11, 30, 17, 0).atZone(zone).toInstant().toEpochMilli()
        val events = listOf(StudyEvent(1, "محاضرة", "lecture", eventStart, eventEnd))
        val plan = AssistantPlanner.buildDayPlan(taskDetails(store), events, today, zone, nowMillis)
        // أول خانة تبدأ بعد انتهاء الحدث (17:00)، لا فوقه.
        assertTrue(plan.slots.isNotEmpty())
        assertTrue(plan.slots.first().startMillis >= eventEnd)
        // 360 دقيقة مطلوبة مقابل ~300 متاحة من 17:00 حتى 22:00 → تعارض.
        assertTrue(plan.conflicts.isNotEmpty())
        assertTrue(plan.unscheduled.isNotEmpty())
        assertTrue(plan.assumptions.isNotEmpty())
    }

    @Test fun weekPlanDistributesTasksAndFlagsOverloadedDays() {
        val store = FakeStore().also { it.reset() }
        val dec1Due = LocalDateTime.of(2026, 12, 1, 18, 0).atZone(zone).toInstant().toEpochMilli()
        // 4 مهام × 120 دقيقة (الحد الأقصى للخانة الواحدة) مستحقة 1 ديسمبر = 480 دقيقة.
        store.tasks[1]?.dueAt = dec1Due
        store.tasks[1]?.plannedMinutes = 120
        store.tasks[3] = FakeTask("مراجعة كيمياء", dueAt = dec1Due, priorityLevel = 3, plannedMinutes = 120)
        store.tasks[4] = FakeTask("مراجعة أحياء", dueAt = dec1Due, priorityLevel = 2, plannedMinutes = 120)
        store.tasks[5] = FakeTask("مراجعة رياضيات", dueAt = dec1Due, priorityLevel = 2, plannedMinutes = 120)
        val plan = AssistantPlanner.buildWeekPlan(taskDetails(store), today, zone, nowMillis)
        val dec1 = LocalDate.of(2026, 12, 1)
        assertTrue(plan.overloadedDays.contains(dec1))
        assertTrue(plan.conflicts.isNotEmpty())
        assertTrue(plan.assumptions.isNotEmpty())
        assertTrue(plan.taskTitlesPerDay[dec1]?.contains("مراجعة فيزياء") == true)
    }

    @Test fun habitDistributionSuggestionTargetsWeakHabitsFirst() {
        val text = AssistantPhase3Parser.suggestHabitDistribution(habits())
        assertTrue(text.contains("رياضة"))
        assertTrue(text.contains("الصبح"))
    }

    // --- سجل الأدوات + عدم التكرار ---

    @Test fun allPhase3ToolsAreRegisteredWithCorrectGates() {
        assertTrue(ToolRegistry.isRegistered("edit_task"))
        assertTrue(ToolRegistry.isRegistered("postpone_task"))
        assertTrue(ToolRegistry.isRegistered("delete_task"))
        assertTrue(ToolRegistry.isRegistered("split_task"))
        assertTrue(ToolRegistry.isRegistered("mark_habit_done"))
        assertTrue(ToolRegistry.byId("edit_task")!!.needsConfirmation)
        assertTrue(ToolRegistry.byId("delete_task")!!.needsConfirmation)
        assertTrue(ToolRegistry.byId("split_task")!!.needsConfirmation)
        assertFalse(ToolRegistry.byId("postpone_task")!!.needsConfirmation)
        assertFalse(ToolRegistry.byId("mark_habit_done")!!.needsConfirmation)
        assertTrue(ToolRegistry.byId("delete_task")!!.destructive)
    }

    @Test fun repeatedPostponeSubmissionExecutesOnlyOnce() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        // المنسّق واحد (كما في الشاشة — remember): حارس عدم التكرار يعيش فيه.
        val orchestrator = AssistantOrchestrator(executor)
        fun runOnce(requestId: String): OrchestratorOutcome = runBlocking {
            orchestrator.handle(
                OrchestratorRequest(
                    text = "أجّل مهمة مراجعة فيزياء لبكرة", snapshot = snapshot(store),
                    settings = AssistantSettings(), today = today, zone = zone,
                    requestId = requestId, taskDetails = taskDetails(store), habits = habits()
                ),
                localProvider()
            )
        }
        val first = runOnce("test-p3-dup")
        assertTrue(first is OrchestratorOutcome.Executed)
        val second = runOnce("test-p3-dup")
        assertEquals(first, second)
        assertEquals(1, executor.executed.filterIsInstance<AssistantAction.PostponeTask>().size)
    }

    @Test fun failedExecutionIsReportedHonestlyNotAsSuccess() {
        val store = FakeStore().also { it.reset() }
        val failing = object : AssistantToolExecutor {
            override suspend fun execute(action: AssistantAction): ToolResult = ToolResult.Failure
            override suspend fun verify(action: AssistantAction): Boolean = false
        }
        val outcome = runBlocking {
            AssistantOrchestrator(failing).handle(
                OrchestratorRequest(
                    text = "أجّل مهمة مراجعة فيزياء لبكرة", snapshot = snapshot(store),
                    settings = AssistantSettings(), today = today, zone = zone,
                    requestId = "test-p3-fail", taskDetails = taskDetails(store), habits = habits()
                ),
                localProvider()
            )
        }
        assertTrue(outcome is OrchestratorOutcome.Failed)
        assertEquals(null, store.tasks[1]?.dueAt)
    }

    @Test fun addTaskFromConversationAppearsInTaskList() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("ضيف مهمة مراجعة كيمياء بكرة الساعة 6", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertTrue(store.tasks.values.any { it.title == "مراجعة كيمياء" })
    }
}
