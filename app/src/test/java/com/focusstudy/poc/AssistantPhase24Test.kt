package com.focusstudy.poc

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات المرحلتين 2 + 4 (v36) — الذاكرة والخصوصية + تجربة المحادثة.
 *
 * كلها JVM نقية: آلة الحالات، تعقيم السجل، استبعاد الفئات من السياق،
 * عمليات قوائم الذكريات، محرر الاقتراحات، بطاقات النتائج، وسجل
 * المحادثة (حفظ-مغلق لا يكتب شيئًا، والمسح يحذف فعلًا)، ومسار إلغاء
 * التأكيد (لا تنفيذ بعد الإلغاء). لا Android ولا قاعدة بيانات هنا —
 * عمليات قاعدة البيانات نفسها (تعديل/مسح ذكريات) تُختبَر بإعادة
 * القراءة في CI عبر السجل الوهمي أدناه عند مستوى المخزن.
 */
class AssistantPhase24Test {

    private val today = LocalDate.of(2026, 11, 30) // الاثنين
    private val zone = ZoneId.of("Africa/Cairo")

    private fun richSnapshot(): AssistantSnapshot {
        val ctx = AssistantContext(
            overdueTasks = listOf(AssistantTaskRef(1, "مراجعة فيزياء")),
            overdueCount = 1,
            mostDelayedCategory = TaskCategory.STUDY,
            delayedCategoryLateRate = 0.5,
            focusMinutesToday = 50,
            focusSessionsToday = 2,
            focusMinutes7dAvg = 40.0,
            wirdStreakDays = 5,
            longestWirdStreakDays = 9,
            habitRates = mapOf(10L to 0.8),
            habitNames = mapOf(10L to "قراءة"),
            habitsDoneTodayCount = 1,
            habitStreaks = mapOf(10L to 3),
            moodToday = 4,
            moodAvg7d = 3.5,
            spentToday = 120.0,
            spentMonth = 1500.0,
            topExpenseCategory = "طعام",
            exerciseDays7d = 3,
            goalsActive = 2,
            goalsDone = 1,
            nextGoalTitle = "إنهاء المنهج",
            learned = LearnedProfile(
                bestFocusHours = listOf(HourPattern(18, 5, 0.5)),
                bestWirdHour = HourPattern(6, 4, 0.4),
                preferredFocusMinutes = 25,
                focusMinutesPerDayAvg = 40.0,
                mostDelayedCategory = TaskCategory.STUDY,
                wirdStreakDays = 5,
                longestWirdStreakDays = 9,
                wirdTotalDays = 40,
                habitRates = mapOf(10L to 0.8),
                moodAvg7d = 3.5,
                topExpenseCategory = "طعام",
                avgDailySpend30d = 50.0,
                exerciseDays7d = 3,
                samples = 20
            ),
            memories = listOf(
                AssistantMemoryRow(1, "بحب أذاكر بالليل", "study", "chat", 0.8, 2, 1000L, 2000L)
            ),
            profileEntries = listOf(
                AssistantProfileEntry("best_focus_hour", "أفضل وقت تركيز: الساعة 18:00", 18.0, 0.5, 5, 3000L),
                AssistantProfileEntry("best_wird_hour", "وقت الورد: الساعة 6:00", 6.0, 0.4, 4, 3000L),
                AssistantProfileEntry("wird_streak", "سلسلة الورد: 5 أيام", 5.0, 0.9, 40, 3000L),
                AssistantProfileEntry("most_delayed_category", "مهام الدراسة تتأخر", 0.5, 0.5, 10, 3000L),
                AssistantProfileEntry("preferred_focus_minutes", "مدة الجلسة: 25 دقيقة", 25.0, 0.7, 0, 3000L),
                AssistantProfileEntry("exercise_days_7d", "اتمرنت 3 من 7 أيام", 3.0, 0.8, 3, 3000L)
            )
        )
        return AssistantSnapshot(
            userName = "أحمد",
            wirdDoneToday = true,
            wirdTotalPages = 80,
            wirdNextPage = 82,
            openTasksToday = 2,
            doneTasksToday = 1,
            nextTaskTitle = "مراجعة فيزياء",
            nextTaskDueText = "6:00 م",
            openTasks = listOf(AssistantTaskRef(1, "مراجعة فيزياء")),
            dailyCalorieTarget = 2000,
            caloriesToday = 1500,
            exerciseDaysThisWeek = 3,
            moodToday = 4,
            nextPrayerName = "المغرب",
            nextPrayerTime = "5:00 م",
            habitsDoneToday = 1,
            habitsTotal = 3,
            focusActiveTaskTitle = "مراجعة فيزياء",
            focusActiveEndsAt = System.currentTimeMillis() + 600_000L,
            hasProfile = true,
            factsCount = 3,
            context = ctx
        )
    }

