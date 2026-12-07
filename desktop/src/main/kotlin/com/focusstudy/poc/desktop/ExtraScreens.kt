package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * شاشات التكافؤ مع أندرويد (الدفعة 1): اليوم، المواد والاختبارات، الأهداف،
 * الملاحظات، المهارات، التقويم. المواد تتزامن مع الهاتف (ضمن بروتوكول
 * المزامنة)؛ الباقي محلي على هذا الجهاز.
 */

private val zone: ZoneId get() = ZoneId.systemDefault()

private fun millisToDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

private fun dateToMillis(d: LocalDate, hour: Int = 9): Long =
    LocalDateTime.of(d, LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()

private fun parseDate(text: String): LocalDate? =
    runCatching { LocalDate.parse(digitsToLatin(text.trim())) }.getOrNull()

private fun parsePositive(text: String): Int? = digitsToLatin(text).filter { it.isDigit() }.toIntOrNull()?.takeIf { it > 0 }

@Composable
private fun Header(title: String) {
    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun ErrorLine(error: String?) {
    if (error != null) Text(error, fontSize = 13.sp)
}

/** Companion signals on Windows, the same four the phone feeds: hour, prayer soon, streak, idle. */
private fun companionSignal(
    repo: DesktopRepository,
    tasks: List<DesktopTask>,
    today: LocalDate,
    zone: java.time.ZoneId,
    mood: Int?,
): CompanionSignal {
    val nowMs = System.currentTimeMillis()
    val prayerSoon = runCatching {
        desktopPrayerTimes(
            repo.syncMeta("pref_prayer_lat")?.toDoubleOrNull() ?: 30.0444,
            repo.syncMeta("pref_prayer_lon")?.toDoubleOrNull() ?: 31.2357,
            today,
            repo.syncMeta("pref_prayer_method") ?: "EGYPTIAN",
            repo.syncMeta("pref_prayer_hanafi") == "1"
        ).any { it - nowMs in 0..(15 * 60_000L) }
    }.getOrDefault(false)
    val streak = runCatching { SmartMessages.signalsFromTasks(tasks, today, zone).streak }.getOrDefault(0)
    val last = repo.syncMeta("companion_seen")?.toLongOrNull() ?: 0L
    val idle = if (last > 0L) ((nowMs - last) / 60_000L).toInt() else 0
    runCatching { repo.putSyncMeta("companion_seen", nowMs.toString()) }
    return CompanionSignal(
        hour = java.time.LocalTime.now().hour,
        prayerSoon = prayerSoon,
        streakDays = streak,
        mood = mood,
        idleMinutes = idle,
    )
}

@Composable
fun TodaySection(state: DesktopAppState) {
    val repo = state.repo
    val today = LocalDate.now(zone)
    val tasks = remember { repo.tasks() }
    val due = tasks.filter { t ->
        val d = t.dueAt?.let(::millisToDate)
        d != null && !d.isAfter(today) && !t.isDone
    }
    val doneToday = tasks.count { it.isDone && it.completedAt?.let(::millisToDate) == today }
    val habits = remember { repo.habits() }
    val dayKey = todayKey()
    val wirdDone = remember { repo.wirdLogged(dayKey) }
    val mood = remember { repo.moodFor(dayKey) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Header("يومي")
        Text(displayDay(dayKey), fontSize = 14.sp)
        var pickLook by remember { mutableStateOf(false) }
        // The character space follows the window: 0.2 x the width, between 120 and 220 dp (was a fixed 140 dp).
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val spaceHeight = (maxWidth * 0.2f).coerceIn(120.dp, 220.dp)
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(spaceHeight)) {
                ThemeSceneBackground(state.pack?.id, Modifier.fillMaxSize())
                CompanionSpaceView(
                    kind = PixelAvatarStore.current,
                    modifier = Modifier.fillMaxSize(),
                    signal = companionSignal(repo, tasks, today, zone, mood),
                    onChangeLook = { pickLook = !pickLook },
                )
            }
        }
        if (pickLook) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (kind in PixelAvatarKind.entries) {
                    OutlinedButton(onClick = { PixelAvatarStore.select(kind); pickLook = false }, enabled = PixelAvatarStore.current != kind) { Text(kind.label) }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("مهام اليوم والمتأخرة: ${due.size} • أُنجز اليوم: $doneToday", fontWeight = FontWeight.Medium)
                Text("الورد: ${if (wirdDone) "تم" else "لم يُسجَّل بعد"}")
                Text("المزاج: ${mood?.let { "$it / 5" } ?: "لم يُسجَّل بعد"}")
            }
        }
        Text("المهام المستحقة", fontWeight = FontWeight.Bold)
        if (due.isEmpty()) Text("لا مهام مستحقة اليوم.", fontSize = 13.sp)
        due.forEach { task ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = task.isDone, onCheckedChange = {
                    repo.setTaskDone(task.id, it)
                    if (it) CharacterVoiceDesktop.play(CharacterVoiceDesktop.Category.ACHIEVE)
                    state.refresh()
                })
                Text(task.title, Modifier.weight(1f))
                Text(task.dueAt?.let { millisToDate(it).toString() }.orEmpty(), fontSize = 12.sp)
            }
        }
        Text("العادات", fontWeight = FontWeight.Bold)
        if (habits.isEmpty()) Text("لا عادات بعد. أضفها من شاشة «عاداتي».", fontSize = 13.sp)
        habits.forEach { habit ->
            val done = remember(habit.id) { dayKey in repo.habitDoneDays(habit.id, dayKey) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = done, onCheckedChange = {
                    repo.setHabitDone(habit.id, dayKey, it)
                    state.refresh()
                })
                Text(habit.name)
            }
        }
    }
}

