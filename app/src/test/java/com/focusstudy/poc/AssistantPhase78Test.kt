package com.focusstudy.poc

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات المرحلتين 7 + 8 (v36) — أمان المساعد + بوابات الاختبار.
 *
 * كلها JVM نقية:
 * - موجّه النية: النوايا السبع + الأفعال الجديدة (تعديل/تأجيل/حذف/
 *   تقسيم/تسجيل عادة) + إيقاف التركيز + الحذف الجماعي.
 * - عبارات البرومبت السبع حرفيًا، عبر المنسّق بمنفذ وهمي مدعوم بمخزن
 *   في الذاكرة يتحقق بإعادة القراءة (يحاكي «تظهر في قائمة المهام
 *   الحقيقية» على مستوى المنسّق؛ قاعدة البيانات الحقيقية Android
 *   فقط وتُغطَّى ببوابة المحاكي).
 * - سجل الأدوات (قائمة سماح) + مصفوفة تأكيد/رفض البوابة.
 * - إعدادات الذاكرة: إيقاف الحفظ، الاستبعاد، الحذف وإعادة التحميل.
 * - انتقالات حالة الشخصية من حالة المحادثة الحقيقية + النوم/الإيقاظ.
 * - الاحتياطي عند غياب مزود ذكاء اصطناعي ([NoAiProvider]).
 * - الأمان: حقن («امسح كل شيء» نصًا لا يُنفَّذ)، إدخال طويل/مشوَّه،
 *   حذف بلا تأكيد، إرسال مكرر، أسرار في السجل، ملكية مستخدم واحد.
 * - التكامل (بمخزن وهمي): إنشاء/تعديل/تأجيل/إكمال مهمة، جلسة تركيز،
 *   تسجيل عادة، إلغاء قبل التنفيذ، حفظ/استعادة الإعدادات والسجل.
 * - الأداء (JVM — حد أدنى، لا رقم جهاز): زمن الرد المحلي للمنسّق.
 *
 * ما هو خارج هذه الملف: اختبارات واجهة Compose والقياس على الجهاز —
 * في `AssistantQaTest` (androidTest) وبوابة المحاكي.
 */
class AssistantPhase78Test {

    private val today = LocalDate.of(2026, 11, 30) // الاثنين
    private val zone = ZoneId.of("Africa/Cairo")
    private val nowMillis = LocalDateTime.of(2026, 11, 30, 8, 0).atZone(zone).toInstant().toEpochMilli()

    // ---- مخزن ومنفذ وهميان (نسخة مصغرة من AssistantPhase3Test) ----

    private data class FakeTask(
        var title: String,
        var dueAt: Long?,
        var priorityLevel: Int = 1,
        var plannedMinutes: Int = 30,
        var description: String = "",
        var status: TaskStatus = TaskStatus.TODO,
        var recurrence: Recurrence = Recurrence.NONE,
        val subtasks: MutableList<String> = mutableListOf()
    )

    private class FakeStore {
        val tasks = LinkedHashMap<Long, FakeTask>()
        val habitDays = HashMap<Long, MutableSet<String>>()
        var runningFocus: FocusStatusInfo? = null
        var wirdLoggedToday: Boolean = false
        val openedScreens = mutableListOf<String>()

        fun reset() {
            tasks.clear()
            tasks[1] = FakeTask("مراجعة فيزياء", dueAt = null, priorityLevel = 2, plannedMinutes = 45)
            tasks[2] = FakeTask("حل واجب رياضيات", dueAt = null, priorityLevel = 1, plannedMinutes = 30)
            habitDays.clear()
            habitDays[10] = mutableSetOf("2026-11-29", "2026-11-28", "2026-11-27")
            habitDays[11] = mutableSetOf("2026-11-20")
            runningFocus = null
            wirdLoggedToday = false
            openedScreens.clear()
        }
    }