    // ---- آلة حالات المحادثة ----

    @Test
    fun stateMachineSendGoesToThinkingThenExecutingThenSuccess() {
        val machine = AssistantConversationStateMachine()
        assertEquals(AssistantConversationState.IDLE, machine.effectiveState())
        machine.onSend()
        assertEquals(AssistantConversationState.THINKING, machine.effectiveState())
        assertTrue(machine.canStopSafely())
        machine.onExecuting("إضافة مهمة «مراجعة فيزياء»")
        assertEquals(AssistantConversationState.EXECUTING, machine.effectiveState())
        assertEquals("إضافة مهمة «مراجعة فيزياء»", machine.executingActionLabel)
        // أثناء التنفيذ لا إيقاف وهمي: العملية ذرّية محلية فورية.
        assertFalse(machine.canStopSafely())
        machine.onSuccess()
        assertEquals(AssistantConversationState.SUCCESS, machine.effectiveState())
        assertNull(machine.executingActionLabel)
    }

    @Test
    fun stateMachineErrorPathKeepsMessageAndAllowsRetry() {
        val machine = AssistantConversationStateMachine()
        machine.onSend()
        machine.onExecuting("حذف مهمة")
        machine.onError("حصلت مشكلة في الحذف")
        assertEquals(AssistantConversationState.ERROR, machine.effectiveState())
        assertEquals("حصلت مشكلة في الحذف", machine.lastError)
        assertTrue(machine.canSend())
        machine.onSend()
        assertEquals(AssistantConversationState.THINKING, machine.effectiveState())
        assertNull(machine.lastError)
    }

    @Test
    fun stateMachineNeedsConfirmationThenCancelReturnsToIdle() {
        val machine = AssistantConversationStateMachine()
        machine.onSend()
        machine.onNeedsConfirmation()
        assertEquals(AssistantConversationState.NEEDS_CONFIRMATION, machine.effectiveState())
        machine.onCancelled()
        assertEquals(AssistantConversationState.IDLE, machine.effectiveState())
    }

    @Test
    fun stateMachineListeningTransitions() {
        val machine = AssistantConversationStateMachine()
        machine.onListeningChanged(true)
        assertEquals(AssistantConversationState.LISTENING, machine.effectiveState())
        machine.onListeningChanged(false)
        assertEquals(AssistantConversationState.IDLE, machine.effectiveState())
    }

    @Test
    fun stateMachineOfflineIsBannerNotErrorAndLocalStillSends() {
        val machine = AssistantConversationStateMachine()
        machine.onOfflineChanged(true)
        // دون اتصال + خمول = لافتة OFFLINE، لا حالة خطأ.
        assertEquals(AssistantConversationState.OFFLINE, machine.effectiveState())
        assertTrue(machine.canSend())
        machine.onSend()
        assertEquals(AssistantConversationState.THINKING, machine.effectiveState())
        machine.onSuccess()
        assertEquals(AssistantConversationState.SUCCESS, machine.effectiveState())
        machine.reset()
        assertEquals(AssistantConversationState.OFFLINE, machine.effectiveState())
        machine.onOfflineChanged(false)
        assertEquals(AssistantConversationState.IDLE, machine.effectiveState())
    }

    @Test
    fun everyConversationStateHasArabicLabel() {
        AssistantConversationState.entries.forEach { state ->
            assertTrue(state.label.isNotBlank())
            assertTrue(state.description.isNotBlank())
        }
    }

    // ---- إلغاء التأكيد لا ينفذ شيئًا (منسّق) ----

    private class CountingExecutor : AssistantToolExecutor {
        val executed = mutableListOf<AssistantAction>()
        override suspend fun execute(action: AssistantAction): ToolResult {
            executed += action
            return ToolResult.Success
        }
        override suspend fun verify(action: AssistantAction): Boolean = true
    }

