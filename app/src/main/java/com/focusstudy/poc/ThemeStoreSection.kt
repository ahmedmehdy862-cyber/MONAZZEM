package com.focusstudy.poc

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * قسم «متجر الثيمات» داخل شاشة التخصيص (بند ٤): يجلب خلاصة المتجر، ويعرض كل حزمة
 * باسمها ووصفها وعينة ألوانها، مع تثبيت/تطبيق/حذف. التثبيت يمر ببوابة التباين،
 * والمنزّل يعمل بلا إنترنت.
 */
@Composable
internal fun ThemeStoreSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<RemoteThemeEntry>>(emptyList()) }
    var revision by remember { mutableIntStateOf(0) }
    var busyId by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        loading = true
        error = null
        scope.launch {
            when (val result = ThemeStoreFeed.fetch(context)) {
                is ThemeStoreFeed.Result.Ok -> entries = result.entries
                is ThemeStoreFeed.Result.Failed -> error = result.reason
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            loading -> Text("يحمّل المتجر…", color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            error != null -> {
                Text(error!!, color = FocusColors.onTint(FocusColors.Rose), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { refresh() }) { Text("إعادة المحاولة") }
            }
            entries.isEmpty() -> Text("لا توجد ثيمات إضافية الآن.", color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            else -> entries.forEach { entry ->
                val installed = remember(entry.pack.id, revision) { ThemePackDownloads.isInstalled(context, entry.pack.id) }
                val selected = ThemePackStore.current?.id == entry.pack.id
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // عينة الألوان: حبر، سطح، مميّز، نص.
                        listOf(entry.pack.ink, entry.pack.surface, entry.pack.accent, entry.pack.textPrimary).forEach { c ->
                            Box(Modifier.size(18.dp).clip(CircleShape).background(Color(c)))
                        }
                        Text(entry.pack.nameAr, fontWeight = FontWeight.SemiBold, color = FocusColors.TextPrimary)
                    }
                    if (entry.notesAr.isNotBlank()) {
                        Text(entry.notesAr, color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!installed) {
                            TextButton(
                                enabled = busyId == null,
                                onClick = {
                                    busyId = entry.pack.id
                                    runCatching { ThemePackDownloads.install(context, entry) }
                                        .onFailure { error = it.message }
                                    busyId = null
                                    revision++
                                }
                            ) { Text(if (busyId == entry.pack.id) "يثبّت…" else "تنزيل وتثبيت") }
                        } else {
                            TextButton(onClick = { ThemePackStore.select(context, entry.pack.id) }) {
                                Text(if (selected) "مطبَّق الآن" else "تطبيق")
                            }
                            if (!selected) {
                                TextButton(onClick = {
                                    ThemePackDownloads.remove(context, entry.pack.id)
                                    revision++
                                }) { Text("حذف التنزيل") }
                            }
                        }
                    }
                    if (installed) {
                        Text("منزّل على جهازك — يعمل بلا إنترنت.", color = FocusColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
