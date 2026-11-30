package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * بطاقات المهام — نفس تصميم أندرويد (UnifiedTaskCard): بطاقة لكل مهمة،
 * مجموعات زمنية، فلاتر وبحث، وحالة فارغة. قبل المرحلة 5 كانت ويندوز تعرض
 * صفوفًا عارية بلا أيٍّ من ذلك (تشخيص 2026-11-30 05:18).
 */
enum class TaskFilter(val label: String) {
    ALL("الكل"),
    ACTIVE("نشطة"),
    DONE("مكتملة"),
    OVERDUE("متأخرة"),
    TODAY("اليوم"),
}

enum class TaskGroup(val label: String) {
    OVERDUE("متأخرة"),
    TODAY("اليوم"),
    TOMORROW("غدًا"),
    LATER("لاحقًا"),
    NO_DATE("بدون موعد"),
    DONE("مكتملة"),
}

fun taskGroupOf(task: DesktopTask, today: LocalDate = LocalDate.now()): TaskGroup {
    if (task.isDone || task.status == "done") return TaskGroup.DONE
    val due = task.dueAt?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
    } ?: return TaskGroup.NO_DATE
    return when {
        due.isBefore(today) -> TaskGroup.OVERDUE
        due == today -> TaskGroup.TODAY
        due == today.plusDays(1) -> TaskGroup.TOMORROW
        else -> TaskGroup.LATER
    }
}

/** ترتيب المجموعات كما في أندرويد: المتأخرة أولًا، ثم اليوم، ثم غدًا... */
val TASK_GROUP_ORDER = listOf(
    TaskGroup.OVERDUE, TaskGroup.TODAY, TaskGroup.TOMORROW,
    TaskGroup.LATER, TaskGroup.NO_DATE, TaskGroup.DONE,
)

fun filterTasksDesktop(
    tasks: List<DesktopTask>,
    filter: TaskFilter,
    query: String,
    today: LocalDate = LocalDate.now(),
): List<DesktopTask> {
    val normalizedQuery = normalizeArabicDesktop(query.trim())
    return tasks.filter { task ->
        val matchesQuery = normalizedQuery.isBlank() ||
            normalizeArabicDesktop(task.title).contains(normalizedQuery)
        val matchesFilter = when (filter) {
            TaskFilter.ALL -> true
            TaskFilter.ACTIVE -> !task.isDone
            TaskFilter.DONE -> task.isDone
            TaskFilter.OVERDUE -> taskGroupOf(task, today) == TaskGroup.OVERDUE
            TaskFilter.TODAY -> taskGroupOf(task, today) == TaskGroup.TODAY
        }
        matchesQuery && matchesFilter
    }
}

fun groupTasksDesktop(
    tasks: List<DesktopTask>,
    today: LocalDate = LocalDate.now(),
): Map<TaskGroup, List<DesktopTask>> {
    val grouped = tasks.groupBy { taskGroupOf(it, today) }
    return TASK_GROUP_ORDER.mapNotNull { group ->
        grouped[group]?.let { group to it.sortedBy { it.dueAt ?: Long.MAX_VALUE } }
    }.toMap()
}

fun priorityLabel(priority: Int): String = when (priority) {
    3 -> "عالية"
    2 -> "متوسطة"
    else -> "عادية"
}

@Composable
fun TaskCard(
    task: DesktopTask,
    onToggleDone: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onEdit: (() -> Unit)? = null,
) {
    Card(
        Modifier.fillMaxWidth().semantics { contentDescription = "مهمة: ${task.title}" },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = task.isDone,
                onCheckedChange = onToggleDone,
                modifier = Modifier.semantics { contentDescription = "إكمال المهمة ${task.title}" },
            )
            Column(Modifier.weight(1f)) {
                Text(task.title, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append("${task.plannedMinutes} دقيقة")
                        append(" • ${taskStatusLabel(task.status)}")
                        append(" • أولوية ${priorityLabel(task.priority)}")
                        task.dueAt?.let {
                            val day = Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                            append(" • ${displayDay(day.format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE))}")
                        }
                        if (task.doneMinutes > 0) append(" • أنجزت ${task.doneMinutes} د")
                    },
                    fontSize = 12.sp,
                )
            }
            if (onEdit != null) {
                TextButton(onClick = onEdit) { Text("تعديل") }
            }
            TextButton(onClick = onDelete) { Text("حذف") }
        }
    }
}

@Composable
fun QuickAddDialog(
    onDismiss: () -> Unit,
    onAdd: (title: String, minutes: Int, priority: Int) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("25") }
    var priority by remember { mutableStateOf(1) }
    Column(
        Modifier.fillMaxWidth().padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("إضافة سريعة", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("عنوان المهمة") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "عنوان المهمة الجديدة" },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = minutes,
                onValueChange = { minutes = digitsToLatin(it).filter { ch -> ch.isDigit() }.take(3) },
                label = { Text("دقائق") },
                singleLine = true,
                modifier = Modifier.width(110.dp),
            )
            Text("الأولوية:")
            for (p in 1..3) {
                if (priority == p) {
                    Button(onClick = { priority = p }) { Text(priorityLabel(p)) }
                } else {
                    OutlinedButton(onClick = { priority = p }) { Text(priorityLabel(p)) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onAdd(title.trim(), (digitsToLatin(minutes).toIntOrNull() ?: 25).coerceIn(1, 720), priority)
                        onDismiss()
                    }
                },
                enabled = title.isNotBlank(),
            ) { Text("إضافة") }
            OutlinedButton(onClick = onDismiss) { Text("إلغاء") }
        }
    }
}

fun taskStatusLabel(status: String): String = when (status) {
    "todo" -> "لم تبدأ"
    "doing" -> "قيد التنفيذ"
    "done" -> "مكتملة"
    "postponed" -> "مؤجلة"
    "cancelled" -> "ملغاة"
    else -> status
}