@Composable
fun SubjectsSection(state: DesktopAppState) {
    val repo = state.repo
    var name by remember { mutableStateOf("") }
    var examTitle by remember { mutableStateOf("") }
    var examDate by remember { mutableStateOf("") }
    var examSubject by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val subjects = remember { repo.subjects() }
    val exams = remember { repo.exams() }
    val tasks = remember { repo.tasks() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Header("موادي") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(name, { name = it }, label = { Text("مادة جديدة") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    runCatching { repo.addSubject(name); name = ""; error = null; state.refresh() }.onFailure { error = it.message }
                }) { Text("إضافة") }
            }
        }
        item { ErrorLine(error) }
        items(subjects, key = { it.id }) { s ->
            val open = tasks.count { it.subjectId == s.id && !it.isDone }
            val done = tasks.count { it.subjectId == s.id && it.isDone }
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, fontWeight = FontWeight.Medium)
                        Text("مهام مفتوحة: $open • منجزة: $done", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = { examSubject = s.id }) { Text(if (examSubject == s.id) "اختبار لهذه المادة ✓" else "إضافة اختبار") }
                    TextButton(onClick = { repo.deleteSubject(s.id); state.refresh() }) { Text("حذف") }
                }
            }
        }
        item {
            if (examSubject != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(examTitle, { examTitle = it }, label = { Text("عنوان الاختبار") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(examDate, { examDate = it }, label = { Text("التاريخ yyyy-MM-dd") }, singleLine = true, modifier = Modifier.width(180.dp))
                    Button(onClick = {
                        val d = parseDate(examDate)
                        if (d == null) error = "اكتب التاريخ بصيغة 2026-12-31"
                        else runCatching {
                            repo.addExam(examSubject!!, examTitle, dateToMillis(d))
                            examTitle = ""; examDate = ""; examSubject = null; error = null; state.refresh()
                        }.onFailure { error = it.message }
                    }) { Text("حفظ") }
                }
            }
        }
        item { Text("الاختبارات القادمة", fontWeight = FontWeight.Bold) }
        if (exams.isEmpty()) item { Text("لا اختبارات مسجَّلة.", fontSize = 13.sp) }
        items(exams, key = { "e${it.id}" }) { e ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${e.title} • ${subjects.firstOrNull { it.id == e.subjectId }?.name.orEmpty()} • ${millisToDate(e.at)}", Modifier.weight(1f))
                TextButton(onClick = { repo.deleteExam(e.id); state.refresh() }) { Text("حذف") }
            }
        }
    }
}

@Composable
fun GoalsSection(state: DesktopAppState) {
    val repo = state.repo
    var title by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("10") }
    var unit by remember { mutableStateOf("خطوة") }
    var error by remember { mutableStateOf<String?>(null) }
    val goals = remember { repo.goals() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Header("أهدافي") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(title, { title = it }, label = { Text("هدف جديد") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(target, { target = digitsToLatin(it).filter { c -> c.isDigit() }.take(5) }, label = { Text("المستهدف") }, singleLine = true, modifier = Modifier.width(100.dp))
                OutlinedTextField(unit, { unit = it }, label = { Text("الوحدة") }, singleLine = true, modifier = Modifier.width(110.dp))
                Button(onClick = {
                    runCatching { repo.addGoal(title, parsePositive(target) ?: 1, unit, null); title = ""; error = null; state.refresh() }
                        .onFailure { error = it.message }
                }) { Text("إضافة") }
            }
        }
        item { ErrorLine(error) }
        items(goals, key = { it.id }) { g ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(g.title, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Text("${g.current} / ${g.target} ${g.unit}")
                    }
                    LinearProgressIndicator(progress = { g.current.toFloat() / g.target.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { repo.setGoalProgress(g, g.current - 1); state.refresh() }) { Text("−1") }
                        Button(onClick = { repo.setGoalProgress(g, g.current + 1); state.refresh() }) { Text("+1") }
                        if (g.status == "done") Text("تم تحقيقه ✓", Modifier.padding(top = 8.dp))
                        TextButton(onClick = { repo.deleteGoal(g.id); state.refresh() }) { Text("حذف") }
                    }
                }
            }
        }
    }
}

