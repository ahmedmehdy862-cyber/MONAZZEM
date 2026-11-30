package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * شاشات التكافؤ — المرحلة 5 (v36).
 *
 * كل قسم كان غائبًا عن ويندوز يصل هنا بنفس تصميم أندرويد وبنفس البيانات
 * الحقيقية، مع اختلاف الأحجام الطبيعية فقط: المساعد، المصحف، الأذكار،
 * الإعدادات، مركز الإشعارات، مواقيت الصلاة، الرسائل، التحديثات، الدعم،
 * النوتة، المواد/الامتحانات، اليوم، وشاشة مزامنة ببطاقات. عربي فقط،
 * RTL، فاتح/داكن عبر MonazzemDesktopTheme.
 *
 * سلامة الصورة (قاعدة صارمة): لا رفع لصورة المستخدم ولا مزامنة لها ولا
 * رابط عام — شاشة الدعم هنا بلا رفع صور إطلاقًا (أندرويد يرفع صور
 * الدعم إلى Blob خاص؛ سطح المكتب لا يملك ذلك المسار في v36، فالرسالة
 * نصية فقط + واتساب احتياطي). اسم العرض المحلي يُحفظ على الجهاز فقط.
 */

/** إصدار التطبيق الحالي كما في app/build.gradle.kts — ترفعه المرحلة 8 إلى 0.36.0/45. */
object DesktopVersion {
    const val NAME = "0.35.0"
    const val CODE = 44
}

private const val UPDATE_BASE = "https://update-site-sigma.vercel.app"
private const val SUPPORT_WHATSAPP = "201110200193"