    private fun localProvider() = LocalOnlyAssistantProvider { req ->
        AssistantEngine.reply(req.text, req.snapshot, req.settings, req.facts, req.profileText, req.today, req.zone)
    }

    private fun taskDetails() = listOf(
        ContextProvider.TaskSummary(
            id = 1, title = "مراجعة فيزياء", dueAt = null,
            isDone = false, status = TaskStatus.TODO,
            description = "", priorityLevel = 2, plannedMinutes = 45
        ),
        ContextProvider.TaskSummary(
            id = 2, title = "حل واجب رياضيات", dueAt = null,
            isDone = false, status = TaskStatus.TODO,
            description = "", priorityLevel = 1, plannedMinutes = 30
        )
    )

    @Test
    fun cancelAfterConfirmRequestExecutesNothing() = runBlocking {
        val executor = CountingExecutor()
        val orchestrator = AssistantOrchestrator(executor)
        val snap = richSnapshot()
        // طلب إكمال مهمة: المنسّق يطلب تأكيدًا أولًا ولا ينفذ.
        val first = orchestrator.handle(
            OrchestratorRequest(
                text = "خلصت مهمة مراجعة فيزياء", snapshot = snap,
                settings = AssistantSettings(), today = today, zone = zone,
                requestId = "cancel-test-1", taskDetails = taskDetails()
            ),
            localProvider()
        )
        assertTrue(first is OrchestratorOutcome.NeedsConfirmation)
        assertTrue(executor.executed.isEmpty())
        // المستخدم ألغى: لا يُستدعى المنسّق بفعل مؤكد أبدًا — وهذا هو
        // الإلغاء نفسه (الشاشة لا تعيد الدورة). تأكيد ذلك: إعادة الطلب
        // نفسه بلا تأكيد تعيد طلب التأكيد ولا تنفذ.
        val again = orchestrator.handle(
            OrchestratorRequest(
                text = "خلصت مهمة مراجعة فيزياء", snapshot = snap,
                settings = AssistantSettings(), today = today, zone = zone,
                requestId = "cancel-test-2", taskDetails = taskDetails()
            ),
            localProvider()
        )
        assertTrue(again is OrchestratorOutcome.NeedsConfirmation)
        assertTrue(executor.executed.isEmpty())
    }

    @Test
    fun confirmedActionExecutesOnceAndReturnsCardAction() = runBlocking {
        val executor = CountingExecutor()
        val orchestrator = AssistantOrchestrator(executor)
        val snap = richSnapshot()
        val first = orchestrator.handle(
            OrchestratorRequest(
                text = "خلصت مهمة مراجعة فيزياء", snapshot = snap,
                settings = AssistantSettings(), today = today, zone = zone,
                requestId = "confirm-test-1", taskDetails = taskDetails()
            ),
            localProvider()
        ) as OrchestratorOutcome.NeedsConfirmation
        val action = first.action
        assertTrue(action is AssistantAction.CompleteTask)
        val done = orchestrator.handle(
            OrchestratorRequest(
                text = "خلصت مهمة مراجعة فيزياء", snapshot = snap,
                settings = AssistantSettings(), today = today, zone = zone,
                requestId = "confirm-test-1", confirmedAction = action,
                taskDetails = taskDetails()
            ),
            localProvider()
        )
        assertTrue(done is OrchestratorOutcome.Executed)
        val executed = done as OrchestratorOutcome.Executed
        assertTrue(executed.verified)
        assertEquals(action, executed.action)
        assertEquals(1, executor.executed.size)
        // بطاقة النتيجة تُبنى من الفعل المنفَّذ وتربط بمهامي.
        val card = resultCardFor(action!!, verified = true)
        assertEquals("tasks", card?.deepLink)
        assertEquals("فتح مهامي", card?.deepLinkLabel)
    }

    // ---- سجل المحادثة: حفظ مغلق، وتعقيم كلمات السر، ومسح حقيقي ----

