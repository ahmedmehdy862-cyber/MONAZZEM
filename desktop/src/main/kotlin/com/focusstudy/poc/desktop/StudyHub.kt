package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** What the study hub shows: subjects, courses, or both side by side. */
enum class StudyHubMode(val key: String, val label: String) {
    All("all", "الكل"),
    Subjects("subjects", "المواد"),
    Courses("courses", "الكورسات");

    companion object {
        fun fromKey(key: String?): StudyHubMode = entries.firstOrNull { it.key == key } ?: All
    }
}

/** The choice stays on this computer only (user preferences node). */
object StudyHubPrefs {
    private val node get() = java.util.prefs.Preferences.userRoot().node("monazzem/study_hub")
    fun load(): StudyHubMode = runCatching { StudyHubMode.fromKey(node.get("mode", null)) }.getOrDefault(StudyHubMode.All)
    fun save(mode: StudyHubMode) {
        runCatching { node.put("mode", mode.key) }
    }
}

/** Subjects, courses or both on one screen: a student may have either or both. */
@Composable
fun StudyHubSection(state: DesktopAppState, initial: StudyHubMode? = null) {
    var mode by remember { mutableStateOf(initial ?: StudyHubPrefs.load()) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StudyHubMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { mode = m; StudyHubPrefs.save(m) },
                    label = { Text(m.label) }
                )
            }
        }
        when (mode) {
            StudyHubMode.Subjects -> Box(Modifier.fillMaxSize()) { SubjectsSection(state) }
            StudyHubMode.Courses -> Box(Modifier.fillMaxSize()) { CoursesSection(state) }
            StudyHubMode.All -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f).fillMaxSize()) { SubjectsSection(state) }
                Box(Modifier.weight(1f).fillMaxSize()) { CoursesSection(state) }
            }
        }
    }
}
