package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Downloaded recitations on Windows: one file per reciter and surah, next to the other app data. */
object QuranAudioStore {
    private fun dir(reciterId: String) = File(SyncStore.dataDir(), "quran_audio/$reciterId")
    fun file(reciterId: String, surah: Int) = File(dir(reciterId), surah.toString().padStart(3, '0') + ".mp3")
    fun isDownloaded(reciterId: String, surah: Int) = file(reciterId, surah).let { it.exists() && it.length() > 0 }
    fun sizeOnDisk(reciterId: String): Long = dir(reciterId).listFiles()?.sumOf { it.length() } ?: 0L
    fun delete(reciterId: String, surah: Int) { runCatching { file(reciterId, surah).delete() } }
    fun deleteAll(reciterId: String) { runCatching { dir(reciterId).deleteRecursively() } }

    fun remoteSize(url: String): Long {
        if (!QuranAudioCatalog.isAllowedUrl(url)) return -1
        return runCatching {
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.requestMethod = "HEAD"
            c.connectTimeout = 8000
            c.readTimeout = 8000
            val n = c.contentLengthLong
            c.disconnect()
            n
        }.getOrDefault(-1L)
    }

    fun download(reciterId: String, surah: Int, onProgress: (Float) -> Unit): Boolean {
        val url = QuranAudioCatalog.surahUrl(reciterId, surah) ?: return false
        if (!QuranAudioCatalog.isAllowedUrl(url)) return false
        val target = file(reciterId, surah)
        val tmp = File(target.parentFile, target.name + ".part")
        return runCatching {
            target.parentFile?.mkdirs()
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 10000
            c.readTimeout = 15000
            if (c.responseCode != 200) { c.disconnect(); return false }
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(32 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            c.disconnect()
            if (tmp.length() == 0L) { tmp.delete(); return false }
            tmp.renameTo(target)
        }.getOrElse { runCatching { tmp.delete() }; false }
    }
}

/** One player for Quran audio (JLayer). Plays only local downloads or allowed https URLs. */
object QuranAudioPlayer {
    @Volatile private var player: javazoom.jl.player.Player? = null
    var nowPlaying by mutableStateOf<String?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    fun play(key: String, source: String) {
        val isFile = !source.startsWith("http")
        if (!isFile && !QuranAudioCatalog.isAllowedUrl(source)) { failed = true; return }
        stop()
        failed = false
        nowPlaying = key
        Thread {
            var mine: javazoom.jl.player.Player? = null
            try {
                val raw = if (isFile) File(source).inputStream() else {
                    val c = URL(source).openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 10000
                    c.inputStream
                }
                mine = javazoom.jl.player.Player(BufferedInputStream(raw))
                player = mine
                mine.play()
            } catch (_: Throwable) {
                if (player === mine || player == null) failed = true
            } finally {
                if (player === mine) { player = null; nowPlaying = null }
            }
        }.apply { isDaemon = true; name = "quran-audio" }.start()
    }

