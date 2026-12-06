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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Courses (online or university): lessons done out of total, with a deadline and a daily pace. */
@Composable
internal fun CoursesScreen(onBack: () -> Unit, embedded: Boolean = false) {
    val context = LocalContext.current
    val db = remember { StudyDb.get(context) }
    val scope = rememberCoroutineScope()
    var courses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var goals by remember { mutableStateOf<List<Goal>>(emptyList()) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Course?>(null) }

    fun reload() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { db.courses() to db.goals().filter { it.status == "active" } }
            courses = loaded.first
            goals = loaded.second
        }
    }
    LaunchedEffect(Unit) { reload() }

    Column((if (embedded) Modifier.fillMaxWidth() else Modifier.fillMaxSize()).padding(horizontal = if (embedded) 18.dp else 20.dp, vertical = if (embedded) 4.dp else 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!embedded) TextButton(onClick = onBack) { Text("رجوع") }
            if (embedded) Text("كورساتي", style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Button(onClick = { adding = true }) { Text("كورس جديد") }
        }
        if (!embedded) Text("كورساتي", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        if (courses.isEmpty()) {
            Text("لا كورسات بعد. أضف كورسًا أونلاين أو جامعيًا لتتابع دروسه خطوة بخطوة.", color = FocusColors.TextSecondary)
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LayoutSpec.CONTENT_BOTTOM_DP.dp)
        ) {
            items(courses, key = { it.id }) { c ->
                Column(
                    Modifier.fillMaxWidth()
                        .padding(vertical = 2.dp)
                ) {
                    Text(c.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOf(Course.kindLabel(c.kind), c.provider).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary
                    )
                    c.goalId?.let { gid ->
                        goals.firstOrNull { it.id == gid }?.let { g ->
                            Text("هدف: ${g.title}", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { c.progress }, modifier = Modifier.fillMaxWidth())
                    Text("${c.lessonsDone} من ${c.lessonsTotal} درس", style = MaterialTheme.typography.bodySmall)
                    Course.lessonsPerDay(c, System.currentTimeMillis())?.let { pace ->
                        Text(
                            "لازم ${"%.1f".format(java.util.Locale.US, pace)} درس يوميًا عشان تخلّص في الميعاد",
                            style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary
                        )
                    }
                    if (c.isDone) Text("خلّصت الكورس ✓", style = MaterialTheme.typography.bodySmall, color = FocusColors.Green)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = {
                            scope.launch { withContext(Dispatchers.IO) { db.setCourseLessons(c.id, c.lessonsDone - 1) }; reload() }
                        }, enabled = c.lessonsDone > 0) { Text("−") }
                        OutlinedButton(onClick = {
                            scope.launch { withContext(Dispatchers.IO) { db.setCourseLessons(c.id, c.lessonsDone + 1) }; reload() }
                        }, enabled = c.lessonsDone < c.lessonsTotal) { Text("خلّصت درس") }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { deleting = c }) { Text("حذف") }
                    }
                }
            }
        }
    }

    if (adding) {
        var title by remember { mutableStateOf("") }
        var provider by remember { mutableStateOf("") }
        var kind by remember { mutableStateOf("online") }
        var total by remember { mutableStateOf("10") }
        var days by remember { mutableStateOf("") }
        var goalId by remember { mutableStateOf<Long?>(null) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("كورس جديد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("اسم الكورس") }, singleLine = true)
                    OutlinedTextField(provider, { provider = it }, label = { Text("المنصة أو الدكتور (اختياري)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Course.kinds.forEach { (key, label) ->
                            FilterChip(selected = kind == key, onClick = { kind = key }, label = { Text(label) })
                        }
                    }
                    OutlinedTextField(total, { total = it.filter(Char::isDigit).take(4) }, label = { Text("عدد الدروس") }, singleLine = true)
                    OutlinedTextField(days, { days = it.filter(Char::isDigit).take(4) }, label = { Text("خلال كم يوم؟ (اختياري)") }, singleLine = true)
                    if (goals.isNotEmpty()) {
                        var goalMenu by remember { mutableStateOf(false) }
                        Column {
                            OutlinedButton(onClick = { goalMenu = true }) {
                                Text(goalId?.let { gid -> goals.firstOrNull { it.id == gid }?.title?.let { "الهدف: $it" } } ?: "اربط بهدف (اختياري)")
                            }
                            DropdownMenu(expanded = goalMenu, onDismissRequest = { goalMenu = false }) {
                                DropdownMenuItem(text = { Text("بلا هدف") }, onClick = { goalId = null; goalMenu = false })
                                goals.forEach { g ->
                                    DropdownMenuItem(text = { Text(g.title) }, onClick = { goalId = g.id; goalMenu = false })
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank(), onClick = {
                    val n = total.toIntOrNull() ?: 1
                    val due = days.toLongOrNull()?.takeIf { it > 0 }?.let { System.currentTimeMillis() + it * 86_400_000L }
                    adding = false
                    scope.launch { withContext(Dispatchers.IO) { db.addCourse(title, provider, kind, n, due, goalId) }; reload() }
                }) { Text("إضافة") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("إلغاء") } }
        )
    }
    deleting?.let { c ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("حذف الكورس؟") },
            text = { Text("«${c.title}» وتقدّمه هيتحذفوا من كل أجهزتك.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch { withContext(Dispatchers.IO) { db.deleteCourse(c.id) }; reload() }
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("إلغاء") } }
        )
    }
}
