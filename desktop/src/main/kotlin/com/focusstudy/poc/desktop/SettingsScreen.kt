package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.awt.Desktop

/** Last lines of the crash log, newest last, so the screen stays small. */
internal fun crashLogTail(text: String, maxLines: Int = 40): String =
    text.lines().filter { it.isNotBlank() }.takeLast(maxLines).joinToString("\n")

/**
 * Windows settings: theme, today dashboard, and the local crash log (read, open its folder,
 * clear). The crash log never leaves the device; the person decides what to share.
 */
@Composable
fun SettingsSection(state: DesktopAppState) {
    var log by remember { mutableStateOf(CrashLog.read()) }
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.verticalScroll(rememberScrollState())
    ) {
        Text("الإعدادات", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        OutlinedButton(onClick = { state.replayTour() }) { Text("إعادة الجولة التعريفية") }
        val news = if (RemoteSwitches.enabled("whatsNew")) RemoteContent.current.whatsNew else emptyList()
        if (news.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ما الجديد", fontWeight = FontWeight.Bold)
                    news.sortedByDescending { it.date }.take(5).forEach { item ->
                        Text(item.title, fontWeight = FontWeight.Medium)
                        Text(item.body, fontSize = 13.sp)
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("الثيم", fontWeight = FontWeight.Bold)
                Text("اختر شكلًا كاملًا للتطبيق. التغيير فوري ويُحفظ.", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { state.pack = null; ThemePackStore.save(null); state.deactivatePhotoPack() }, enabled = state.pack != null) {
                        Text("الكلاسيكي")
                    }
                    ThemePacks.builtIn.forEach { p ->
                        OutlinedButton(
                            onClick = { state.pack = p; ThemePackStore.save(p.id); state.deactivatePhotoPack() },
                            enabled = state.pack?.id != p.id,
                        ) { Text(p.nameAr) }
                    }
                    ThemePackDownloads.installed().forEach { e ->
                        OutlinedButton(
                            onClick = { state.pack = e.pack; ThemePackStore.save(e.pack.id); state.deactivatePhotoPack() },
                            enabled = state.pack?.id != e.pack.id,
                        ) { Text(e.pack.nameAr) }
                    }
                }
                if (state.pack != null || state.photoPackId != null) {
                    Text("قوة الخلفية: ${(state.sceneIntensity * 100).toInt()}٪", fontSize = 12.sp)
                    androidx.compose.material3.Slider(
                        value = state.sceneIntensity,
                        onValueChange = { state.sceneIntensity = SceneIntensityStore.clamp(it) },
                        onValueChangeFinished = { SceneIntensityStore.save(state.sceneIntensity) },
                        valueRange = 0f..1f,
                    )
                }
                PhotoPackSection(state)
            }
        }

        ThemeStoreCard(state)

        CompanionPickerCard()

        PrivacyInfoCard()

        UserRegistryCard(RepoMetaStore(state.repo))

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("النافذة المصغرة", fontWeight = FontWeight.Bold)
                Text("نافذة صغيرة فوق باقي النوافذ بالصلاة القادمة ومهام اليوم وسجل الصلاة والعادات والتسبيح.", fontSize = 12.sp)
                OutlinedButton(onClick = { state.showDashboard = !state.showDashboard }) {
                    Text(if (state.showDashboard) "إغلاق النافذة" else "فتح النافذة")
                }
            }
        }

        val scope = rememberCoroutineScope()
        var update by remember { mutableStateOf<UpdateResult?>(null) }
        var checking by remember { mutableStateOf(false) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("التحديثات", fontWeight = FontWeight.Bold)
                Text("النسخة الحالية: ${UpdateCheck.currentVersion()}", fontSize = 12.sp)
                when (val r = update) {
                    is UpdateResult.Newer -> {
                        Text("نسخة أحدث متاحة: ${r.feed.version}", fontSize = 13.sp)
                        if (r.feed.required) Text("هذا التحديث ضروري لاستمرار عمل التطبيق بشكل صحيح — من فضلك حدّث الآن.", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = {
                            runCatching { Desktop.getDesktop().browse(java.net.URI(r.feed.downloadUrl)) }
                        }) { Text("تنزيل النسخة الجديدة") }
                    }
                    is UpdateResult.UpToDate -> Text("أنت على آخر نسخة.", fontSize = 13.sp)
                    is UpdateResult.Failed -> Text(r.reason, fontSize = 13.sp)
                    null -> {}
                }
                OutlinedButton(enabled = !checking, onClick = {
                    checking = true
                    scope.launch {
                        update = withContext(Dispatchers.IO) { UpdateCheck.check() }
                        checking = false
                    }
                }) { Text(if (checking) "جارٍ الفحص…" else "تحقق من التحديثات") }
            }
        }

        var unfOn by remember { mutableStateOf(state.repo.syncMeta(UnfinishedNudgeDesktop.KEY_ON) != "0") }
        var unfMin by remember { mutableStateOf(UnfinishedNudgeDesktop.intervalOrDefault(state.repo.syncMeta(UnfinishedNudgeDesktop.KEY_INTERVAL)?.toIntOrNull())) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("كمّل اللي بدأته", fontWeight = FontWeight.Bold)
                Text("لو بدأت أذكار الصباح أو المساء وما كمّلتهاش، منظم يفكّرك بعد المدة اللي تختارها، حتى ٣ مرات وبعدها يبطّل. يبطّل لو خلّصت الأذكار أو خلص اليوم.", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        unfOn = !unfOn
                        state.repo.putSyncMeta(UnfinishedNudgeDesktop.KEY_ON, if (unfOn) "1" else "0")
                    }) { Text(if (unfOn) "إيقاف التذكير" else "تشغيل التذكير") }
                    if (unfOn) UnfinishedNudgeDesktop.INTERVALS.forEach { m ->
                        if (unfMin == m) Button(onClick = {}) { Text(if (m == 60) "ساعة" else "$m دقيقة") }
                        else OutlinedButton(onClick = {
                            unfMin = m
                            state.repo.putSyncMeta(UnfinishedNudgeDesktop.KEY_INTERVAL, m.toString())
                        }) { Text(if (m == 60) "ساعة" else "$m دقيقة") }
                    }
                }
            }
        }
        var adhanOn by remember { mutableStateOf(state.repo.syncMeta("pref_adhan_enabled") != "0") }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("الأذان والتنبيهات", fontWeight = FontWeight.Bold)
                Text("عند وقت الصلاة يظهر إشعار من أيقونة التطبيق بجوار الساعة ويُشغَّل الأذان، والتطبيق مفتوح أو مصغَّر.", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        adhanOn = !adhanOn
                        state.repo.putSyncMeta("pref_adhan_enabled", if (adhanOn) "1" else "0")
                    }) { Text(if (adhanOn) "إيقاف تنبيه الأذان" else "تشغيل تنبيه الأذان") }
                    OutlinedButton(onClick = { AdhanPlayer.play() }) { Text("جرّب الأذان") }
                    OutlinedButton(onClick = { AdhanPlayer.stop() }) { Text("إيقاف الصوت") }
                }
                var followUpOn by remember { mutableStateOf(state.repo.syncMeta(PrayerFollowUpDesktop.ENABLED_KEY) != "0") }
                Text("بعد خمس عشرة دقيقة من وقت كل صلاة يظهر إشعار لتسجيلها، وتظهر أزرار التسجيل في قائمة أيقونة التطبيق. لا يظهر إن سجّلتها.", fontSize = 12.sp)
                OutlinedButton(onClick = {
                    followUpOn = !followUpOn
                    state.repo.putSyncMeta(PrayerFollowUpDesktop.ENABLED_KEY, if (followUpOn) "1" else "0")
                }) { Text(if (followUpOn) "إيقاف تذكير تسجيل الصلاة" else "تشغيل تذكير تسجيل الصلاة") }
            }
        }

        val smartStore = remember { RepoMetaStore(state.repo) }
        var morningMsgOn by remember { mutableStateOf(SmartMessages.enabled(smartStore, true)) }
        var eveningMsgOn by remember { mutableStateOf(SmartMessages.enabled(smartStore, false)) }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("الرسائل الذكية", fontWeight = FontWeight.Bold)
                Text("رسالة صباح وواحدة مساء عن يومك الحقيقي، ومتابعة واحدة كحد أقصى لو الشغل لسه مفتوح. الساعة تتعلم من ساعات استخدامك.", fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        morningMsgOn = !morningMsgOn
                        SmartMessages.setEnabled(smartStore, true, morningMsgOn)
                    }) { Text(if (morningMsgOn) "إيقاف رسالة الصباح" else "تشغيل رسالة الصباح") }
                    OutlinedButton(onClick = {
                        eveningMsgOn = !eveningMsgOn
                        SmartMessages.setEnabled(smartStore, false, eveningMsgOn)
                    }) { Text(if (eveningMsgOn) "إيقاف رسالة المساء" else "تشغيل رسالة المساء") }
                }
            }
        }

        GeneralRemindersCard(state)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("سجل الأعطال", fontWeight = FontWeight.Bold)
                Text("يُحفظ على جهازك فقط، ولا يُرسل لأي مكان.", fontSize = 12.sp)
                if (log.isBlank()) {
                    Text("لا أعطال مسجّلة.", fontSize = 13.sp)
                } else {
                    Text(crashLogTail(log), fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        runCatching { Desktop.getDesktop().open(SyncStore.dataDir()) }
                    }) { Text("فتح مجلد البيانات") }
                    OutlinedButton(onClick = { CrashLog.clear(); log = "" }, enabled = log.isNotBlank()) {
                        Text("مسح السجل")
                    }
                }
            }
        }
    }
}

