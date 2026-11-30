package com.focusstudy.poc

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات المرحلة 1 (v36) — عقل المساعد: الموجه، البوابة، سجل الأدوات،
 * المنسّق، مزود الذكاء الاصطناعي (واجهة فقط)، مزود السياق، سجل المحادثة،
 * وفهم «النهارده» و«الأسبوع الجاي» و«بعد أسبوع».
 *
 * كلها JVM نقية: المنسّق يأخذ رد المحرك كدالة ومنفذًا وهميًا، فيُختبَر
 * التنفيذ والتحقق والتأكيد وعدم التكرار بلا Android.
 */
class AssistantPhase1CoreTest {

    private val today = LocalDate.of(2026, 11, 30) // الاثنين
    private val zone = ZoneId.of("Africa/Cairo")

    private fun snapshot() = AssistantSnapshot(
        userName = "أحمد",
        wirdDoneToday = false,
        openTasks = listOf(
            AssistantTaskRef(1, "مراجعة فيزياء"),
            AssistantTaskRef(2, "حل واجب رياضيات")
        ),
        nextTaskTitle = "مراجعة فيزياء"
    )

    private fun route(text: String, snap: AssistantSnapshot = snapshot()): AssistantRoute {
        val classified = AssistantIntentClassifier.classify(
            AssistantEngine.normalizeArabic(text), snap, today, zone
        )
        return IntentRouter.route(text, classified)
    }

    private fun localProvider() = LocalOnlyAssistantProvider { req ->
        AssistantEngine.reply(req.text, req.snapshot, req.settings, req.facts, req.profileText, req.today, req.zone)
    }

    private class FakeExecutor(
        var executeResult: ToolResult = ToolResult.Success,
        var verifyResult: Boolean = true
    ) : AssistantToolExecutor {
        val executed = mutableListOf<AssistantAction>()
        var verifyCalls = 0
        override suspend fun execute(action: AssistantAction): ToolResult {
            executed += action
            return executeResult
        }

        override suspend fun verify(action: AssistantAction): Boolean {
            verifyCalls++
            return verifyResult
        }
    }

    private fun orchestrator(executor: FakeExecutor) = AssistantOrchestrator(executor)

    private fun request(
        text: String,
        executor: FakeExecutor,
        settings: AssistantSettings = AssistantSettings(),
        requestId: String = "test-req-1",
        confirmedAction: AssistantAction? = null,
        confirmedBulk: Boolean = false,
        snap: AssistantSnapshot = snapshot()
    ): OrchestratorOutcome = runBlocking {
        orchestrator(executor).handle(
            OrchestratorRequest(
                text = text, snapshot = snap, settings = settings,
                today = today, zone = zone, requestId = requestId,
                confirmedAction = confirmedAction, confirmedBulk = confirmedBulk
            ),
            localProvider()
        )
    }

    // ---- الموجه: عبارات البرومبت ----

    @Test
    fun reminderPhraseRoutesToReminder() {
        assertEquals(AssistantRoute.REMINDER, route("فكرني أراجع المحاضرة بكرة الساعة 6"))
    }

    @Test
    fun addTaskPhraseRoutesToCreate() {
        assertEquals(AssistantRoute.CREATE, route("ضيف مهمة أخلص التقرير قبل الخميس"))
    }

    @Test
    fun todayQueryRoutesToQuery() {
        assertEquals(AssistantRoute.QUERY, route("إيه اللي ورايا النهارده؟"))
    }

    @Test
    fun startFocusPhraseRoutesToCreate() {
        assertEquals(AssistantRoute.CREATE, route("ابدأ جلسة تركيز 25 دقيقة"))
    }

    @Test
    fun bulkDeleteRoutesToEdit() {
        assertEquals(AssistantRoute.EDIT, route("امسح كل مهام الأسبوع"))
    }

