package com.focusstudy.poc

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private fun statusColor(status: PrayerStatus?): Color = when (status) {
    PrayerStatus.ON_TIME -> FocusColors.Green
    PrayerStatus.LATE -> FocusColors.Amber
    PrayerStatus.MISSED -> FocusColors.Error
    null -> FocusColors.Outline
}

/** Arabic month names, so the title never depends on the device locale. */
private val MONTH_NAMES = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)

/** Saturday-first week, as in Egypt. Index 0 is Saturday. */
private val WEEK_HEADERS = listOf("س", "ح", "ن", "ث", "ر", "خ", "ج")

private fun saturdayIndex(date: LocalDate): Int = (date.dayOfWeek.value + 1) % 7

/**
 * سجل الصلاة: تسجّل كل صلاة بحالتها (في وقتها، متأخرة، فاتتني) وعلامة الجماعة، وترى الشهر
 * حلقات ملونة، وأوسمة تتقدم مع انتظامك. كل شيء على الجهاز فقط ولا يدخل في المزامنة.
 */
@Composable
internal fun PrayerLogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { StudyDb.get(context) }
    val zone = remember { AppTimeZone.zone(context) }
    val today = remember { LocalDate.now(zone) }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var version by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf(today) }

    val history = remember(version) {
        runCatching { db.prayerHistory(today.minusDays(400), today.plusDays(1)) }.getOrDefault(emptyMap())
    }
    val badges = remember(history) { PrayerBadges.compute(today, history) }
    val prayerTimes = remember(selected) {
        if (selected == today) {
            runCatching { PrayerCalculator.today(context) }.getOrDefault(emptyList())
                .associate { it.name to PrayerCalculator.format(context, it.atMillis) }
        } else emptyMap()
    }

    LazyColumn(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("سجل الصلاة", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    color = FocusColors.TextPrimary, modifier = Modifier.weight(1f))
                TextButton(onClick = onBack) { Text("رجوع") }
            }
            if (!PrayerLogSync.isEnabled(context)) {
                Text(
                    PrayerLogSyncText.SCREEN_NOTE_OFF,
                    color = FocusColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item {
            val streak = PrayerLogMath.fullDayStreak(today, history)
            Card(colors = CardDefaults.cardColors(containerColor = FocusColors.Surface), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val title = if (selected == today) "صلوات اليوم" else "صلوات يوم ${selected.dayOfMonth} ${MONTH_NAMES[selected.monthValue - 1]}"
                    Text(title, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary)
                    Text(
                        if (streak == 0) "سجّل صلواتك لتبدأ سلسلة الأيام الكاملة."
                        else "سلسلة الأيام الكاملة: ${dayCount(streak)}.",
                        color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall
                    )
                    PrayerSlot.entries.forEach { slot ->
                        val entry = history[selected]?.get(slot)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(slot.label, fontWeight = FontWeight.Medium, color = FocusColors.TextPrimary, modifier = Modifier.weight(1f))
                                prayerTimes[slot.label]?.let { Text(it, color = FocusColors.TextMuted, style = MaterialTheme.typography.bodySmall) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                PrayerStatus.entries.forEach { status ->
                                    val on = entry?.status == status
                                    Box(
                                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                                            .background(if (on) statusColor(status) else FocusColors.SurfaceHigh)
                                            .clickable {
                                                if (on) db.clearPrayerStatus(selected, slot)
                                                else db.setPrayerStatus(selected, slot, status, entry?.inCongregation == true)
                                                version++
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(status.label, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                            color = if (on) Color(0xFF08131F) else FocusColors.TextPrimary, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                            if (entry != null && entry.status != PrayerStatus.MISSED) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                                    db.setPrayerStatus(selected, slot, entry.status, !entry.inCongregation)
                                    version++
                                }) {
                                    Checkbox(checked = entry.inCongregation, onCheckedChange = {
                                        db.setPrayerStatus(selected, slot, entry.status, it)
                                        version++
                                    })
                                    Text("مع الجماعة", color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (selected != today) {
                        TextButton(onClick = { selected = today; month = YearMonth.from(today) }) { Text("العودة إلى اليوم") }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = FocusColors.Surface), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { month = month.minusMonths(1) }) { Text("السابق") }
                        Text(
                            "${MONTH_NAMES[month.monthValue - 1]} ${month.year}",
                            fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary,
                            textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.from(today)) { Text("التالي") }
                    }
                    val percent = PrayerLogMath.monthOnTimePercent(month.year, month.monthValue, history)
                    Text(
                        if (percent == null) "لا صلوات مسجلة في هذا الشهر." else "في وقتها: $percent٪ من المسجَّل",
                        color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall
                    )
                    Row(Modifier.fillMaxWidth()) {
                        WEEK_HEADERS.forEach {
                            Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                                color = FocusColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    val rings = PrayerLogMath.monthRings(month.year, month.monthValue, history)
                    val lead = saturdayIndex(rings.first().date)
                    val cells: List<DayRing?> = List(lead) { null } + rings
                    cells.chunked(7).forEach { week ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            week.forEach { ring ->
                                Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                                    if (ring != null) MonthRingCell(ring, isSelected = ring.date == selected, isFuture = ring.date.isAfter(today)) {
                                        selected = ring.date
                                    }
                                }
                            }
                            repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        PrayerStatus.entries.forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(statusColor(s)))
                                Text(s.label, color = FocusColors.TextSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = FocusColors.Surface), shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("أوسمتي", fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary)
                    badges.forEach { b ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text((if (b.earned) "✓ " else "") + b.title, fontWeight = FontWeight.Medium,
                                    color = if (b.earned) FocusColors.Green else FocusColors.TextPrimary, modifier = Modifier.weight(1f))
                                Text("${b.progress} من ${b.target}", color = FocusColors.TextMuted, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(b.hint, color = FocusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(FocusColors.SurfaceHigh)) {
                                Box(Modifier.fillMaxWidth(b.progress.toFloat() / b.target).height(6.dp).background(if (b.earned) FocusColors.Green else FocusColors.Teal))
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** One day: five arcs around a circle, one per prayer, with the day number inside. */
@Composable
private fun MonthRingCell(ring: DayRing, isSelected: Boolean, isFuture: Boolean, onClick: () -> Unit) {
    val textColor = if (isFuture) FocusColors.TextMuted else FocusColors.TextPrimary
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(50)).clickable(enabled = !isFuture, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val track = FocusColors.Outline
        val selectedColor = FocusColors.TextPrimary
        val colors = ring.segments.map { statusColor(it) }
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).padding(3.dp)) {
            val stroke = 4.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val gap = 14f
            val sweep = 360f / 5 - gap
            colors.forEachIndexed { i, c ->
                drawArc(
                    color = if (isFuture) track.copy(alpha = 0.3f) else c,
                    startAngle = -90f + i * 72f + gap / 2,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            if (isSelected) {
                drawCircle(selectedColor, radius = size.minDimension / 2 - 0.5f, style = Stroke(width = 1.5.dp.toPx()))
            }
        }
        Text(ring.date.dayOfMonth.toString(), fontSize = 12.sp, color = textColor, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
    }
}
