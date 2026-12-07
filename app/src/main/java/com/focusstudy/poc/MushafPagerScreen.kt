package com.focusstudy.poc

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The mushaf reader's own choices, kept on the device like the rest of the app's settings. */
internal object MushafPrefs {
    private const val FILE = "mushaf_reader"
    private const val KEY_PAGE = "last_page"
    private const val KEY_NIGHT = "night_mode"
    private const val KEY_BOOKMARKS = "bookmarks"
    private const val KEY_MODE = "image_mode"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun lastPage(context: Context): Int = prefs(context).getInt(KEY_PAGE, 1).coerceIn(1, 604)
    fun savePage(context: Context, page: Int) = prefs(context).edit().putInt(KEY_PAGE, page).apply()

    fun nightMode(context: Context): Boolean = prefs(context).getBoolean(KEY_NIGHT, false)
    fun saveNightMode(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_NIGHT, on).apply()

    fun bookmarks(context: Context): Set<Int> =
        prefs(context).getStringSet(KEY_BOOKMARKS, emptySet())?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet()

    /** True when the person prefers the printed-page reader over the text reader. */
    fun imageMode(context: Context): Boolean = prefs(context).getBoolean(KEY_MODE, false)
    fun saveImageMode(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_MODE, on).apply()

    fun toggleBookmark(context: Context, page: Int): Boolean {
        val current = bookmarks(context).toMutableSet()
        val added = current.add(page)
        if (!added) current.remove(page)
        prefs(context).edit().putStringSet(KEY_BOOKMARKS, current.map { it.toString() }.toSet()).apply()
        return added
    }
}

/**
 * مصحف المدينة بالصور: تقليب بالسحب لليمين للصفحة التالية كالمصحف المطبوع (الواجهة RTL، فالصفحة التالية على يسار الحالية)، مع حفظ آخر
 * قراءة وعلامات مرجعية ووضع ليلي. الصفحات تنزَّل عند الطلب فقط: أثناء القراءة، أو
 * جزءًا كاملًا، أو المصحف كله بضغطة واحدة؛ وكلها تعمل بعدها بلا إنترنت.
 */
@Composable
internal fun MushafPagerScreen(
    index: QuranIndex,
    initialPage: Int,
    onBack: () -> Unit,
    onShowTextReader: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = (initialPage - 1).coerceIn(0, 603)) { 604 }
    var chromeVisible by remember { mutableStateOf(true) }
    var night by remember { mutableStateOf(MushafPrefs.nightMode(context)) }
    var bookmarked by remember { mutableStateOf(MushafPrefs.bookmarks(context)) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showDownloads by remember { mutableStateOf(false) }
    var downloadedTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { MushafPrefs.savePage(context, it + 1) }
    }

    val page = pagerState.currentPage + 1
    // ورد تلقائي (قرار أحمد ٧ ديسمبر ١٥:٢٨): تُحسب الصفحة قراءة فقط بعد أكثر من ١٠ ثوانٍ عليها (نستخدم ١١).
    // التقليب السريع أو الفتح بالغلط يلغي العدّ لأن التأثير يُعاد عند تغيّر الصفحة،
    // ولا يُحسب شيء والشاشة مطفأة أو التطبيق في الخلفية.
    val dwellLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(page) {
        kotlinx.coroutines.delay(WirdPlanMath.DWELL_MS)
        if (!dwellLifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { WirdAuto.onPageDwell(context, page) } }
    }
    val paperColor = if (night) Color(0xFF101418) else Color(0xFFF7F2E7)
    val inkColor = if (night) Color(0xFFE8E2D4) else Color(0xFF3A3428)
    // Night mode re-paints the page: the transparent background takes the dark paper and the
    // ink channel is inverted, so the KFQC artwork itself stays untouched.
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

    Box(Modifier.fillMaxSize().background(paperColor).clickable { chromeVisible = !chromeVisible }) {
        HorizontalPager(
            state = pagerState,
            reverseLayout = false,
            modifier = Modifier.fillMaxSize()
        ) { pageIndex ->
            val pageNumber = pageIndex + 1
            val offset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction).absoluteValue
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // A page settles fully, its neighbour leans in slightly during the drag:
                        // the printed-book turn without a fake 3D skew on the artwork.
                        alpha = 1f - offset.coerceIn(0f, 1f) * 0.55f
                        val scale = 1f - offset.coerceIn(0f, 1f) * 0.06f
                        scaleX = scale
                        scaleY = scale
                    }
                    .padding(horizontal = 8.dp, vertical = if (chromeVisible) 96.dp else 28.dp),
                contentAlignment = Alignment.Center
            ) {
                MushafPage(context, pageNumber, nightFilter, downloadedTick) {
                    downloadedTick += 1
                }
            }
        }

        if (chromeVisible) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(paperColor.copy(alpha = 0.96f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("رجوع") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showBookmarks = true }) { Text("العلامات") }
                    TextButton(onClick = { showDownloads = true }) { Text("التنزيل") }
                    TextButton(onClick = {
                        night = !night
                        MushafPrefs.saveNightMode(context, night)
                    }) { Text(if (night) "نهاري" else "ليلي") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            index.pageSurahNames(page),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = inkColor,
                            maxLines = 1
                        )
                        Text(
                            "الجزء ${QuranData.arabicDigits(index.juzForPage(page))} · صفحة ${QuranData.arabicDigits(page)} من ٦٠٤",
                            style = MaterialTheme.typography.bodySmall,
                            color = inkColor.copy(alpha = 0.7f)
                        )
                    }
                    TextButton(onClick = {
                        MushafPrefs.toggleBookmark(context, page)
                        bookmarked = MushafPrefs.bookmarks(context)
                    }) { Text(if (page in bookmarked) "إزالة العلامة" else "علامة") }
                    TextButton(onClick = onShowTextReader) { Text("النص") }
                }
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
                                "صفحة ${QuranData.arabicDigits(marked)} · الجزء ${QuranData.arabicDigits(index.juzForPage(marked))}",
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
        MushafDownloadsDialog(
            onDismiss = { showDownloads = false },
            onChanged = { downloadedTick += 1 }
        )
    }
}