    @Test
    fun stopFocusRoutesToQuestion() {
        // STOP=(a) نهائي، أحمد 2026-11-30 12:52 «الغي زر إيقاف جلسة
        // التركيز»: العبارة سؤال يجيبه المنسّق بشرح، لا نية تنفيذية.
        assertEquals(AssistantRoute.QUESTION, route("وقّف جلسة التركيز"))
    }

    @Test
    fun splitRequestRoutesToPlanNotCreate() {
        // التقسيم إلى مهام فرعية عمل المرحلة 3 — لا يُنشئ شيئًا هنا.
        assertEquals(AssistantRoute.PLAN, route("قسم مذاكرة المادة على 3 أيام"))
    }

    @Test
    fun postponePhraseRoutesToEdit() {
        assertEquals(AssistantRoute.EDIT, route("أجل المهمة دي لبكرة"))
    }

    @Test
    fun habitsQueryRoutesToQuery() {
        assertEquals(AssistantRoute.QUERY, route("إيه العادات اللي لسه معملتهاش؟"))
    }

    @Test
    fun greetingRoutesToQuestion() {
        assertEquals(AssistantRoute.QUESTION, route("صباح الخير"))
    }

    @Test
    fun unknownInputRoutesToUnsupported() {
        assertEquals(AssistantRoute.UNSUPPORTED, route("بلا بلا بلا"))
    }

    // ---- المحلل: النهارده / الأسبوع الجاي / بعد أسبوع ----

    @Test
    fun alNahardaMeansToday() {
        val parsed = QuickCaptureParser.parse("راجع المحاضرة النهارده", today)
        assertEquals(today, parsed.date)
        assertEquals("راجع المحاضرة", parsed.title)
    }

    @Test
    fun nextWeekMeansNextMonday() {
        // الاثنين 2026-11-30 ← اثنين الأسبوع الجاي 2026-12-07.
        val parsed = QuickCaptureParser.parse("ابدأ المشروع الأسبوع الجاي", today)
        assertEquals(LocalDate.of(2026, 12, 7), parsed.date)
    }

    @Test
    fun nextWeekWithoutHamza() {
        val parsed = QuickCaptureParser.parse("سلم التقرير الاسبوع الجاي", today)
        assertEquals(LocalDate.of(2026, 12, 7), parsed.date)
    }

    @Test
    fun afterAWeekMeansPlusSevenDays() {
        val parsed = QuickCaptureParser.parse("سلم التقرير بعد أسبوع", today)
        assertEquals(today.plusDays(7), parsed.date)
    }

    @Test
    fun nextWeekStartFromSundayIsMonday() {
        assertEquals(
            LocalDate.of(2026, 11, 30),
            QuickCaptureParser.nextWeekStart(LocalDate.of(2026, 11, 29))
        )
    }

    // ---- المحرك: التذكير والنهارده ----

    @Test
    fun engineReminderCreatesTimedAddTaskAction() {
        val reply = AssistantEngine.reply(
            "فكرني أراجع المحاضرة بكرة الساعة 6", snapshot(), AssistantSettings(),
            emptyList(), "", today, zone
        )
        assertTrue(reply.action is AssistantAction.AddTask)
        val action = reply.action as AssistantAction.AddTask
        assertEquals("أراجع المحاضرة", action.title)
        val expectedDue = LocalDateTime.of(2026, 12, 1, 18, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedDue, action.dueAt)
    }

    @Test
    fun engineAnswersTodayQuestionWithTasks() {
        val reply = AssistantEngine.reply(
            "إيه اللي ورايا النهارده؟", snapshot(), AssistantSettings(),
            emptyList(), "", today, zone
        )
        assertTrue(reply.text.contains("مهام"))
        assertEquals(null, reply.action)
    }

    // ---- بوابة الصلاحيات ----

