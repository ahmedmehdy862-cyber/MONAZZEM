package com.focusstudy.poc.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.FileInputStream
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * مصحف المدينة بالصور على ويندوز: نفس صفحات أندرويد ونفس مصدرها وتحققها، بتقليب من
 * اليمين إلى اليسار، ووضع ليلي، وعلامات مرجعية، وتنزيل للمصحف كاملًا أو جزءًا جزءًا.
 * آخر صفحة مقروءة تُحفظ في pref_quran_page نفسها فتتزامن مع بقية الأجهزة.
 */
@Composable
internal fun DesktopMushafPager(state: DesktopAppState, onShowTextReader: () -> Unit) {
    val repo = state.repo
    val index = QuranAdhkarData.quran ?: return
    val scope = rememberCoroutineScope()
    val initialPage = (repo.syncMeta("pref_quran_page")?.toIntOrNull() ?: 1).coerceIn(1, 604)
    val pagerState = rememberPagerState(initialPage = initialPage - 1) { 604 }
    var night by remember { mutableStateOf(repo.syncMeta("pref_mushaf_night") == "1") }
    var bookmarked by remember {
        mutableStateOf(repo.syncMeta("pref_mushaf_bookmarks")?.split(',')?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet())
    }
    var showBookmarks by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var downloadedTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { repo.putSyncMeta("pref_quran_page", (it + 1).toString()) }
    }

    val page = pagerState.currentPage + 1
    // ورد تلقائي (قرار أحمد): أكثر من ١٠ ثوانٍ على الصفحة؛ التقليب السريع يلغي العدّ.
    LaunchedEffect(page) {
        kotlinx.coroutines.delay(WirdPlanMathDesktop.DWELL_MS)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { if (WirdPlanDesktop.onPageDwell(repo, page)) state.refresh() }
        }
    }
    val paperColor = if (night) Color(0xFF101418) else Color(0xFFF7F2E7)
    val inkColor = if (night) Color(0xFFE8E2D4) else Color(0xFF3A3428)
    val nightFilter = remember(night) {
        if (!night) null
        else ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    Column(Modifier.fillMaxSize().background(paperColor).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    index.pages[page].orEmpty().map { index.surahName(it.surah) }.distinct().joinToString("، "),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkColor,
                    maxLines = 1
                )
                Text(
                    "الجزء ${toArabicIndic(MushafPages.juzOf(page))} · صفحة ${toArabicIndic(page)} من ${toArabicIndic(604)}",
                    fontSize = 12.sp,
                    color = inkColor.copy(alpha = 0.7f)
                )
            }
            TextButton(onClick = {
                val current = bookmarked.toMutableSet()
                if (!current.add(page)) current.remove(page)
                bookmarked = current
                repo.putSyncMeta("pref_mushaf_bookmarks", current.sorted().joinToString(","))
            }) { Text(if (page in bookmarked) "إزالة العلامة" else "علامة") }
            TextButton(onClick = { showBookmarks = true }) { Text("العلامات") }
            TextButton(onClick = { showDownloads = true }) { Text("التنزيل") }
            TextButton(onClick = {
                night = !night
                repo.putSyncMeta("pref_mushaf_night", if (night) "1" else "0")
            }) { Text(if (night) "نهاري" else "ليلي") }
            TextButton(onClick = onShowTextReader) { Text("النص") }
        }
        Spacer(Modifier.height(4.dp))
        HorizontalPager(
            state = pagerState,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { pageIndex ->
            val pageNumber = pageIndex + 1
            val offset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction).absoluteValue
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = 1f - offset.coerceIn(0f, 1f) * 0.55f
                        val scale = 1f - offset.coerceIn(0f, 1f) * 0.06f
                        scaleX = scale
                        scaleY = scale
                    },
                contentAlignment = Alignment.Center
            ) {
                DesktopMushafPage(pageNumber, nightFilter, downloadedTick) { downloadedTick += 1 }
            }
        }
    }

    if (showBookmarks) {
        AlertDialog(
            onDismissRequest = { showBookmarks = false },
            confirmButton = { TextButton(onClick = { showBookmarks = false }) { Text("إغلاق") } },
            title = { Text("العلامات المرجعية") },
            text = {
                if (bookmarked.isEmpty()) {
                    Text("لا علامات بعد. أضف علامة من شريط الصفحة أثناء القراءة.")
                } else {
                    LazyColumn {
                        items(bookmarked.sorted()) { marked ->
                            Text(
                                "صفحة ${toArabicIndic(marked)} · الجزء ${toArabicIndic(MushafPages.juzOf(marked))}",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showBookmarks = false
                                        scope.launch { pagerState.scrollToPage(marked - 1) }
                                    }
                                    .padding(vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        )
    }

    if (showDownloads) {
        DesktopMushafDownloadsDialog(
            onDismiss = { showDownloads = false },
            onChanged = { downloadedTick += 1 }
        )
    }
}

@Composable
private fun DesktopMushafPage(
    page: Int,
    nightFilter: ColorFilter?,
    downloadedTick: Int,
    onDownloaded: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var bitmap by remember(page) { mutableStateOf<ImageBitmap?>(null) }
    var state by remember(page) { mutableStateOf("loading") }
    var failureText by remember(page) { mutableStateOf("تعذّر تنزيل الصفحة. أعد المحاولة.") }
    LaunchedEffect(page, downloadedTick) {
        withContext(Dispatchers.IO) {
            if (!MushafDownloads.isDownloaded(page)) {
                state = "downloading"
                val result = MushafDownloads.downloadPage(page)
                if (result != FetchResult.OK) {
                    failureText = fetchFailureMessage(result, MushafDownloads.lastHttpCode)
                    state = "failed"
                    return@withContext
                }
                onDownloaded()
            }
            val decoded = runCatching {
                FileInputStream(MushafDownloads.file(page)).use { loadImageBitmap(it) }
            }.getOrNull()
            if (decoded != null) {
                bitmap = decoded
                state = "ready"
            } else {
                state = "failed"
            }
        }
    }
    when (state) {
        "ready" -> bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = "صفحة ${toArabicIndic(page)} من المصحف",
                modifier = Modifier.fillMaxHeight(),
                contentScale = ContentScale.Fit,
                colorFilter = nightFilter
            )
        }
        "failed" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(failureText)
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                state = "downloading"
                scope.launch(Dispatchers.IO) {
                    val result = MushafDownloads.downloadPage(page)
                    if (result == FetchResult.OK) onDownloaded() else {
                        failureText = fetchFailureMessage(result, MushafDownloads.lastHttpCode)
                        state = "failed"
                    }
                }
            }) { Text("إعادة المحاولة") }
        }
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.width(36.dp))
            Spacer(Modifier.height(10.dp))
            Text("تنزيل الصفحة ${toArabicIndic(page)}…", fontSize = 13.sp)
        }
    }
}

