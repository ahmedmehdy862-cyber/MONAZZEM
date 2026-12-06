package com.focusstudy.poc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Quran audio: downloadable recitations per reciter and surah, plus Quran-only live radio.
 * Everything comes from [QuranAudioCatalog] (closed list). Nothing downloads until the person taps.
 */
@Composable
internal fun QuranAudioScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var reciterId by remember { mutableStateOf(QuranAudioCatalog.activeReciters().firstOrNull()?.id ?: "") }
    var surahs by remember { mutableStateOf<List<SurahInfo>>(emptyList()) }
    val sizes = remember { mutableStateMapOf<Int, Long>() }
    val busy = remember { mutableStateMapOf<Int, Float>() }
    var refresh by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var reportFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        surahs = withContext(Dispatchers.IO) { QuranData.loadIndex(context)?.surahs ?: emptyList() }
    }
    DisposableEffect(Unit) { onDispose { QuranAudioPlayer.stop(context) } }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
        TextButton(onClick = onBack) { Text("رجوع") }
        Text("استماع للقرآن", style = MaterialTheme.typography.titleLarge)
        Text(
            "تلاوات وإذاعات قرآن فقط من قائمة مغلقة. التنزيل من المصدر مباشرة ولا يبدأ إلا بضغطتك، وتقدر تمسحه في أي وقت.",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("التلاوات") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("الإذاعات") })
        }
        message?.let { Text(it, color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall) }
        if (QuranAudioPlayer.failed) {
            Text("تعذّر التشغيل. تأكد من الاتصال وجرّب مرة ثانية.", color = FocusColors.Rose, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))

        if (tab == 0) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuranAudioCatalog.activeReciters().forEach { r ->
                    FilterChip(selected = reciterId == r.id, onClick = { reciterId = r.id }, label = { Text(r.nameAr) })
                }
            }
            val used = remember(reciterId, refresh) { QuranAudioStore.sizeOnDisk(context, reciterId) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("المحمّل لهذا القارئ: ${QuranAudioCatalog.sizeLabel(used)}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                if (used > 0) TextButton(onClick = { QuranAudioStore.deleteAll(context, reciterId); refresh++ }) { Text("مسح الكل") }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(surahs, key = { it.number }) { s ->
                    val key = "$reciterId:${s.number}"
                    val downloaded = remember(reciterId, s.number, refresh) { QuranAudioStore.isDownloaded(context, reciterId, s.number) }
                    val progress = busy[s.number]
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${s.number}. ${s.name}")
                            val known = sizes[s.number]
                            Text(
                                when {
                                    downloaded -> "محمّلة · ${QuranAudioCatalog.sizeLabel(QuranAudioStore.file(context, reciterId, s.number).length())}"
                                    progress != null -> "جارٍ التنزيل ${(progress * 100).toInt()}٪"
                                    known != null -> "الحجم: ${QuranAudioCatalog.sizeLabel(known)}"
                                    else -> "غير محمّلة"
                                },
                                style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary
                            )
                        }
                        val playing = QuranAudioPlayer.nowPlaying == key
                        OutlinedButton(onClick = {
                            if (playing) QuranAudioPlayer.stop(context)
                            else {
                                val src = if (downloaded) QuranAudioStore.file(context, reciterId, s.number).absolutePath
                                else QuranAudioCatalog.surahUrl(reciterId, s.number)
                                if (src != null) QuranAudioPlayer.play(context, key, src)
                            }
                        }) { Text(if (playing) "إيقاف" else "تشغيل") }
                        Spacer(Modifier.padding(horizontal = 3.dp))
                        if (downloaded) {
                            TextButton(onClick = { QuranAudioStore.delete(context, reciterId, s.number); refresh++ }) { Text("إزالة") }
                        } else if (progress == null) {
                            TextButton(onClick = {
                                scope.launch {
                                    val url = QuranAudioCatalog.surahUrl(reciterId, s.number) ?: return@launch
                                    val size = withContext(Dispatchers.IO) { QuranAudioStore.remoteSize(url) }
                                    sizes[s.number] = size
                                    busy[s.number] = 0f
                                    val ok = withContext(Dispatchers.IO) {
                                        QuranAudioStore.download(context, reciterId, s.number) { p -> busy[s.number] = p }
                                    }
                                    busy.remove(s.number)
                                    message = if (ok) null else "تعذّر تحميل سورة ${s.name}."
                                    refresh++
                                }
                            }) { Text("تنزيل") }
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                items(QuranAudioCatalog.activeStations(), key = { it.id }) { st ->
                    val playing = QuranAudioPlayer.nowPlaying == st.id
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(st.nameAr)
                            Text(st.note + " · بث مباشر يحتاج اتصالًا", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
                        }
                        OutlinedButton(onClick = {
                            if (playing) QuranAudioPlayer.stop(context) else QuranAudioPlayer.play(context, st.id, st.url)
                        }) { Text(if (playing) "إيقاف" else "تشغيل") }
                        TextButton(onClick = { reportFor = st.id }) { Text("بلاغ") }
                    }
                }
                item {
                    Text(
                        "البث المباشر يأتي من مصدره ولا نقدر نضمن كل لحظة فيه. لو سمعت أي شيء غير القرآن اضغط «بلاغ» وسنوقف الإذاعة.",
                        style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }
        }
    }

    reportFor?.let { id ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { reportFor = null },
            title = { Text("إرسال بلاغ") },
            text = { Text("هنبلّغ الفريق إن هذه الإذاعة فيها محتوى غير القرآن. لا يُرسل أي شيء آخر.") },
            confirmButton = {
                TextButton(onClick = {
                    reportFor = null
                    scope.launch {
                        val ok = TeamMessages.sendSupport(context, "بلاغ صوتيات", "", "بلاغ: محتوى غير قرآني في إذاعة $id") != null
                        message = if (ok) "وصل بلاغك. شكرًا." else "تعذّر إرسال البلاغ الآن."
                    }
                }) { Text("إرسال") }
            },
            dismissButton = { TextButton(onClick = { reportFor = null }) { Text("إلغاء") } }
        )
    }
}