/** One mushaf page: the local file when present, otherwise a one-tap or automatic fetch. */
@Composable
private fun MushafPage(
    context: Context,
    page: Int,
    nightFilter: ColorFilter?,
    downloadedTick: Int,
    onDownloaded: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var bitmap by remember(page) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var state by remember(page) { mutableStateOf("loading") }
    var failureText by remember(page) { mutableStateOf("تعذّر تنزيل الصفحة. أعد المحاولة.") }
    LaunchedEffect(page, downloadedTick) {
        withContext(Dispatchers.IO) {
            if (!MushafDownloads.isDownloaded(context, page)) {
                state = "downloading"
                val result = MushafDownloads.downloadPage(context, page)
                if (result != FetchResult.OK) {
                    failureText = fetchFailureMessage(result, MushafDownloads.lastHttpCode)
                    state = "failed"
                    return@withContext
                }
                onDownloaded()
            }
            val decoded = runCatching {
                BitmapFactory.decodeFile(MushafDownloads.file(context, page).absolutePath)
            }.getOrNull()
            if (decoded != null) {
                bitmap = decoded.asImageBitmap()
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
                contentDescription = "صفحة ${QuranData.arabicDigits(page)} من المصحف",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                colorFilter = nightFilter
            )
        }
        "failed" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(failureText, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                state = "downloading"
                scope.launch(Dispatchers.IO) {
                    val result = MushafDownloads.downloadPage(context, page)
                    if (result == FetchResult.OK) {
                        onDownloaded()
                    } else {
                        failureText = fetchFailureMessage(result, MushafDownloads.lastHttpCode)
                        state = "failed"
                    }
                }
            }) { Text("إعادة المحاولة") }
        }
        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(36.dp))
            Spacer(Modifier.height(10.dp))
            Text("تنزيل الصفحة ${QuranData.arabicDigits(page)}…", fontSize = 13.sp)
        }
    }
}

/** Whole-mushaf and per-juz downloads with progress, cancel and honest sizes. */
@Composable
private fun MushafDownloadsDialog(
    onDismiss: () -> Unit,
    onChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var downloadedCount by remember { mutableIntStateOf(MushafDownloads.downloadedCount(context)) }
    var refresh by remember { mutableIntStateOf(0) }

    fun startBatch(label: String, range: IntRange) {
        if (busy) return
        busy = true
        cancelled = false
        progressText = "$label…"
        scope.launch(Dispatchers.IO) {
            val result = MushafDownloads.downloadRange(
                context,
                range,
                isCancelled = { cancelled },
                onProgress = { done, total ->
                    progressText = "$label: ${QuranData.arabicDigits(done)} من ${QuranData.arabicDigits(total)}"
                }
            )
            withContext(Dispatchers.Main) {
                busy = false
                progressText = when {
                    result == FetchResult.OK -> "اكتمل $label"
                    cancelled -> "توقّف التنزيل؛ يمكن استئنافه في أي وقت"
                    else -> fetchFailureMessage(result, MushafDownloads.lastHttpCode)
                }
                downloadedCount = MushafDownloads.downloadedCount(context)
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
                        "المُنزَّل الآن: ${QuranData.arabicDigits(downloadedCount)} من ٦٠٤ صفحات (~${QuranData.arabicDigits((downloadedCount * 186 / 1024))} م.ب). المصحف كاملًا ~١١٢ م.ب.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { startBatch("المصحف كاملًا", 1..604) },
                        enabled = !busy && downloadedCount < 604,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (downloadedCount >= 604) "المصحف كاملًا على الجهاز" else "تنزيل المصحف كاملًا") }
                    if (progressText.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(progressText, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("أو جزءًا بجزء:", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                }
                items((1..30).toList(), key = { it }) { juz ->
                    refresh.let { }
                    val range = MushafPages.juzRange(juz)
                    val done = range.count { MushafDownloads.isDownloaded(context, it) }
                    val sizeMb = range.sumOf { MushafPages.page(it).sizeBytes } / 1_000_000
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "الجزء ${QuranData.arabicDigits(juz)}",
                            modifier = Modifier.weight(1f)
                        )
                        Text("${QuranData.arabicDigits(sizeMb.toInt())} م.ب", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.width(8.dp))
                        TextButton(
                            onClick = { startBatch("الجزء ${QuranData.arabicDigits(juz)}", range) },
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