/** Photo packs on Windows: the same on-demand downloads as the phone, same card placement. */
@Composable
private fun PhotoPackSection(state: DesktopAppState) {
    val store = remember { RepoMetaStore(state.repo) }
    var version by remember { mutableStateOf(0) }
    var manifestFailed by remember { mutableStateOf(false) }
    val packs = remember(version, state.dataVersion) { PhotoPackStore.available(store) }
    var downloading by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (PhotoPackStore.available(store).isEmpty()) {
            val ok = withContext(Dispatchers.IO) { PhotoPackStore.refreshManifest(store) }
            if (ok) version++ else manifestFailed = true
        }
    }
    Text("حزم الصور", fontWeight = FontWeight.Bold)
    Text("صور حقيقية لأماكن إسلامية بترخيص موثّق، تُحمَّل عند الطلب وتظهر وراء كل الشاشات بنفس تحكم قوة الخلفية.", fontSize = 12.sp)
    if (packs.isEmpty()) {
        Text(
            if (manifestFailed) "تعذّر تحميل قائمة الحزم. تحقق من الاتصال ثم أعد فتح الشاشة."
            else "جارٍ تحميل قائمة الحزم…",
            fontSize = 12.sp
        )
        return
    }
    packs.forEach { pack ->
        val downloaded = PhotoPackStore.isDownloaded(pack.id)
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(pack.nameAr, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("${QuranAudioCatalog.sizeLabel(pack.sizeBytes)} · ${pack.author} · ${pack.license}", fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    downloading == pack.id -> Text("جارٍ التنزيل… ${(progress * 100).toInt()}٪", fontSize = 12.sp)
                    downloaded -> {
                        OutlinedButton(onClick = {
                            if (state.photoPackId == pack.id) state.deactivatePhotoPack() else state.activatePhotoPack(pack.id)
                            version++
                        }) { Text(if (state.photoPackId == pack.id) "إيقاف" else "تفعيل") }
                        TextButton(onClick = {
                            PhotoPackStore.delete(store, pack.id)
                            if (state.photoPackId == pack.id) state.photoPackId = null
                            version++
                        }) { Text("حذف") }
                    }
                    else -> OutlinedButton(onClick = {
                        downloading = pack.id
                        progress = 0f
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { PhotoPackStore.download(pack) { progress = it } }
                            downloading = null
                            if (ok) state.activatePhotoPack(pack.id)
                            version++
                        }
                    }) { Text("تنزيل (${QuranAudioCatalog.sizeLabel(pack.sizeBytes)})") }
                }
            }
        }
    }
}

