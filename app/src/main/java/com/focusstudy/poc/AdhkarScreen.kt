package com.focusstudy.poc

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * أذكار الصباح والمساء من حصن المسلم (الفصل 27: أذكار الصباح والمساء).
 *
 * القائمة واحدة للصباح والمساء كما في الكتاب، والتقدم يُحفَظ منفصلًا لكل فترة
 * داخل الجلسة. النقر على الذكر يُنقص عدّاده حتى يكتمل.
 *
 * التقدم محفوظ محليًا في [AdhkarProgressStore] (التاريخ + العدّادات المتبقية)
 * فيُستعاد عند فتح الشاشة ولو خرج المستخدم منها، ويُصفَّر مع يوم جديد.
 */
@Composable
internal fun AdhkarScreen(index: AdhkarIndex, initialMorning: Boolean, onBack: () -> Unit) {
    var morning by rememberSaveable { mutableStateOf(initialMorning) }
    val context = LocalContext.current
    val todayKey = remember { LocalDate.now().toString() }
    val progressStore = remember(context) { AdhkarProgressStore(context) }
    val savedProgress = remember(progressStore, todayKey) {
        progressStore.load(todayKey, index.items.size)
    }
    var morningLeft by remember { mutableStateOf(savedProgress?.morning) }
    var focusMode by rememberSaveable { mutableStateOf(true) }
    var focusPos by rememberSaveable(morning) { mutableStateOf(0) }
    val undoStack = remember { mutableStateListOf<Pair<Int, Int>>() }
    LaunchedEffect(morning) { undoStack.clear() }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var audioMessage by remember { mutableStateOf<String?>(null) }
    var audioBusy by remember { mutableStateOf(false) }
    var reciteActive by remember { mutableStateOf(AdhkarRecitePlayer.state != null) }
    var listeningNow by remember { mutableStateOf(AdhkarRecitePlayer.state?.listening == true) }
    var reminderTick by remember { mutableStateOf(0) }
    DisposableEffect(Unit) {
        AdhkarRecitePlayer.onStateChanged = { reciteActive = it != null; listeningNow = it?.listening == true }
        onDispose { AdhkarRecitePlayer.onStateChanged = null }
    }
    var eveningLeft by remember { mutableStateOf(savedProgress?.evening) }

    val defaults = index.items.map { it.repeat }
    val left = if (morning) (morningLeft ?: defaults) else (eveningLeft ?: defaults)
    fun setLeft(next: List<Int>) {
        if (morning) morningLeft = next else eveningLeft = next
    }
    // كل تغيير في العدّادات يُحفظ فورًا، فيبقى التقدم بعد الخروج من الشاشة.
    LaunchedEffect(morningLeft, eveningLeft) {
        if (morningLeft != null || eveningLeft != null) {
            progressStore.save(todayKey, morningLeft ?: defaults, eveningLeft ?: defaults)
            // بدأت ولم تكتمل؟ يذكّرك منظم لاحقًا (UnfinishedNudge)؛ اكتملت أو لم تبدأ: يلغي التذكير.
            listOf(true to (morningLeft ?: defaults), false to (eveningLeft ?: defaults)).forEach { (isMorning, l) ->
                runCatching { UnfinishedNudgeScheduler.onProgress(context, isMorning, l != defaults, l.sum()) }
            }
            runCatching { AdhkarWidget.refreshAll(context) }
        }
    }
    val doneCount = left.count { it == 0 }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("رجوع") }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "الأذكار",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    index.chapter,
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextSecondary
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PeriodChip(label = "أذكار الصباح", selected = morning, onSelect = { morning = true })
            PeriodChip(label = "أذكار المساء", selected = !morning, onSelect = { morning = false })
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PeriodChip(label = "عرض مريح", selected = focusMode, onSelect = { focusMode = true })
            PeriodChip(label = "القائمة", selected = !focusMode, onSelect = { focusMode = false })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { setLeft(defaults); focusPos = 0; undoStack.clear() }) { Text("إعادة من البداية") }
        }
        val toggleRecite: (Boolean) -> Unit = toggleRecite@{ respond ->
                    if (reciteActive) {
                        AdhkarRecitePlayer.stop(context)
                        return@toggleRecite
                    }
                    audioBusy = true
                    audioMessage = "يُجهَّز الصوت…"
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            val catalog = AdhkarAudio.fetchCatalog()
                                ?: return@withContext FetchResult.NO_NETWORK
                            val periodResult = AdhkarAudio.downloadPeriod(context, catalog, index.items, morning) { done, total ->
                                audioMessage = "يُحمَّل الصوت… ${QuranData.arabicDigits(done)} من ${QuranData.arabicDigits(total)}"
                            }
                            if (periodResult == FetchResult.OK) {
                                // مقاطع التذكيرات المنطوقة صغيرة وتُحمَّل مع نفس الدفعة.
                                listOf(
                                    DhikrReminderScheduler.MORNING,
                                    DhikrReminderScheduler.EVENING,
                                    DhikrReminderScheduler.NIGHT
                                ).forEach { AdhkarAudio.downloadReminder(context, catalog, it) }
                            }
                            periodResult
                        }
                        if (result == FetchResult.OK) {
                            audioMessage = null
                            audioBusy = false
                            AdhkarRecitePlayer.start(
                                context, morning, index.items,
                                if (focusMode) focusPos.coerceIn(0, index.items.lastIndex) else 0,
                                respond = respond
                            )
                        } else {
                            audioMessage = fetchFailureMessage(result, AdhkarAudio.lastHttpCode)
                            audioBusy = false
                        }
                    }
        }
        val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) toggleRecite(true)
            else audioMessage = "الميكروفون محتاج إذن عشان «ردّد معي». فعّله من إعدادات التطبيق أو استخدم «استماع»."
        }
        val onDeviceVoice = remember { AssistantVoice.isOnDeviceAvailable(context) }
        // أمر صوتي/نصي «ابدأ الأذكار» من المساعد: يبدأ وضع «ردّد معي» إن أمكن، وإلا استماع عادي.
        LaunchedEffect(Unit) {
            if (AdhkarPendingStart.consume() && !reciteActive) {
                if (AdhkarRecitePlayer.canRespond(context)) toggleRecite(true)
                else if (onDeviceVoice) micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                else toggleRecite(false)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = !audioBusy, onClick = { toggleRecite(false) }) {
                Text(if (reciteActive) "إيقاف الاستماع" else "استماع")
            }
            if (listeningNow) Text("بسمع ردّك…", color = FocusColors.TextSecondary)
            if (onDeviceVoice && !reciteActive) {
                TextButton(enabled = !audioBusy, onClick = {
                    if (AdhkarRecitePlayer.canRespond(context)) toggleRecite(true)
                    else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                }) { Text("ردّد معي") }
            }
            if (focusMode) {
                val reminderItem = index.items[focusPos.coerceIn(0, index.items.lastIndex)]
                reminderTick // يعيد التكوين بعد الإضافة أو الإلغاء
                val existingReminder = remember(reminderItem.id, reminderTick) {
                    AdhkarCustomReminders.reminderFor(context, reminderItem.id)
                }
                TextButton(onClick = {
                    if (existingReminder != null) {
                        AdhkarCustomReminders.remove(context, reminderItem.id)
                        reminderTick++
                    } else {
                        android.app.TimePickerDialog(
                            context,
                            { _, hour, minute ->
                                AdhkarCustomReminders.add(
                                    context,
                                    AdhkarCustomReminders.Entry(reminderItem.id, hour, minute)
                                )
                                reminderTick++
                            },
                            18, 0, true
                        ).show()
                    }
                }) {
                    Text(
                        if (existingReminder != null)
                            "إلغاء التذكير ${QuranData.arabicDigits(existingReminder.hour)}:${"%02d".format(existingReminder.minute)}"
                        else "تذكير يومي"
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            audioMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        if (focusMode) {
            // ذكر واحد في كل مرة بمساحة واسعة: شريط مجزأ + نص كبير متوسط + عدّاد دائري.
            val safePos = focusPos.coerceIn(0, index.items.lastIndex)
            val item = index.items[safePos]
            val remaining = left.getOrNull(safePos) ?: item.repeat
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                index.items.forEachIndexed { idx, it ->
                    val itemDone = (left.getOrNull(idx) ?: it.repeat) == 0
                    Box(
                        Modifier.weight(1f).height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(
                                when {
                                    itemDone -> FocusColors.Teal
                                    idx == safePos -> FocusColors.Teal.copy(alpha = 0.45f)
                                    else -> FocusColors.Surface
                                }
                            )
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "ذكر ${QuranData.arabicDigits(safePos + 1)} من ${QuranData.arabicDigits(index.items.size)}",
                style = MaterialTheme.typography.bodyMedium,
                color = FocusColors.TextSecondary
            )
            Spacer(Modifier.height(14.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        item.text,
                        fontSize = 22.sp,
                        lineHeight = 42.sp,
                        textAlign = TextAlign.Center,
                        color = FocusColors.TextPrimary
                    )
                    if (item.virtue != null) {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "فضله: ${item.virtue}",
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 24.sp,
                            textAlign = TextAlign.Center,
                            color = FocusColors.TextSecondary
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            val doneTaps = item.repeat - remaining
            val hundred = TasbeehMath.isHundredTasbeeh(item.text, item.repeat)
            var soundOn by remember { mutableStateOf(TasbeehSound.isOn(context)) }
            // إيقاف مؤقت: العدّ يتجمّد ولا تُحتسب الضغطات، والتقدم محفوظ فتكمل من حيث وقفت.
            var paused by rememberSaveable(item.id, morning) { mutableStateOf(false) }
            var hadithShownFor by rememberSaveable { mutableStateOf("") }
            LaunchedEffect(Unit) { TasbeehSound.warmUp(context) }
            TasbeehRing(
                done = doneTaps,
                total = item.repeat,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                paused = paused,
                onTap = {
                    if (remaining > 0 && !paused) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (remaining == 1) TasbeehSound.done(context) else TasbeehSound.tick(context)
                        undoStack.add(safePos to remaining)
                        val next = left.toMutableList()
                        next[safePos] = remaining - 1
                        setLeft(next)
                    }
                }
            )
            if (hundred) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "الحسنات المرجوّة: ${QuranData.arabicDigits(TasbeehMath.hasanat(doneTaps))}",
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    fontWeight = FontWeight.Bold,
                    color = androidx.compose.ui.graphics.Color(0xFFE6B450)
                )
            }
            TasbeehMath.caption(doneTaps, item.repeat)?.let {
                val voiceContext = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.runtime.LaunchedEffect(it) {
                    // يُنطق فقط حين تتغيّر الجملة بضغطة حقيقية (لا عند فتح الشاشة على عدّاد قديم).
                    if (doneTaps > 0) CharacterVoice.speakCaption(voiceContext, it)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    it,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    style = MaterialTheme.typography.bodyMedium,
                    color = FocusColors.TextSecondary
                )
            }
            if (remaining > 0 && doneTaps > 0) {
                TextButton(
                    onClick = { paused = !paused },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) { Text(if (paused) "كمّل من ${QuranData.arabicDigits(doneTaps)}" else "إيقاف مؤقت") }
            }
            TextButton(
                onClick = { soundOn = !soundOn; TasbeehSound.setOn(context, soundOn) },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text(if (soundOn) "صوت النقرة: مفعّل" else "صوت النقرة: متوقف") }
            if (hundred && remaining == 0 && hadithShownFor != todayKey + item.id) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { hadithShownFor = todayKey + item.id },
                    confirmButton = { TextButton(onClick = { hadithShownFor = todayKey + item.id }) { Text("تمام") } },
                    title = { Text(TasbeehMath.HADITH_INTRO) },
                    text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(TasbeehMath.HADITH_QUESTION, textAlign = TextAlign.Center, lineHeight = 34.sp, fontSize = 18.sp)
                            Spacer(Modifier.height(10.dp))
                            Text(TasbeehMath.HADITH_ANSWER, textAlign = TextAlign.Center, lineHeight = 34.sp, fontSize = 18.sp,
                                color = androidx.compose.ui.graphics.Color(0xFFE6B450))
                            Spacer(Modifier.height(8.dp))
                            Text(TasbeehMath.HADITH_SOURCE, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
                        }
                    }
                )
            }
            // بعد اكتمال العدّاد ينتقل تلقائيًا للذكر التالي بعد لحظة قصيرة.
            LaunchedEffect(remaining, safePos, morning) {
                if (remaining == 0 && safePos < index.items.lastIndex) {
                    delay(400)
                    focusPos = safePos + 1
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { if (safePos > 0) focusPos = safePos - 1 }) { Text("السابق") }
                TextButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        val last = undoStack.removeAt(undoStack.lastIndex)
                        val next = left.toMutableList()
                        next[last.first] = last.second
                        setLeft(next)
                        focusPos = last.first
                    }
                ) { Text("تراجع") }
                TextButton(onClick = {
                    if (remaining > 0) {
                        undoStack.add(safePos to remaining)
                        val next = left.toMutableList()
                        next[safePos] = 0
                        setLeft(next)
                    }
                }) { Text("قرأته") }
                TextButton(onClick = { if (safePos < index.items.lastIndex) focusPos = safePos + 1 }) { Text("التالي") }
            }
            Spacer(Modifier.height(4.dp))
        } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "أكملت $doneCount من ${index.items.size}",
                style = MaterialTheme.typography.bodyMedium,
                color = FocusColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(FocusSpacing.item)
        ) {
            itemsIndexed(index.items) { position, item ->
                val remaining = left.getOrNull(position) ?: item.repeat
                val done = remaining == 0
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (done) FocusColors.Teal.copy(alpha = 0.15f) else FocusColors.Surface
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (remaining > 0) {
                            val next = left.toMutableList()
                            next[position] = remaining - 1
                            setLeft(next)
                        }
                    }
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(FocusSpacing.card),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            item.text,
                            fontSize = 19.sp,
                            lineHeight = 34.sp,
                            color = FocusColors.TextPrimary
                        )
                        if (item.virtue != null) {
                            Text(
                                "فضله: ${item.virtue}",
                                style = MaterialTheme.typography.bodySmall,
                                color = FocusColors.TextSecondary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (done) "تم ✓" else "المتبقي: $remaining من ${item.repeat}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (done) FocusColors.onTint(FocusColors.Green) else FocusColors.TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "اضغط للعدّ",
                                style = MaterialTheme.typography.labelSmall,
                                color = FocusColors.TextSecondary
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "المصدر: ${index.source} — ${index.sourceUrl}",
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextSecondary
                )
            }
        }
        }
    }
}

@Composable
private fun PeriodChip(label: String, selected: Boolean, onSelect: () -> Unit) {
    TextButton(onClick = onSelect) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) FocusColors.onTint(FocusColors.Teal) else FocusColors.TextSecondary
        )
    }
}
