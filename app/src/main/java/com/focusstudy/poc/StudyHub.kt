package com.focusstudy.poc

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** What the study hub shows: subjects, courses, or both on one screen. */
internal enum class StudyHubMode(val key: String, val label: String) {
    ALL("all", "الكل"),
    SUBJECTS("subjects", "المواد"),
    COURSES("courses", "الكورسات");

    companion object {
        fun fromKey(key: String?): StudyHubMode = entries.firstOrNull { it.key == key } ?: ALL
    }
}

internal object StudyHubPrefs {
    private const val FILE = "study_hub"
    private const val KEY = "mode"
    fun load(context: Context): StudyHubMode =
        StudyHubMode.fromKey(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))
    fun save(context: Context, mode: StudyHubMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, mode.key).apply()
    }
}

/**
 * One place for what a student studies: a student may have subjects only, courses only, or both.
 * The choice is remembered. «الكل» stacks both lists, each scrolling in its own half.
 */
@Composable
internal fun StudyHubScreen(onBack: () -> Unit, initialMode: StudyHubMode? = null) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(initialMode ?: StudyHubPrefs.load(context)) }
    Column(Modifier.fillMaxSize()) {
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("رجوع") }
            StudyHubMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { mode = m; StudyHubPrefs.save(context, m) },
                    label = { Text(m.label) },
                    modifier = Modifier.heightIn(min = 44.dp).semantics { contentDescription = "عرض ${m.label}" }
                )
            }
        }
        when (mode) {
            StudyHubMode.SUBJECTS -> Box(Modifier.weight(1f)) { SubjectsScreen(onBack = onBack, embedded = true) }
            StudyHubMode.COURSES -> Box(Modifier.weight(1f)) { CoursesScreen(onBack = onBack, embedded = true) }
            StudyHubMode.ALL -> {
                // fill=false: نصف فاضي يلتف على محتواه بدل أن يترك فراغًا كبيرًا في الوسط.
                Box(Modifier.weight(1f, fill = false)) { SubjectsScreen(onBack = onBack, embedded = true) }
                HorizontalDivider(Modifier.padding(horizontal = 18.dp))
                Box(Modifier.weight(1f, fill = false)) { CoursesScreen(onBack = onBack, embedded = true) }
            }
        }
    }
}
