package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DASHBOARD_PRAYERS = listOf("الفجر", "الظهر", "العصر", "المغرب", "العشاء")

/** Pure rule shared with tests: which prayer is next and how many seconds remain. */
internal data class NextPrayerInfo(val name: String, val atMillis: Long, val remainingSeconds: Long)

internal fun nextPrayerInfo(today: List<Long>, tomorrowFajr: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): NextPrayerInfo {
    val idx = today.indexOfFirst { it > now }
    val name = if (idx >= 0) (if (idx == 1 && java.time.Instant.ofEpochMilli(today[idx]).atZone(zone).dayOfWeek == java.time.DayOfWeek.FRIDAY) "الجمعة" else DASHBOARD_PRAYERS[idx]) else DASHBOARD_PRAYERS[0]
    val at = if (idx >= 0) today[idx] else tomorrowFajr
    return NextPrayerInfo(name, at, ((at - now) / 1000).coerceAtLeast(0))
}

/**
 * Small always-on-top window with the next prayer and today's due tasks. It is the Windows
 * counterpart of the Android home-screen widget and follows the same theme pack. It only reads
 * data and ticks once a second while it is open.
 */
@Composable
fun DashboardContent(repo: DesktopRepository) {
    val zone = remember { ZoneId.systemDefault() }
    val lat = repo.syncMeta("pref_prayer_lat")?.toDoubleOrNull() ?: 30.0444
    val lon = repo.syncMeta("pref_prayer_lon")?.toDoubleOrNull() ?: 31.2357
    val method = repo.syncMeta("pref_prayer_method") ?: "EGYPTIAN"
    val hanafi = repo.syncMeta("pref_prayer_hanafi") == "1"
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val next = nextPrayerInfo(
        desktopPrayerTimes(lat, lon, date, method, hanafi),
        desktopPrayerTimes(lat, lon, date.plusDays(1), method, hanafi)[0],
        now
    )
    val due = remember(now / 60_000) {
        repo.tasks().filter { t ->
            val d = t.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            d != null && !d.isAfter(date) && !t.isDone
        }
    }
    val signals = remember(now / 60_000) { SmartMessages.signalsFromTasks(repo.tasks(), date, zone) }
    val fmt = DateTimeFormatter.ofPattern("h:mm a", Locale("ar"))
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("الصلاة القادمة", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(next.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(Instant.ofEpochMilli(next.atMillis).atZone(zone).format(fmt), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val r = next.remainingSeconds
            Text("بعد %02d:%02d:%02d".format(r / 3600, (r / 60) % 60, r % 60), fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
            Text("مهام اليوم والمتأخرة: ${due.size}", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            due.take(3).forEach { Text("• ${it.title}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            Text("أنجزت اليوم: ${signals.doneToday} · سلسلتك: ${dayCount(signals.streak)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                SmartDay.body(morning = Instant.ofEpochMilli(now).atZone(zone).hour < 17, s = signals, name = "", dayOfYear = date.dayOfYear),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, maxLines = 2
            )
            MiniPrayerLogCard(repo, date)
            MiniHabitsCard(repo, date)
            MiniTasbihCard()
        }
    }
}