/** تذكيراتي على ويندوز: نفس التذكير العام على الهاتف (نص + وقت + تكرار)، محلي على الجهاز. */
@Composable
private fun GeneralRemindersCard(state: DesktopAppState) {
    val store = remember { RepoMetaStore(state.repo) }
    var version by remember { mutableStateOf(0) }
    val items = remember(version) { GeneralReminderStore.load(store) }
    var text by remember { mutableStateOf("") }
    var time by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf(GeneralReminder.REPEAT_NONE) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("تذكيراتي", fontWeight = FontWeight.Bold)
            Text("نص ووقت، مع تكرار يومي أو أسبوعي لو حبيت. يُحفظ على الجهاز فقط.", fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it }, label = { Text("التذكير") }, singleLine = true, modifier = Modifier.width(220.dp))
                OutlinedTextField(time, { time = it.filter { ch -> ch.isDigit() || ch == ':' }.take(5) }, label = { Text("الساعة HH:MM") }, singleLine = true, modifier = Modifier.width(130.dp))
                listOf(
                    GeneralReminder.REPEAT_NONE to "مرة واحدة",
                    GeneralReminder.REPEAT_DAILY to "يومي",
                    GeneralReminder.REPEAT_WEEKLY to "أسبوعي",
                ).forEach { (key, label) ->
                    OutlinedButton(onClick = { repeat = key }, enabled = repeat != key) { Text(label) }
                }
                OutlinedButton(
                    enabled = text.isNotBlank() && Regex("\\d{1,2}:\\d{2}").matches(time),
                    onClick = {
                        val (h, m) = time.split(':').map { it.toInt() }
                        if (h in 0..23 && m in 0..59) {
                            val zone = java.time.ZoneId.systemDefault()
                            var at = java.time.LocalDate.now(zone).atTime(h, m)
                            if (at.atZone(zone).toInstant().toEpochMilli() <= System.currentTimeMillis()) {
                                at = at.plusDays(if (repeat == GeneralReminder.REPEAT_WEEKLY) 7 else 1)
                            }
                            GeneralReminderStore.add(store, text, at.atZone(zone).toInstant().toEpochMilli(), repeat)
                            text = ""; time = ""; repeat = GeneralReminder.REPEAT_NONE; version++
                        }
                    }
                ) { Text("إضافة") }
            }
            if (items.isEmpty()) Text("لا تذكيرات.", fontSize = 12.sp)
            items.forEach { r ->
                val whenLabel = java.time.Instant.ofEpochMilli(r.at).atZone(java.time.ZoneId.systemDefault())
                    .format(java.time.format.DateTimeFormatter.ofPattern("d/M HH:mm"))
                val repeatLabel = when (r.repeat) {
                    GeneralReminder.REPEAT_DAILY -> " · يومي"
                    GeneralReminder.REPEAT_WEEKLY -> " · أسبوعي"
                    else -> ""
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${r.text} — $whenLabel$repeatLabel", fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { GeneralReminderStore.remove(store, r.id); version++ }) { Text("حذف") }
                }
            }
        }
    }
}