@Composable
private fun ParityColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun ParityTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun ParityCard(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

// ---------------------------------------------------------------- مساعد

@Composable
fun AssistantScreenDesktop(state: DesktopAppState) {
    val engine = state.assistantEngine
    val store = state.assistantStore
    /** متحكم النطق الصوتي (VOICE-REPLIES): كل رد نص + نطق، أبدًا صوت فقط. */
    val voice = state.voiceController
    val speaking by voice.speaking.collectAsState()
    val speakReplies by voice.speakReplies.collectAsState()
    val voiceStatus by voice.status.collectAsState()
    val characterSettings = state.characterSettings
    var input by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(store.history()) }
    var thinking by remember { mutableStateOf(false) }
    /** نافذة تأكيد مسح كل بيانات المساعد (DESK-SEC-3) — لا مسح صامت. */
    var showWipeAllDialog by remember { mutableStateOf(false) }
    // حالة الشخصية الحقيقية: تُقاد من حالة المحادثة الفعلية فقط —
    // تفكير أثناء الرد، نجاح بعد إجراء منفَّذ فعلًا، خطأ على فشل صريح،
    // استماع بانتظار تأكيد المستخدم. لا نجاح وهمي أبدًا.
    val characterController = remember {
        DesktopCharacterStateController(
            object : DesktopCharacterAnimationSink {
                override val isEnabled: Boolean = true
                override fun play(pose: DesktopCompanionPose) {}
            },
            motionLevel = characterSettings.motionLevel
        )
    }
    characterController.motionLevel = characterSettings.motionLevel
    // نسخة Compose من الحالة الحالية — `current` نفسه var خالص بلا
    // State، فتُزامَن هذه النسخة عند كل تطبيق لتُعيد الواجهة الرسم.
    var characterState by remember { mutableStateOf(characterController.current) }
    fun applyCharacter(next: DesktopCharacterState) {
        characterController.apply(next)
        characterState = characterController.current
    }
    /** حالة آخر رد — يعود إليها الرفيق عند انتهاء النطق. */
    var lastReplyState by remember { mutableStateOf<DesktopConversationState?>(null) }
    // فحص توفر الصوت العربي مرة عند فتح المحادثة (بلا نطق).
    LaunchedEffect(Unit) { voice.refreshStatus() }
    // النطق الحقيقي يقود حالة SPEAKING: أثناء الكلام يتحول الرفيق
    // إلى SPEAKING (فقط إن كان الرد قراءة/تحية — النطق لا يقطع نجاحًا
    // ولا خطأً أبدًا)، وعند انتهائه يعود لحالة الرد نفسه.
    LaunchedEffect(speaking) {
        if (speaking) {
            if (lastReplyState == DesktopConversationState.IDLE) {
                applyCharacter(DesktopCharacterState.SPEAKING)
            }
        } else {
            lastReplyState?.let { characterController.applyConversationState(it) }
            characterState = characterController.current
        }
    }
    val suggestions = remember { engine.suggestions(todayKey()) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ParityTitle("المساعد «منظم»")
            Spacer(Modifier.weight(1f))
            // تحكمات الصوت (VOICE-REPLIES): تشغيل/إيقاف النطق (افتراضيًا
            // يعمل) + إيقاف نطق جارٍ. إيقاف الصوت لا يحذف النص أبدًا.
            if (speaking) {
                Button(onClick = { voice.stop() }) { Text("إيقاف النطق") }
            }
            OutlinedButton(onClick = { voice.setSpeakReplies(!speakReplies) }) {
                Text(if (speakReplies) "الصوت: يعمل" else "الصوت: متوقف")
            }
            if (characterSettings.companionEnabled) {
                CharacterMiniViewDesktop(
                    settings = characterSettings,
                    characterState = characterState,
                    onReturnedToIdle = {
                        characterController.onReturnedToIdle()
                        characterState = characterController.current
                    }
                )
            }
            OutlinedButton(onClick = { state.screen = Screen.Character }) { Text("شخصية المساعد") }
        }
        ParityCard {
            Text("رفيقك داخل التطبيق — يفهم أوامرك بالعربية وينفذها فعلًا. ذاكرته على هذا الجهاز فقط.")
            Text("الرفيق هنا ثنائي الأبعاد متحرك (صور مرسومة من النموذج) — ويندوز لا يعرض نموذجًا ثلاثي الأبعاد.", fontSize = 12.sp)
            // حالة النطق الصوتي — صادقة دائمًا: جاهز باسم الصوت، أو سبب
            // عدم التوفر مع طريق التثبيت. النص يظهر دائمًا في كل حال.
            when (val status = voiceStatus) {
                is DesktopVoiceStatus.Ready ->
                    Text("الردود تُنطَق بصوت عربي (${status.voiceName}).", fontSize = 12.sp)
                DesktopVoiceStatus.NoArabicVoice ->
                    Text(
                        "النطق الصوتي غير متاح: لا يوجد صوت عربي مثبَّت على هذا الجهاز — " +
                            "ثبّته من إعدادات ويندوز (الوقت واللغة ← الكلام ← إضافة أصوات ← العربية). الردود تظهر نصًا دائمًا.",
                        fontSize = 12.sp
                    )
                DesktopVoiceStatus.NotWindows ->
                    Text("النطق الصوتي متاح على ويندوز فقط — الردود تظهر نصًا دائمًا.", fontSize = 12.sp)
                DesktopVoiceStatus.Unknown -> { /* لم يُفحَص بعد — بلا ضجيج. */ }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(messages, key = { it.at }) { msg ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp)) {
                        Text(if (msg.role == "user") "أنت" else "منظم", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(msg.text, fontSize = 14.sp)
                    }
                }
            }
            if (thinking) {
                item { Text("منظم يكتب…", fontSize = 13.sp) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (s in suggestions) {
                OutlinedButton(onClick = {
                    input = s
                }) { Text(s, fontSize = 12.sp) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                // حد الطول (DESK-SEC-2): قصّ عند الكتابة عند 2000 حرف —
                // نفس حد أندرويد؛ المحرك يرفض الطويل أيضًا كطبقة ثانية.
                onValueChange = { input = it.take(AssistantChatLimits.MAX_CHAT_CHARS) },
                label = { Text("اكتب طلبك…") },
                singleLine = true,
                modifier = Modifier.weight(1f).semantics { contentDescription = "رسالة إلى المساعد" },
            )
            Button(
                onClick = {
                    val text = input.trim()
                    if (text.isBlank()) return@Button
                    input = ""
                    thinking = true
                    applyCharacter(DesktopCharacterState.THINKING)
                    store.appendHistory("user", text)
                    val reply = engine.respond(text, todayKey())
                    // نقطة الخنق (VOICE-REPLIES): النص يُحفَظ أولًا ثم
                    // يُنطَق — بلا مسار رد نصي فقط.
                    lastReplyState = reply.toConversationState()
                    characterController.applyConversationState(lastReplyState!!)
                    characterState = characterController.current
                    deliverAssistantReply(reply, store, voice)
                    for (action in reply.actions) {
                        if (action is AssistantDesktopAction.OpenSection) state.screen = action.screen
                    }
                    messages = store.history()
                    thinking = false
                    state.refresh(triggerAutoSync = true)
                },
            ) { Text("إرسال") }
        }
        if (input.isNotEmpty()) {
            Text("${input.length} / ${AssistantChatLimits.MAX_CHAT_CHARS} حرف", fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val facts = remember(messages) { store.facts() }
            if (facts.isNotEmpty()) {
                Text("أتذكر عنك: " + facts.joinToString("؛ ") { "${it.key}: ${it.value}" }, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = {
                store.clearHistory()
                messages = emptyList()
            }) { Text("مسح سجل المحادثة") }
            TextButton(onClick = {
                store.clearFacts()
                state.refresh(triggerAutoSync = false)
            }) { Text("مسح ما تعلمه المساعد") }
            TextButton(onClick = { showWipeAllDialog = true }) { Text("انسي كل شيء") }
        }
        if (showWipeAllDialog) {
            AlertDialog(
                onDismissRequest = { showWipeAllDialog = false },
                confirmButton = {
                    TextButton(onClick = {
                        showWipeAllDialog = false
                        store.clearFacts()
                        store.clearHistory()
                        // رسالة تأكيد بعد المسح — كمسار أمر المحادثة نفسه:
                        // نص محفوظ + نطق عبر نقطة الخنق نفسها.
                        lastReplyState = DesktopConversationState.IDLE
                        deliverAssistantReply(
                            AssistantDesktopReply("مسحت كل ما تعلمته وسجل المحادثة."),
                            store, voice
                        )
                        messages = store.history()
                    }) { Text("مسح كل شيء") }
                },
                dismissButton = {
                    TextButton(onClick = { showWipeAllDialog = false }) { Text("إلغاء") }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("مسح كل بيانات المساعد؟", fontWeight = FontWeight.Bold)
                        Text("سيُمسح كل ما تعلمه المساعد وسجل المحادثة نهائيًا، ولا يمكن التراجع عن ذلك.")
                    }
                },
            )
        }
    }
}

// ---------------------------------------------------------------- مصحف

@Composable
fun QuranReaderScreenDesktop(state: DesktopAppState) {
    val repo = state.repo
    val today = todayKey()
    val settings = remember { repo.wirdSettings() }
    val total = remember { repo.wirdTotalPages() }
    var page by remember { mutableStateOf(settings.nextPage(total).coerceIn(1, 604)) }
    var zoomIndex by remember { mutableStateOf(QuranData.DEFAULT_ZOOM_INDEX) }
    var jump by remember { mutableStateOf("") }
    val logged = remember { repo.wirdLogged(today) }
    val zoom = QuranData.ZOOM_LEVELS[zoomIndex]
    val ayahs = remember(page) { QuranData.pageAyahs(page) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("المصحف — ${QuranData.pageTitle(page)}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { if (page > 1) page-- }, enabled = page > 1) { Text("◀ السابقة") }
            Text("صفحة $page من 604", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { if (page < 604) page++ }, enabled = page < 604) { Text("التالية ▶") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("التكبير:")
            for (i in QuranData.ZOOM_LEVELS.indices) {
                if (zoomIndex == i) {
                    Button(onClick = { zoomIndex = i }) { Text("${(QuranData.ZOOM_LEVELS[i] * 100).toInt()}٪") }
                } else {
                    OutlinedButton(onClick = { zoomIndex = i }) { Text("${(QuranData.ZOOM_LEVELS[i] * 100).toInt()}٪") }
                }
            }
            Spacer(Modifier.weight(1f))
            OutlinedTextField(
                value = jump,
                onValueChange = { jump = digitsToLatin(it).filter { ch -> ch.isDigit() }.take(3) },
                label = { Text("اذهب لصفحة") },
                singleLine = true,
                modifier = Modifier.width(120.dp),
            )
            Button(onClick = {
                jump.toIntOrNull()?.let { if (it in 1..604) page = it }
            }) { Text("اذهب") }
        }
        Card(Modifier.fillMaxWidth().weight(1f)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (ayahs.isEmpty()) {
                    Text("تعذّر تحميل نص هذه الصفحة — تأكد من سلامة ملفات المصحف المضمّنة.")
                } else {
                    for (ayah in ayahs) {
                        Text(
                            "${ayah.text} ﴿${ayah.ayah}﴾",
                            fontSize = (20 * zoom).sp,
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    repo.logWird(today, settings.pagesPerDay, settings.surah)
                    state.refresh()
                },
                enabled = !logged,
            ) { Text(if (logged) "سجّلت ورد اليوم ✓" else "سجّل ورد اليوم (${settings.pagesPerDay} صفحات)") }
            OutlinedButton(onClick = { page = settings.nextPage(repo.wirdTotalPages()).coerceIn(1, 604) }) {
                Text("صفحة ورد اليوم")
            }
        }
        Text("النص العثماني المضمّن (Tanzil)؛ مطابقة الأسطر الخمسة عشر حرفيًا غير ممكنة بالبيانات الحالية — نفس قيد أندرويد.", fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------- أذكار

@Composable
fun AdhkarScreenDesktop(state: DesktopAppState) {
    val progress = state.adhkarProgress
    val today = todayKey()
    var version by remember { mutableStateOf(0) }
    val items = QuranData.adhkar
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("أذكار الصباح والمساء")
        Text("المصدر: ${QuranData.adhkarSource.ifBlank { "حصن المسلم" }} — ${progress.doneCount(today)} من ${items.size} أذكار اكتملت اليوم.")
        LinearProgressIndicator(
            progress = if (items.isEmpty()) 0f else progress.doneCount(today).toFloat() / items.size,
            modifier = Modifier.fillMaxWidth(),
        )
        key(version) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { item ->
                val remaining = progress.remaining(item, today)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(item.text, fontSize = 15.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("المتبقي: $remaining من ${item.repeat}", fontSize = 13.sp)
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = {
                                    progress.completeOnce(item, today)
                                    version++
                                },
                                enabled = remaining > 0,
                            ) { Text(if (remaining > 0) "تم ✓" else "اكتمل ✓") }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = {
                                progress.reset(item, today)
                                version++
                            }) { Text("إعادة") }
                        }
                    }
                }
            }
            }
        }
        Text("العداد يُصفّر كل يوم جديد؛ والتقدم محلي على هذا الجهاز فقط.", fontSize = 12.sp)
    }
}

