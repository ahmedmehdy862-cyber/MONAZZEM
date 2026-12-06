package com.focusstudy.poc

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
internal fun SubjectsScreen(onBack: () -> Unit, embedded: Boolean = false) {
    val viewModel: SubjectListViewModel = viewModel()
    val state by viewModel.state.collectAsState()
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = (if (embedded) Modifier.fillMaxWidth() else Modifier.fillMaxSize()).padding(horizontal = 18.dp, vertical = if (embedded) 8.dp else 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!embedded) {
                TextButton(onClick = onBack) { Text("رجوع") }
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = "موادي الدراسية",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = FocusColors.TextPrimary
            )
            Button(onClick = { showAddDialog = true }, shape = RoundedCornerShape(14.dp)) {
                Text("مادة +")
            }
        }
        if (!embedded) Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(containerColor = FocusColors.SurfaceHigh)
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("موادك في مكان واحد", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = FocusColors.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    "تابع أهداف المذاكرة ومواعيد الامتحانات، ثم اربط مهامك بكل مادة.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FocusColors.TextSecondary
                )
            }
        }
        Spacer(Modifier.height(if (embedded) 8.dp else 16.dp))

        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("جارٍ تحميل المواد…", color = FocusColors.TextSecondary)
            }
            state.subjects.isEmpty() && embedded -> Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "لا مواد بعد. أضف مادة لتتابع هدفها وامتحانها.",
                    modifier = Modifier.weight(1f),
                    color = FocusColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            state.subjects.isEmpty() -> Card(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = FocusColors.Surface)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("📚", style = MaterialTheme.typography.headlineSmall)
                    Text("ابدأ بتنظيم موادك", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary, textAlign = TextAlign.Center)
                    Text(
                        "أضف أول مادة لتسجيل هدفك الأسبوعي وموعد امتحانك، وبعدها اربط بها مهام المذاكرة.",
                        color = FocusColors.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Button(onClick = { showAddDialog = true }, shape = RoundedCornerShape(14.dp)) { Text("أضف أول مادة") }
                }
            }
            else -> LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = LayoutSpec.CONTENT_BOTTOM_DP.dp)
            ) {
                items(state.subjects, key = { it.id }) { subject ->
                    SubjectCard(subject)
                }
            }
        }
    }

    if (showAddDialog) {
        AddSubjectDialog(
            onDismiss = { showAddDialog = false },
            onAdd = { name, instructor, goalMinutes, examAt ->
                viewModel.add(name, instructor, goalMinutes, examAt)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun SubjectCard(subject: StudySubject) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(
                Modifier.size(12.dp).clip(CircleShape).background(FocusColors.subjectColor(subject.color))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(subject.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = FocusColors.TextPrimary)
                if (subject.instructor.isNotBlank()) {
                    Text(subject.instructor, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
                }
                Text(
                    "هدف المذاكرة: ${minuteCount(subject.goalMinutes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = FocusColors.TextSecondary
                )
                subject.nextExamAt?.let { examAt ->
                    val zone = AppTimeZone.zone(androidx.compose.ui.platform.LocalContext.current)
                    val today = rememberCurrentDate()
                    val days = SubjectInput.daysLeft(examAt, today, zone)
                    Text(
                        "الامتحان القادم: ${SubjectInput.examDate(examAt, zone)?.let { "${it.dayOfMonth}-${it.monthValue}-${it.year}" } ?: ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = FocusColors.onTint(FocusColors.Amber)
                    )
                    if (days != null) {
                        Text(
                            SubjectInput.daysLeftText(days),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (days in 0..3) FocusColors.onTint(FocusColors.Rose) else FocusColors.TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddSubjectDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String, Int, Long?) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var instructor by rememberSaveable { mutableStateOf("") }
    var goalMinutes by rememberSaveable { mutableStateOf("180") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val zone = rememberSaveable { AppTimeZone.zone(context) }
    var examDate by rememberSaveable { mutableStateOf<java.time.LocalDate?>(null) }
    val parsedExamAt = SubjectInput.examMillis(examDate, zone)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = FocusShapes.large,
        containerColor = FocusColors.SurfaceHigh,
        title = { Text("إضافة مادة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم المادة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instructor,
                    onValueChange = { instructor = it },
                    label = { Text("اسم المدرّس (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = goalMinutes,
                    onValueChange = { value -> if (value.all(Char::isDigit)) goalMinutes = value },
                    label = { Text("هدف المذاكرة بالدقائق أسبوعيًا") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("موعد الامتحان (اختياري)", color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                DateChoice(label = "اختر تاريخ الامتحان", date = examDate, onSelected = { examDate = it })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onAdd(
                            SubjectInput.nameForSave(name),
                            SubjectInput.teacherForSave(instructor),
                            goalMinutes.toIntOrNull() ?: 180,
                            parsedExamAt
                        )
                    }
                },
                enabled = name.isNotBlank()
            ) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
