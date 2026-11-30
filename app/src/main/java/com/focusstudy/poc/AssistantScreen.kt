package com.focusstudy.poc

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * شاشة المساعد الشخصي «منظم».
 *
 * تبويبان: «المحادثة» (ردود قواعد محلية من معرفة التطبيق، إدخال كتابة أو صوت،
 * ونطق الردود) و«عرّفني عليك» (البرومبت الثابت، لصق نص أو استيراد PDF/TXT،
 * الحقائق المتعلمة، وتغيير الاسم والنبرة). كل بيانات المساعد محلية على الجهاز
 * فقط — لا رفع ولا مشاركة بين المستخدمين إطلاقًا — ومذكور ذلك في الواجهة.
 *
 * الألوان من [FocusColors] فقط، فتقرأ الشاشة صح في الفاتح والداكن.
 */
enum class AssistantAvatarState { IDLE, TALKING, LISTENING }

@Composable
internal fun AssistantScreen(
    onBack: () -> Unit,
    userName: String,
    /** مسار صورة المستخدم المرفوعة — تُعرض في رأس المحادثة بدل الوجه الكرتوني الثابت (0.35.0). */
    avatarPath: String = "",
    companionStyle: Int = 0,
    assistantName: String,
    onAssistantNameChanged: (String) -> Unit,
    onOpenTasks: () -> Unit = {},
    /** تنفّذها MainActivity: إضافة مهمة عبر TaskRepository وإشعار واجهة المهام.
     * [plannedMinutes] مدة المهمة كما ذكرها المستخدم (null للافتراضي 30). */
    onAssistantAddTask: suspend (String, Long?, Int?, Recurrence, Int?) -> Boolean = { _, _, _, _, _ -> false },
    /** تنفّذها MainActivity: تسجيل ورد اليوم عبر LifeRepository بإعدادات الورد. */
    onAssistantLogWird: suspend () -> Boolean = { false },
    /** تنفّذها MainActivity: بدء جلسة عبر مسار بدء الجلسة القائم أو فتح إعدادها. */
    onAssistantStartFocus: suspend (AssistantAction.StartFocus) -> AssistantFocusOutcome = { AssistantFocusOutcome.FAILED },
    /** تنفّذها MainActivity: تعليم مهمة كمنجزة عبر TaskRepository. */
    onAssistantCompleteTask: suspend (Long) -> Boolean = { false },
    /** تنفّذها MainActivity (المرحلة 3، v36): تعديل مهمة موجودة — الحقول null بلا تغيير. */
    onAssistantEditTask: suspend (Long, String?, String?, Int?, Long?) -> Boolean = { _, _, _, _, _ -> false },
    /** تنفّذها MainActivity (المرحلة 3): تأجيل مهمة إلى موعد جديد. */
    onAssistantPostponeTask: suspend (Long, Long) -> Boolean = { _, _ -> false },
    /** تنفّذها MainActivity (المرحلة 3): حذف مهمة واحدة محددة — بعد تأكيد الشاشة. */
    onAssistantDeleteTask: suspend (Long) -> Boolean = { false },
    /** تنفّذها MainActivity (المرحلة 3): إنشاء المهام الفرعية المقترحة بعد تأكيد المستخدم. */
    onAssistantSplitTask: suspend (Long, List<String>) -> Boolean = { _, _ -> false },
    /** تنفّذها MainActivity (المرحلة 3): تسجيل عادة كمنجزة في يوم محدد. */
    onAssistantMarkHabitDone: suspend (Long, String) -> Boolean = { _, _ -> false },
    /** تنفّذها MainActivity: انتقال إلى «حياتي» (العادات) — رابط بطاقة نتيجة عادة. */
    onOpenHabits: () -> Unit = {},
    /** تنفّذها MainActivity: انتقال إلى مسار المصحف المباشر. */
    onAssistantOpenQuran: () -> Unit = {},
    /** تنفّذها MainActivity: انتقال إلى خطة اليوم. */
    onAssistantOpenToday: () -> Unit = {},
    /** متحكم الرفيق ثلاثي الأبعاد (0.34.0، M3): THINKING أثناء توليد الرد، ثم IDLE بعده. */
    companionController: CompanionController? = null,
    /** مالك محرك الرفيق ونموذجه (المرحلة 5، v36): للشخصية المصغرة في الترويسة. */
    companion3DHost: Companion3DHost? = null,
    /** متحكم حالة الشخصية المنطقي (المرحلة 5): تقوده حالة المحادثة + النطق. */
    characterController: CharacterStateController? = null,
    /** إظهار الرفيق ثلاثي الأبعاد من التخصيص (المرحلة 5). */
    companionEnabled: Boolean = true,
    /** حركات الرفيق من التخصيص (المرحلة 5). */
    companionAnimationsEnabled: Boolean = true,
    /** تقليل الحركة من التخصيص — مع مستوى الحركة يقرران الصورة الثابتة. */
    reduceMotion: Boolean = false,
    /** تنفّذها MainActivity: فتح صفحة «شخصية المساعد». */
    onOpenCharacterSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(AssistantStore.loadSettings(context)) }
    var facts by remember { mutableStateOf(AssistantStore.loadFacts(context)) }
    var profile by remember { mutableStateOf(AssistantStore.loadProfile(context)) }
    var messages by remember { mutableStateOf(AssistantStore.loadHistory(context)) }
    var snapshot by remember { mutableStateOf(AssistantSnapshot(userName = userName)) }
    var pendingProposal by remember { mutableStateOf<ProposedTask?>(null) }
    var pendingChips by remember { mutableStateOf<List<String>>(emptyList()) }
    var memories by remember { mutableStateOf<List<AssistantMemoryRow>>(emptyList()) }
    // اقتراحات متكيفة من بيانات المستخدم (لا أسئلة ثابتة) — تُخفى تمامًا
    // عند إيقاف الاقتراحات من إعدادات المساعد (المرحلة 1، v36).
    val suggestions = remember(snapshot, settings.suggestionsEnabled) {
        if (!settings.suggestionsEnabled) emptyList()
        else runCatching { AssistantSuggestions.suggest(snapshot) }.getOrDefault(emptyList())
    }
    // تاريخ اليوم ومنطقته الزمنية (من إعدادات التطبيق) لتمريرهما إلى المحرك:
    // استخراج موعد مهمة أو مدة جلسة يحتاجان تاريخ اليوم والمنطقة الصحيحين.
    val today = rememberCurrentDate()
    val zone = remember(context) { AppTimeZone.zone(context) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var input by rememberSaveable { mutableStateOf("") }
    /**
     * عيب حقيقي (بوابة 46462181753، API 30): شريط الرقاقات السفلي
     * (أوامر + اقتراحات) بطول ~640px يغطّي جسم المحادثة كله أثناء
     * فتح لوحة المفاتيح، فلا يرى المستخدم أي رسالة وهو يكتب — والرد
     * نفسه يبقى خلف الشريط. أثناء تركيز حقل الإدخال تُخفى الرقاقات
     * (اختصارات، لا حاجة لها أثناء الكتابة) فيقصر الشريط إلى صف
     * الإدخال فقط وتظهر القائمة. بلا تركيز تبقى الرقاقات كما هي
     * (فحص فقاعة الترحيب والرقاقة في EmulatorQaTest يعتمد عليها).
     */
    var inputFocused by remember { mutableStateOf(false) }
    var avatarState by remember { mutableStateOf(AssistantAvatarState.IDLE) }
    var voiceNote by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    var importBusy by remember { mutableStateOf(false) }
    var nameDraft by rememberSaveable { mutableStateOf(settings.name) }
    var pasteDraft by rememberSaveable { mutableStateOf("") }
    var promptExpanded by remember { mutableStateOf(!settings.promptShown) }
    val listState = rememberLazyListState()

    val voice = remember { AssistantVoice(context) }

    /**
     * سجل المحادثة وفق إعدادات الخصوصية (المرحلة 1، v36): عند إيقاف حفظ
     * السجل تُعرض الرسائل في الجلسة فقط بلا كتابة جديدة.
     */
    val conversationRepo = remember {
        ConversationRepository(
            load = { AssistantStore.loadHistory(context) },
            save = { AssistantStore.saveHistory(context, it) },
            clear = { AssistantStore.clearHistory(context) }
        )
    }

    /**
     * منفذ أدوات المنسّق: ينفّذ فعل المساعد عبر دوال رد النداء من
     * MainActivity، ويتحقق بإعادة القراءة من مصدر البيانات الفعلي —
     * لا يُوثَق بنجاح الاستدعاء وحده. إضافة مهمة تُتحقق بزيادة العدد
     * وظهور العنوان؛ إكمال مهمة بحالتها في المستودع؛ تسجيل الورد بسجل
     * اليوم؛ بدء جلسة بالجلسة النشطة (أو بفتح شاشة الإعداد كبديل).
     */
    val toolExecutor = remember {
        object : AssistantToolExecutor {
            private var lastAddBeforeCount: Int = -1
            private var focusSetupOpened: Boolean = false

            override suspend fun execute(action: AssistantAction): ToolResult = when (action) {
                is AssistantAction.AddTask -> {
                    lastAddBeforeCount = runCatching { TaskRepository.get(context).tasks().size }.getOrDefault(-1)
                    if (onAssistantAddTask(action.title, action.dueAt, action.priorityLevel, action.recurrence, action.plannedMinutes)) ToolResult.Success
                    else ToolResult.Failure
                }
                AssistantAction.LogWird ->
                    if (onAssistantLogWird()) ToolResult.Success else ToolResult.Failure
                is AssistantAction.StartFocus -> {
                    focusSetupOpened = false
                    when (onAssistantStartFocus(action)) {
                        AssistantFocusOutcome.STARTED -> ToolResult.Success
                        AssistantFocusOutcome.SETUP_OPENED -> {
                            focusSetupOpened = true
                            ToolResult.Alternative(
                                if (action.taskTitle != null) {
                                    "فتحت لك إعداد جلسة مهمة «${action.taskTitle}» — اختر التطبيقات المحظورة واضغط «ابدأ الجلسة»."
                                } else {
                                    "فتحت لك إعداد جلسة تركيز عامة — اختر التطبيقات المحظورة واضغط «ابدأ الجلسة»."
                                }
                            )
                        }
                        AssistantFocusOutcome.ALREADY_RUNNING ->
                            ToolResult.Alternative("في جلسة تركيز شغالة أصلًا دلوقتي. خلصها الأول وبعدين نبدأ جلسة جديدة.")
                        AssistantFocusOutcome.FAILED -> ToolResult.Failure
                    }
                }
                is AssistantAction.CompleteTask ->
                    if (onAssistantCompleteTask(action.taskId)) ToolResult.Success else ToolResult.Failure
                is AssistantAction.EditTask ->
                    if (onAssistantEditTask(action.taskId, action.newTitle, action.newDescription, action.newPriorityLevel, action.newDueAt)) ToolResult.Success else ToolResult.Failure
                is AssistantAction.PostponeTask ->
                    if (onAssistantPostponeTask(action.taskId, action.newDueAt)) ToolResult.Success else ToolResult.Failure
                is AssistantAction.DeleteTask ->
                    if (onAssistantDeleteTask(action.taskId)) ToolResult.Success else ToolResult.Failure
                is AssistantAction.SplitTask ->
                    if (onAssistantSplitTask(action.taskId, action.subtaskTitles)) ToolResult.Success else ToolResult.Failure
                is AssistantAction.MarkHabitDone ->
                    if (onAssistantMarkHabitDone(action.habitId, action.day)) ToolResult.Success else ToolResult.Failure
                AssistantAction.OpenQuran -> {
                    onAssistantOpenQuran()
                    ToolResult.Success
                }
                AssistantAction.OpenToday -> {
                    onAssistantOpenToday()
                    ToolResult.Success
                }
            }

            override suspend fun verify(action: AssistantAction): Boolean = withContext(Dispatchers.IO) {
                when (action) {
                    is AssistantAction.AddTask -> runCatching {
                        val tasks = TaskRepository.get(context).tasks()
                        val titlePresent = tasks.any { it.title == action.title }
                        if (lastAddBeforeCount >= 0) tasks.size > lastAddBeforeCount && titlePresent
                        else titlePresent
                    }.getOrDefault(false)
                    AssistantAction.LogWird -> runCatching {
                        LifeRepository.get(context).wirdLoggedToday(today.toString())
                    }.getOrDefault(false)
                    is AssistantAction.StartFocus ->
                        SessionEngine.active.value != null || focusSetupOpened
                    is AssistantAction.CompleteTask -> runCatching {
                        TaskRepository.get(context).task(action.taskId)
                            ?.let { it.isDone || it.status == TaskStatus.DONE }
                    }.getOrDefault(false) == true
                    is AssistantAction.EditTask -> runCatching {
                        val task = TaskRepository.get(context).task(action.taskId) ?: return@runCatching false
                        (action.newTitle == null || task.title == action.newTitle) &&
                            (action.newDescription == null || task.description == action.newDescription) &&
                            (action.newPriorityLevel == null || task.priority.level == action.newPriorityLevel) &&
                            (action.newDueAt == null || task.dueAt == action.newDueAt)
                    }.getOrDefault(false)
                    is AssistantAction.PostponeTask -> runCatching {
                        TaskRepository.get(context).task(action.taskId)?.dueAt == action.newDueAt
                    }.getOrDefault(false)
                    is AssistantAction.DeleteTask -> runCatching {
                        TaskRepository.get(context).task(action.taskId) == null
                    }.getOrDefault(false)
                    is AssistantAction.SplitTask -> runCatching {
                        val titles = TaskRepository.get(context).subtasks(action.taskId).map { it.title }
                        action.subtaskTitles.all { it in titles }
                    }.getOrDefault(false)
                    is AssistantAction.MarkHabitDone -> runCatching {
                        LifeRepository.get(context).habitDoneDays(action.habitId, action.day).contains(action.day)
                    }.getOrDefault(false)
                    AssistantAction.OpenQuran, AssistantAction.OpenToday -> true
                }
            }
        }
    }

    /** المنسّق الرقيق فوق المحرك الحالي + المزود المحلي (بلا مزود خارجي موصول). */
    val orchestrator = remember(toolExecutor) { AssistantOrchestrator(toolExecutor) }
    val aiProvider = remember {
        LocalOnlyAssistantProvider { req ->
            AssistantEngine.reply(req.text, req.snapshot, req.settings, req.facts, req.profileText, req.today, req.zone)
        }
    }
    var pendingConfirmation by remember { mutableStateOf<OrchestratorOutcome.NeedsConfirmation?>(null) }
    var pendingConfirmationText by remember { mutableStateOf("") }
    // المرحلتان 2+4 (v36): آلة حالات المحادثة النقية + مرايا Compose لها
    // (الآلة نفسها بلا Compose لتُختبَر JVM؛ المرايا تعيد الرسم عند تغيرها).
    val convMachine = remember { AssistantConversationStateMachine() }
    var uiConvState by remember { mutableStateOf(AssistantConversationState.IDLE) }
    var uiExecutingLabel by remember { mutableStateOf<String?>(null) }
    var uiLastError by remember { mutableStateOf<String?>(null) }
    var isOffline by remember { mutableStateOf(false) }
    var initialLoading by remember { mutableStateOf(true) }
    var lastUserText by remember { mutableStateOf("") }
    var lastResultCard by remember { mutableStateOf<AssistantResultCard?>(null) }
    var editingSuggestion by remember { mutableStateOf<String?>(null) }
    var editingSuggestionDraft by rememberSaveable { mutableStateOf("") }
    var sendJob by remember { mutableStateOf<Job?>(null) }
    fun refreshConvUi() {
        uiConvState = convMachine.effectiveState()
        uiExecutingLabel = convMachine.executingActionLabel
        uiLastError = convMachine.lastError
    }
    /** إيقاف آمن أثناء التفكير فقط (قبل أي تنفيذ) — بلا زر وهمي أثناء التنفيذ. */
    fun stopSending() {
        if (!convMachine.canStopSafely()) return
        sendJob?.cancel()
    }

    // المرحلة 5 (v36): حالة المحادثة الحقيقية + النطق تقودان الشخصية —
    // بلا نجاح وهمي: SUCCESS لا يأتي إلا من نتيجة منسّق متحقق منها.
    var isSpeaking by remember { mutableStateOf(false) }
    LaunchedEffect(uiConvState, isSpeaking) {
        characterController?.applyConversationState(uiConvState, isSpeaking)
    }
    // فحص النوم الدوري أثناء ظهور المحادثة: خمول 5 دقائق بلا حدث → نوم.
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            characterController?.tick()
        }
    }

    fun saveSettings(next: AssistantSettings) {
        settings = next
        AssistantStore.saveSettings(context, next)
    }

    fun addMessage(role: String, text: String) {
        messages = conversationRepo.append(
            settings, messages, AssistantChatMessage(role, text, System.currentTimeMillis())
        )
    }

    /** حارس الإرسال المكرر (A-16): نقرة مزدوجة على زر أو رقاقة لا تُرسل
     * الرسالة مرتين ولا تنفّذ الفعل مرتين. */
    var sending by remember { mutableStateOf(false) }

    /** ينطق الرد (إن كان النطق مفعّلًا) ثم يمهل حالة التحدث — ويرفع حارس
     * الإرسال فورًا فيستطيع المستخدم إرسال رسالة جديدة بلا انتظار.
     * المرحلة 5: أثناء النطق تكون الشخصية في حالة SPEAKING (تمايل بصري
     * فقط — بلا ادعاء مزامنة شفاه). */
    suspend fun speakAndRest(text: String) {
        sending = false
        if (settings.speakReplies) {
            isSpeaking = true
            voice.speak(text)
        }
        delay(text.length.coerceIn(30, 130) * 45L)
        isSpeaking = false
    }

    /** يطبّق نتيجة المنسّق على الشاشة: حفظ الحقائق، لمس الذكريات،
     * بطاقات الاقتراح/التأكيد/الرقاقات، وعرض نص النتيجة. */
    suspend fun applyOutcome(outcome: OrchestratorOutcome) {
        when (outcome) {
            is OrchestratorOutcome.Answered -> {
                convMachine.reset()
                refreshConvUi()
                outcome.learnedFact?.let { learned ->
                    facts = facts + learned
                    AssistantStore.saveFacts(context, facts)
                    // A2 (A-15): مصدر واحد للحقائق — تُحفظ في التفضيلات فقط؛
                    // استرجاعها يتم من الحقائق نفسها (memoryAnswer) لا من نسخة
                    // ثانية في قاعدة البيانات، فلا تظهر مرتين في تبويب الملف.
                }
                outcome.usedMemoryId?.let { id ->
                    withContext(Dispatchers.IO) { AssistantMemoryStore.touchMemory(context, id) }
                }
                pendingProposal = outcome.proposedTask
                pendingChips = emptyList()
                addMessage("assistant", outcome.text)
                speakAndRest(outcome.text)
            }
            is OrchestratorOutcome.Clarify -> {
                convMachine.reset()
                refreshConvUi()
                outcome.learnedFact?.let { learned ->
                    facts = facts + learned
                    AssistantStore.saveFacts(context, facts)
                }
                pendingChips = outcome.options
                addMessage("assistant", outcome.question)
                speakAndRest(outcome.question)
            }
            is OrchestratorOutcome.NeedsConfirmation -> {
                convMachine.onNeedsConfirmation()
                refreshConvUi()
                pendingConfirmation = outcome
                addMessage("assistant", outcome.details)
                speakAndRest(outcome.details)
            }
            is OrchestratorOutcome.Executed -> {
                convMachine.onSuccess()
                refreshConvUi()
                lastResultCard = outcome.action?.let { resultCardFor(it, outcome.verified) }
                addMessage("assistant", outcome.text)
                speakAndRest(outcome.text)
            }
            is OrchestratorOutcome.Failed -> {
                convMachine.onError(outcome.text)
                refreshConvUi()
                addMessage("assistant", outcome.text)
                speakAndRest(outcome.text)
            }
            is OrchestratorOutcome.Refused -> {
                convMachine.reset()
                refreshConvUi()
                addMessage("assistant", outcome.text)
                speakAndRest(outcome.text)
            }
        }
    }

    fun send(rawText: String) {
        val clean = AssistantInputValidator.stripControlChars(rawText).trim()
        if (clean.isBlank() || sending) return
        // المرحلة 7 (v36): حد الطول يُفحَص هنا أيضًا قبل إطلاق المهمة —
        // المنسّق يرفض الرسالة الطويلة كذلك، لكن الشاشة لا تطلق مهمة
        // بلا جدوى ولا تُظهر حالة «بفكر…» لرسالة لن تُعالَج.
        if (clean.length > AssistantInputValidator.MAX_CHAT_CHARS) {
            addMessage("assistant", ResponseComposer.inputTooLong(AssistantInputValidator.MAX_CHAT_CHARS))
            return
        }
        sending = true
        lastUserText = clean
        lastResultCard = null
        convMachine.onSend()
        refreshConvUi()
        input = ""
        voiceNote = null
        avatarState = AssistantAvatarState.TALKING
        addMessage("user", clean)
        // المرحلة 3 (v36): إصلاح مسار التأكيد — النص الأصلي يُحفَظ هنا،
        // فتأكيد بطاقة إجراء مؤثر يعيد الدورة بالنص نفسه والفعل المؤكد؛
        // قبله كان pendingConfirmationText يبقى فارغًا دائمًا فيعيد
        // المنسّق نصًا فارغًا فيرفض التأكيد بدل تنفيذه.
        pendingConfirmationText = clean
        // الرفيق يفكر أثناء توليد الرد (M3 — كانت حالة THINKING بلا متصل).
        companionController?.think()
        val requestId = "assistant-${System.currentTimeMillis()}-${clean.hashCode()}"
        sendJob = scope.launch {
            try {
                // التوجيه أولًا (بلا لقطة)، ثم تحميل أقل سياق لازم فقط:
                // طلبات المهام تقرأ المهام فقط، والأسئلة العامة تحمل اللقطة الكاملة.
                val classified = AssistantIntentClassifier.classify(
                    AssistantEngine.normalizeArabic(clean), snapshot, today, zone
                )
                val route = IntentRouter.route(clean, classified)
                val fresh = withContext(Dispatchers.IO) {
                    if (ContextProvider.scopeFor(clean, route) == ContextScope.TASKS_ONLY) {
                        AssistantContextLoader.loadTasksSnapshot(context, userName, today, zone)
                    } else {
                        AssistantKnowledge.load(context, userName)
                    }
                }
                // مدخلات المرحلة 3 (v36): تفاصيل المهام + العادات + جلسة التركيز + الأحداث.
                val phase3Inputs = withContext(Dispatchers.IO) {
                    runCatching { AssistantContextLoader.loadPhase3Inputs(context, today, zone) }.getOrNull()
                }
                // المرحلة 2 (v36): الفئات المستبعدة لا تُحمَّل في السياق أصلًا —
                // اللقطة تُصفَّى قبل المنسّق والاقتراحات، لا بعدهما.
                val filtered = AssistantContextExclusions.applyExclusions(fresh, settings.excludedContextCategories)
                snapshot = filtered
                convMachine.onExecuting("بنفذ طلبك…")
                refreshConvUi()
                val outcome = orchestrator.handle(
                    OrchestratorRequest(
                        text = clean, snapshot = filtered, settings = settings, facts = facts,
                        profileText = profile, today = today, zone = zone, requestId = requestId,
                        taskDetails = phase3Inputs?.taskDetails.orEmpty(),
                        habits = phase3Inputs?.habits.orEmpty(),
                        focusStatus = phase3Inputs?.focusStatus,
                        events = phase3Inputs?.events ?: filtered.todayEvents
                    ),
                    aiProvider
                )
                applyOutcome(outcome)
            } catch (e: CancellationException) {
                // الإيقاف أثناء التفكير فقط: لم يبدأ أي تنفيذ بعد، فالرسالة صادقة.
                if (convMachine.state == AssistantConversationState.THINKING) {
                    convMachine.reset()
                    refreshConvUi()
                    addMessage("assistant", "أوقفت العملية قبل ما تتنفذ — مفيش حاجة اتغيرت.")
                }
                throw e
            } finally {
                sending = false
                isSpeaking = false
                avatarState = AssistantAvatarState.IDLE
                companionController?.playIdle()
            }
        }
    }

    /** تأكيد بطاقة إجراء مؤثر: يعيد الدورة نفسها بنفس معرّف الطلب
     * (فلا يُنفَّذ مرتين) والفعل المؤكد — والمنسّق ينفّذ ويتحقق. */
    fun confirmPending() {
        val pending = pendingConfirmation ?: return
        val originalText = pendingConfirmationText
        pendingConfirmation = null
        pendingConfirmationText = ""
        if (pending.action == null) {
            // حذف جماعي بلا فعل مسجل: التأكيد نفسه لا ينفذ شيئًا —
            // يُطلَب تحديد المهام بالاسم واحدة واحدة.
            addMessage("assistant", ResponseComposer.bulkDeleteNeedsList())
            return
        }
        if (sending) return
        sending = true
        convMachine.onExecuting("بنفذ: ${pending.title}…")
        refreshConvUi()
        avatarState = AssistantAvatarState.TALKING
        companionController?.think()
        scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) { AssistantKnowledge.load(context, userName) }
                val phase3Inputs = withContext(Dispatchers.IO) {
                    runCatching { AssistantContextLoader.loadPhase3Inputs(context, today, zone) }.getOrNull()
                }
                val filtered = AssistantContextExclusions.applyExclusions(fresh, settings.excludedContextCategories)
                snapshot = filtered
                val outcome = orchestrator.handle(
                    OrchestratorRequest(
                        text = originalText, snapshot = filtered, settings = settings, facts = facts,
                        profileText = profile, today = today, zone = zone,
                        requestId = pending.requestId, confirmedAction = pending.action,
                        taskDetails = phase3Inputs?.taskDetails.orEmpty(),
                        habits = phase3Inputs?.habits.orEmpty(),
                        focusStatus = phase3Inputs?.focusStatus,
                        events = phase3Inputs?.events ?: filtered.todayEvents
                    ),
                    aiProvider
                )
                applyOutcome(outcome)
            } finally {
                sending = false
                isSpeaking = false
            }
            avatarState = AssistantAvatarState.IDLE
            companionController?.playIdle()
        }
    }

    /** إلغاء بطاقة تأكيد: لا يُنفَّذ شيء — المنسّق لا يُستدعى أصلًا بعد الإلغاء. */
    fun cancelPending() {
        pendingConfirmation = null
        pendingConfirmationText = ""
        convMachine.onCancelled()
        refreshConvUi()
        addMessage("assistant", "تمام، لغيت الإجراء — مفيش حاجة اتنفذت.")
    }

    val recognizer = remember {
        AssistantSpeechRecognizer(
            context = context,
            onResult = { heard -> send(heard) },
            // A4 (A-21): النتائج الجزئية لا تستبدل نصًا كتبه المستخدم —
            // تُملأ فقط إن كان الحقل فارغًا (إملاء صوتي من الصفر).
            onPartial = { heard -> if (input.isBlank()) input = heard },
            onError = { message ->
                voiceNote = message
                avatarState = AssistantAvatarState.IDLE
            },
            onListeningChanged = { listening ->
                avatarState = if (listening) AssistantAvatarState.LISTENING else AssistantAvatarState.IDLE
                convMachine.onListeningChanged(listening)
                refreshConvUi()
            }
        )
    }
    DisposableEffect(Unit) {
        onDispose {
            voice.release()
            recognizer.destroy()
        }
    }
    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceNote = "بتكلم؟ اسمعك…"
            recognizer.start()
        } else {
            voiceNote = "الميكروفون محتاج إذن. فعّله من إعدادات التطبيق، أو اكتب رسالتك."
        }
    }

    // البوابة المركزية (المرحلة 7أ): شرح داخل التطبيق قبل أول طلب نظام، وطلب
    // النظام مرة واحدة فقط في عمر التثبيت، ثم تلميح يدوي بعد أي رفض.
    val micGate = rememberPermissionGate(
        permission = GatedPermission.MICROPHONE,
        launchSystemRequest = { micPermission.launch(Manifest.permission.RECORD_AUDIO) },
        onGranted = {
            voiceNote = "بتكلم؟ اسمعك…"
            recognizer.start()
        }
    )

    fun importProfileText(text: String, sourceLabel: String) {
        val clean = text.trim()
        if (clean.isBlank()) {
            importStatus = "الملف فاضي أو ما فيهوش نص مقروء. جرّب تنسخ النص وتلصقه في الحقل فوق."
            return
        }
        profile = clean.take(20_000)
        AssistantStore.saveProfile(context, profile)
        saveSettings(settings.copy(profileImported = true))
        // A2: تحليل السطور الموسومة إلى حقائق مصنّفة (اسم/هدف/روتين/صحة…)
        // تُستخدم في التحية والخطة؛ سطر بلا وسم يبقى اقتباسًا حرفيًا فقط.
        val parsed = AssistantEngine.parseProfileFacts(profile)
        val fresh = parsed.filter { item -> facts.none { it.text == item.text } }
        if (fresh.isNotEmpty()) {
            facts = facts + fresh
            AssistantStore.saveFacts(context, facts)
        }
        importStatus = "تمام، حفظت ملفك التعريفي من $sourceLabel (${profile.length} حرف)." +
            if (parsed.isNotEmpty()) " حلّلت منه ${parsed.size} حقائق مصنفة (اسم/هدف/روتين…) وهستخدمها عشان أفهمك أكتر." else " من النهاردة هستخدمه عشان أفهمك أكتر."
        addMessage("assistant", "حفظت ملفك التعريفي من $sourceLabel، وهستخدمه عشان أفهمك وأساعدك بشكل أفضل.")
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importBusy = true
        importStatus = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { AssistantPdfImport.extractText(context, uri) }
            importBusy = false
            result
                .onSuccess { text -> importProfileText(text, "ملف PDF") }
                .onFailure {
                    importStatus = "ما قدرتش أقرا النص من ملف الـ PDF ده (ممكن يكون صور ممسوحة ضوئيًا من غير نص). انسخ النص من الملف والصقه في الحقل فوق، أو استورد ملف نصي (.txt)."
                }
        }
    }
    val txtPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importBusy = true
        importStatus = null
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        stream.bufferedReader(Charsets.UTF_8).readText()
                    }.orEmpty()
                }.getOrDefault("")
            }
            importBusy = false
            importProfileText(text, "ملف نصي")
        }
    }

    // الترحيب فوري — قبل أي قراءة قاعدة بيانات: التحية البسيطة لا تحتاج
    // اللقطة، فتظهر في أول إطار بعد فتح الشاشة. (عيب أول فتح للشات: انتظار
    // AssistantKnowledge.load() — عشرات قراءات قاعدة البيانات — على الـ Main
    // كان يؤخر الترحيب إلى ما بعد مهلة اختبار البوابة.)
    // المرحلة 4 (v36): حالة الاتصال الحقيقية — دون إنترنت يعمل المحرك
    // المحلي كاملًا؛ اللافتة صادقة فقط، لا خطأ شبكة مفتعلًا.
    LaunchedEffect(Unit) {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val capabilities = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
        val online = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        isOffline = !online
        convMachine.onOfflineChanged(!online)
        refreshConvUi()
    }
    LaunchedEffect(Unit) {
        if (messages.isEmpty()) {
            addMessage("assistant", AssistantEngine.greeting(settings, userName))
        }
        val loaded = withContext(Dispatchers.IO) { AssistantKnowledge.load(context, userName) }
        val filtered = AssistantContextExclusions.applyExclusions(loaded, settings.excludedContextCategories)
        snapshot = filtered
        memories = filtered.context.memories
        initialLoading = false
    }
    // تُسجَّل الاقتراحات المعروضة (قبول/عرض) مرة لكل لقطة، ليتعلم المساعد
    // أي نوع اقتراح ينفع فعلًا وأي نوع يتجاهله المستخدم.
    var suggestionsRecordedFor by remember { mutableStateOf<AssistantSnapshot?>(null) }
    LaunchedEffect(snapshot) {
        memories = snapshot.context.memories
        if (suggestions.isNotEmpty() && suggestionsRecordedFor != snapshot) {
            suggestionsRecordedFor = snapshot
            withContext(Dispatchers.IO) {
                suggestions.forEach { suggestion ->
                    AssistantMemoryStore.recordInteraction(context, suggestion.kind, suggestion.text, accepted = false)
                }
            }
        }
    }
    // التمرير التلقائي لآخر رسالة يبدأ بعد التحميل الأولي فقط: عند التحميل
    // الأولي (سجل سابق أو رسالة الترحيب) يبقى أول عنصر ظاهرًا كاملًا ولا
    // يُقصّ نصفه تحت التبويبات (لقطة أحمد 19:03 — فقاعة الترحيب مقصوصة).
    var autoScrollReady by remember { mutableStateOf(false) }
    LaunchedEffect(messages.size) {
        if (messages.isEmpty()) return@LaunchedEffect
        if (!autoScrollReady) {
            autoScrollReady = true
            return@LaunchedEffect
        }
        listState.animateScrollToItem(messages.lastIndex)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = FocusSpacing.screen)) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("رجوع") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                val next = settings.copy(speakReplies = !settings.speakReplies)
                saveSettings(next)
                if (!next.speakReplies) {
                    voice.stop()
                    isSpeaking = false
                }
            }) {
                Icon(
                    imageVector = if (settings.speakReplies) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff,
                    contentDescription = if (settings.speakReplies) "كتم صوت المساعد" else "تشغيل صوت المساعد",
                    tint = FocusColors.TextSecondary
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            // صورة المستخدم المرفوعة في رأس المحادثة (0.35.0) — بدل الوجه
            // الكرتوني الثابت الذي كان يُرسم من بكسلات فارغة ولا يقرأ الصورة.
            Box(
                modifier = Modifier.size(72.dp),
                contentAlignment = Alignment.Center
            ) {
                AvatarPortrait(
                    avatarPath = avatarPath,
                    name = userName,
                    styleIndex = companionStyle,
                    size = 72.dp
                )
                if (avatarState == AssistantAvatarState.LISTENING) {
                    Box(
                        Modifier.fillMaxSize()
                            .border(2.dp, FocusColors.Blue, CircleShape)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = settings.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = FocusColors.TextPrimary
                )
                Text(
                    text = "مساعدك الشخصي — على جهازك فقط",
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextSecondary
                )
                Text(
                    text = "لا رفع ولا مشاركة بين المستخدمين إطلاقًا.",
                    style = MaterialTheme.typography.labelSmall,
                    color = FocusColors.TextMuted
                )
            }
            // المرحلة 5: الشخصية المصغرة تعكس حالة المساعد الحية — 52dp
            // في الترويسة، خارج منطقة الإدخال، مع إيقاف مؤقت للحركة.
            CharacterMiniView(
                characterSettings = settings.toCharacterSettings(),
                companionController = companionController,
                companion3DHost = companion3DHost,
                characterController = characterController,
                enabled = companionEnabled,
                animationsEnabled = companionAnimationsEnabled,
                reduceMotion = reduceMotion
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(FocusSpacing.chip)) {
            AssistantTone.entries.forEach { tone ->
                FilterChip(
                    selected = settings.tone == tone,
                    onClick = { saveSettings(settings.copy(tone = tone)) },
                    label = { Text(tone.label) }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistantTabButton(selected = tab == 0, label = "المحادثة") { tab = 0 }
            AssistantTabButton(selected = tab == 1, label = "عرّفني عليك") { tab = 1 }
        }
        Spacer(Modifier.height(12.dp))

        if (tab == 0) {
            // المرحلة 4 (v36): شريط حالة المحادثة — يعرض الحالة الحقيقية
            // من آلة الحالات (تفكير/تنفيذ/نجاح/تأكيد/خطأ/دون اتصال)،
            // وزر إيقاف حقيقي أثناء التفكير فقط، وإعادة محاولة عند الخطأ.
            AssistantConversationStatusRow(
                state = uiConvState,
                executingLabel = uiExecutingLabel,
                errorText = uiLastError,
                canStop = convMachine.canStopSafely(),
                onStop = { stopSending() },
                onRetry = { if (lastUserText.isNotBlank()) send(lastUserText) }
            )
            // جسم الشات مثبّت (إصلاح عيب أول فتح للشات): قائمة الرسائل تملأ
            // المساحة، وشريط الرقاقات والإدخال مثبّت في أسفل الشاشة بلا
            // اعتماد على weight — فحتى لو انهار توزيع الـ weight في السلف،
            // يبقى حقل الإدخال ظاهرًا والرقاقات غير مقصوصة. ارتفاع الشريط
            // السفلي يُقاس وقت التشغيل فيُحجز مثله أسفل القائمة حتى لا
            // تُحجب آخر رسالة خلف الشريط.
            val density = LocalDensity.current
            var bottomBarHeight by remember { mutableStateOf(0.dp) }
            // زر قفز للأعلى (A4): يظهر بعد التمرير لأسفل، فيعود المستخدم
            // لفقاعة الترحيب بلا تمرير يدوي طويل.
            val showScrollTop by remember {
                derivedStateOf {
                    listState.firstVisibleItemIndex > 1 || listState.firstVisibleItemScrollOffset > 0
                }
            }
            Box(Modifier.fillMaxSize()) {
                if (initialLoading) {
                    Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "بحمّل بياناتك…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FocusColors.TextSecondary
                        )
                    }
                } else if (messages.isEmpty()) {
                    // حالة الفراغ: لا رسائل محفوظة ولا ترحيب بعد — دعوة للبدء.
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "المحادثة فاضية",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "اسأل ${settings.name} عن مهامك أو وردك أو خطط يومك — أو جرّب واحد من الاقتراحات تحت.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(16.dp))
                        WrappedChipRow {
                            ASSISTANT_KNOWLEDGE_PROMPTS.forEach { prompt ->
                                AssistChip(onClick = { send(prompt) }, label = { Text(prompt) })
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 16.dp, bottom = bottomBarHeight + 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(messages) { message -> AssistantMessageBubble(message) }
                    }
                }
                if (showScrollTop) {
                    TextButton(
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        modifier = Modifier.align(Alignment.TopCenter)
                    ) {
                        Text("↑ العودة لأول المحادثة")
                    }
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .background(FocusColors.Surface)
                        .onSizeChanged { size -> bottomBarHeight = with(density) { size.height.toDp() } }
                ) {
                    Spacer(Modifier.height(8.dp))
            // صفّا الرقاقات يُخفيان أثناء الكتابة (inputFocused أعلاه):
            // بلا إخفاء يغطّي الشريط جسم المحادثة كله ولوحة المفاتيح مفتوحة.
            if (!inputFocused) {
            // صف الأوامر التنفيذية أولًا: الضغط على أي منها ينفّذ الفعل فعلًا
            // (إضافة مهمة، تسجيل ورد، بدء جلسة، فتح المصحف أو خطة اليوم).
            WrappedChipRow {
                ASSISTANT_ACTION_PROMPTS.forEach { prompt ->
                    AssistChip(onClick = { send(prompt) }, label = { Text(prompt) })
                }
            }
            Spacer(Modifier.height(8.dp))
            // رقاقات متكيفة من بيانات المستخدم (لا أسئلة ثابتة): كل رقاقة
            // تُرسل نصها وتُسجَّل قبولًا ليتعلم المساعد ما ينفع. بلا بيانات
            // كافية تُعرض الأسئلة المعروفة كبداية فقط.
            WrappedChipRow {
                if (suggestions.isNotEmpty()) {
                    suggestions.forEach { suggestion ->
                        AssistChip(
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        AssistantMemoryStore.recordInteraction(
                                            context, suggestion.kind, suggestion.text, accepted = true
                                        )
                                    }
                                }
                                // المرحلة 4 (v36): الاقتراح قابل للتعديل —
                                // الضغطة تفتح محررًا بنص الاقتراح، والإرسال
                                // يتم من المحرر بعد التعديل، لا فورًا.
                                editingSuggestion = suggestion.sendText
                                editingSuggestionDraft = AssistantSuggestionEditor.prepare(suggestion.sendText)
                            },
                            label = { Text(suggestion.text) }
                        )
                    }
                } else {
                    ASSISTANT_KNOWLEDGE_PROMPTS.forEach { prompt ->
                        AssistChip(onClick = { send(prompt) }, label = { Text(prompt) })
                    }
                }
            }
            } // نهاية إخفاء الرقاقات أثناء الكتابة
            // المرحلة 4 (v36): محرر الاقتراح السريع — عدّل النص قبل الإرسال.
            editingSuggestion?.let { original ->
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.SurfaceHigh),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
                        Text(
                            text = "عدّل الاقتراح قبل ما تبعته:",
                            style = MaterialTheme.typography.labelMedium,
                            color = FocusColors.TextSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = editingSuggestionDraft,
                            onValueChange = { editingSuggestionDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            maxLines = 3
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val toSend = AssistantSuggestionEditor.confirmEdit(original, editingSuggestionDraft)
                                    editingSuggestion = null
                                    if (toSend != null) send(toSend)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("إرسال") }
                            OutlinedButton(
                                onClick = { editingSuggestion = null },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("إلغاء") }
                        }
                    }
                }
            }
            // المرحلة 4 (v36): بطاقة نتيجة صغيرة برابط داخلي للشاشة ذات الصلة.
            lastResultCard?.let { card ->
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.SurfaceHigh),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(FocusSpacing.card),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = card.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = FocusColors.TextPrimary
                            )
                            Text(
                                text = card.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = FocusColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                lastResultCard = null
                                when (card.deepLink) {
                                    "tasks" -> onOpenTasks()
                                    "life" -> onOpenHabits()
                                    "today" -> onAssistantOpenToday()
                                    "quran" -> onAssistantOpenQuran()
                                }
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text(card.deepLinkLabel) }
                        IconButton(onClick = { lastResultCard = null }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "إغلاق البطاقة",
                                tint = FocusColors.TextMuted
                            )
                        }
                    }
                }
            }
            // مهمة مقترحة من كلام عادي: زر تأكيد يضيفها فعلًا، أو رفض يلغيها.
            pendingProposal?.let { proposed ->
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.SurfaceHigh),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
                        Text(
                            text = "أضيف مهمة «${proposed.title}»؟",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                val toAdd = proposed
                                pendingProposal = null
                                scope.launch {
                                    val added = onAssistantAddTask(
                                        toAdd.title, toAdd.dueAt, toAdd.priorityLevel, toAdd.recurrence,
                                        toAdd.plannedMinutes
                                    )
                                    addMessage(
                                        "assistant",
                                        if (added) "تم إضافة المهمة «${toAdd.title}»، وهتلاقيها في «مهامي»."
                                        else "ما قدرتش أضيف المهمة. جرّب من زر الإضافة السريع."
                                    )
                                }
                            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("أيوه ضيفها") }
                            OutlinedButton(
                                onClick = { pendingProposal = null },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("لا مش مهم") }
                        }
                    }
                }
            }
            // تأكيد قبل تنفيذ إجراء مؤثر (المرحلة 1، v36): يعرض الفعل
            // وتفاصيله، والتأكيد ينفذ عبر المنسّق بنفس معرّف الطلب،
            // والإلغاء يلغي بلا تنفيذ.
            pendingConfirmation?.let { pending ->
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = FocusColors.SurfaceHigh),
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
                        Text(
                            text = "تأكيد: ${pending.title}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = pending.details,
                            style = MaterialTheme.typography.bodyMedium,
                            color = FocusColors.TextPrimary
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { confirmPending() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("أيوه، نفّذ") }
                            OutlinedButton(
                                onClick = { cancelPending() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("إلغاء") }
                        }
                    }
                }
            }
            // رقاقات توضيحية: خيارات سؤال المساعد التوضيحي (مثلًا «خلصت إيه؟»).
            if (pendingChips.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                WrappedChipRow {
                    pendingChips.forEach { chip ->
                        AssistChip(
                            onClick = {
                                pendingChips = emptyList()
                                send(chip)
                            },
                            label = { Text(chip) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.imePadding()
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f)
                        .onFocusChanged { inputFocused = it.isFocused },
                    placeholder = { Text("اكتب رسالتك لـ ${settings.name}…") },
                    singleLine = false,
                    maxLines = 3,
                    // A4: زر الإدخال في لوحة المفاتيح يرسل بدل سطر جديد.
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send(input) })
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = {
                    // A4 (A-20): النقرة الثانية على الميك تلغي الاستماع بدل
                    // إعادة تشغيله — المستخدم لا ينتظر المهلة.
                    if (avatarState == AssistantAvatarState.LISTENING) {
                        recognizer.stop()
                        voiceNote = null
                        avatarState = AssistantAvatarState.IDLE
                        return@IconButton
                    }
                    if (!AssistantVoice.isRecognitionAvailable(context)) {
                        voiceNote = "التعرف الصوتي مش متاح على الجهاز ده — اكتب رسالتك."
                        return@IconButton
                    }
                    micGate.attempt()
                }) {
                    Icon(
                        imageVector = Icons.Filled.Mic,
                        contentDescription = if (avatarState == AssistantAvatarState.LISTENING) "إيقاف الاستماع" else "تحدث",
                        tint = if (avatarState == AssistantAvatarState.LISTENING) FocusColors.onTint(FocusColors.Blue) else FocusColors.TextSecondary
                    )
                }
                IconButton(onClick = { send(input) }, enabled = input.isNotBlank() && !sending) {
                    Icon(
                        imageVector = Icons.Filled.Send,
                        contentDescription = "إرسال",
                        tint = FocusColors.onTint(FocusColors.Blue)
                    )
                }
            }
            voiceNote?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall,
                    color = FocusColors.TextMuted,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
            } ?: Spacer(Modifier.height(8.dp))
                } // نهاية شريط الرقاقات والإدخال المثبّت في الأسفل
            } // نهاية Box جسم الشات
        } else {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AssistantProfileTab(
                    profile = profile,
                    facts = facts,
                    nameDraft = nameDraft,
                    onNameDraftChange = { nameDraft = it },
                    onSaveName = {
                        val clean = nameDraft.trim()
                        if (clean.isBlank()) {
                            importStatus = "اكتب اسم المساعد الأول."
                        } else {
                            saveSettings(settings.copy(name = clean))
                            onAssistantNameChanged(clean)
                            importStatus = "تمام، من النهاردة هنادي المساعد «$clean»."
                        }
                    },
                    pasteDraft = pasteDraft,
                    onPasteDraftChange = { pasteDraft = it },
                    onSavePaste = {
                        importProfileText(pasteDraft, "النص الملصوق")
                        pasteDraft = ""
                    },
                    promptExpanded = promptExpanded,
                    onTogglePrompt = { promptExpanded = !promptExpanded },
                    onCopyPrompt = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("برومبت منظم", ASSISTANT_ONBOARDING_PROMPT)
                        )
                        importStatus = "اتنسخ البرومبت. الصقه في ChatGPT أو Gemini، وبعدين أعد الناتج هنا كنص أو PDF."
                    },
                    onPromptUnderstood = {
                        saveSettings(settings.copy(promptShown = true))
                        promptExpanded = false
                    },
                    onPickPdf = { pdfPicker.launch("application/pdf") },
                    onPickTxt = { txtPicker.launch("text/plain") },
                    importBusy = importBusy,
                    importStatus = importStatus,
                    onDeleteProfile = {
                        profile = ""
                        AssistantStore.saveProfile(context, "")
                        saveSettings(settings.copy(profileImported = false))
                        importStatus = "اتحذف الملف التعريفي."
                    },
                    onDeleteFact = { fact ->
                        facts = facts.filter { it.id != fact.id }
                        AssistantStore.saveFacts(context, facts)
                    },
                    onClearHistory = {
                        messages = emptyList()
                        conversationRepo.clearHistory()
                        // المرحلة 2 (v36): تحقق بإعادة القراءة — المسح حقيقي
                        // فقط إن اختفى السجل من التخزين فعلًا.
                        val remaining = AssistantStore.loadHistory(context)
                        importStatus = if (remaining.isEmpty()) {
                            "اتمسح سجل المحادثة."
                        } else {
                            "ما قدرتش أمسح سجل المحادثة — جرّب تاني."
                        }
                        addMessage("assistant", AssistantEngine.greeting(settings, snapshot))
                    },
                    historySavingEnabled = settings.historySavingEnabled,
                    onToggleHistorySaving = { saveSettings(settings.copy(historySavingEnabled = it)) },
                    suggestionsEnabled = settings.suggestionsEnabled,
                    onToggleSuggestions = { saveSettings(settings.copy(suggestionsEnabled = it)) },
                    excludedCategories = settings.excludedContextCategories,
                    onToggleCategory = { category, enabled ->
                        saveSettings(
                            settings.copy(
                                excludedContextCategories = if (enabled) {
                                    settings.excludedContextCategories + category
                                } else {
                                    settings.excludedContextCategories - category
                                }
                            )
                        )
                    },
                    onEditFact = { fact, newText ->
                        facts = facts.map { if (it.id == fact.id) it.copy(text = newText.trim()) else it }
                        AssistantStore.saveFacts(context, facts)
                    },
                    onEditMemory = { memory, newText ->
                        scope.launch {
                            val updated = withContext(Dispatchers.IO) {
                                AssistantMemoryStore.updateMemory(context, memory.id, newText, memory.category)
                            }
                            if (updated) {
                                memories = withContext(Dispatchers.IO) {
                                    AssistantMemoryStore.loadMemories(context)
                                }
                                importStatus = "اتعدلت الذكرى."
                            } else {
                                importStatus = "ما قدرتش أعدّل الذكرى — النص فاضي أو الذكرى مش موجودة."
                            }
                        }
                    },
                    onClearAllMemories = {
                        scope.launch {
                            val remaining = withContext(Dispatchers.IO) {
                                AssistantMemoryStore.clearAllMemories(context)
                            }
                            memories = if (remaining == 0) {
                                emptyList()
                            } else {
                                withContext(Dispatchers.IO) { AssistantMemoryStore.loadMemories(context) }
                            }
                            importStatus = if (remaining == 0) {
                                "اتمسحت كل الذكريات."
                            } else {
                                "ما قدرتش أمسح كل الذكريات — لسه فيه $remaining ذكرى."
                            }
                        }
                    },
                    onDeleteAllAssistantData = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AssistantStore.clearHistory(context)
                                AssistantMemoryStore.clearAllMemories(context)
                                AssistantStore.saveFacts(context, emptyList())
                                AssistantStore.saveProfile(context, "")
                            }
                            val historyLeft = AssistantStore.loadHistory(context).size
                            val memoriesLeft = withContext(Dispatchers.IO) {
                                AssistantMemoryStore.loadMemories(context)
                            }.size
                            messages = emptyList()
                            facts = emptyList()
                            profile = ""
                            memories = emptyList()
                            saveSettings(settings.copy(profileImported = false))
                            importStatus = if (historyLeft == 0 && memoriesLeft == 0) {
                                "اتمسحت كل بيانات المساعد: السجل والذكريات والحقائق والملف التعريفي."
                            } else {
                                "المسح ما اكتملش — لسه فيه سجل ($historyLeft) أو ذكريات ($memoriesLeft). جرّب تاني."
                            }
                            addMessage("assistant", AssistantEngine.greeting(settings, snapshot))
                        }
                    },
                    onOpenTasks = onOpenTasks,
                    onOpenCharacterSettings = onOpenCharacterSettings,
                    learnedEntries = snapshot.context.profileEntries,
                    // A2 (A-15): ذكريات قاعدة البيانات التي تطابق حقيقة في
                    // التفضيلات (من نسخ مزدوجة قديمة) لا تُعرض مرتين.
                    memories = memories.filter { memory ->
                        facts.none { it.text == memory.text }
                    },
                    onDeleteMemory = { memory ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                AssistantMemoryStore.deleteMemory(context, memory.id)
                            }
                            memories = memories.filter { it.id != memory.id }
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    // نافذة بوابة الميكروفون (شرح قبل أول طلب، وتلميح يدوي بعد الرفض).
    micGate.Dialog()
}