@Composable
fun NotesSection(state: DesktopAppState) {
    val repo = state.repo
    var editing by remember { mutableStateOf<Long?>(null) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    val notes = remember { repo.notes() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Header("ملاحظاتي")
        Text("الملاحظات محلية على هذا الجهاز ولا تتزامن مع الهاتف.", fontSize = 12.sp)
        OutlinedTextField(title, { title = it }, label = { Text("العنوان") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(body, { body = it }, label = { Text("النص") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                repo.saveNote(editing, title, body)
                editing = null; title = ""; body = ""; state.refresh()
            }) { Text(if (editing == null) "إضافة ملاحظة" else "حفظ التعديل") }
            if (editing != null) OutlinedButton(onClick = { editing = null; title = ""; body = "" }) { Text("إلغاء") }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            items(notes, key = { it.id }) { n ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text((if (n.pinned) "📌 " else "") + n.title.ifBlank { "بلا عنوان" }, fontWeight = FontWeight.Medium)
                        Text(n.body, fontSize = 13.sp, maxLines = 4)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { editing = n.id; title = n.title; body = n.body }) { Text("تعديل") }
                            TextButton(onClick = { repo.setNotePinned(n.id, !n.pinned); state.refresh() }) { Text(if (n.pinned) "إلغاء التثبيت" else "تثبيت") }
                            TextButton(onClick = { repo.deleteNote(n.id); state.refresh() }) { Text("حذف") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SkillsSection(state: DesktopAppState) {
    val repo = state.repo
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val skills = remember { repo.skills() }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Header("مهاراتي") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(name, { name = it }, label = { Text("مهارة جديدة") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    runCatching { repo.addSkill(name); name = ""; error = null; state.refresh() }.onFailure { error = it.message }
                }) { Text("إضافة") }
            }
        }
        item { ErrorLine(error) }
        items(skills, key = { it.id }) { s ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Text("المستوى ${s.level} من ${s.targetLevel} • ${minuteCount(s.minutes)}")
                    }
                    LinearProgressIndicator(progress = { (s.level.toFloat() / s.targetLevel.coerceAtLeast(1)).coerceAtMost(1f) }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { repo.practiceSkill(s.id, 30); state.refresh() }) { Text("تمرنت 30 دقيقة") }
                        OutlinedButton(onClick = { repo.setSkillLevel(s.id, s.level + 1); state.refresh() }) { Text("ارفع المستوى") }
                        TextButton(onClick = { repo.deleteSkill(s.id); state.refresh() }) { Text("حذف") }
                    }
                }
            }
        }
    }
}

@Composable
fun CalendarSection(state: DesktopAppState) {
    val repo = state.repo
    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now(zone).toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now(zone)
    val tasks = remember { repo.tasks() }
    val events = remember { repo.events() }
    val exams = remember { repo.exams() }
    val subjects = remember { repo.subjects() }
    // يوم -> سطور (مهام ذات موعد، أحداث، اختبارات) للشهر القادم.
    val rows = remember {
        val map = sortedMapOf<LocalDate, MutableList<String>>()
        fun put(d: LocalDate, line: String) { if (!d.isBefore(today) && d.isBefore(today.plusDays(45))) map.getOrPut(d) { mutableListOf() }.add(line) }
        tasks.filter { !it.isDone }.forEach { t -> t.dueAt?.let { put(millisToDate(it), "مهمة: ${t.title}") } }
        events.forEach { e -> put(millisToDate(e.startsAt), "حدث: ${e.title}") }
        exams.forEach { e -> put(millisToDate(e.at), "اختبار: ${e.title} (${subjects.firstOrNull { it.id == e.subjectId }?.name.orEmpty()})") }
        map
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Header("التقويم والمخطط")
        Text("الـ45 يومًا القادمة: المهام ذات الموعد والأحداث والاختبارات.", fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(title, { title = it }, label = { Text("حدث جديد") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(date, { date = it }, label = { Text("yyyy-MM-dd") }, singleLine = true, modifier = Modifier.width(160.dp))
            Button(onClick = {
                val d = parseDate(date)
                if (d == null) error = "اكتب التاريخ بصيغة 2026-12-31"
                else runCatching {
                    repo.addEvent(title, dateToMillis(d), dateToMillis(d, 10))
                    title = ""; error = null; state.refresh()
                }.onFailure { error = it.message }
            }) { Text("إضافة") }
        }
        ErrorLine(error)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            if (rows.isEmpty()) item { Text("لا شيء مجدول في الأيام القادمة.", fontSize = 13.sp) }
            rows.forEach { (d, lines) ->
                item(key = d.toString()) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(displayDay(d.toString()), fontWeight = FontWeight.Bold)
                            lines.forEach { Text(it, fontSize = 13.sp) }
                        }
                    }
                }
            }
            item { Text("الأحداث المسجَّلة", fontWeight = FontWeight.Bold) }
            items(events, key = { "ev${it.id}" }) { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${e.title} • ${millisToDate(e.startsAt)}", Modifier.weight(1f))
                    TextButton(onClick = { repo.deleteEvent(e.id); state.refresh() }) { Text("حذف") }
                }
            }
        }
    }
}