@Composable
private fun DesktopMushafDownloadsDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var downloadedCount by remember { mutableIntStateOf(MushafDownloads.downloadedCount()) }
    var refresh by remember { mutableIntStateOf(0) }

    fun startBatch(label: String, range: IntRange) {
        if (busy) return
        busy = true
        cancelled = false
        progressText = "$label…"
        scope.launch(Dispatchers.IO) {
            val result = MushafDownloads.downloadRange(
                range,
                isCancelled = { cancelled },
                onProgress = { done, total ->
                    progressText = "$label: ${toArabicIndic(done)} من ${toArabicIndic(total)}"
                }
            )
            withContext(Dispatchers.Main) {
                busy = false
                progressText = when {
                    result == FetchResult.OK -> "اكتمل $label"
                    cancelled -> "توقّف التنزيل؛ يمكن استئنافه في أي وقت"
                    else -> fetchFailureMessage(result, MushafDownloads.lastHttpCode)
                }
                downloadedCount = MushafDownloads.downloadedCount()
                refresh += 1
                onChanged()
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        confirmButton = {
            Row {
                if (busy) {
                    TextButton(onClick = { cancelled = true }) { Text("إيقاف مؤقت") }
                }
                TextButton(onClick = { if (!busy) onDismiss() }, enabled = !busy) { Text("إغلاق") }
            }
        },
        title = { Text("تنزيل المصحف للقراءة بلا إنترنت") },
        text = {
            LazyColumn {
                item {
                    Text(
                        "المُنزَّل الآن: ${toArabicIndic(downloadedCount)} من ${toArabicIndic(604)} صفحات (~${toArabicIndic(downloadedCount * 186 / 1024)} م.ب). المصحف كاملًا ~١١٢ م.ب.",
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { startBatch("المصحف كاملًا", 1..604) },
                        enabled = !busy && downloadedCount < 604,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (downloadedCount >= 604) "المصحف كاملًا على الجهاز" else "تنزيل المصحف كاملًا") }
                    if (progressText.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(progressText, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("أو جزءًا بجزء:", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                }
                items((1..30).toList(), key = { it }) { juz ->
                    refresh.let { }
                    val range = MushafPages.juzRange(juz)
                    val done = range.count { MushafDownloads.isDownloaded(it) }
                    val sizeMb = range.sumOf { MushafPages.page(it).sizeBytes } / 1_000_000
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("الجزء ${toArabicIndic(juz)}", modifier = Modifier.weight(1f))
                        Text("${toArabicIndic(sizeMb.toInt())} م.ب", fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = { startBatch("الجزء ${toArabicIndic(juz)}", range) },
                            enabled = !busy && done < range.count()
                        ) {
                            Text(if (done >= range.count()) "مُنزَّل" else "تنزيل")
                        }
                    }
                }
            }
        }
    )
}