@Composable
private fun AssistantTabButton(selected: Boolean, label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) FocusColors.Blue else FocusColors.SurfaceHigh,
            contentColor = if (selected) FocusColors.onAccentFill(FocusColors.Blue) else FocusColors.TextPrimary
        )
    ) { Text(label) }
}

@Composable
private fun AssistantMessageBubble(message: AssistantChatMessage) {
    val isUser = message.role == "user"
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        // A4 (A-09): الفقاعة بعرض محتواها (حد أقصى 85%) — رسالة من كلمتين
        // لا تُرسم كلوح أزرق بعرض الشاشة.
        if (isUser) Spacer(Modifier.weight(0.15f))
        Surface(
            color = if (isUser) FocusColors.Blue else FocusColors.SurfaceHigh,
            shape = RoundedCornerShape(FocusSpacing.radiusCard),
            modifier = Modifier.weight(0.85f, fill = false)
        ) {
            Text(
                text = message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isUser) FocusColors.onAccentFill(FocusColors.Blue) else FocusColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
        if (!isUser) Spacer(Modifier.weight(0.15f))
    }
}

/**
 * صف رقاقات ملتفّ (A4/A-08، إصلاح عيب أول فتح للشات): الرقاقات تلتفّ على
 * أسطر بدل التمرير الأفقي، فلا تُقصّ أي رقاقة عند حافة الشاشة — التمرير
 * الأفقي كان يخفي الرقاقة الطرفية اليسرى («سجّل ورد اليوم»).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WrappedChipRow(content: @Composable () -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(FocusSpacing.chip),
        verticalArrangement = Arrangement.spacedBy(FocusSpacing.chip)
    ) {
        content()
    }
}

/** تبويب «عرّفني عليك»: البرومبت والاستيراد والملف والحقائق والاسم. */
@Composable
private fun AssistantProfileTab(
    profile: String,
    facts: List<LearnedFact>,
    nameDraft: String,
    onNameDraftChange: (String) -> Unit,
    onSaveName: () -> Unit,
    pasteDraft: String,
    onPasteDraftChange: (String) -> Unit,
    onSavePaste: () -> Unit,
    promptExpanded: Boolean,
    onTogglePrompt: () -> Unit,
    onCopyPrompt: () -> Unit,
    onPromptUnderstood: () -> Unit,
    onPickPdf: () -> Unit,
    onPickTxt: () -> Unit,
    importBusy: Boolean,
    importStatus: String?,
    onDeleteProfile: () -> Unit,
    onDeleteFact: (LearnedFact) -> Unit,
    onClearHistory: () -> Unit,
    onOpenTasks: () -> Unit,
    learnedEntries: List<AssistantProfileEntry> = emptyList(),
    memories: List<AssistantMemoryRow> = emptyList(),
    onDeleteMemory: (AssistantMemoryRow) -> Unit = {},
    historySavingEnabled: Boolean = true,
    onToggleHistorySaving: (Boolean) -> Unit = {},
    suggestionsEnabled: Boolean = true,
    onToggleSuggestions: (Boolean) -> Unit = {},
    // المرحلة 2 (v36): استبعاد الفئات + تعديل الذكريات/الحقائق + مسح شامل.
    excludedCategories: Set<String> = emptySet(),
    onToggleCategory: (String, Boolean) -> Unit = { _, _ -> },
    onEditFact: (LearnedFact, String) -> Unit = { _, _ -> },
    onEditMemory: (AssistantMemoryRow, String) -> Unit = { _, _ -> },
    onClearAllMemories: () -> Unit = {},
    onDeleteAllAssistantData: () -> Unit = {},
    /** تنفّذها MainActivity (المرحلة 5): فتح صفحة «شخصية المساعد». */
    onOpenCharacterSettings: () -> Unit = {}
) {
    var editingFactId by remember { mutableStateOf<String?>(null) }
    var editingFactDraft by remember { mutableStateOf("") }
    var editingMemoryId by remember { mutableStateOf<Long?>(null) }
    var editingMemoryDraft by remember { mutableStateOf("") }
    var confirmClearMemories by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.SurfaceHigh),
        shape = RoundedCornerShape(FocusSpacing.radiusCard)
    ) {
        Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
            Text(
                text = "عرّفني عليك",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "أول مرة: انسخ البرومبت اللي تحت والصقه في ChatGPT أو Gemini (التطبيق اللي بتستخدمه بكثرة وعنده معلومات كافية عنك)، وبعدين أعد الناتج هنا كنص ملصوق أو كملف PDF. كل البيانات دي على جهازك بس.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            if (promptExpanded) {
                Surface(
                    color = FocusColors.Surface,
                    shape = RoundedCornerShape(FocusSpacing.radiusCard)
                ) {
                    Text(
                        text = ASSISTANT_ONBOARDING_PROMPT,
                        style = MaterialTheme.typography.bodyMedium,
                        color = FocusColors.TextPrimary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCopyPrompt) {
                        Icon(imageVector = Icons.Filled.ContentCopy, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("نسخ البرومبت")
                    }
                    Button(onClick = onPromptUnderstood) { Text("فهمت، هبدأ") }
                }
            } else {
                OutlinedButton(onClick = onTogglePrompt) { Text("عرض برومبت التعريف") }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(FocusSpacing.radiusCard)
    ) {
        Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
            Text(
                text = "أعد الناتج إلى المساعد",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = pasteDraft,
                onValueChange = onPasteDraftChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("الصق نص الملف التعريفي هنا…") },
                minLines = 4,
                maxLines = 8
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onSavePaste, enabled = pasteDraft.isNotBlank()) {
                Text("حفظ النص الملصوق")
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onPickPdf, enabled = !importBusy) { Text("استيراد ملف PDF") }
                OutlinedButton(onClick = onPickTxt, enabled = !importBusy) { Text("استيراد ملف نصي (.txt)") }
                if (importBusy) CircularProgressIndicator(modifier = Modifier.size(24.dp))
            }
            Text(
                text = "استخراج نص الـ PDF يتم على جهازك بمكتبة PDFBox-Android. إن فشل الاستخراج (مثلًا ملف صور ممسوحة ضوئيًا من غير نص) هتظهر رسالة واضحة، وتقدر تنسخ النص وتلصقه فوق.",
                style = MaterialTheme.typography.labelSmall,
                color = FocusColors.TextMuted
            )
            importStatus?.let { status ->
                Spacer(Modifier.height(6.dp))
                Text(text = status, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
            }
            if (profile.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "ملفك التعريفي المحفوظ:",
                    style = MaterialTheme.typography.labelMedium,
                    color = FocusColors.TextSecondary
                )
                Text(
                    text = profile.take(300) + if (profile.length > 300) "…" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextPrimary
                )
                TextButton(onClick = onDeleteProfile) {
                    Text("حذف الملف التعريفي", color = FocusColors.Error)
                }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(FocusSpacing.radiusCard)
    ) {
        Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
            Text(
                text = "اسم المساعد",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = "الاسم اللي بتنادي بيه المساعد في المحادثة والقايمة الجانبية.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = onNameDraftChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = { Text("منظم") }
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = onSaveName) { Text("حفظ الاسم") }
            }
        }
    }

    // المرحلة 5: رابط صفحة «شخصية المساعد» — الشكل واللون والحركة والحجم.
    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(FocusSpacing.radiusCard)
    ) {
        Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
            Text(
                text = "شخصية المساعد",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = "شكل الروبوت ولونه ومستوى حركته وحجمه — مع معاينة حية.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onOpenCharacterSettings) { Text("فتح صفحة شخصية المساعد") }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(FocusSpacing.radiusCard)
    ) {
        Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
            Text(
                text = "الخصوصية والذاكرة",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = "كل بيانات المساعد على جهازك بس — مفيش حاجة بتطلع برّه، ولا مزود ذكاء اصطناعي متصل.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "حفظ سجل المحادثة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = FocusColors.TextPrimary
                    )
                    Text(
                        text = "عند الإيقاف، المحادثة بتظهر في الجلسة بس ومش بتتحفظ.",
                        style = MaterialTheme.typography.labelSmall,
                        color = FocusColors.TextMuted
                    )
                }
                Switch(checked = historySavingEnabled, onCheckedChange = onToggleHistorySaving)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "الاقتراحات الذكية",
                        style = MaterialTheme.typography.bodyMedium,
                        color = FocusColors.TextPrimary
                    )
                    Text(
                        text = "رقاقات مقترحة من بياناتك في المحادثة.",
                        style = MaterialTheme.typography.labelSmall,
                        color = FocusColors.TextMuted
                    )
                }
                Switch(checked = suggestionsEnabled, onCheckedChange = onToggleSuggestions)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "إيه اللي بيتخزن؟",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = AssistantPrivacyExplainer.STORED_LOCALLY,
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "إيه اللي بيطلع برّه جهازك؟",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = AssistantPrivacyExplainer.LEAVES_DEVICE,
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "إزاي تمسح كل حاجة؟",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = AssistantPrivacyExplainer.HOW_TO_DELETE,
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = AssistantPrivacyExplainer.NO_SENSITIVE_INFERENCE,
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "فئات مستبعدة من التخصيص",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = "الفئة المستبعدة مش بتتحمل في سياق المساعد أصلًا — لا في الردود ولا في الاقتراحات.",
                style = MaterialTheme.typography.labelSmall,
                color = FocusColors.TextMuted
            )
            Spacer(Modifier.height(6.dp))
            AssistantContextExclusions.EXCLUDABLE_CATEGORIES.forEach { (category, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = FocusColors.TextPrimary
                        )
                        Text(
                            text = if (category in excludedCategories) "مستبعدة من الردود والتخصيص" else "مسموح استخدامها",
                            style = MaterialTheme.typography.labelSmall,
                            color = FocusColors.TextMuted
                        )
                    }
                    Switch(
                        checked = category in excludedCategories,
                        onCheckedChange = { enabled -> onToggleCategory(category, enabled) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            if (confirmDeleteAll) {
                Text(
                    text = "هتمسح سجل المحادثة والذكريات والحقائق والملف التعريفي — خطوة نهائية. متأكد؟",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FocusColors.Error
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { confirmDeleteAll = false; onDeleteAllAssistantData() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("أيوه، امسح كل حاجة") }
                    OutlinedButton(
                        onClick = { confirmDeleteAll = false },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text("إلغاء") }
                }
            } else {
                OutlinedButton(
                    onClick = { confirmDeleteAll = true },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("مسح كل بيانات المساعد") }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(FocusSpacing.radiusCard)
    ) {
        Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
            Text(
                text = "الحقائق اللي اتعلمتها منك (${facts.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = "كل ما تقولي عن نفسك في المحادثة — هدف جديد أو مواعيد نومك مثلًا — بحفظه هنا وبستخدمه في ردودي، وبيتطور مع الاستخدام يوم بعد يوم.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            if (facts.isEmpty()) {
                Text(
                    text = "لسه ما اتعلمتش حاجة عنك. جرّب من المحادثة: «عرفني على هدفك الجديد» أو «قولي عن روتينك».",
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextMuted
                )
            } else {
                facts.forEach { fact ->
                    if (editingFactId == fact.id) {
                        OutlinedTextField(
                            value = editingFactDraft,
                            onValueChange = { editingFactDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            maxLines = 3
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (editingFactDraft.isNotBlank()) {
                                        onEditFact(fact, editingFactDraft)
                                    }
                                    editingFactId = null
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("حفظ التعديل") }
                            OutlinedButton(
                                onClick = { editingFactId = null },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("إلغاء") }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = fact.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FocusColors.onTint(FocusColors.Blue)
                                )
                                Text(
                                    text = fact.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FocusColors.TextPrimary
                                )
                            }
                            IconButton(onClick = {
                                editingFactId = fact.id
                                editingFactDraft = fact.text
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "تعديل الحقيقة",
                                    tint = FocusColors.TextMuted
                                )
                            }
                            IconButton(onClick = { onDeleteFact(fact) }) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "حذف الحقيقة",
                                    tint = FocusColors.TextMuted
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenTasks) { Text("فتح مهامي") }
                TextButton(onClick = onClearHistory) {
                    Text("مسح سجل المحادثة", color = FocusColors.Error)
                }
            }
        }
    }

    // ما تعلّمه المساعد من سلوكك (لا من كلامك فقط): أنماط محفوظة على جهازك.
    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(FocusSpacing.radiusCard)
    ) {
        Column(Modifier.fillMaxWidth().padding(FocusSpacing.card)) {
            Text(
                text = "اللي اتعلمته عنك من سلوكك",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = FocusColors.TextPrimary
            )
            Text(
                text = "احذف أي ذكرى لا تريدها.",
                style = MaterialTheme.typography.bodySmall,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            if (learnedEntries.isEmpty() && memories.isEmpty()) {
                Text(
                    text = "لسه بتعلم عنك — استخدم التطبيق أيامًا قليلة وستظهر هنا أنماطك (أفضل وقت تركيز، مدة الجلسة المفضلة، الفئات التي تتأخر).",
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextMuted
                )
            } else {
                learnedEntries.forEach { entry ->
                    Text(
                        text = "• ${entry.textValue}",
                        style = MaterialTheme.typography.bodySmall,
                        color = FocusColors.TextPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                }
                memories.forEach { memory ->
                    if (editingMemoryId == memory.id) {
                        OutlinedTextField(
                            value = editingMemoryDraft,
                            onValueChange = { editingMemoryDraft = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = false,
                            maxLines = 3
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (editingMemoryDraft.isNotBlank()) {
                                        onEditMemory(memory, editingMemoryDraft)
                                    }
                                    editingMemoryId = null
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("حفظ التعديل") }
                            OutlinedButton(
                                onClick = { editingMemoryId = null },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("إلغاء") }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = memory.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FocusColors.onTint(FocusColors.Blue)
                                )
                                Text(
                                    text = memory.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FocusColors.TextPrimary
                                )
                            }
                            IconButton(onClick = {
                                editingMemoryId = memory.id
                                editingMemoryDraft = memory.text
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.Edit,
                                    contentDescription = "تعديل الذكرى",
                                    tint = FocusColors.TextMuted
                                )
                            }
                            IconButton(onClick = { onDeleteMemory(memory) }) {
                                Icon(
                                    imageVector = Icons.Filled.Delete,
                                    contentDescription = "حذف الذكرى",
                                    tint = FocusColors.TextMuted
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                if (memories.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    if (confirmClearMemories) {
                        Text(
                            text = "هتمسح كل الذكريات المحفوظة (${memories.size}) — متأكد؟",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FocusColors.Error
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { confirmClearMemories = false; onClearAllMemories() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("أيوه، امسح الكل") }
                            OutlinedButton(
                                onClick = { confirmClearMemories = false },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("إلغاء") }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { confirmClearMemories = true },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("مسح كل الذكريات") }
                    }
                }
            }
        }
    }
}

/**
 * شريط حالة المحادثة (المرحلة 4، v36): يعرض الحالة الحقيقية فقط —
 * لا مؤشر دائم. التفكير/التنفيذ مع زر إيقاف أثناء التفكير فقط،
 * والخطأ مع إعادة محاولة، ودون اتصال كلافتة لا كخطأ.
 */
@Composable
private fun AssistantConversationStatusRow(
    state: AssistantConversationState,
    executingLabel: String?,
    errorText: String?,
    canStop: Boolean,
    onStop: () -> Unit,
    onRetry: () -> Unit
) {
    if (state == AssistantConversationState.IDLE) return
    val label = when (state) {
        AssistantConversationState.LISTENING -> state.label
        AssistantConversationState.THINKING -> state.label
        AssistantConversationState.EXECUTING -> executingLabel ?: state.label
        AssistantConversationState.SUCCESS -> state.label
        AssistantConversationState.NEEDS_CONFIRMATION -> state.label
        AssistantConversationState.ERROR -> state.label
        AssistantConversationState.OFFLINE -> state.label
        AssistantConversationState.IDLE -> state.label
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (state == AssistantConversationState.ERROR) FocusColors.SurfaceHigh else FocusColors.Surface
        ),
        shape = RoundedCornerShape(FocusSpacing.radiusCard),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state == AssistantConversationState.THINKING ||
                state == AssistantConversationState.EXECUTING
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = FocusColors.TextPrimary
                )
                Text(
                    text = when (state) {
                        AssistantConversationState.OFFLINE -> "المساعد المحلي شغال من بيانات جهازك."
                        AssistantConversationState.ERROR -> errorText ?: state.description
                        AssistantConversationState.NEEDS_CONFIRMATION -> "راجع بطاقة التأكيد تحت قبل ما تكمل."
                        else -> state.description
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = FocusColors.TextSecondary
                )
            }
            if (canStop) {
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("إيقاف") }
            }
            if (state == AssistantConversationState.ERROR) {
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onRetry,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("إعادة المحاولة") }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

/**
 * استخراج نص PDF على الجهاز عبر PDFBox-Android (com.tom-roush:pdfbox-android).
 * يتطلب تهيئة PDFBoxResourceLoader مرة واحدة في العملية قبل أول استخدام.
 * أي فشل يُعاد كـ Result.failure برسالة لطيفة في الواجهة، لا كراش.
 */
internal object AssistantPdfImport {
    @Volatile
    private var loaderReady = false

    fun extractText(context: Context, uri: Uri): Result<String> = runCatching {
        if (!loaderReady) {
            PDFBoxResourceLoader.init(context)
            loaderReady = true
        }
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("تعذر فتح الملف")
        stream.use { input ->
            PDDocument.load(input).use { document ->
                PDFTextStripper().getText(document).trim()
            }
        }
    }
}

/**
 * بطاقة المساعد الوحيدة في أعلى شاشة اليوم (A3 — دُمج فيها CompanionHomeSlot
 * فلا بطاقتا «مساعدك منظّم» مكررتان): صورة الرفيق أو نموذجه ثلاثي الأبعاد +
 * اسمه + دعوة واضحة لفتح المحادثة. البطاقة كلها قابلة للضغط، والزر يفتح
 * المحادثة مباشرة. عند تعطيل الرفيق ثلاثي الأبعاد تُعرض الصورة المرفوعة.
 */
@Composable
internal fun AssistantHomeCard(
    assistantName: String,
    onOpenAssistant: () -> Unit,
    preferences: FocusPreferences,
    companionController: CompanionController? = null,
    companion3DHost: Companion3DHost? = null,
    companionEnabled: Boolean = false,
    companionAnimationsEnabled: Boolean = true,
    /** إعدادات الشخصية (المرحلة 5): الشكل واللون ومستوى الحركة والحجم. */
    characterSettings: CharacterSettings = CharacterSettings.DEFAULT,
    /** متحكم حالة الشخصية المنطقي (المرحلة 5): للنوم بعد الخمول. */
    characterController: CharacterStateController? = null
) {
    val show3D = companionController != null && companion3DHost != null && companionEnabled
    // المرحلة 5: فحص النوم الدوري أثناء ظهور البطاقة — خمول 5 دقائق → نوم.
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            characterController?.tick()
        }
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        shape = RoundedCornerShape(FocusSpacing.radiusCard),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAssistant)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (show3D) {
                MONAZZEMCompanionView(
                    controller = companionController!!,
                    host = companion3DHost!!,
                    modifier = Modifier.size(characterSettings.size.homeDp.dp),
                    enabled = true,
                    animationsEnabled = companionAnimationsEnabled &&
                        characterSettings.motionLevel != CharacterMotionLevel.OFF,
                    form = characterSettings.form,
                    theme = characterSettings.colorTheme,
                    onReturnedToIdle = characterController?.let { { it.onReturnedToIdle() } }
                )
            } else {
                AvatarPortrait(
                    avatarPath = preferences.avatarPath,
                    name = preferences.studentName,
                    styleIndex = preferences.companionStyle,
                    size = 52.dp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "مساعدك $assistantName",
                    style = MaterialTheme.typography.titleSmall,
                    color = FocusColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "اسأله عن وردك ومهامك والصلاة الجاية — وعرّفه عليك عشان يفهمك أكتر.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextSecondary
                )
            }
            Button(onClick = onOpenAssistant, shape = RoundedCornerShape(16.dp)) { Text("اسألني") }
        }
    }
}