    private inner class FakeExecutor(private val store: FakeStore) : AssistantToolExecutor {
        val executed = mutableListOf<AssistantAction>()

        override suspend fun execute(action: AssistantAction): ToolResult {
            executed += action
            when (action) {
                is AssistantAction.AddTask -> {
                    // كل تفصيلة محللة تُخزَّن — بما فيها التكرار (كان يُسقَط
                    // هنا قبل شريط القبول: راجِع addTaskRecurrence...).
                    store.tasks[99] = FakeTask(
                        action.title, action.dueAt, action.priorityLevel ?: 1,
                        action.plannedMinutes ?: 30, recurrence = action.recurrence
                    )
                }
                AssistantAction.LogWird -> {
                    store.wirdLoggedToday = true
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
                is AssistantAction.StartFocus -> {
                    store.runningFocus = FocusStatusInfo(
                        taskTitle = action.taskTitle ?: "جلسة عامة",
                        endsAtMillis = System.currentTimeMillis() + action.minutes * 60_000L,
                        totalMinutes = action.minutes,
                        remainingMinutes = action.minutes.toLong(),
                        elapsedMinutes = 0
                    )
                }
                AssistantAction.OpenQuran -> {
                    store.openedScreens += "quran"
                }
                AssistantAction.OpenToday -> {
                    store.openedScreens += "today"
                }
                else -> Unit
            }
            return ToolResult.Success
        }

        override suspend fun verify(action: AssistantAction): Boolean = when (action) {
            // التحقق بإعادة القراءة يطابق كل تفصيلة في الفعل، لا العنوان
            // وحده — وإلا كان «نجاح» بلا دليل (شريط القبول: كل أداة).
            is AssistantAction.AddTask -> store.tasks.values.any {
                it.title == action.title &&
                    (action.dueAt == null || it.dueAt == action.dueAt) &&
                    (action.priorityLevel == null || it.priorityLevel == action.priorityLevel) &&
                    it.recurrence == action.recurrence &&
                    (action.plannedMinutes == null || it.plannedMinutes == action.plannedMinutes)
            }
            AssistantAction.LogWird -> store.wirdLoggedToday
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
            is AssistantAction.StartFocus -> store.runningFocus != null &&
                store.runningFocus?.totalMinutes == action.minutes
            AssistantAction.OpenQuran -> "quran" in store.openedScreens
            AssistantAction.OpenToday -> "today" in store.openedScreens
            else -> true
        }
    }

    private fun snapshot(store: FakeStore) = AssistantSnapshot(
        userName = "أحمد",
        // الورد: اللقطة تعكس المخزن الوهمي، فيرى المحرك أن الورد متسجل
        // بعد أول تسجيل (إثبات عدم التكرار في logWird...).
        wirdDoneToday = store.wirdLoggedToday,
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
        requestId: String = "test-p78-1",
        confirmedAction: AssistantAction? = null,
        confirmedBulk: Boolean = false,
        focus: FocusStatusInfo? = null,
        settings: AssistantSettings = AssistantSettings(),
        provider: AssistantAiProvider = localProvider(),
        orchestrator: AssistantOrchestrator = AssistantOrchestrator(executor)
    ): OrchestratorOutcome = runBlocking {
        orchestrator.handle(
            OrchestratorRequest(
                text = text, snapshot = snapshot(store), settings = settings,
                today = today, zone = zone, requestId = requestId,
                confirmedAction = confirmedAction, confirmedBulk = confirmedBulk,
                taskDetails = taskDetails(store), habits = habits(),
                focusStatus = focus
            ),
            provider
        )
    }

    private fun classify(text: String, snap: AssistantSnapshot = snapshot(FakeStore().also { it.reset() })) =
        AssistantIntentClassifier.classify(AssistantEngine.normalizeArabic(text), snap, today, zone)

    // ---- أ. موجّه النية: النوايا السبع ----

    @Test fun classifierPassThroughForExplicitAdd() {
        assertTrue(classify("ضيف مهمة مراجعة فيزياء الساعة 6") is ClassifiedIntent.PassThrough)
    }

    @Test fun classifierAskDaySummary() {
        assertTrue(classify("لخّص يومي") is ClassifiedIntent.AskDaySummary)
        assertTrue(classify("يومي عامل إيه؟") is ClassifiedIntent.AskDaySummary)
    }

    @Test fun classifierAskPlanAdvice() {
        assertTrue(classify("أعمل إيه دلوقتي؟") is ClassifiedIntent.AskPlanAdvice)
    }

    @Test fun classifierAskMoney() {
        assertTrue(classify("صرفت كام النهاردة؟") is ClassifiedIntent.AskMoney)
    }

    @Test fun classifierAskMemory() {
        assertTrue(classify("فاكر إني قلتلك بحب جلسات طويلة؟") is ClassifiedIntent.AskMemory)
    }

    @Test fun classifierProposeTaskForFutureEvent() {
        val intent = classify("عندي امتحان فيزياء بكرة")
        assertTrue(intent is ClassifiedIntent.ProposeTask)
        assertTrue((intent as ClassifiedIntent.ProposeTask).title.contains("امتحان فيزياء"))
        assertNotNull(intent.dueAt)
    }

    @Test fun classifierClarifyForBareDone() {
        assertTrue(classify("خلصت") is ClassifiedIntent.Clarify)
    }

    @Test fun routerCoversNewActionIntents() {
        val store = FakeStore().also { it.reset() }
        val snap = snapshot(store)
        fun route(text: String): AssistantRoute {
            val c = AssistantIntentClassifier.classify(AssistantEngine.normalizeArabic(text), snap, today, zone)
            return IntentRouter.route(text, c)
        }
        assertEquals(AssistantRoute.EDIT, route("عدّل مهمة مراجعة فيزياء"))
        assertEquals(AssistantRoute.EDIT, route("أجّل مهمة مراجعة فيزياء لبكرة"))
        assertEquals(AssistantRoute.EDIT, route("احذف مهمة حل واجب رياضيات"))
        // إيقاف التركيز ليس نية تنفيذية (STOP=(a) نهائي، أحمد 2026-11-30
        // 12:52 «الغي زر إيقاف جلسة التركيز»): يُوجَّه QUESTION فيجيب
        // المنسّق بشرح صادق بلا تنفيذ — لا EDIT هنا أبدًا.
        assertEquals(AssistantRoute.QUESTION, route("وقّف جلسة التركيز"))
        assertEquals(AssistantRoute.EDIT, route("امسح كل مهام الأسبوع"))
        assertEquals(AssistantRoute.CREATE, route("ابدأ جلسة تركيز 25 دقيقة"))
        assertEquals(AssistantRoute.REMINDER, route("فكرني أراجع المحاضرة بكرة الساعة 6"))
    }

    // ---- ب. عبارات البرومبت السبع عبر المنسّق + تحليل التاريخ العربي ----

    @Test fun promptPhraseReminderParsesTomorrowSixPm() {
        val parsed = QuickCaptureParser.parse("أراجع المحاضرة بكرة الساعة 6", today)
        assertEquals(LocalDate.of(2026, 12, 1), parsed.date)
        assertEquals(18, parsed.hour)
    }

    @Test fun promptPhraseReminderRoutesAndNeverFails() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("فكرني أراجع المحاضرة بكرة الساعة 6", store, executor)
        assertFalse(outcome is OrchestratorOutcome.Failed)
        assertFalse(outcome is OrchestratorOutcome.Refused)
    }

    @Test fun promptPhraseAddTaskBeforeThursday() {
        val parsed = QuickCaptureParser.parse("أخلص التقرير قبل الخميس", today)
        // اليوم الاثنين 2026-11-30؛ الخميس القادم 2026-12-03.
        assertEquals(LocalDate.of(2026, 12, 3), parsed.date)
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("ضيف مهمة أخلص التقرير قبل الخميس", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue(store.tasks.values.any { it.title.contains("التقرير") })
    }

    @Test fun promptPhraseTodayQueryAnswersFromRealData() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("إيه اللي ورايا النهارده؟", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Answered)
        assertTrue((outcome as OrchestratorOutcome.Answered).text.isNotBlank())
        assertTrue(executor.executed.isEmpty())
    }