// ---------------------------------------------------------------- إعدادات

@Composable
fun SettingsScreenDesktop(state: DesktopAppState) {
    val settings = state.settings
    val repo = state.repo
    var theme by remember { mutableStateOf(settings.theme) }
    var displayName by remember { mutableStateOf(settings.displayName.ifBlank { repo.userName() }) }
    var autoStart by remember { mutableStateOf(settings.autoStartEnabled) }
    var autoStartNote by remember { mutableStateOf<String?>(null) }
    var tray by remember { mutableStateOf(settings.trayEnabled) }
    var floating by remember { mutableStateOf(settings.floatingWidgetsEnabled) }
    var notifications by remember { mutableStateOf(settings.notificationsEnabled) }
    ParityColumn {
        ParityTitle("الإعدادات")
        ParityCard {
            Text("المظهر", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((key, label) in listOf("light" to "فاتح", "dark" to "داكن", "system" to "حسب النظام")) {
                    if (theme == key) {
                        Button(onClick = {
                            theme = key
                            settings.theme = key
                            state.dark = key == "dark"
                        }) { Text(label) }
                    } else {
                        OutlinedButton(onClick = {
                            theme = key
                            settings.theme = key
                            state.dark = key == "dark"
                        }) { Text(label) }
                    }
                }
            }
            Text("«حسب النظام» يعرض الفاتح حاليًا — كشف سمة ويندوز غير متوفر في v36.", fontSize = 12.sp)
        }
        ParityCard {
            Text("الملف الشخصي (محلي فقط)", fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("اسم العرض") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                settings.displayName = displayName
                repo.saveUserName(displayName)
                state.refresh(triggerAutoSync = false)
            }) { Text("حفظ الاسم") }
            Text("الصورة الشخصية تبقى على جهازك فقط — لا تُرفع ولا تُزامَن ولا تظهر في أي ويدجت. (لا رفع صور في نسخة ويندوز.)", fontSize = 12.sp)
        }
        ParityCard {
            Text("بدء التشغيل والإشعارات", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = autoStart, onCheckedChange = {
                    autoStart = it
                    settings.autoStartEnabled = it
                    autoStartNote = AutoStartManager.apply(it)
                })
                Text("تشغيل مُنظِّم تلقائيًا مع بدء ويندوز (اختياري)")
            }
            autoStartNote?.let { Text(it, fontSize = 12.sp) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = tray, onCheckedChange = {
                    tray = it
                    settings.trayEnabled = it
                    state.refresh(triggerAutoSync = false)
                })
                Text("إظهار أيقونة شريط المهام (Tray) مع الإجراءات السريعة")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = floating, onCheckedChange = {
                    floating = it
                    settings.floatingWidgetsEnabled = it
                    state.refresh(triggerAutoSync = false)
                })
                Text("تفعيل الويدجتات العائمة على سطح المكتب")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = notifications, onCheckedChange = {
                    notifications = it
                    settings.notificationsEnabled = it
                })
                Text("إشعارات ويندوز (بالونات Tray)")
            }
        }
        ParityCard {
            Text("الويدجتات العائمة", fontWeight = FontWeight.Bold)
            Text("افتح أي ويدجت من لوحة التحكم أو من هنا — تظهر نافذة عائمة مستقلة خارج نافذة التطبيق، ويمكن سحبها وتغيير حجمها، ويُحفظ موضعها.")
            FloatingWidgetPicker(state)
        }
        ParityCard {
            Text("البيانات والخصوصية", fontWeight = FontWeight.Bold)
            Text("قاعدة بيانات ويندوز نصية (غير مشفرة) — فجوة موثقة ومقبولة في v36 (D-5). كلمة مرور المزامنة في Credential Manager فقط، لا في أي ملف.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    state.assistantStore.clearFacts()
                    state.assistantStore.clearHistory()
                    state.refresh(triggerAutoSync = false)
                }) { Text("مسح كل بيانات المساعد") }
            }
        }
        ParityCard {
            Text("حول التطبيق", fontWeight = FontWeight.Bold)
            Text("مُنظِّم — ويندوز، الإصدار ${DesktopVersion.NAME} (بناء ${DesktopVersion.CODE}). التوزيع عبر QUBIXStore فقط.")
        }
    }
}