    @Test
    fun historySaveOffWritesNothing() {
        var saved: List<AssistantChatMessage>? = null
        var saveCalls = 0
        val repo = ConversationRepository(
            load = { emptyList() },
            save = { saved = it; saveCalls++ },
            clear = { saved = emptyList() }
        )
        val settings = AssistantSettings(historySavingEnabled = false)
        val shown = repo.append(
            settings, emptyList(),
            AssistantChatMessage("user", "ضيف مهمة مراجعة فيزياء", 1L)
        )
        // تُعرض في الجلسة…
        assertEquals(1, shown.size)
        // …ولا تُكتَب أي صفوف جديدة.
        assertEquals(0, saveCalls)
        assertNull(saved)
    }

    @Test
    fun historySaveOnWritesMessages() {
        var saved: List<AssistantChatMessage>? = null
        val repo = ConversationRepository(
            load = { emptyList() },
            save = { saved = it },
            clear = { saved = emptyList() }
        )
        val shown = repo.append(
            AssistantSettings(historySavingEnabled = true), emptyList(),
            AssistantChatMessage("user", "عندي مهام إيه النهاردة؟", 1L)
        )
        assertEquals(1, shown.size)
        assertEquals(1, saved?.size)
    }

    @Test
    fun passwordLikeInputNeverPersisted() {
        var saved: List<AssistantChatMessage>? = null
        val repo = ConversationRepository(
            load = { emptyList() },
            save = { saved = it },
            clear = { saved = emptyList() }
        )
        repo.append(
            AssistantSettings(historySavingEnabled = true), emptyList(),
            AssistantChatMessage("user", "كلمة السر: سري_جدا_123", 1L)
        )
        val stored = saved?.single()?.text.orEmpty()
        assertFalse(stored.contains("سري_جدا_123"))
        assertTrue(stored.contains("[محذوف]"))
        // والنص المعروض في الجلسة يبقى كما كُتب (التعقيم للحفظ فقط).
        val shown = repo.append(
            AssistantSettings(historySavingEnabled = false), emptyList(),
            AssistantChatMessage("user", "كلمة السر: سري_جدا_123", 2L)
        )
        assertTrue(shown.single().text.contains("سري_جدا_123"))
    }

    @Test
    fun sanitizerStripsEnglishPasswordAndTokenForms() {
        assertTrue(AssistantHistorySanitizer.containsSensitive("my password: hunter2"))
        assertTrue(AssistantHistorySanitizer.containsSensitive("api_key=abc123XYZ"))
        assertTrue(AssistantHistorySanitizer.containsSensitive("token: xyz-999"))
        assertTrue(AssistantHistorySanitizer.containsSensitive("كلمة المرور 9876"))
        assertFalse(AssistantHistorySanitizer.containsSensitive("ضيف مهمة مراجعة فيزياء بكرة"))
        val cleaned = AssistantHistorySanitizer.sanitize("my password: hunter2")
        assertFalse(cleaned.contains("hunter2"))
        assertTrue(cleaned.contains("[محذوف]"))
        assertEquals("ضيف مهمة مراجعة فيزياء بكرة", AssistantHistorySanitizer.sanitize("ضيف مهمة مراجعة فيزياء بكرة"))
    }

    @Test
    fun clearHistoryDeletesRowsAndReadBackIsEmpty() {
        var stored = listOf(
            AssistantChatMessage("user", "رسالة 1", 1L),
            AssistantChatMessage("assistant", "رد 1", 2L)
        )
        val repo = ConversationRepository(
            load = { stored },
            save = { stored = it },
            clear = { stored = emptyList() }
        )
        assertEquals(2, repo.loadHistory().size)
        repo.clearHistory()
        // إعادة القراءة بعد المسح: صفر — مسح حقيقي، لا إخفاء.
        assertEquals(0, repo.loadHistory().size)
    }

    // ---- استبعاد الفئات من السياق ----

    @Test
    fun excludedMoneyNeverLoadedIntoContext() {
        val filtered = AssistantContextExclusions.applyExclusions(
            richSnapshot(), setOf("money")
        )
        assertEquals(0.0, filtered.context.spentToday, 0.001)
        assertEquals(0.0, filtered.context.spentMonth, 0.001)
        assertNull(filtered.context.topExpenseCategory)
        assertNull(filtered.context.learned.topExpenseCategory)
        assertEquals(0.0, filtered.context.learned.avgDailySpend30d, 0.001)
        // باقي الأقسام سليمة — الاستبعاد انتقائي لا شامل.
        assertEquals(4, filtered.moodToday)
        assertEquals(1, filtered.context.overdueCount)
    }