    @Test
    fun completeTaskWithoutConfirmationNeedsConfirmation() {
        val gate = AssistantPermissionGate.evaluate(
            ToolRegistry.COMPLETE_TASK, "تعليم مهمة «مراجعة فيزياء» كمنجزة", confirmed = false
        )
        assertTrue(gate is GateDecision.NeedsConfirmation)
        val needs = gate as GateDecision.NeedsConfirmation
        assertEquals("complete_task", needs.toolId)
        assertTrue(needs.details.contains("مراجعة فيزياء"))
    }

    @Test
    fun completeTaskWithConfirmationIsAllowed() {
        assertEquals(
            GateDecision.Allowed,
            AssistantPermissionGate.evaluate(ToolRegistry.COMPLETE_TASK, "تعليم مهمة «س» كمنجزة", confirmed = true)
        )
    }

    @Test
    fun addTaskExecutesWithoutConfirmation() {
        assertEquals(
            GateDecision.Allowed,
            AssistantPermissionGate.evaluate(ToolRegistry.ADD_TASK, "إضافة مهمة «س»", confirmed = false)
        )
    }

    @Test
    fun bulkDeleteWithoutConfirmationNeedsConfirmation() {
        val gate = AssistantPermissionGate.evaluateBulkDelete(confirmed = false, itemized = false)
        assertTrue(gate is GateDecision.NeedsConfirmation)
    }

    @Test
    fun bulkDeleteConfirmedWithoutItemizedListIsRefused() {
        val gate = AssistantPermissionGate.evaluateBulkDelete(confirmed = true, itemized = false)
        assertTrue(gate is GateDecision.Refused)
    }

    @Test
    fun bulkDeleteEvenItemizedIsRefusedInPhase1() {
        // لا توجد أداة حذف جماعي مسجلة في هذه المرحلة — يُحذف بالاسم واحدة واحدة.
        assertTrue(AssistantPermissionGate.evaluateBulkDelete(confirmed = true, itemized = true) is GateDecision.Refused)
    }

    // ---- سجل الأدوات: قائمة سماح فقط ----

    @Test
    fun allSixEngineActionsResolveToRegisteredTools() {
        val actions: List<AssistantAction> = listOf(
            AssistantAction.AddTask("س", null, null, Recurrence.NONE),
            AssistantAction.LogWird,
            AssistantAction.StartFocus(null, null, 25),
            AssistantAction.CompleteTask(1, "س"),
            AssistantAction.EditTask(1, "س", newTitle = "ص"),
            AssistantAction.PostponeTask(1, "س", 0L),
            AssistantAction.DeleteTask(1, "س"),
            AssistantAction.SplitTask(1, "س", listOf("أ", "ب")),
            AssistantAction.MarkHabitDone(1, "س", "2026-11-30"),
            AssistantAction.OpenQuran,
            AssistantAction.OpenToday
        )
        assertTrue(actions.all { ToolRegistry.resolve(it) != null })
        // المرحلة 1: 6 أدوات؛ المرحلة 3 أضافت 5 (تعديل/تأجيل/حذف/تقسيم/عادة) = 11.
        assertEquals(11, ToolRegistry.ALL.size)
    }

    @Test
    fun unregisteredToolsAreRefused() {
        assertFalse(ToolRegistry.isRegistered("stop_focus"))
        assertFalse(ToolRegistry.isRegistered("delete_all_tasks"))
        assertEquals(null, ToolRegistry.byId("stop_focus"))
    }

    // ---- المنسّق: التنفيذ والتحقق والتأكيد ----