// ---------------------------------------------------------------- إشعارات

@Composable
fun NotificationsScreenDesktop(state: DesktopAppState) {
    val log = state.notificationLog
    var entries by remember { mutableStateOf(log.list()) }
    val dbEntries = remember { state.repo.notificationLog() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("مركز الإشعارات")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                TrayNotifier.show("مُنظِّم", "إشعار تجريبي — هكذا تظهر إشعارات ويندوز (بالون Tray).")
                log.add("test", "إشعار تجريبي")
                entries = log.list()
            }) { Text("إشعار تجريبي") }
            OutlinedButton(onClick = {
                log.clear()
                entries = emptyList()
            }) { Text("مسح السجل") }
        }
        if (entries.isEmpty() && dbEntries.isEmpty()) {
            ParityCard {
                Text("لا توجد إشعارات بعد.", fontWeight = FontWeight.Medium)
                Text("إشعارات ويندوز تظهر كبالونات من أيقونة شريط المهام؛ وإشعارات الهاتف (الأذان والورد والتمارين) تفتح شاشتها عند النقر — أما على ويندوز فتُسجَّل هنا.", fontSize = 13.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries, key = { it.at }) { entry ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text(entry.text, fontSize = 14.sp)
                            Text(
                                "${entry.kind} • " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale("ar"))
                                    .format(java.util.Date(entry.at)),
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
                items(dbEntries, key = { "db-${it.id}" }) { entry ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text(entry.action.ifBlank { entry.kind }, fontSize = 14.sp)
                            Text(
                                "${entry.kind} • " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale("ar"))
                                    .format(java.util.Date(entry.at)),
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- مواقيت

@Composable
fun PrayerTimesScreenDesktop(state: DesktopAppState) {
    val store = state.prayerStore
    var latitude by remember { mutableStateOf(store.get("lat", PrayerTimes.DEFAULT_LATITUDE.toString())?.toDoubleOrNull() ?: PrayerTimes.DEFAULT_LATITUDE) }
    var longitude by remember { mutableStateOf(store.get("lon", PrayerTimes.DEFAULT_LONGITUDE.toString())?.toDoubleOrNull() ?: PrayerTimes.DEFAULT_LONGITUDE) }
    var latText by remember { mutableStateOf(latitude.toString()) }
    var lonText by remember { mutableStateOf(longitude.toString()) }
    val today = LocalDate.now()
    val times = remember(latitude, longitude) { PrayerTimes.compute(today, latitude, longitude) }
    val now = LocalTime.now()
    val (nextName, nextTime) = times.nextPrayer(now)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("مواقيت الصلاة — ${displayDay(today.format(DateTimeFormatter.ISO_LOCAL_DATE))}")
        ParityCard {
            Text("الصلاة القادمة: $nextName — ${PrayerTimes.format(nextTime)}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            val minutesLeft = java.time.Duration.between(
                java.time.LocalDateTime.of(today, now),
                java.time.LocalDateTime.of(if (nextTime.isAfter(now)) today else today.plusDays(1), nextTime),
            ).toMinutes()
            Text("المتبقي: ${minutesLeft / 60} ساعة و ${minutesLeft % 60} دقيقة تقريبًا.")
        }
        for ((name, time) in times.all()) {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(PrayerTimes.format(time), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (name == nextName) Text("  • التالية", fontSize = 12.sp)
                }
            }
        }
        ParityCard {
            Text("الموقع والطريقة", fontWeight = FontWeight.Bold)
            Text("الطريقة المصرية (الفجر 19.5°، العشاء 17.5°) — نفس افتراضي أندرويد. الحساب فلكي دون اتصال، بدقة تقريبية ±1–2 دقيقة عن التقويم الرسمي.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it },
                    label = { Text("خط العرض") },
                    singleLine = true,
                    modifier = Modifier.width(150.dp),
                )
                OutlinedTextField(
                    value = lonText,
                    onValueChange = { lonText = it },
                    label = { Text("خط الطول") },
                    singleLine = true,
                    modifier = Modifier.width(150.dp),
                )
                Button(onClick = {
                    val lat = latText.toDoubleOrNull()
                    val lon = lonText.toDoubleOrNull()
                    if (lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0) {
                        latitude = lat
                        longitude = lon
                        store.put("lat", lat.toString())
                        store.put("lon", lon.toString())
                    }
                }) { Text("حفظ الموقع") }
            }
            OutlinedButton(onClick = {
                latitude = PrayerTimes.DEFAULT_LATITUDE
                longitude = PrayerTimes.DEFAULT_LONGITUDE
                latText = latitude.toString()
                lonText = longitude.toString()
                store.put("lat", latText)
                store.put("lon", lonText)
            }) { Text("القاهرة (الافتراضي)") }
        }
    }
}

// ---------------------------------------------------------------- رسائل

data class TeamMessageDesktop(val id: String, val title: String, val body: String, val at: String)

private val messagesJson = Json { ignoreUnknownKeys = true }

fun parseTeamMessages(raw: String): List<TeamMessageDesktop> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val root = messagesJson.parseToJsonElement(raw)
        val arr: JsonArray = when (root) {
            is JsonArray -> root
            is JsonObject -> root["messages"]?.jsonArray
                ?: root["data"]?.jsonArray
            else -> null
        } ?: return emptyList()
        arr.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            TeamMessageDesktop(
                id = obj["id"]?.jsonPrimitive?.content ?: "",
                title = obj["title"]?.jsonPrimitive?.content ?: "",
                body = obj["body"]?.jsonPrimitive?.content ?: "",
                at = obj["at"]?.jsonPrimitive?.content ?: obj["created_at"]?.jsonPrimitive?.content ?: "",
            )
        }.filter { it.title.isNotBlank() || it.body.isNotBlank() }
    }.getOrDefault(emptyList())
}