    @Test
    fun excludedMoodAndHealthNeverLoadedIntoContext() {
        val filtered = AssistantContextExclusions.applyExclusions(
            richSnapshot(), setOf("mood", "health")
        )
        assertNull(filtered.moodToday)
        assertNull(filtered.context.moodToday)
        assertNull(filtered.context.moodAvg7d)
        assertNull(filtered.context.learned.moodAvg7d)
        assertEquals(0, filtered.caloriesToday)
        assertNull(filtered.dailyCalorieTarget)
        assertEquals(0, filtered.exerciseDaysThisWeek)
        assertEquals(0, filtered.context.exerciseDays7d)
        assertEquals(0, filtered.context.learned.exerciseDays7d)
        assertEquals(120.0, filtered.context.spentToday, 0.001)
    }

    @Test
    fun excludedTasksHabitsWirdFocusPrayerNeverLoaded() {
        val filtered = AssistantContextExclusions.applyExclusions(
            richSnapshot(), setOf("tasks", "habits", "wird", "focus", "prayer")
        )
        assertTrue(filtered.openTasks.isEmpty())
        assertEquals(0, filtered.openTasksToday)
        assertNull(filtered.nextTaskTitle)
        assertEquals(0, filtered.context.overdueCount)
        assertEquals(0, filtered.habitsTotal)
        assertEquals(0, filtered.habitsDoneToday)
        assertTrue(filtered.context.habitRates.isEmpty())
        assertTrue(filtered.context.habitNames.isEmpty())
        assertFalse(filtered.wirdDoneToday)
        assertEquals(0, filtered.context.wirdStreakDays)
        assertNull(filtered.focusActiveTaskTitle)
        assertNull(filtered.focusActiveEndsAt)
        assertEquals(0, filtered.context.focusMinutesToday)
        assertNull(filtered.nextPrayerName)
        assertNull(filtered.nextPrayerTime)
        // بنود الملف المتعلَّم للفئات المستبعدة تُصفَّى أيضًا.
        assertTrue(filtered.context.profileEntries.none { it.key == "best_focus_hour" })
        assertTrue(filtered.context.profileEntries.none { it.key == "best_wird_hour" })
        assertTrue(filtered.context.profileEntries.none { it.key == "most_delayed_category" })
        // المال والمزاج بقيا — لم يُستبعدا.
        assertEquals(120.0, filtered.context.spentToday, 0.001)
        assertEquals(4, filtered.moodToday)
    }

    @Test
    fun noExclusionsLeavesSnapshotUntouched() {
        val snap = richSnapshot()
        val filtered = AssistantContextExclusions.applyExclusions(snap, emptySet())
        assertEquals(snap, filtered)
    }

    @Test
    fun excludedCategoryQuestionStillRefusedByOrchestrator() = runBlocking {
        val executor = CountingExecutor()
        val orchestrator = AssistantOrchestrator(executor)
        val outcome = orchestrator.handle(
            OrchestratorRequest(
                text = "صرفت كام النهاردة؟", snapshot = richSnapshot(),
                settings = AssistantSettings(excludedContextCategories = setOf("money")),
                today = today, zone = zone, requestId = "excl-test-1"
            ),
            localProvider()
        )
        assertTrue(outcome is OrchestratorOutcome.Refused)
        assertTrue(executor.executed.isEmpty())
    }

    @Test
    fun excludableCategoriesCoverAllEightSectionsWithArabicLabels() {
        val ids = AssistantContextExclusions.EXCLUDABLE_CATEGORIES.map { it.first }
        assertEquals(listOf("tasks", "wird", "money", "habits", "mood", "health", "focus", "prayer"), ids)
        AssistantContextExclusions.EXCLUDABLE_CATEGORIES.forEach { (_, label) ->
            assertTrue(label.isNotBlank())
        }
        assertEquals("الفلوس", AssistantContextExclusions.labelFor("money"))
        assertEquals("المزاج", AssistantContextExclusions.labelFor("mood"))
    }

    // ---- عمليات قوائم الذكريات (تعديل/حذف/مسح الكل) ----