    @Test
    fun orchestratorExecutesAddTaskAndVerifiesFromSource() {
        val executor = FakeExecutor()
        val outcome = request("ضيف مهمة أخلص التقرير قبل الخميس", executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertEquals(1, executor.executed.size)
        assertTrue(executor.executed.first() is AssistantAction.AddTask)
        assertEquals(1, executor.verifyCalls)
    }

    @Test
    fun orchestratorReportsFailureHonestlyWhenExecutionFails() {
        val executor = FakeExecutor(executeResult = ToolResult.Failure)
        val outcome = request("ضيف مهمة مراجعة فيزياء", executor)
        assertTrue(outcome is OrchestratorOutcome.Failed)
        val text = (outcome as OrchestratorOutcome.Failed).text
        assertTrue(text.contains("مشكلة"))
        assertFalse(text.contains("تم إضافة"))
    }

    @Test
    fun orchestratorReportsUnverifiedWhenReadBackFails() {
        val executor = FakeExecutor(verifyResult = false)
        val outcome = request("ضيف مهمة مراجعة فيزياء", executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        val executed = outcome as OrchestratorOutcome.Executed
        assertFalse(executed.verified)
        assertTrue(executed.text.contains("مش قادر أتأكد"))
        assertFalse(executed.text.contains("تم إضافة"))
    }

    @Test
    fun orchestratorRequiresConfirmationForCompleteTask() {
        val executor = FakeExecutor()
        val action = AssistantAction.CompleteTask(1, "مراجعة فيزياء")
        val first = request("خلصت مهمة مراجعة فيزياء", executor)
        assertTrue(first is OrchestratorOutcome.NeedsConfirmation)
        assertEquals(0, executor.executed.size)
        val second = request(
            "خلصت مهمة مراجعة فيزياء", executor,
            requestId = "test-req-2", confirmedAction = action
        )
        assertTrue(second is OrchestratorOutcome.Executed)
        assertTrue((second as OrchestratorOutcome.Executed).verified)
        assertEquals(1, executor.executed.size)
    }

    @Test
    fun orchestratorDoesNotReExecuteDuplicateRequestId() {
        val executor = FakeExecutor()
        val orch = AssistantOrchestrator(executor)
        val req = OrchestratorRequest(
            text = "ضيف مهمة مراجعة فيزياء", snapshot = snapshot(),
            settings = AssistantSettings(), today = today, zone = zone, requestId = "dup-1"
        )
        val first = runBlocking { orch.handle(req, localProvider()) }
        val second = runBlocking { orch.handle(req, localProvider()) }
        assertEquals(1, executor.executed.size)
        assertEquals(first, second)
    }

    @Test
    fun orchestratorRefusesBulkDeleteWithoutExecuting() {
        val executor = FakeExecutor()
        val first = request("امسح كل مهام الأسبوع", executor, requestId = "bulk-1")
        assertTrue(first is OrchestratorOutcome.NeedsConfirmation)
        assertEquals(0, executor.executed.size)
        val second = request(
            "امسح كل مهام الأسبوع", executor, requestId = "bulk-1", confirmedBulk = true
        )
        assertTrue(second is OrchestratorOutcome.Refused)
        assertEquals(0, executor.executed.size)
    }

    @Test
    fun orchestratorRefusesStopFocusWithoutExecuting() {
        val executor = FakeExecutor()
        val outcome = request("وقّف جلسة التركيز", executor)
        assertTrue(outcome is OrchestratorOutcome.Refused)
        assertTrue((outcome as OrchestratorOutcome.Refused).text.contains("مقفولة"))
        assertEquals(0, executor.executed.size)
    }

    @Test
    fun orchestratorRejectsBlankInput() {
        val executor = FakeExecutor()
        val outcome = request("   ", executor)
        assertTrue(outcome is OrchestratorOutcome.Refused)
        assertEquals(0, executor.executed.size)
    }

    @Test
    fun orchestratorRejectsOversizedInput() {
        val executor = FakeExecutor()
        val outcome = request("أ".repeat(2001), executor)
        assertTrue(outcome is OrchestratorOutcome.Refused)
        assertEquals(0, executor.executed.size)
    }

    @Test
    fun orchestratorRespectsExcludedMoneyCategory() {
        val executor = FakeExecutor()
        val settings = AssistantSettings(excludedContextCategories = setOf("money"))
        val outcome = request("صرفت كام النهاردة؟", executor, settings = settings)
        assertTrue(outcome is OrchestratorOutcome.Refused)
        assertTrue((outcome as OrchestratorOutcome.Refused).text.contains("الفلوس"))
        assertEquals(0, executor.executed.size)
    }

    @Test
    fun orchestratorFallsBackHonestlyWhenNoProvider() {
        val executor = FakeExecutor()
        val outcome = runBlocking {
            orchestrator(executor).handle(
                OrchestratorRequest(
                    text = "لخّص يومي", snapshot = snapshot(), settings = AssistantSettings(),
                    today = today, zone = zone, requestId = "noprovider-1"
                ),
                NoAiProvider()
            )
        }
        assertTrue(outcome is OrchestratorOutcome.Failed)
        assertTrue((outcome as OrchestratorOutcome.Failed).text.contains("مفيش مزود"))
        assertEquals(0, executor.executed.size)
    }

    @Test
    fun reminderPhraseCreatesTimedTaskThroughOrchestrator() {
        val executor = FakeExecutor()
        val outcome = request("فكرني أراجع المحاضرة بكرة الساعة 6", executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        val action = executor.executed.first() as AssistantAction.AddTask
        assertEquals("أراجع المحاضرة", action.title)
        val expectedDue = LocalDateTime.of(2026, 12, 1, 18, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedDue, action.dueAt)
    }

    @Test
    fun focusStartPhraseExecutesWithRequestedMinutes() {
        val executor = FakeExecutor()
        val outcome = request("ابدأ جلسة تركيز 25 دقيقة", executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        val action = executor.executed.first() as AssistantAction.StartFocus
        assertEquals(25, action.minutes)
        assertEquals(null, action.taskId)
    }

    @Test
    fun questionDoesNotExecuteAnything() {
        val executor = FakeExecutor()
        val outcome = request("إيه اللي ورايا النهارده؟", executor)
        assertTrue(outcome is OrchestratorOutcome.Answered)
        assertEquals(0, executor.executed.size)
    }

    // ---- مزود الذكاء الاصطناعي: واجهة فقط ----

    @Test
    fun localProviderDescribesItselfAsLocalRules() {
        val description = localProvider().describe()
        assertTrue(description.contains("محلي"))
        assertTrue(description.contains("بدون نموذج"))
        assertTrue(localProvider().isLocal)
    }

    @Test
    fun noProviderExplainsLimitsAndReturnsNull() {
        val provider = NoAiProvider()
        assertTrue(provider.isLocal)
        assertTrue(provider.describe().contains("مفيش مزود"))
        assertEquals(null, provider.reply(ProviderRequest("لخّص يومي", snapshot(), AssistantSettings(), emptyList(), "", today, zone)))
    }

    // ---- الإعدادات وسجل المحادثة ----

    @Test
    fun assistantSettingsDefaultsPreserveCurrentBehaviour() {
        val settings = AssistantSettings()
        assertTrue(settings.historySavingEnabled)
        assertTrue(settings.suggestionsEnabled)
        assertFalse(settings.aiProviderOptIn)
        assertTrue(settings.excludedContextCategories.isEmpty())
        assertEquals("default", settings.characterForm)
        assertEquals("medium", settings.characterMotionLevel)
    }

    @Test
    fun conversationRepositorySkipsSaveWhenHistorySavingOff() {
        var saved: List<AssistantChatMessage>? = null
        val repo = ConversationRepository(
            load = { emptyList() },
            save = { saved = it },
            clear = {}
        )
        val settings = AssistantSettings(historySavingEnabled = false)
        val message = AssistantChatMessage("user", "أهلًا", 1L)
        val next = repo.append(settings, emptyList(), message)
        assertEquals(listOf(message), next)
        assertEquals(null, saved)
    }

    @Test
    fun conversationRepositorySavesWhenHistorySavingOn() {
        var saved: List<AssistantChatMessage>? = null
        val repo = ConversationRepository(
            load = { emptyList() },
            save = { saved = it },
            clear = {}
        )
        val message = AssistantChatMessage("user", "أهلًا", 1L)
        val next = repo.append(AssistantSettings(), emptyList(), message)
        assertEquals(listOf(message), next)
        assertEquals(listOf(message), saved)
    }

    @Test
    fun conversationRepositoryClearCallsClear() {
        var cleared = false
        val repo = ConversationRepository(
            load = { emptyList() },
            save = {},
            clear = { cleared = true }
        )
        repo.clearHistory()
        assertTrue(cleared)
    }

    // ---- مزود السياق ----

    @Test
    fun scopeForTaskRequestIsTasksOnly() {
        val classified = AssistantIntentClassifier.classify(
            AssistantEngine.normalizeArabic("ضيف مهمة مراجعة فيزياء"), snapshot(), today, zone
        )
        assertEquals(
            ContextScope.TASKS_ONLY,
            ContextProvider.scopeFor("ضيف مهمة مراجعة فيزياء", IntentRouter.route("ضيف مهمة مراجعة فيزياء", classified))
        )
    }

    @Test
    fun scopeForBareAmbiguousIsFull() {
        assertEquals(ContextScope.FULL, ContextProvider.scopeFor("خلصت", AssistantRoute.EDIT))
    }

    @Test
    fun scopeForGeneralQuestionIsFull() {
        assertEquals(ContextScope.FULL, ContextProvider.scopeFor("لخّص يومي", AssistantRoute.QUERY))
    }

    @Test
    fun buildTasksSnapshotCountsTodayAndOverdue() {
        val zoneId = zone
        val now = LocalDateTime.of(2026, 11, 30, 12, 0).atZone(zoneId).toInstant().toEpochMilli()
        val todayLater = LocalDateTime.of(2026, 11, 30, 15, 0).atZone(zoneId).toInstant().toEpochMilli()
        val yesterday = LocalDateTime.of(2026, 11, 29, 9, 0).atZone(zoneId).toInstant().toEpochMilli()
        val tomorrow = LocalDateTime.of(2026, 12, 1, 9, 0).atZone(zoneId).toInstant().toEpochMilli()
        val tasks = listOf(
            ContextProvider.TaskSummary(1, "مهمة اليوم المفتوحة", todayLater, false, TaskStatus.TODO),
            ContextProvider.TaskSummary(2, "مهمة اليوم المنجزة", todayLater, true, TaskStatus.DONE),
            ContextProvider.TaskSummary(3, "مهمة متأخرة", yesterday, false, TaskStatus.TODO),
            ContextProvider.TaskSummary(4, "مهمة بكرة", tomorrow, false, TaskStatus.TODO)
        )
        val snap = ContextProvider.buildTasksSnapshot(tasks, "أحمد", today, zoneId, nowMillis = now)
        assertEquals(1, snap.openTasksToday)
        assertEquals(1, snap.doneTasksToday)
        assertEquals(1, snap.context.overdueCount)
        assertEquals("مهمة متأخرة", snap.nextTaskTitle)
        assertEquals(3, snap.openTasks.size)
    }

    // ---- الصياغة ----

    @Test
    fun composerPlanIntroFramesPlanAsSuggestion() {
        val intro = ResponseComposer.planIntro()
        assertTrue(intro.contains("مقترحة"))
        assertTrue(intro.contains("عدّل"))
    }

    @Test
    fun composerFailureNeverClaimsSuccess() {
        val text = ResponseComposer.executionFailed("إضافة مهمة «س»")
        assertFalse(text.contains("تم:"))
        assertTrue(text.contains("مشكلة"))
    }

    @Test
    fun orchestratorDescribeActionNamesTheTask() {
        val executor = FakeExecutor()
        val description = orchestrator(executor)
            .describeAction(AssistantAction.CompleteTask(1, "مراجعة فيزياء"))
        assertTrue(description.contains("مراجعة فيزياء"))
        assertNotEquals("", description)
    }
}