@Composable
fun MessagesScreenDesktop(state: DesktopAppState) {
    var messages by remember { mutableStateOf<List<TeamMessageDesktop>>(emptyList()) }
    var status by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("رسائل الفريق")
        Button(
            onClick = {
                loading = true
                status = null
                state.scope.launch(Dispatchers.IO) {
                    val pid = state.session.profileId.orEmpty()
                    val url = "$UPDATE_BASE/api/messages?profile=windows&version=${DesktopVersion.CODE}&uid=$pid" +
                        if (pid.isBlank()) "" else "&pid=$pid"
                    val fetched = runCatching {
                        val client = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(10)).build()
                        val req = HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofSeconds(10)).GET().build()
                        val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
                        if (resp.statusCode() == 200) resp.body() else null
                    }.getOrNull()
                    if (fetched != null) {
                        messages = parseTeamMessages(fetched)
                        // ذاكرة محلية للقطات الويدجت (team-messages) — بلا شبكة داخل الويدجت.
                        DesktopPropsStore(java.io.File(SyncStore.dataDir(), "team-messages.properties"))
                            .put("cache", fetched)
                        status = if (messages.isEmpty()) "لا توجد رسائل جديدة." else "تم التحديث — ${messages.size} رسائل."
                    } else {
                        status = "تعذّر الاتصال بالخادم — تحقق من الإنترنت وحاول مجددًا."
                    }
                    loading = false
                }
            },
            enabled = !loading,
        ) { Text(if (loading) "جارٍ التحديث…" else "تحديث الرسائل") }
        status?.let { Text(it, fontSize = 13.sp) }
        if (messages.isEmpty()) {
            ParityCard { Text("لا توجد رسائل فريق معروضة. الرسائل تصل من الخادم نفسه الذي يرسلها إلى الهاتف.") }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(messages, key = { it.id.ifBlank { it.title } }) { msg ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(msg.title, fontWeight = FontWeight.Bold)
                            Text(msg.body, fontSize = 14.sp)
                            if (msg.at.isNotBlank()) Text(msg.at, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- تحديثات

@Composable
fun UpdatesScreenDesktop(state: DesktopAppState) {
    var latestName by remember { mutableStateOf<String?>(null) }
    var latestCode by remember { mutableStateOf<Int?>(null) }
    var windowsUrl by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("التحديثات")
        ParityCard {
            Text("الإصدار الحالي: ${DesktopVersion.NAME} (بناء ${DesktopVersion.CODE})", fontWeight = FontWeight.Bold)
            Text("التوزيع عبر QUBIXStore فقط — لا Google Play.")
        }
        Button(
            onClick = {
                loading = true
                status = null
                state.scope.launch(Dispatchers.IO) {
                    val fetched = runCatching {
                        val client = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofSeconds(10)).build()
                        val req = HttpRequest.newBuilder(URI.create("$UPDATE_BASE/api/latest"))
                            .timeout(Duration.ofSeconds(10)).GET().build()
                        val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
                        if (resp.statusCode() == 200) resp.body() else null
                    }.getOrNull()
                    if (fetched == null) {
                        status = "تعذّر الاتصال بخادم التحديثات — تحقق من الإنترنت."
                    } else {
                        runCatching {
                            val root = messagesJson.parseToJsonElement(fetched).jsonObject
                            latestName = root["versionName"]?.jsonPrimitive?.content
                                ?: root["version"]?.jsonPrimitive?.content
                            latestCode = root["versionCode"]?.jsonPrimitive?.content?.toIntOrNull()
                            val win = root["windows"]
                            windowsUrl = when (win) {
                                is JsonObject -> win["downloadUrl"]?.jsonPrimitive?.content
                                    ?: win["url"]?.jsonPrimitive?.content
                                else -> win?.jsonPrimitive?.content
                            } ?: root["windowsDownloadUrl"]?.jsonPrimitive?.content
                            status = when {
                                latestCode == null -> "وصل الرد لكن صيغته غير مفهومة — أعد المحاولة لاحقًا."
                                latestCode!! > DesktopVersion.CODE -> "يوجد إصدار أحدث: $latestName — حمّله من المتجر."
                                else -> "إصدارك هو الأحدث."
                            }
                        }.onFailure {
                            status = "وصل الرد لكن تعذّرت قراءته."
                        }
                    }
                    loading = false
                }
            },
            enabled = !loading,
        ) { Text(if (loading) "جارٍ الفحص…" else "فحص التحديثات") }
        status?.let { Text(it, fontSize = 14.sp) }
        if (latestName != null) {
            ParityCard {
                Text("أحدث إصدار على الخادم: $latestName (بناء ${latestCode ?: "؟"})")
                windowsUrl?.let { Text("رابط ويندوز: $it", fontSize = 12.sp) }
            }
        }
    }
}

// ---------------------------------------------------------------- دعم

@Composable
fun SupportScreenDesktop(state: DesktopAppState) {
    val repo = state.repo
    var name by remember { mutableStateOf(state.settings.displayName.ifBlank { repo.userName() }) }
    var contact by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val sent = remember { repo.supportMessages() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("الدعم")
        ParityCard {
            Text("اكتب رسالتك وستصل إلى فريق مُنظِّم. تُحفظ نسخة على جهازك أولًا، ثم تُرسل إلى الخادم.")
            Text("بلا رفع صور في نسخة ويندوز (صور الدعم في أندرويد تذهب إلى مخزن Blob خاص فقط).", fontSize = 12.sp)
        }
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("اسمك") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = contact, onValueChange = { contact = it },
            label = { Text("وسيلة تواصل (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = body, onValueChange = { body = it },
            label = { Text("رسالتك") }, modifier = Modifier.fillMaxWidth().height(140.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (body.isBlank()) {
                        status = "اكتب رسالتك أولًا."
                        return@Button
                    }
                    sending = true
                    status = null
                    val id = repo.insertSupportMessage(name.ifBlank { "مستخدم ويندوز" }, contact, body.trim())
                    state.scope.launch(Dispatchers.IO) {
                        val payload = buildString {
                            append("{")
                            append("\"name\":${jsonString(name.ifBlank { "مستخدم ويندوز" })},")
                            append("\"contact\":${jsonString(contact)},")
                            append("\"body\":${jsonString(body.trim())},")
                            append("\"version\":${jsonString(DesktopVersion.NAME)},")
                            append("\"uid\":${jsonString(state.session.profileId ?: "desktop")}")
                            append("}")
                        }
                        val ok = runCatching {
                            val client = HttpClient.newBuilder()
                                .connectTimeout(Duration.ofSeconds(10)).build()
                            val req = HttpRequest.newBuilder(URI.create("$UPDATE_BASE/api/support"))
                                .timeout(Duration.ofSeconds(15))
                                .header("Content-Type", "application/json")
                                .POST(HttpRequest.BodyPublishers.ofString(payload)).build()
                            val resp = client.send(req, HttpResponse.BodyHandlers.ofString())
                            resp.statusCode() in 200..299
                        }.getOrDefault(false)
                        if (ok) {
                            repo.updateSupportStatus(id, "sent")
                            status = "أُرسلت رسالتك ✓ — سنرد عليك قريبًا."
                            body = ""
                        } else {
                            status = "حُفظت رسالتك على جهازك ولم تُرسل — تحقق من الاتصال وحاول مجددًا (أو استخدم واتساب أدناه)."
                        }
                        sending = false
                        state.refresh(triggerAutoSync = false)
                    }
                },
                enabled = !sending,
            ) { Text(if (sending) "جارٍ الإرسال…" else "إرسال") }
            OutlinedButton(onClick = {
                runCatching {
                    java.awt.Desktop.getDesktop().browse(URI.create("https://wa.me/$SUPPORT_WHATSAPP"))
                }
            }) { Text("واتساب الدعم") }
        }
        status?.let { Text(it, fontSize = 13.sp) }
        if (sent.isNotEmpty()) {
            Text("رسائلك السابقة:", fontWeight = FontWeight.Medium)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sent, key = { it.id }) { msg ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp)) {
                            Text(msg.body, fontSize = 14.sp)
                            Text(if (msg.status == "sent") "أُرسلت ✓" else "محفوظة على الجهاز (لم تُرسل)", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

private fun jsonString(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

// ---------------------------------------------------------------- نوتة

@Composable
fun NotesScreenDesktop(state: DesktopAppState) {
    val repo = state.repo
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    val notes = remember { repo.notes() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("النوتة")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("عنوان الملاحظة") }, singleLine = true, modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                if (title.isNotBlank() || body.isNotBlank()) {
                    repo.addNote(title.ifBlank { "ملاحظة" }, body)
                    title = ""
                    body = ""
                    state.refresh()
                }
            }) { Text("إضافة") }
        }
        OutlinedTextField(
            value = body, onValueChange = { body = it },
            label = { Text("نص الملاحظة") }, modifier = Modifier.fillMaxWidth().height(90.dp),
        )
        if (notes.isEmpty()) {
            ParityCard { Text("لا توجد ملاحظات بعد — اكتب أول ملاحظة أعلاه.") }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(notes, key = { it.id }) { note ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(note.title.ifBlank { "ملاحظة" }, fontWeight = FontWeight.Bold)
                            if (note.body.isNotBlank()) Text(note.body, fontSize = 14.sp)
                            Row {
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = {
                                    repo.deleteNote(note.id)
                                    state.refresh()
                                }) { Text("حذف") }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- مواد

@Composable
fun SubjectsScreenDesktop(state: DesktopAppState) {
    val repo = state.repo
    var subjectName by remember { mutableStateOf("") }
    var examTitle by remember { mutableStateOf("") }
    var selectedSubject by remember { mutableStateOf<Long?>(null) }
    val subjects = remember { repo.subjectsFull() }
    val exams = remember { repo.examsFrom(System.currentTimeMillis() - 24 * 3600_000L) }
    val events = remember { repo.eventsFrom(System.currentTimeMillis()) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("المواد والامتحانات")
        Text("المواد", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = subjectName, onValueChange = { subjectName = it },
                label = { Text("اسم مادة جديدة") }, singleLine = true, modifier = Modifier.weight(1f),
            )
            Button(onClick = {
                if (subjectName.isNotBlank()) {
                    repo.addSubject(subjectName)
                    subjectName = ""
                    state.refresh()
                }
            }) { Text("إضافة مادة") }
        }
        if (subjects.isEmpty()) {
            Text("لا توجد مواد بعد.", fontSize = 13.sp)
        } else {
            for (subject in subjects) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(subject.name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text("هدف ${subject.goalMinutes} دقيقة", fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = {
                            repo.deleteSubject(subject.id)
                            state.refresh()
                        }) { Text("حذف") }
                    }
                }
            }
        }
        Text("الامتحانات القادمة", fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = examTitle, onValueChange = { examTitle = it },
                label = { Text("عنوان الامتحان") }, singleLine = true, modifier = Modifier.weight(1f),
            )
            if (subjects.isNotEmpty()) {
                for (subject in subjects.take(4)) {
                    if (selectedSubject == subject.id) {
                        Button(onClick = { selectedSubject = null }) { Text(subject.name) }
                    } else {
                        OutlinedButton(onClick = { selectedSubject = subject.id }) { Text(subject.name) }
                    }
                }
            }
            Button(
                onClick = {
                    val sid = selectedSubject ?: subjects.firstOrNull()?.id ?: return@Button
                    if (examTitle.isNotBlank()) {
                        repo.addExam(sid, examTitle, System.currentTimeMillis() + 7 * 24 * 3600_000L)
                        examTitle = ""
                        state.refresh()
                    }
                },
                enabled = examTitle.isNotBlank() && subjects.isNotEmpty(),
            ) { Text("إضافة (بعد أسبوع)") }
        }
        Text("تُضاف الامتحانات بتاريخ بعد أسبوع افتراضيًا — عدّل التاريخ من الهاتف إن احتجت تاريخًا محددًا.", fontSize = 12.sp)
        if (exams.isEmpty()) {
            Text("لا توجد امتحانات قادمة مسجلة.", fontSize = 13.sp)
        } else {
            for (exam in exams) {
                val subjectName = subjects.firstOrNull { it.id == exam.subjectId }?.name ?: ""
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${exam.title} — $subjectName", modifier = Modifier.weight(1f))
                        Text(displayDay(java.time.Instant.ofEpochMilli(exam.at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE)), fontSize = 12.sp)
                        TextButton(onClick = {
                            repo.deleteExam(exam.id)
                            state.refresh()
                        }) { Text("حذف") }
                    }
                }
            }
        }
        if (events.isNotEmpty()) {
            Text("أحداث قادمة:", fontWeight = FontWeight.Bold)
            for (event in events.take(5)) {
                Text("• ${event.title} — ${java.time.Instant.ofEpochMilli(event.startsAt).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))}")
            }
        }
    }
}

