package com.focusstudy.poc.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** متجر الثيمات على ويندوز (بند ٤): نفس تجربة أندرويد، تنزيل اختياري يعمل بعده بلا إنترنت. */
@Composable
fun ThemeStoreCard(state: DesktopAppState) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var entries by remember { mutableStateOf<List<RemoteThemeEntry>>(emptyList()) }
    var revision by remember { mutableStateOf(0) }

    fun refresh() {
        loading = true
        error = null
        scope.launch {
            when (val r = withContext(Dispatchers.IO) { ThemeStoreFeed.fetch() }) {
                is ThemeStoreFeed.Result.Ok -> entries = r.entries
                is ThemeStoreFeed.Result.Failed -> error = r.reason
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("متجر الثيمات", fontWeight = FontWeight.Bold)
            Text("ثيمات إضافية اختيارية بالتنزيل. كل ما تنزّله يبقى على جهازك ويعمل بلا إنترنت.", fontSize = 12.sp)
            when {
                loading -> Text("يحمّل المتجر…", fontSize = 12.sp)
                error != null -> {
                    Text(error!!, fontSize = 12.sp)
                    OutlinedButton(onClick = { refresh() }) { Text("إعادة المحاولة") }
                }
                entries.isEmpty() -> Text("لا توجد ثيمات إضافية الآن.", fontSize = 12.sp)
                else -> entries.forEach { entry ->
                    val installed = remember(entry.pack.id, revision) { ThemePackDownloads.isInstalled(entry.pack.id) }
                    val selected = state.pack?.id == entry.pack.id
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(entry.pack.ink, entry.pack.surface, entry.pack.accent, entry.pack.textPrimary).forEach { c ->
                                Box(Modifier.size(16.dp).clip(CircleShape).background(Color(c)))
                            }
                            Text(entry.pack.nameAr, fontWeight = FontWeight.SemiBold)
                        }
                        if (entry.notesAr.isNotBlank()) Text(entry.notesAr, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!installed) {
                                OutlinedButton(onClick = {
                                    runCatching { ThemePackDownloads.install(entry) }.onFailure { error = it.message }
                                    revision++
                                }) { Text("تنزيل وتثبيت") }
                            } else {
                                OutlinedButton(
                                    enabled = !selected,
                                    onClick = { state.pack = entry.pack; ThemePackStore.save(entry.pack.id); state.deactivatePhotoPack() }
                                ) { Text(if (selected) "مطبَّق الآن" else "تطبيق") }
                                if (!selected) OutlinedButton(onClick = { ThemePackDownloads.remove(entry.pack.id); revision++ }) { Text("حذف التنزيل") }
                            }
                        }
                    }
                }
            }
        }
    }
}
