package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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

/** Courses on Windows: same fields and pace rule as the phone, synced end-to-end encrypted. */
@Composable
fun CoursesSection(state: DesktopAppState) {
    val repo = state.repo
    var version by remember { mutableStateOf(0) }
    val courses = remember(version, state.dataVersion) { repo.courses() }
    val goals = remember(version, state.dataVersion) { repo.goals().filter { it.status == "active" } }
    var title by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("online") }
    var total by remember { mutableStateOf("10") }
    var days by remember { mutableStateOf("") }
    var goalId by remember { mutableStateOf<Long?>(null) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("كورساتي", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("كورس جديد", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(title, { title = it }, label = { Text("اسم الكورس") }, singleLine = true, modifier = Modifier.width(240.dp))
                    OutlinedTextField(provider, { provider = it }, label = { Text("المنصة أو الدكتور") }, singleLine = true, modifier = Modifier.width(200.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DesktopCourse.kinds.forEach { (key, label) ->
                        OutlinedButton(onClick = { kind = key }, enabled = kind != key) { Text(label) }
                    }
                    OutlinedTextField(total, { total = it.filter(Char::isDigit).take(4) }, label = { Text("عدد الدروس") }, singleLine = true, modifier = Modifier.width(120.dp))
                    OutlinedTextField(days, { days = it.filter(Char::isDigit).take(4) }, label = { Text("خلال كم يوم؟") }, singleLine = true, modifier = Modifier.width(130.dp))
                    if (goals.isNotEmpty()) {
                        var goalMenu by remember { mutableStateOf(false) }
                        Column {
                            OutlinedButton(onClick = { goalMenu = true }) {
                                Text(goalId?.let { gid -> goals.firstOrNull { it.id == gid }?.title }?.let { "الهدف: $it" } ?: "اربط بهدف")
                            }
                            DropdownMenu(expanded = goalMenu, onDismissRequest = { goalMenu = false }) {
                                DropdownMenuItem(text = { Text("بلا هدف") }, onClick = { goalId = null; goalMenu = false })
                                goals.forEach { g ->
                                    DropdownMenuItem(text = { Text(g.title) }, onClick = { goalId = g.id; goalMenu = false })
                                }
                            }
                        }
                    }
                    Button(enabled = title.isNotBlank(), onClick = {
                        val due = days.toLongOrNull()?.takeIf { it > 0 }?.let { System.currentTimeMillis() + it * 86_400_000L }
                        repo.addCourse(title, provider, kind, total.toIntOrNull() ?: 1, due, goalId)
                        title = ""; provider = ""; days = ""; goalId = null; version++
                    }) { Text("إضافة") }
                }
            }
        }
        if (courses.isEmpty()) Text("ما فيش كورسات لسه.", fontSize = 13.sp)
        courses.forEach { c ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(c.title, fontWeight = FontWeight.Bold)
                    Text(listOf(DesktopCourse.kindLabel(c.kind), c.provider).filter { it.isNotBlank() }.joinToString(" · "), fontSize = 12.sp)
                    c.goalId?.let { gid ->
                        goals.firstOrNull { it.id == gid }?.let { g -> Text("هدف: ${g.title}", fontSize = 12.sp) }
                    }
                    LinearProgressIndicator(progress = { c.progress }, modifier = Modifier.fillMaxWidth())
                    Text("${c.lessonsDone} من ${c.lessonsTotal} درس", fontSize = 12.sp)
                    DesktopCourse.lessonsPerDay(c, System.currentTimeMillis())?.let {
                        Text("لازم ${"%.1f".format(java.util.Locale.US, it)} درس يوميًا عشان تخلّص في الميعاد", fontSize = 12.sp)
                    }
                    if (c.isDone) Text("خلّصت الكورس ✓", fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { repo.setCourseLessons(c.id, c.lessonsDone - 1); version++ }, enabled = c.lessonsDone > 0) { Text("−") }
                        OutlinedButton(onClick = { repo.setCourseLessons(c.id, c.lessonsDone + 1); version++ }, enabled = c.lessonsDone < c.lessonsTotal) { Text("خلّصت درس") }
                        TextButton(onClick = { repo.deleteCourse(c.id); version++ }) { Text("حذف") }
                    }
                }
            }
        }
    }
}