// ---------------------------------------------------------------- اليوم

@Composable
fun TodayScreenDesktop(state: DesktopAppState) {
    val repo = state.repo
    val today = todayKey()
    val tasks = remember { repo.tasks().filter { !it.isDone } }
    val done = remember { repo.tasks().count { it.isDone } }
    val total = tasks.size + done
    val events = remember { repo.eventsFrom(System.currentTimeMillis()) }
    val intentionStore = state.intentionStore
    var intention by remember { mutableStateOf(intentionStore.get(today)) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("اليوم — ${displayDay(today)}")
        AssistantCompanionCard(state)
        ParityCard {
            Text("نية اليوم", fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = intention, onValueChange = { intention = it },
                label = { Text("ما نيتك اليوم؟") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = {
                intentionStore.set(today, intention.trim())
                state.refresh(triggerAutoSync = false)
            }) { Text("حفظ النية") }
        }
        ParityCard {
            Text("إنجاز اليوم: $done من $total مهام", fontWeight = FontWeight.Medium)
            LinearProgressIndicator(
                progress = if (total == 0) 0f else done.toFloat() / total,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (tasks.isEmpty()) {
            ParityCard { Text("لا توجد مهام نشطة اليوم — يومك خالٍ.") }
        } else {
            for (task in tasks.take(10)) {
                TaskCard(
                    task = task,
                    onToggleDone = {
                        repo.setTaskDone(task.id, it)
                        state.refresh()
                    },
                    onDelete = {
                        repo.deleteTask(task.id)
                        state.refresh()
                    },
                )
            }
        }
        if (events.isNotEmpty()) {
            Text("جدول اليوم:", fontWeight = FontWeight.Bold)
            for (event in events.take(5)) {
                Text("• ${event.title} — ${java.time.Instant.ofEpochMilli(event.startsAt).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))}")
            }
        }
    }
}

// ---------------------------------------------------------------- مزامنة

@Composable
fun SyncScreenDesktop(state: DesktopAppState) {
    val session = state.session
    val maskedId = session.profileId?.let { id ->
        if (id.length <= 8) "••••" else id.take(4) + "••••" + id.takeLast(4)
    } ?: "غير مرتبط"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ParityTitle("المزامنة")
        ParityCard {
            Text("الحساب", fontWeight = FontWeight.Bold)
            Text("معرّف الحساب: $maskedId")
            Text(
                state.lastSyncText() ?: "لم تتم مزامنة بعد على هذا الجهاز.",
                fontSize = 13.sp,
            )
            Text(
                "المزامنة التلقائية تسحب عند الفتح ثم كل 15 دقيقة، وتدفع بعد هدوء التغييرات. ليست فورية خلال دقيقة — هكذا يعمل المسار التلقائي فعلًا.",
                fontSize = 12.sp,
            )
            if (state.linked && !session.passphrasePersisted) {
                Text(
                    "تنبيه: تعذّر حفظ كلمة المرور في خزنة ويندوز — الربط يعمل طوال هذه الجلسة فقط، وستُطلب كلمة المرور عند الفتح التالي.",
                    fontSize = 13.sp,
                )
            }
        }
        ParityCard {
            Text("المزامنة التلقائية", fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = state.autoSyncEnabled,
                    onCheckedChange = { state.setAutoSync(it) },
                    modifier = Modifier.semantics { contentDescription = "تفعيل المزامنة التلقائية" },
                )
                Text("مفعّلة — سحب عند الفتح ودفع تلقائي بعد التغييرات")
            }
        }
        ParityCard {
            Text("مزامنة يدوية", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { state.syncNow() }, enabled = !state.syncBusy && state.linked) {
                    Text(if (state.syncBusy) "جارٍ…" else "مزامنة الآن (سحب + رفع)")
                }
                OutlinedButton(onClick = { state.pullNow() }, enabled = !state.syncBusy && state.linked) { Text("سحب فقط") }
                OutlinedButton(onClick = { state.pushNow() }, enabled = !state.syncBusy && state.linked) { Text("رفع البيانات فقط") }
            }
            state.syncMessage?.let { Text(it, fontSize = 13.sp) }
        }
        if (state.showChangePassphrase) {
            ChangePassphraseCard(state)
        } else {
            OutlinedButton(onClick = { state.showChangePassphrase = true }) { Text("تغيير كلمة المرور") }
        }
        ParityCard {
            Text("الحساب", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { state.unlink() }) { Text("تسجيل الخروج") }
                OutlinedButton(
                    onClick = { state.deleteAccount() },
                    enabled = !state.syncBusy,
                ) { Text(if (state.confirmDeleteAccount) "تأكيد الحذف نهائيًا" else "حذف حساب المزامنة") }
            }
            if (state.confirmDeleteAccount) {
                Text("سيُحذف حساب المزامنة ونسخته من الخادم نهائيًا — اضغط «تأكيد الحذف» مجددًا.", fontSize = 12.sp)
            }
        }
    }
}