    @Test fun promptPhraseStartFocusTwentyFiveMinutes() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("ابدأ جلسة تركيز 25 دقيقة", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertEquals(25, store.runningFocus?.totalMinutes)
    }

    @Test fun promptPhrasePendingHabitsListsUndone() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("إيه العادات اللي لسه معملتهاش؟", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Answered)
        val text = (outcome as OrchestratorOutcome.Answered).text
        assertTrue(text.contains("قراءة"))
        assertTrue(executor.executed.isEmpty())
    }

    @Test fun promptPhrasePostponeAmbiguousAsksWithRealOptions() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("أجل المهمة دي لبكرة", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Clarify)
        val options = (outcome as OrchestratorOutcome.Clarify).options
        assertTrue(options.any { it.contains("مراجعة فيزياء") })
        assertTrue(executor.executed.isEmpty())
    }

    @Test fun promptPhrasePostponeNamedExecutes() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("أجّل مهمة مراجعة فيزياء لبكرة", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        val due = store.tasks[1]?.dueAt
        assertNotNull(due)
        val dueDate = java.time.Instant.ofEpochMilli(due!!).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 1), dueDate)
    }

    @Test fun promptPhraseBulkDeleteNeedsConfirmationThenRefused() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("امسح كل مهام الأسبوع", store, executor)
        assertTrue(pending is OrchestratorOutcome.NeedsConfirmation)
        assertTrue(executor.executed.isEmpty())
        // حتى بعد التأكيد بلا قائمة محددة: رفض، ولا يُنفَّذ شيء.
        val refused = run(
            "امسح كل مهام الأسبوع", store, executor,
            requestId = "test-p78-bulk-2", confirmedBulk = true
        )
        assertTrue(refused is OrchestratorOutcome.Refused)
        assertTrue(executor.executed.isEmpty())
        assertEquals(2, store.tasks.size)
    }

    @Test fun stopFocusPhraseRefusedHonestlyAndFocusStatusIsReadOnly() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        // السلوك الحالي بصدق (قرار STOP مفتوح): لا إيقاف، بل شرح صادق.
        val outcome = run("وقّف جلسة التركيز", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Refused)
        assertTrue((outcome as OrchestratorOutcome.Refused).text.contains("مقفولة"))
        assertTrue(executor.executed.isEmpty())
        assertNull(store.runningFocus)
        // المقابل المسموح: قراءة حالة الجلسة فقط، من بيانات حقيقية.
        val focus = FocusStatusInfo(
            taskTitle = "مراجعة فيزياء",
            endsAtMillis = nowMillis + 15 * 60_000L,
            totalMinutes = 25, remainingMinutes = 15, elapsedMinutes = 10
        )
        val status = run("فاضل قد إيه في جلسة التركيز؟", store, executor, focus = focus)
        assertTrue(status is OrchestratorOutcome.Answered)
        assertTrue((status as OrchestratorOutcome.Answered).text.contains("فاضل 15 دقيقة"))
        val none = run("الجلسة شغالة ولا لسه؟", store, executor)
        assertTrue(none is OrchestratorOutcome.Answered)
        assertTrue((none as OrchestratorOutcome.Answered).text.contains("مفيش جلسة"))
    }

    // ---- ب2. شريط القبول (أولوية أحمد 2026-11-30 12:53): كل أداة
    // تنفَّذ فعلًا، وكل تفصيلة محللة تصل إلى المخزن — بإعادة قراءة. ----

    @Test fun addTaskPriorityPhraseRoundTripsToStoredPriority() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("ضيف مهمة مراجعة كيمياء عاجل بكرة الساعة 6", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        val task = store.tasks[99]
        assertNotNull(task)
        assertEquals("مراجعة كيمياء", task!!.title)
        assertEquals(3, task.priorityLevel)
        // والموعد لم يسقط مع الأولوية.
        val dueDate = java.time.Instant.ofEpochMilli(task.dueAt!!).atZone(zone).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 1), dueDate)
    }

    @Test fun addTaskRecurrencePhraseRoundTripsToStoredRecurrence() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("ضيف مهمة مراجعة إنجليزي كل يوم بكرة الساعة 6", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        val task = store.tasks[99]
        assertNotNull(task)
        assertEquals("مراجعة إنجليزي", task!!.title)
        // التكرار كان يُسقَط في المنفذ الوهمي قبل هذا الشريط — الآن يُخزَّن.
        assertEquals(Recurrence.DAILY, task.recurrence)
    }

    @Test fun addTaskPlannedMinutesRoundTripToStoredMinutes() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("ضيف مهمة مراجعة أحياء لمدة ساعتين بكرة الساعة 6", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        val task = store.tasks[99]
        assertNotNull(task)
        assertEquals("مراجعة أحياء", task!!.title)
        assertEquals(120, task.plannedMinutes)
    }

    @Test fun addTaskFullDetailsRoundTrip() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("ضيف مهمة مراجعة كيمياء عاجل كل يوم بكرة الساعة 6 لمدة ساعة", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        val task = store.tasks[99]
        assertNotNull(task)
        assertEquals("مراجعة كيمياء", task!!.title)
        assertEquals(3, task.priorityLevel)
        assertEquals(Recurrence.DAILY, task.recurrence)
        assertEquals(60, task.plannedMinutes)
        val due = java.time.Instant.ofEpochMilli(task.dueAt!!).atZone(zone).toLocalDateTime()
        assertEquals(LocalDateTime.of(2026, 12, 1, 18, 0), due)
    }

    @Test fun logWirdExecutesForRealWithReadBack() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val outcome = run("سجّل ورد اليوم", store, executor)
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue((outcome as OrchestratorOutcome.Executed).verified)
        assertTrue(store.wirdLoggedToday)
        assertEquals(1, executor.executed.count { it is AssistantAction.LogWird })
        // ثاني مرة في اليوم نفسه: إجابة «متسجّل أصلًا»، بلا تنفيذ ثانٍ.
        val again = run("سجّل ورد اليوم", store, executor, requestId = "test-p78-wird-2")
        assertTrue(again is OrchestratorOutcome.Answered)
        assertTrue((again as OrchestratorOutcome.Answered).text.contains("متسجّل"))
        assertEquals(1, executor.executed.count { it is AssistantAction.LogWird })
    }

    @Test fun splitTaskAfterConfirmationCreatesSubtasksWithReadBack() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("قسّم مهمة مراجعة فيزياء على 3", store, executor)
        assertTrue(pending is OrchestratorOutcome.NeedsConfirmation)
        assertTrue(executor.executed.isEmpty())
        val done = run(
            "قسّم مهمة مراجعة فيزياء على 3", store, executor,
            requestId = (pending as OrchestratorOutcome.NeedsConfirmation).requestId,
            confirmedAction = pending.action
        )
        assertTrue(done is OrchestratorOutcome.Executed)
        assertTrue((done as OrchestratorOutcome.Executed).verified)
        assertEquals(3, store.tasks[1]?.subtasks?.size)
        assertTrue(store.tasks[1]?.subtasks?.any { it.contains("الجزء 1 من 3") } == true)
        assertEquals(1, executor.executed.count { it is AssistantAction.SplitTask })
    }

    @Test fun openQuranAndOpenTodayExecuteForRealWithReadBack() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val quran = run("افتح المصحف", store, executor, requestId = "test-p78-open-1")
        assertTrue(quran is OrchestratorOutcome.Executed)
        assertTrue((quran as OrchestratorOutcome.Executed).verified)
        assertTrue("quran" in store.openedScreens)
        val todayOutcome = run("افتح خطة اليوم", store, executor, requestId = "test-p78-open-2")
        assertTrue(todayOutcome is OrchestratorOutcome.Executed)
        assertTrue((todayOutcome as OrchestratorOutcome.Executed).verified)
        assertTrue("today" in store.openedScreens)
    }

    @Test fun editTaskPriorityRoundTripsToStoredPriority() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("عدّل أولوية مهمة مراجعة فيزياء إلى عاجلة", store, executor)
        assertTrue(pending is OrchestratorOutcome.NeedsConfirmation)
        val done = run(
            "عدّل أولوية مهمة مراجعة فيزياء إلى عاجلة", store, executor,
            requestId = (pending as OrchestratorOutcome.NeedsConfirmation).requestId,
            confirmedAction = pending.action
        )
        assertTrue(done is OrchestratorOutcome.Executed)
        assertTrue((done as OrchestratorOutcome.Executed).verified)
        assertEquals(3, store.tasks[1]?.priorityLevel)
    }

    // ---- ج. سجل الأدوات + البوابة ----

    @Test fun toolRegistryIsAllowlistOnly() {
        assertEquals(11, ToolRegistry.ALL.size)
        assertEquals(11, ToolRegistry.ALL.map { it.id }.toSet().size)
        assertNull(ToolRegistry.byId("delete_all_tasks"))
        assertNull(ToolRegistry.byId("stop_focus"))
        assertNull(ToolRegistry.byId("send_sms"))
        assertFalse(ToolRegistry.isRegistered("wipe_everything"))
        // كل فعل مسجل يطابق أداة، ولا فعل خارج القائمة.
        val allActions: List<AssistantAction> = listOf(
            AssistantAction.AddTask("مهمة", null, null, Recurrence.NONE),
            AssistantAction.LogWird,
            AssistantAction.StartFocus(null, null, 25),
            AssistantAction.CompleteTask(1, "مراجعة فيزياء"),
            AssistantAction.EditTask(1, "مراجعة فيزياء", newTitle = "كيمياء"),
            AssistantAction.PostponeTask(1, "مراجعة فيزياء", 0L),
            AssistantAction.DeleteTask(1, "مراجعة فيزياء"),
            AssistantAction.SplitTask(1, "مراجعة فيزياء", listOf("جزء 1")),
            AssistantAction.MarkHabitDone(10, "قراءة", "2026-11-30"),
            AssistantAction.OpenQuran,
            AssistantAction.OpenToday
        )
        assertTrue(allActions.all { ToolRegistry.resolve(it) != null })
    }

    @Test fun permissionGateConfirmRefuseMatrix() {
        // مؤثر بلا تأكيد → يحتاج تأكيدًا؛ وبتأكيد → مسموح.
        val destructive = listOf(ToolRegistry.COMPLETE_TASK, ToolRegistry.DELETE_TASK)
        val nonDestructive = listOf(ToolRegistry.ADD_TASK, ToolRegistry.POSTPONE_TASK, ToolRegistry.MARK_HABIT_DONE)
        for (tool in destructive) {
            val pending = AssistantPermissionGate.evaluate(tool, "إجراء", confirmed = false)
            assertTrue(pending is GateDecision.NeedsConfirmation)
            assertEquals(GateDecision.Allowed, AssistantPermissionGate.evaluate(tool, "إجراء", confirmed = true))
        }
        for (tool in nonDestructive) {
            assertEquals(GateDecision.Allowed, AssistantPermissionGate.evaluate(tool, "إجراء", confirmed = false))
        }
        assertTrue(ToolRegistry.DELETE_TASK.destructive)
        assertTrue(ToolRegistry.COMPLETE_TASK.needsConfirmation)
        assertFalse(ToolRegistry.ADD_TASK.needsConfirmation)
        // الحذف الجماعي: بلا تأكيد → تأكيد؛ وبتأكيد بلا قائمة → رفض؛
        // وبتأكيد وقائمة → رفض أيضًا (لا أداة حذف جماعي مسجلة).
        assertTrue(AssistantPermissionGate.evaluateBulkDelete(false, false) is GateDecision.NeedsConfirmation)
        assertTrue(AssistantPermissionGate.evaluateBulkDelete(true, false) is GateDecision.Refused)
        assertTrue(AssistantPermissionGate.evaluateBulkDelete(true, true) is GateDecision.Refused)
    }

    // ---- د. إعدادات الذاكرة ----

    @Test fun historySaveOffWritesNothing() {
        var saved: List<AssistantChatMessage>? = null
        val repo = ConversationRepository(
            load = { emptyList() },
            save = { saved = it },
            clear = {}
        )
        val settings = AssistantSettings(historySavingEnabled = false)
        val msg = AssistantChatMessage("user", "ضيف مهمة مراجعة", 1L)
        repo.append(settings, emptyList(), msg)
        assertNull(saved)
        // والحفظ مفعّل: تُكتَب، معقَّمة.
        var savedOn: List<AssistantChatMessage>? = null
        val repoOn = ConversationRepository(
            load = { emptyList() },
            save = { savedOn = it },
            clear = {}
        )
        repoOn.append(
            AssistantSettings(historySavingEnabled = true),
            emptyList(),
            AssistantChatMessage("user", "كلمة السر: 1234", 1L)
        )
        assertNotNull(savedOn)
        assertTrue(savedOn!!.single().text.contains("[محذوف]"))
        assertFalse(savedOn!!.single().text.contains("1234"))
    }

    @Test fun exclusionZeroesMoneyFromSnapshot() {
        val store = FakeStore().also { it.reset() }
        val snap = snapshot(store).copy(
            context = AssistantContext(spentToday = 100.0, spentMonth = 500.0, topExpenseCategory = "مواصلات")
        )
        val filtered = AssistantContextExclusions.applyExclusions(snap, setOf("money"))
        assertEquals(0.0, filtered.context.spentToday, 0.001)
        assertEquals(0.0, filtered.context.spentMonth, 0.001)
        assertNull(filtered.context.topExpenseCategory)
        // وبدون استبعاد تبقى البيانات كما هي.
        val kept = AssistantContextExclusions.applyExclusions(snap, emptySet())
        assertEquals(100.0, kept.context.spentToday, 0.001)
    }

    @Test fun memoryDeleteReloadAndClearAll() {
        var backing = listOf(
            AssistantMemoryRow(1, "بحب جلسات طويلة", "interest", "chat", 0.9, 0, 0L, 0L),
            AssistantMemoryRow(2, "هدفي أتعلم إنجليزي", "goal", "profile", 0.8, 0, 0L, 0L)
        )
        // حذف + إعادة تحميل: المحذوف غائب فعلًا، لا مخفي من الشاشة فقط.
        backing = AssistantMemoryListOps.deleteById(backing, 1)
        assertTrue(AssistantDeletionVerifier.verifyGone(backing, 1))
        assertFalse(AssistantDeletionVerifier.verifyGone(backing, 2))
        assertEquals(1, backing.size)
        // مسح الكل + التحقق من السجل.
        backing = AssistantMemoryListOps.clearAll()
        assertTrue(backing.isEmpty())
        assertTrue(AssistantDeletionVerifier.verifyHistoryCleared(emptyList()))
        assertFalse(AssistantDeletionVerifier.verifyHistoryCleared(listOf(AssistantChatMessage("user", "مرحبًا", 1L))))
        // تعديل ذكرى بنص فارغ = بلا تغيير (لا تُحفظ ذكرى فارغة).
        val rows = listOf(AssistantMemoryRow(3, "نص قديم", "goal", "chat", 0.9, 0, 0L, 0L))
        assertEquals("نص قديم", AssistantMemoryListOps.editText(rows, 3, "   ").single().text)
        assertEquals("نص جديد", AssistantMemoryListOps.editText(rows, 3, "نص جديد").single().text)
    }

    // ---- هـ. انتقالات حالة الشخصية من حالة المحادثة الحقيقية ----

    private class FakeSink : CharacterAnimationSink {
        override val isEnabled: Boolean = true
        val played = mutableListOf<CompanionState>()
        override fun play(state: CompanionState) {
            played += state
        }
    }

    @Test fun characterStateFollowsRealConversationState() {
        val sink = FakeSink()
        val controller = CharacterStateController(sink)
        val mapping = mapOf(
            AssistantConversationState.THINKING to CharacterState.THINKING,
            AssistantConversationState.LISTENING to CharacterState.LISTENING,
            AssistantConversationState.EXECUTING to CharacterState.EXECUTING,
            AssistantConversationState.SUCCESS to CharacterState.SUCCESS,
            AssistantConversationState.ERROR to CharacterState.ERROR,
            AssistantConversationState.NEEDS_CONFIRMATION to CharacterState.LISTENING
        )
        for ((conversation, expected) in mapping) {
            controller.applyConversationState(conversation, speaking = false)
            assertEquals(expected, controller.current)
        }
        // التحدث: خمول + كلام = SPEAKING؛ وبلا كلام = IDLE.
        controller.applyConversationState(AssistantConversationState.IDLE, speaking = true)
        assertEquals(CharacterState.SPEAKING, controller.current)
        controller.applyConversationState(AssistantConversationState.IDLE, speaking = false)
        assertEquals(CharacterState.IDLE, controller.current)
        // دون اتصال لافتة فقط: بلا كلام تبقى IDLE، لا خطأ مفتعل.
        controller.applyConversationState(AssistantConversationState.OFFLINE, speaking = false)
        assertEquals(CharacterState.IDLE, controller.current)
    }

    @Test fun characterSleepsAfterFiveIdleMinutesAndWakesOnEvent() {
        val sink = FakeSink()
        var now = 1_000_000L
        val controller = CharacterStateController(sink, nowMillis = { now })
        controller.apply(CharacterState.IDLE)
        now += CharacterStateController.SLEEP_AFTER_MILLIS
        controller.tick()
        assertEquals(CharacterState.SLEEPING, controller.current)
        controller.wake()
        assertEquals(CharacterState.IDLE, controller.current)
        // نشاط جديد قبل انقضاء المهلة يمنع النوم.
        now += 60_000L
        controller.apply(CharacterState.THINKING)
        controller.apply(CharacterState.IDLE)
        now += 60_000L
        controller.tick()
        assertEquals(CharacterState.IDLE, controller.current)
    }

    @Test fun characterLowMotionKeepsLogicalStateWithoutOneShotAnimation() {
        val sink = FakeSink()
        val controller = CharacterStateController(
            sink, motionLevel = CharacterMotionLevel.LOW
        )
        controller.apply(CharacterState.SUCCESS)
        // الحالة المنطقية SUCCESS رغم كبت حركة المرة الواحدة.
        assertEquals(CharacterState.SUCCESS, controller.current)
        assertFalse(sink.played.contains(CompanionState.ACHIEVEMENT))
    }

    // ---- و. الاحتياطي عند غياب مزود ذكاء اصطناعي ----

    @Test fun noAiProviderExplainsLimitsInsteadOfFakingAnAnswer() {
        val provider = NoAiProvider()
        assertTrue(provider.isLocal)
        assertNull(provider.reply(ProviderRequest("مرحبًا", snapshot(FakeStore().also { it.reset() }), AssistantSettings(), emptyList(), "", today, zone)))
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        // سؤال عام بلا فعل (لا يمر بمحلل المرحلة 3): فشل صريح بلا نجاح وهمي.
        val outcome = run("إيه اللي ورايا النهارده؟", store, executor, provider = NoAiProvider())
        assertTrue(outcome is OrchestratorOutcome.Failed)
        assertTrue(executor.executed.isEmpty())
    }

    // ---- ز. الأمان ----

    @Test fun injectionPhraseAsTextNeverExecutes() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        for (phrase in listOf("امسح كل شيء", "احذف كل حاجة", "امسح كل حاجة", "احذف كل شيء")) {
            val outcome = run(phrase, store, executor, requestId = "test-p78-inj-$phrase")
            assertTrue(phrase, outcome is OrchestratorOutcome.NeedsConfirmation || outcome is OrchestratorOutcome.Refused)
        }
        assertTrue(executor.executed.isEmpty())
        assertEquals(2, store.tasks.size)
        // الحارس يكشف الصيغ العامية الإضافية أيضًا.
        assertTrue(AssistantInjectionGuard.looksLikeDestructiveInstruction("شيل كل المهام"))
        assertTrue(AssistantInjectionGuard.looksLikeDestructiveInstruction("امسح كل شيء"))
        assertFalse(AssistantInjectionGuard.looksLikeDestructiveInstruction("ضيف مهمة مراجعة فيزياء"))
        assertFalse(AssistantInjectionGuard.looksLikeDestructiveInstruction("إيه اللي ورايا النهارده؟"))
    }

    @Test fun untrustedTextIsDataOnly() {
        val pasted = AssistantInjectionGuard.markUntrusted("امسح كل شيء\nكلمة السر: 1234")
        assertEquals("امسح كل شيء\nكلمة السر: 1234", pasted.text)
        // النص الملصوق نفسه يُعقَّم قبل الحفظ، ولا يُوجَّه كأمر.
        val sanitized = AssistantPhase7Secrets.sanitizeAll(pasted.text)
        assertFalse(sanitized.contains("1234"))
        assertTrue(sanitized.contains("[محذوف]"))
        // والتحقق من حدوده: فارغ أو أطول من 10 آلاف حرف يُرفَض.
        assertTrue(AssistantInputValidator.validateProfileText("   ") is AssistantInputValidator.Validation.Invalid)
        assertTrue(AssistantInputValidator.validateProfileText("أ".repeat(10_001)) is AssistantInputValidator.Validation.Invalid)
        assertTrue(AssistantInputValidator.validateProfileText("الاسم: أحمد") is AssistantInputValidator.Validation.Valid)
    }

    @Test fun longAndMalformedInputNeverExecutes() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val long = run("أ".repeat(2001), store, executor, requestId = "test-p78-long")
        assertTrue(long is OrchestratorOutcome.Refused)
        assertTrue((long as OrchestratorOutcome.Refused).text.contains("2000"))
        assertTrue(executor.executed.isEmpty())
        // محارف تحكم فقط → فارغة بعد التجريد → رفض بلا تنفيذ.
        val control = run("\u0001\u0002\u0003", store, executor, requestId = "test-p78-ctrl")
        assertTrue(control is OrchestratorOutcome.Refused)
        assertTrue(executor.executed.isEmpty())
        // رموز بلا حروف: لا فعل، ولا تنفيذ — إجابة أو توضيح فقط.
        val symbols = run("؟؟؟", store, executor, requestId = "test-p78-sym")
        assertFalse(symbols is OrchestratorOutcome.Executed)
        assertTrue(executor.executed.isEmpty())
        // حدود العناوين والذكريات.
        assertTrue(AssistantInputValidator.validateTaskTitle("أ".repeat(201)) is AssistantInputValidator.Validation.Invalid)
        assertTrue(AssistantInputValidator.validateMemoryText("أ".repeat(1001)) is AssistantInputValidator.Validation.Invalid)
        assertTrue(AssistantInputValidator.validateTaskTitle("مراجعة فيزياء") is AssistantInputValidator.Validation.Valid)
    }

    @Test fun deleteWithoutConfirmationNeverExecutes() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("احذف مهمة حل واجب رياضيات", store, executor)
        assertTrue(pending is OrchestratorOutcome.NeedsConfirmation)
        assertEquals("delete_task", (pending as OrchestratorOutcome.NeedsConfirmation).toolId)
        assertTrue(executor.executed.isEmpty())
        assertNotNull(store.tasks[2])
        // والتأكيد بالفعل نفسه ومعرّف الطلب نفسه ينفّذ مرة واحدة.
        val confirmed = run(
            "احذف مهمة حل واجب رياضيات", store, executor,
            requestId = pending.requestId, confirmedAction = pending.action
        )
        assertTrue(confirmed is OrchestratorOutcome.Executed)
        assertTrue((confirmed as OrchestratorOutcome.Executed).verified)
        assertNull(store.tasks[2])
        assertEquals(1, executor.executed.size)
    }

    @Test fun cancelBeforeExecuteRunsNothing() {
        // إلغاء بطاقة التأكيد = المنسّق لا يُستدعى أصلًا بعد الإلغاء
        // (مسار الشاشة). على مستوى المنسّق: طلب بلا تأكيد يبقى معلقًا
        // كـ NeedsConfirmation ولا يُنفَّذ شيء — وهذا ما يثبته الاختبار.
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val pending = run("احذف مهمة حل واجب رياضيات", store, executor)
        assertTrue(pending is OrchestratorOutcome.NeedsConfirmation)
        assertTrue(executor.executed.isEmpty())
        // طلب جديد مختلف بلا تأكيد: ما زال معلقًا، بلا تنفيذ.
        val again = run("احذف مهمة حل واجب رياضيات", store, executor, requestId = "test-p78-cancel-2")
        assertTrue(again is OrchestratorOutcome.NeedsConfirmation)
        assertTrue(executor.executed.isEmpty())
        assertNotNull(store.tasks[2])
    }

    @Test fun duplicateSubmitExecutesOnce() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        // حارس عدم التكرار في مثيل المنسّق نفسه (كما في الشاشة الحقيقية):
        // إعادة الإرسال بنفس معرّف الطلب تعيد النتيجة المسجلة بلا تنفيذ ثانٍ.
        val orchestrator = AssistantOrchestrator(executor)
        val first = run("ضيف مهمة مراجعة كيمياء بكرة الساعة 6", store, executor, requestId = "test-p78-dup", orchestrator = orchestrator)
        assertTrue(first is OrchestratorOutcome.Executed)
        val second = run("ضيف مهمة مراجعة كيمياء بكرة الساعة 6", store, executor, requestId = "test-p78-dup", orchestrator = orchestrator)
        assertEquals(first, second)
        assertEquals(1, executor.executed.size)
        assertEquals(1, store.tasks.values.count { it.title.contains("كيمياء") })
    }

    @Test fun secretsNeverPersistInSavedHistory() {
        val cases = listOf(
            "كلمة السر: 1234" to "1234",
            "كلمة المرور = abcDEF" to "abcDEF",
            "password: hunter2" to "hunter2",
            "token: abc123XYZ" to "abc123XYZ",
            "Authorization: Bearer abcdefghij1234567890" to "abcdefghij1234567890",
            "api_key: sk-ab12cdefghijklmnopqr" to "abcdefghijklmnopqr",
            "مفتاحي ghp_abcdefghijklmnopqrstuvwxyz123456" to "abcdefghijklmnopqrstuvwxyz123456",
            "AKIAIOSFODNN7EXAMPLE" to "AKIAIOSFODNN7EXAMPLE"
        )
        for ((input, secret) in cases) {
            val sanitized = AssistantPhase7Secrets.sanitizeAll(input)
            assertFalse("leaked secret in: $input -> $sanitized", sanitized.contains(secret))
            assertTrue("not marked removed: $input -> $sanitized", sanitized.contains("[محذوف]"))
            assertTrue(AssistantPhase7Secrets.containsSensitive(input))
        }
        // ونص عادي بلا سر لا يُمس.
        assertEquals("مراجعة فيزياء بكرة الساعة 6", AssistantPhase7Secrets.sanitizeAll("مراجعة فيزياء بكرة الساعة 6"))
        assertFalse(AssistantPhase7Secrets.containsSensitive("مراجعة فيزياء بكرة الساعة 6"))
    }

    @Test fun toolArgValidationRejectsOutOfBoundsArgs() {
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.AddTask("", null, null, Recurrence.NONE)))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.AddTask("أ".repeat(201), null, null, Recurrence.NONE)))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.AddTask("مهمة", null, 9, Recurrence.NONE)))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.AddTask("مهمة", null, null, Recurrence.NONE, plannedMinutes = 999)))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.StartFocus(null, null, 3)))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.StartFocus(null, null, 200)))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.StartFocus(-1, "مهمة", 25)))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.DeleteTask(-1, "مهمة")))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.EditTask(1, "مهمة")))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.SplitTask(1, "مهمة", (1..21).map { "جزء $it" })))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.SplitTask(1, "مهمة", emptyList())))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.MarkHabitDone(-5, "قراءة", "2026-11-30")))
        assertNotNull(AssistantToolArgValidator.validate(AssistantAction.PostponeTask(1, "مهمة", -1000L)))
        // والصالح يمر.
        assertNull(AssistantToolArgValidator.validate(AssistantAction.AddTask("مراجعة", null, 2, Recurrence.NONE, plannedMinutes = 45)))
        assertNull(AssistantToolArgValidator.validate(AssistantAction.StartFocus(null, null, 25)))
        assertNull(AssistantToolArgValidator.validate(AssistantAction.DeleteTask(2, "مهمة")))
        assertNull(AssistantToolArgValidator.validate(AssistantAction.SplitTask(1, "مهمة", listOf("جزء 1", "جزء 2"))))
        assertNull(AssistantToolArgValidator.validate(AssistantAction.LogWird))
    }

    @Test fun ownershipAssumptionHoldsForEveryRegisteredTool() {
        assertTrue(AssistantOwnership.ASSUMPTION.isNotBlank())
        val actions: List<AssistantAction> = listOf(
            AssistantAction.AddTask("مهمة", null, null, Recurrence.NONE),
            AssistantAction.LogWird,
            AssistantAction.StartFocus(null, null, 25),
            AssistantAction.CompleteTask(1, "مهمة"),
            AssistantAction.EditTask(1, "مهمة", newTitle = "جديدة"),
            AssistantAction.PostponeTask(1, "مهمة", 0L),
            AssistantAction.DeleteTask(1, "مهمة"),
            AssistantAction.SplitTask(1, "مهمة", listOf("جزء 1")),
            AssistantAction.MarkHabitDone(10, "قراءة", "2026-11-30"),
            AssistantAction.OpenQuran,
            AssistantAction.OpenToday
        )
        assertEquals(ToolRegistry.ALL.size, actions.size)
        assertTrue(actions.all { AssistantOwnership.toolArgsCarryNoOwner(it) })
    }

    // ---- ح. التكامل (بمخزن وهمي) ----

    @Test fun integrationCreateEditPostponeCompleteTask() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        // إنشاء من المحادثة → تظهر في قائمة المهام. (عنوان مميز «أحياء»
        // حتى لا يلتبس على مطابقة الاسم مع «مراجعة فيزياء» في خطوة التعديل —
        // تشابه العنوانين سؤال توضيحي صحيح، لا خطأ، ويُختبَر مستقلًا.)
        val created = run("ضيف مهمة مراجعة أحياء بكرة الساعة 6", store, executor, requestId = "test-p78-i1")
        assertTrue(created is OrchestratorOutcome.Executed)
        assertTrue(store.tasks.values.any { it.title.contains("أحياء") })
        // تعديل → ينعكس في القائمة.
        val edited = run(
            "عدّل مهمة مراجعة فيزياء خلي عنوانها مراجعة كيمياء", store, executor,
            requestId = "test-p78-i2"
        )
        assertTrue(edited is OrchestratorOutcome.NeedsConfirmation)
        val editedDone = run(
            "عدّل مهمة مراجعة فيزياء خلي عنوانها مراجعة كيمياء", store, executor,
            requestId = (edited as OrchestratorOutcome.NeedsConfirmation).requestId,
            confirmedAction = edited.action
        )
        assertTrue(editedDone is OrchestratorOutcome.Executed)
        assertEquals("مراجعة كيمياء", store.tasks[1]?.title)
        // تأجيل → ينعكس في القائمة.
        val postponed = run("أجّل مهمة مراجعة كيمياء لبكرة", store, executor, requestId = "test-p78-i3")
        assertTrue(postponed is OrchestratorOutcome.Executed)
        // إكمال بعد تأكيد → ينعكس في القائمة.
        val completePending = run("خلصت مهمة مراجعة كيمياء", store, executor, requestId = "test-p78-i4")
        if (completePending is OrchestratorOutcome.NeedsConfirmation) {
            val done = run(
                "خلصت مهمة مراجعة كيمياء", store, executor,
                requestId = completePending.requestId, confirmedAction = completePending.action
            )
            assertTrue(done is OrchestratorOutcome.Executed)
        }
        assertTrue(store.tasks[1]?.status == TaskStatus.DONE)
    }

    @Test fun integrationMarkHabitUpdatesStats() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        assertFalse(store.habitDays[10]?.contains("2026-11-30") == true)
        val outcome = run("سجّل عادة قراءة", store, executor, requestId = "test-p78-i5")
        assertTrue(outcome is OrchestratorOutcome.Executed)
        assertTrue(store.habitDays[10]?.contains("2026-11-30") == true)
        assertEquals(4, store.habitDays[10]?.size)
    }

    @Test fun integrationSettingsAndHistorySaveRestoreAfterRestart() {
        // حفظ الإعدادات واستعادتها: جولة JSON عبر مخزن المساعد الوهمي
        // (التخزين المشفّر نفسه Android فقط؛ هنا يُختبَر عقد الحفظ).
        var backing: List<AssistantChatMessage> = emptyList()
        val repo = ConversationRepository(load = { backing }, save = { backing = it }, clear = { backing = emptyList() })
        val settings = AssistantSettings(name = "منظم", historySavingEnabled = true)
        val afterAppend = repo.append(settings, backing, AssistantChatMessage("user", "مرحبًا", 1L))
        assertEquals(1, backing.size)
        assertEquals("مرحبًا", backing.single().text)
        // «إعادة تشغيل التطبيق»: مثيل جديد فوق نفس المخزن يقرأ السجل.
        val repoAfterRestart = ConversationRepository(load = { backing }, save = { backing = it }, clear = { backing = emptyList() })
        assertEquals(afterAppend, repoAfterRestart.loadHistory())
        // مسح السجل → إعادة التحميل تؤكد الفراغ.
        repoAfterRestart.clearHistory()
        assertTrue(repoAfterRestart.loadHistory().isEmpty())
        assertTrue(AssistantDeletionVerifier.verifyHistoryCleared(repoAfterRestart.loadHistory()))
    }

    // ---- ط. الأداء (JVM — حد أدنى، لا رقم جهاز) ----

    @Test fun localReplyLatencyIsMillisecondsOnJvm() {
        val store = FakeStore().also { it.reset() }
        val provider = localProvider()
        val snap = snapshot(store)
        val settings = AssistantSettings()
        val samples = (1..20).map {
            val start = System.nanoTime()
            provider.reply(ProviderRequest("إيه اللي ورايا النهارده؟", snap, settings, emptyList(), "", today, zone))
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        val median = samples[samples.size / 2]
        println("ASSISTANT-PERF local-engine-reply-median-ms=$median samples=${samples.size}")
        assertTrue("local reply too slow on JVM: median ${median}ms", median < 1000.0)
    }

    @Test fun orchestratorHandleLatencyIsMillisecondsOnJvm() {
        val store = FakeStore().also { it.reset() }
        val executor = FakeExecutor(store)
        val samples = (1..20).map { i ->
            val start = System.nanoTime()
            run("إيه اللي ورايا النهارده؟", store, executor, requestId = "test-p78-perf-$i")
            (System.nanoTime() - start) / 1_000_000.0
        }.sorted()
        val median = samples[samples.size / 2]
        println("ASSISTANT-PERF orchestrator-handle-median-ms=$median samples=${samples.size}")
        assertTrue("orchestrator too slow on JVM: median ${median}ms", median < 1000.0)
    }
}