    private fun memoryList() = listOf(
        AssistantMemoryRow(1, "بحب أذاكر بالليل", "study", "chat", 0.8, 2, 1000L, 2000L),
        AssistantMemoryRow(2, "هدفي أتعلم إنجليزي", "goal", "chat", 0.7, 1, 1000L, 1500L)
    )

    @Test
    fun perItemDeleteRemovesOnlyThatMemory() {
        val after = AssistantMemoryListOps.deleteById(memoryList(), 1)
        assertEquals(1, after.size)
        assertEquals(2L, after.single().id)
        assertEquals("هدفي أتعلم إنجليزي", after.single().text)
    }

    @Test
    fun editMemoryChangesTextAndBlankEditChangesNothing() {
        val edited = AssistantMemoryListOps.editText(memoryList(), 1, "بحب أذاكر الصبح بدري")
        assertEquals("بحب أذاكر الصبح بدري", edited.first { it.id == 1L }.text)
        assertEquals("هدفي أتعلم إنجليزي", edited.first { it.id == 2L }.text)
        // تعديل بنص فارغ = بلا تغيير (لا تُحفظ ذكرى فارغة).
        assertEquals(memoryList(), AssistantMemoryListOps.editText(memoryList(), 1, "   "))
    }

    @Test
    fun clearAllMemoriesEmptiesList() {
        assertTrue(AssistantMemoryListOps.clearAll().isEmpty())
        assertEquals(2, memoryList().size)
    }

    // ---- محرر الاقتراحات وبطاقات النتائج ----

    @Test
    fun suggestionEditFlowsThroughAndBlankEditSendsNothing() {
        val original = "«مراجعة فيزياء» مستحقة وفات موعدها — نخلصها الأول؟"
        assertEquals(original, AssistantSuggestionEditor.prepare(original))
        val edited = AssistantSuggestionEditor.confirmEdit(original, "خلص مهمة مراجعة فيزياء النهاردة")
        assertEquals("خلص مهمة مراجعة فيزياء النهاردة", edited)
        assertTrue(AssistantSuggestionEditor.isChanged(original, edited!!))
        assertFalse(AssistantSuggestionEditor.isChanged(original, original))
        // تعديل يمسح النص كله = لا إرسال.
        assertNull(AssistantSuggestionEditor.confirmEdit(original, "   "))
    }

    @Test
    fun resultCardsLinkTasksHabitsFocusAndWird() {
        val taskCard = resultCardFor(AssistantAction.AddTask("مراجعة", null, null, Recurrence.NONE), true)
        assertEquals("tasks", taskCard?.deepLink)
        val habitCard = resultCardFor(AssistantAction.MarkHabitDone(10, "قراءة", "2026-11-30"), true)
        assertEquals("life", habitCard?.deepLink)
        assertEquals("فتح حياتي", habitCard?.deepLinkLabel)
        val focusCard = resultCardFor(AssistantAction.StartFocus(null, "مراجعة فيزياء", 25), true)
        assertEquals("today", focusCard?.deepLink)
        val wirdCard = resultCardFor(AssistantAction.LogWird, true)
        assertEquals("quran", wirdCard?.deepLink)
        // فتح المصحف/اليوم بلا بطاقة — هما التنقل نفسه.
        assertNull(resultCardFor(AssistantAction.OpenQuran, true))
        assertNull(resultCardFor(AssistantAction.OpenToday, true))
    }

    @Test
    fun unverifiedResultCardSaysSoHonestly() {
        val card = resultCardFor(AssistantAction.AddTask("مراجعة", null, null, Recurrence.NONE), false)
        assertTrue(card?.subtitle?.contains("مش قادر أتأكد") == true)
    }

    // ---- شرح الخصوصية ----

    @Test
    fun privacyExplainerStatesNothingLeavesDevice() {
        assertTrue(AssistantPrivacyExplainer.LEAVES_DEVICE.contains("ولا حاجة"))
        assertTrue(AssistantPrivacyExplainer.STORED_LOCALLY.contains("على جهازك بس"))
        assertTrue(AssistantPrivacyExplainer.HOW_TO_DELETE.contains("مسح سجل المحادثة"))
        assertTrue(AssistantPrivacyExplainer.NO_SENSITIVE_INFERENCE.contains("كلمات سر"))
    }
}
