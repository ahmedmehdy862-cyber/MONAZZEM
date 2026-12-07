package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.CalculationParameters
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Madhab
import com.batoulapps.adhan.PrayerTimes as AdhanPrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** الدفعة 2: المصحف والأذكار ومواقيت الصلاة (كلها دون إنترنت). */

private const val ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩"

internal fun toArabicIndic(n: Int): String = n.toString().map { ARABIC_INDIC[it - '0'] }.joinToString("")

// ----------------------------------------------------------------- المصحف

@Composable
fun QuranSection(state: DesktopAppState) {
    val repo = state.repo
    val index = QuranAdhkarData.quran
    if (index == null) {
        Text("تعذّر تحميل المصحف المضمَّن.")
        return
    }
    var page by remember { mutableStateOf((repo.syncMeta("pref_quran_page")?.toIntOrNull() ?: 1).coerceIn(1, 604)) }
    var jump by remember { mutableStateOf("") }
    var showSurahs by remember { mutableStateOf(false) }
    var imageMode by remember { mutableStateOf(repo.syncMeta("pref_mushaf_mode") == "1") }
    if (imageMode) {
        // مصحف المدينة بالصور: نفس القسم من الخارج، والاختيار محفوظ ومتزامن.
        DesktopMushafPager(state, onShowTextReader = {
            repo.putSyncMeta("pref_mushaf_mode", "0")
            imageMode = false
        })
        return
    }
    fun go(p: Int) {
        page = p.coerceIn(1, 604)
        repo.putSyncMeta("pref_quran_page", page.toString())
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("المصحف", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { go(page + 1) }, enabled = page < 604) { Text("التالية") }
            Text("صفحة ${toArabicIndic(page)} من ${toArabicIndic(604)}")
            OutlinedButton(onClick = { go(page - 1) }, enabled = page > 1) { Text("السابقة") }
            OutlinedTextField(jump, { jump = digitsToLatin(it).filter { c -> c.isDigit() }.take(3) }, label = { Text("اذهب لصفحة") }, singleLine = true, modifier = Modifier.width(140.dp))
            Button(onClick = { jump.toIntOrNull()?.let { go(it) }; jump = "" }) { Text("اذهب") }
            OutlinedButton(onClick = { showSurahs = !showSurahs }) { Text(if (showSurahs) "إخفاء السور" else "السور") }
            OutlinedButton(onClick = {
                repo.putSyncMeta("pref_mushaf_mode", "1")
                imageMode = true
            }) { Text("عرض المصحف") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("الأجزاء:", Modifier.padding(top = 10.dp))
            LazyColumnRowJuz(index) { go(it) }
        }
        if (showSurahs) {
            LazyColumn(Modifier.weight(1f)) {
                items(index.surahs, key = { it.number }) { s ->
                    TextButton(onClick = { go(s.page); showSurahs = false }, modifier = Modifier.fillMaxWidth()) {
                        Text("${toArabicIndic(s.number)}. ${s.name} — ص ${toArabicIndic(s.page)}", textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                val ranges = index.pages[page].orEmpty()
                ranges.forEach { r ->
                    if (r.from == 1) {
                        Text(
                            "سورة ${index.surahName(r.surah)}",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        )
                        // البسملة سطر مستقل قبل أول آية، إلا الفاتحة (آيتها الأولى هي البسملة) والتوبة.
                        if (r.surah != 1 && r.surah != 9) {
                            Text("بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ", fontSize = 24.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
                        }
                    }
                    val text = buildString {
                        for (n in r.from..r.to) {
                            val a = index.ayah(r.surah, n) ?: continue
                            append(a.text).append(" \uFD3F").append(toArabicIndic(n)).append("\uFD3E ")
                        }
                    }
                    Text(text, fontSize = 26.sp, lineHeight = 48.sp, textAlign = TextAlign.Justify, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        Text("النص: مشروع تنزيل (العثماني 1.1) • صفحات مصحف المدينة", fontSize = 11.sp)
    }
}

@Composable
private fun LazyColumnRowJuz(index: QuranIndex, onGo: (Int) -> Unit) {
    Row(Modifier.verticalScroll(rememberScrollState()).let { it }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        // 30 جزءًا في صفين مرنين: نعرض أزرارًا صغيرة.
        Column {
            Row { (1..15).forEach { j -> index.juzStartPage[j]?.let { p -> TextButton(onClick = { onGo(p) }) { Text(toArabicIndic(j)) } } } }
            Row { (16..30).forEach { j -> index.juzStartPage[j]?.let { p -> TextButton(onClick = { onGo(p) }) { Text(toArabicIndic(j)) } } } }
        }
    }
}

// ----------------------------------------------------------------- الأذكار

@Composable
fun AdhkarSection(state: DesktopAppState) {
    val repo = state.repo
    val index = QuranAdhkarData.adhkar
    if (index == null) {
        Text("تعذّر تحميل الأذكار المضمَّنة.")
        return
    }
    var morning by remember { mutableStateOf(java.time.LocalTime.now().hour < 15) }
    val today = LocalDate.now().toString()
    fun key() = "pref_adhkar_${if (morning) "m" else "e"}_$today"
    fun load(): List<Int> {
        val saved = repo.syncMeta(key())?.split(',')?.mapNotNull { it.toIntOrNull() }
        return if (saved != null && saved.size == index.items.size) saved else index.items.map { it.repeat }
    }
    var left by remember(morning) { mutableStateOf(load()) }
    val scope = rememberCoroutineScope()
    var audioBusy by remember { mutableStateOf(false) }
    var audioError by remember { mutableStateOf<String?>(null) }
    fun tap(i: Int) {
        if (left[i] <= 0) return
        if (left[i] == 1) TasbeehSoundDesktop.done() else TasbeehSoundDesktop.tick()
        left = left.toMutableList().also { it[i] = it[i] - 1 }
        repo.putSyncMeta(key(), left.joinToString(","))
    }
    val done = left.count { it <= 0 }
    var alarmPickerFor by remember { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("الأذكار", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (morning) Button(onClick = {}) { Text("الصباح") } else OutlinedButton(onClick = { morning = true }) { Text("الصباح") }
            if (!morning) Button(onClick = {}) { Text("المساء") } else OutlinedButton(onClick = { morning = false }) { Text("المساء") }
            Text("أُنجز $done من ${index.items.size}")
            TextButton(onClick = {
                left = index.items.map { it.repeat }
                repo.putSyncMeta(key(), left.joinToString(","))
            }) { Text("إعادة") }
            var respondNext by remember { mutableStateOf(false) }
            TextButton(
                enabled = !audioBusy,
                onClick = {
                    if (AdhkarReciteDesktopPlayer.playing) {
                        AdhkarReciteDesktopPlayer.stop()
                        return@TextButton
                    }
                    audioBusy = true
                    audioError = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val catalog = AdhkarAudioDesktop.fetchCatalog() ?: return@withContext false
                            index.items
                                .mapNotNull { catalog.files[AdhkarAudioDesktop.fileName(it.id, morning)] }
                                .all { AdhkarAudioDesktop.download(it) }
                        }
                        audioBusy = false
                        if (ok) {
                            Thread { AdhkarReciteDesktopPlayer.play(index.items, morning, 0, respondNext) }
                                .apply { isDaemon = true; name = "adhkar-recite" }.start()
                        } else {
                            audioError = "تعذّر تحميل الصوت. تحقّق من الاتصال وأعد المحاولة."
                        }
                    }
                }
            ) { Text(if (AdhkarReciteDesktopPlayer.playing) "إيقاف الاستماع" else "استماع") }
            if (!AdhkarReciteDesktopPlayer.playing) {
                TextButton(onClick = { respondNext = !respondNext }) {
                    Text(if (respondNext) "ردّد معي: مفعّل (باللمس)" else "ردّد معي (باللمس)")
                }
            }
            if (AdhkarReciteDesktopPlayer.awaitingReply) {
                Button(onClick = { AdhkarReciteDesktopPlayer.replied() }) { Text("رددت") }
            }
            if (AdhkarReciteDesktopPlayer.playing) {
                TextButton(onClick = {
                    if (AdhkarReciteDesktopPlayer.paused) AdhkarReciteDesktopPlayer.resume() else AdhkarReciteDesktopPlayer.pause()
                }) { Text(if (AdhkarReciteDesktopPlayer.paused) "استئناف" else "إيقاف مؤقت") }
                TextButton(onClick = { AdhkarReciteDesktopPlayer.next() }) { Text("التالي") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            var remindersOn by remember { mutableStateOf(DhikrRemindersDesktop.enabled(repo)) }
            var reminderSound by remember { mutableStateOf(DhikrRemindersDesktop.soundEnabled(repo)) }
            Text("تذكير الأذكار", fontSize = 13.sp)
            Switch(checked = remindersOn, onCheckedChange = {
                remindersOn = it
                DhikrRemindersDesktop.setEnabled(repo, it)
            })
            Text("بالصوت", fontSize = 13.sp)
            Switch(checked = reminderSound, enabled = remindersOn, onCheckedChange = {
                reminderSound = it
                DhikrRemindersDesktop.setSoundEnabled(repo, it)
            })
        }
        AdhkarReciteDesktopPlayer.statusText?.let { Text(it, fontSize = 13.sp) }
        if (audioBusy) Text("يُحمَّل الصوت…", fontSize = 12.sp)
        audioError?.let { Text(it, fontSize = 12.sp) }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            items(index.items.indices.toList(), key = { index.items[it].id }) { i ->
                val item = index.items[i]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.text, fontSize = 20.sp, lineHeight = 34.sp)
                        item.virtue?.let { Text("فضله: $it", fontSize = 13.sp, lineHeight = 22.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (left[i] <= 0) "تم ✓" else "المتبقي: ${toArabicIndic(left[i])}", Modifier.weight(1f))
                            val alarm = DhikrRemindersDesktop.alarmFor(repo, item.id)
                            TextButton(onClick = { alarmPickerFor = item.id }) {
                                Text(alarm?.let { "تذكير ${"%02d".format(it.minutesOfDay / 60)}:${"%02d".format(it.minutesOfDay % 60)}" } ?: "تذكير يومي")
                            }
                            Button(onClick = { tap(i) }, enabled = left[i] > 0) { Text("قرأتها") }
                        }
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            var soundOn by remember { mutableStateOf(TasbeehSoundDesktop.on) }
            var showHadith by remember { mutableStateOf(false) }
            val today = TasbeehDesktop.todayCount
            val cycle = if (today > 0 && today % 100 == 0) 100 else today % 100
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("التسبيح: سبحان الله", fontWeight = FontWeight.Bold)
                TasbeehRing(done = cycle, total = 100, paused = TasbeehPause.paused, onTap = {
                    if (TasbeehPause.paused) return@TasbeehRing
                    TasbeehDesktop.increment()
                    if (TasbeehDesktop.todayCount % 100 == 0) { TasbeehSoundDesktop.done(); showHadith = true } else TasbeehSoundDesktop.tick()
                })
                Text(
                    "الحسنات المرجوّة: ${toArabicIndic(TasbeehMath.hasanat(cycle))}",
                    fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color(0xFFE6B450)
                )
                TasbeehMath.caption(cycle, 100)?.let {
                    androidx.compose.runtime.LaunchedEffect(it) { if (cycle > 0) CharacterVoiceDesktop.speakCaption(it) }
                    Text(it, fontSize = 13.sp)
                }
                Text(
                    "اليوم: ${toArabicIndic(TasbeehDesktop.todayCount)} · الإجمالي: ${toArabicIndic(TasbeehDesktop.totalCount)}",
                    fontSize = 13.sp
                )
                if (today > 0) TextButton(onClick = { TasbeehPause.paused = !TasbeehPause.paused }) {
                    Text(if (TasbeehPause.paused) "كمّل من ${toArabicIndic(cycle)}" else "إيقاف مؤقت")
                }
                TextButton(onClick = { soundOn = !soundOn; TasbeehSoundDesktop.on = soundOn }) {
                    Text(if (soundOn) "صوت النقرة: مفعّل" else "صوت النقرة: متوقف")
                }
            }
            if (showHadith) {
                AlertDialog(
                    onDismissRequest = { showHadith = false },
                    confirmButton = { TextButton(onClick = { showHadith = false }) { Text("تمام") } },
                    title = { Text(TasbeehMath.HADITH_INTRO) },
                    text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(TasbeehMath.HADITH_QUESTION, fontSize = 18.sp, lineHeight = 32.sp)
                            Text(TasbeehMath.HADITH_ANSWER, fontSize = 18.sp, lineHeight = 32.sp,
                                color = androidx.compose.ui.graphics.Color(0xFFE6B450))
                            Text(TasbeehMath.HADITH_SOURCE, fontSize = 12.sp)
                        }
                    }
                )
            }
        }
        Text("المصدر: ${index.source}", fontSize = 11.sp)
    }

    alarmPickerFor?.let { dhikrId ->
        val existing = DhikrRemindersDesktop.alarmFor(repo, dhikrId)
        var hour by remember(dhikrId) { mutableStateOf(existing?.let { it.minutesOfDay / 60 } ?: 7) }
        var minute by remember(dhikrId) { mutableStateOf(existing?.let { it.minutesOfDay % 60 } ?: 0) }
        AlertDialog(
            onDismissRequest = { alarmPickerFor = null },
            confirmButton = {
                TextButton(onClick = {
                    DhikrRemindersDesktop.setCustomAlarm(repo, dhikrId, hour, minute)
                    alarmPickerFor = null
                }) { Text("حفظ") }
            },
            dismissButton = {
                Row {
                    if (existing != null) {
                        TextButton(onClick = {
                            DhikrRemindersDesktop.removeCustomAlarm(repo, dhikrId)
                            alarmPickerFor = null
                        }) { Text("إزالة") }
                    }
                    TextButton(onClick = { alarmPickerFor = null }) { Text("إلغاء") }
                }
            },
            title = { Text("تذكير يومي بهذا الذكر") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(onClick = { hour = (hour + 23) % 24 }) { Text("−") }
                    Text("%02d".format(hour), fontSize = 26.sp)
                    TextButton(onClick = { hour = (hour + 1) % 24 }) { Text("+") }
                    Text(":", fontSize = 26.sp)
                    TextButton(onClick = { minute = (minute + 55) % 60 }) { Text("−") }
                    Text("%02d".format(minute), fontSize = 26.sp)
                    TextButton(onClick = { minute = (minute + 5) % 60 }) { Text("+") }
                }
            }
        )
    }
}

// ------------------------------------------------------------ مواقيت الصلاة

private data class City(val name: String, val lat: Double, val lon: Double)

private val CITIES = listOf(
    City("القاهرة", 30.0444, 31.2357), City("الإسكندرية", 31.2001, 29.9187), City("الجيزة", 30.0131, 31.2089),
    City("المنوفية (شبين الكوم)", 30.5594, 31.0114), City("طنطا", 30.7865, 31.0004), City("المنصورة", 31.0409, 31.3785),
    City("أسيوط", 27.1809, 31.1837), City("الأقصر", 25.6872, 32.6396), City("أسوان", 24.0889, 32.8998),
    City("مكة المكرمة", 21.3891, 39.8579), City("المدينة المنورة", 24.5247, 39.5692), City("لاهاي (هولندا)", 52.0705, 4.3007),
)

private val METHODS = listOf(
    "EGYPTIAN" to "المصرية (الهيئة العامة للمساحة)",
    "MUSLIM_WORLD_LEAGUE" to "رابطة العالم الإسلامي",
    "UMM_AL_QURA" to "أم القرى",
    "KARACHI" to "كراتشي",
)

private val PRAYER_NAMES = listOf("الفجر", "الظهر", "العصر", "المغرب", "العشاء")

/** نفس منطق PrayerAccuracy في أندرويد: نسخة جديدة من معاملات Adhan (لا تُعدَّل الـ singleton). */
internal fun desktopPrayerTimes(lat: Double, lon: Double, date: LocalDate, method: String, hanafi: Boolean): List<Long> {
    val base = when (method) {
        "UMM_AL_QURA" -> CalculationMethod.UMM_AL_QURA.parameters
        "MUSLIM_WORLD_LEAGUE" -> CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters
        "KARACHI" -> CalculationMethod.KARACHI.parameters
        else -> CalculationMethod.EGYPTIAN.parameters
    }
    val copy = if (base.ishaInterval > 0) CalculationParameters(base.fajrAngle, base.ishaInterval, base.method)
    else CalculationParameters(base.fajrAngle, base.ishaAngle, base.method)
    copy.highLatitudeRule = base.highLatitudeRule
    copy.madhab = if (hanafi) Madhab.HANAFI else Madhab.SHAFI
    val p = AdhanPrayerTimes(Coordinates(lat, lon), DateComponents(date.year, date.monthValue, date.dayOfMonth), copy)
    return listOf(p.fajr, p.dhuhr, p.asr, p.maghrib, p.isha).map { Math.floorDiv(it.time, 60_000L) * 60_000L }
}

@Composable
fun PrayerSection(state: DesktopAppState) {
    val repo = state.repo
    val zone = remember { ZoneId.systemDefault() }
    var lat by remember { mutableStateOf(repo.syncMeta("pref_prayer_lat")?.toDoubleOrNull() ?: CITIES[0].lat) }
    var lon by remember { mutableStateOf(repo.syncMeta("pref_prayer_lon")?.toDoubleOrNull() ?: CITIES[0].lon) }
    var city by remember { mutableStateOf(repo.syncMeta("pref_prayer_city") ?: CITIES[0].name) }
    var method by remember { mutableStateOf(repo.syncMeta("pref_prayer_method") ?: "EGYPTIAN") }
    var hanafi by remember { mutableStateOf(repo.syncMeta("pref_prayer_hanafi") == "1") }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var showCities by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val times = desktopPrayerTimes(lat, lon, today, method, hanafi)
    val tomorrowFajr = desktopPrayerTimes(lat, lon, today.plusDays(1), method, hanafi)[0]
    val nextIdx = times.indexOfFirst { it > now }
    val nextName = if (nextIdx >= 0) prayerLabel(nextIdx, today) else "الفجر"
    val nextAt = if (nextIdx >= 0) times[nextIdx] else tomorrowFajr
    val remain = ((nextAt - now) / 1000).coerceAtLeast(0)
    val fmt = DateTimeFormatter.ofPattern("h:mm a", Locale("ar"))
    fun save() {
        repo.putSyncMeta("pref_prayer_lat", lat.toString()); repo.putSyncMeta("pref_prayer_lon", lon.toString())
        repo.putSyncMeta("pref_prayer_city", city); repo.putSyncMeta("pref_prayer_method", method)
        repo.putSyncMeta("pref_prayer_hanafi", if (hanafi) "1" else "0")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text("مواقيت الصلاة", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text("$city • ${displayDay(today.toString())}")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("الصلاة القادمة: $nextName", fontWeight = FontWeight.Bold)
                Text("بعد %02d:%02d:%02d".format(remain / 3600, (remain / 60) % 60, remain % 60), fontSize = 24.sp)
            }
        }
        times.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(prayerLabel(i, today), Modifier.weight(1f), fontWeight = if (i == nextIdx) FontWeight.Bold else FontWeight.Normal)
                Text(Instant.ofEpochMilli(t).atZone(zone).format(fmt), fontWeight = if (i == nextIdx) FontWeight.Bold else FontWeight.Normal)
            }
        }
        OutlinedButton(onClick = { showCities = !showCities }) { Text("تغيير المدينة") }
        if (showCities) {
            CITIES.forEach { c ->
                TextButton(onClick = { lat = c.lat; lon = c.lon; city = c.name; showCities = false; save() }) { Text(c.name) }
            }
        }
        Text("طريقة الحساب", fontWeight = FontWeight.Bold)
        METHODS.forEach { (key, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.RadioButton(selected = method == key, onClick = { method = key; save() })
                Text(label)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = hanafi, onCheckedChange = { hanafi = it; save() })
            Text("العصر بالمذهب الحنفي")
        }
        Text("الحساب محلي بمكتبة Adhan نفسها المستخدمة في أندرويد. صوت الأذان والتنبيهات على ويندوز في دفعة لاحقة.", fontSize = 11.sp)
    }
}