    fun stop() {
        runCatching { player?.close() }
        player = null
        nowPlaying = null
    }
}

@Composable
fun QuranAudioSection(state: DesktopAppState) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var reciterId by remember { mutableStateOf(QuranAudioCatalog.activeReciters().firstOrNull()?.id ?: "") }
    val surahs = QuranAdhkarData.quran?.surahs ?: emptyList()
    val busy = remember { mutableStateMapOf<Int, Float>() }
    var refresh by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var reportFor by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { QuranAudioPlayer.stop() } }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("استماع للقرآن", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            "تلاوات وإذاعات قرآن فقط من قائمة مغلقة. التحميل من المصدر مباشرة ولا يبدأ إلا بضغطتك، وتقدر تمسحه في أي وقت.",
            fontSize = 12.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { tab = 0 }, enabled = tab != 0) { Text("التلاوات") }
            OutlinedButton(onClick = { tab = 1 }, enabled = tab != 1) { Text("الإذاعات") }
        }
        message?.let { Text(it, fontSize = 12.sp) }
        if (QuranAudioPlayer.failed) Text("تعذّر التشغيل. تأكد من الاتصال وجرّب مرة ثانية.", fontSize = 12.sp)
        if (tab == 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuranAudioCatalog.activeReciters().forEach { r ->
                    OutlinedButton(onClick = { reciterId = r.id }, enabled = reciterId != r.id) { Text(r.nameAr) }
                }
            }
            val used = remember(reciterId, refresh) { QuranAudioStore.sizeOnDisk(reciterId) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("المحمّل لهذا القارئ: ${QuranAudioCatalog.sizeLabel(used)}", fontSize = 12.sp)
                if (used > 0) TextButton(onClick = { QuranAudioStore.deleteAll(reciterId); refresh++ }) { Text("مسح الكل") }
            }
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(surahs, key = { it.number }) { s ->
                    val key = "$reciterId:${s.number}"
                    val downloaded = remember(reciterId, s.number, refresh) { QuranAudioStore.isDownloaded(reciterId, s.number) }
                    val progress = busy[s.number]
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("${s.number}. ${s.name}")
                            Text(
                                when {
                                    downloaded -> "محمّلة · ${QuranAudioCatalog.sizeLabel(QuranAudioStore.file(reciterId, s.number).length())}"
                                    progress != null -> "جارٍ التحميل ${(progress * 100).toInt()}٪"
                                    else -> "غير محمّلة"
                                },
                                fontSize = 11.sp
                            )
                        }
                        val playing = QuranAudioPlayer.nowPlaying == key
                        OutlinedButton(onClick = {
                            if (playing) QuranAudioPlayer.stop() else {
                                val src = if (downloaded) QuranAudioStore.file(reciterId, s.number).absolutePath
                                else QuranAudioCatalog.surahUrl(reciterId, s.number)
                                if (src != null) QuranAudioPlayer.play(key, src)
                            }
                        }) { Text(if (playing) "إيقاف" else "تشغيل") }
                        if (downloaded) {
                            TextButton(onClick = { QuranAudioStore.delete(reciterId, s.number); refresh++ }) { Text("إزالة") }
                        } else if (progress == null) {
                            TextButton(onClick = {
                                scope.launch {
                                    busy[s.number] = 0f
                                    val ok = withContext(Dispatchers.IO) {
                                        QuranAudioStore.download(reciterId, s.number) { p -> busy[s.number] = p }
                                    }
                                    busy.remove(s.number)
                                    message = if (ok) null else "تعذّر تحميل سورة ${s.name}."
                                    refresh++
                                }
                            }) { Text("تحميل") }
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(QuranAudioCatalog.activeStations(), key = { it.id }) { st ->
                    val playing = QuranAudioPlayer.nowPlaying == st.id
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(st.nameAr)
                            Text(st.note + " · بث مباشر يحتاج اتصالًا", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = { if (playing) QuranAudioPlayer.stop() else QuranAudioPlayer.play(st.id, st.url) }) {
                            Text(if (playing) "إيقاف" else "تشغيل")
                        }
                        TextButton(onClick = { reportFor = st.id }) { Text("بلاغ") }
                    }
                }
                item {
                    Text(
                        "البث المباشر يأتي من مصدره ولا نقدر نضمن كل لحظة فيه. لو سمعت شيئًا غير القرآن، أوقف الإذاعة واضغط «بلاغ» وسنوقفها.",
                        fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp)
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
                    scope.launch(Dispatchers.IO) {
                        // snapshot state is thread-safe; no main dispatcher needed here
                        message = if (SupportReport.send("بلاغ صوتيات", "", "بلاغ: محتوى غير قرآني في إذاعة $id (Windows)"))
                            "وصل بلاغك. شكرًا." else "تعذّر إرسال البلاغ الآن."
                    }
                }) { Text("إرسال") }
            },
            dismissButton = { TextButton(onClick = { reportFor = null }) { Text("إلغاء") } }
        )
    }
}
