package com.focusstudy.poc.desktop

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth

private val GREEN = Color(0xFF22C55E)
private val AMBER = Color(0xFFF59E0B)
private val RED = Color(0xFFE5484D)

private val MONTH_NAMES = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)
private val WEEK_HEADERS = listOf("س", "ح", "ن", "ث", "ر", "خ", "ج")
private fun saturdayIndex(date: LocalDate): Int = (date.dayOfWeek.value + 1) % 7

@Composable
private fun statusColor(status: PrayerStatus?): Color = when (status) {
    PrayerStatus.ON_TIME -> GREEN
    PrayerStatus.LATE -> AMBER
    PrayerStatus.MISSED -> RED
    null -> MaterialTheme.colorScheme.outline
}

/** سجل الصلاة على ويندوز: نفس منطق أندرويد (PrayerLog.kt) ونفس الأوسمة، والبيانات على هذا الجهاز فقط. */
@Composable
fun PrayerLogSection(state: DesktopAppState) {
    val repo = state.repo
    val today = remember { LocalDate.now() }
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var version by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf(today) }
    val history = remember(version) { repo.prayerHistory(today.minusDays(400), today.plusDays(1)) }
    val badges = remember(history) { PrayerBadges.compute(today, history) }
    val streak = PrayerLogMath.fullDayStreak(today, history)

    Column(
        Modifier.verticalScroll(rememberScrollState()).widthIn(max = 760.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("سجل الصلاة", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (!PrayerLogSyncDesktop.isEnabled(repo)) {
            Text(
                PrayerLogSyncDesktop.SCREEN_NOTE_OFF,
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (selected == today) "صلوات اليوم" else "صلوات يوم ${selected.dayOfMonth} ${MONTH_NAMES[selected.monthValue - 1]}",
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (streak == 0) "سجّل صلواتك لتبدأ سلسلة الأيام الكاملة." else "سلسلة الأيام الكاملة: ${dayCount(streak)}.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PrayerSlot.entries.forEach { slot ->
                    val entry = history[selected]?.get(slot)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(slot.label, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            PrayerStatus.entries.forEach { status ->
                                val on = entry?.status == status
                                Box(
                                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                                        .background(if (on) statusColor(status) else MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable {
                                            if (on) repo.clearPrayerStatus(selected, slot)
                                            else repo.setPrayerStatus(selected, slot, status, entry?.inCongregation == true)
                                            version++
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        status.label, fontSize = 13.sp,
                                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                        color = if (on) Color(0xFF08131F) else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        if (entry != null && entry.status != PrayerStatus.MISSED) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = entry.inCongregation, onCheckedChange = {
                                    repo.setPrayerStatus(selected, slot, entry.status, it)
                                    version++
                                })
                                Text("مع الجماعة", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (selected != today) {
                    TextButton(onClick = { selected = today; month = YearMonth.from(today) }) { Text("العودة إلى اليوم") }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { month = month.minusMonths(1) }) { Text("السابق") }
                    Text(
                        "${MONTH_NAMES[month.monthValue - 1]} ${month.year}", fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { month = month.plusMonths(1) }, enabled = month < YearMonth.from(today)) { Text("التالي") }
                }
                val percent = PrayerLogMath.monthOnTimePercent(month.year, month.monthValue, history)
                Text(
                    if (percent == null) "لا صلوات مسجلة في هذا الشهر." else "في وقتها: $percent٪ من المسجَّل",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(Modifier.fillMaxWidth()) {
                    WEEK_HEADERS.forEach {
                        Text(it, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val rings = PrayerLogMath.monthRings(month.year, month.monthValue, history)
                val cells: List<DayRing?> = List(saturdayIndex(rings.first().date)) { null } + rings
                cells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { ring ->
                            Box(Modifier.weight(1f).aspectRatio(1f).widthIn(max = 72.dp), contentAlignment = Alignment.Center) {
                                if (ring != null) RingCell(ring, ring.date == selected, ring.date.isAfter(today)) { selected = ring.date }
                            }
                        }
                        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    PrayerStatus.entries.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(statusColor(s)))
                            Text(s.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("أوسمتي", fontWeight = FontWeight.Bold)
                badges.forEach { b ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text((if (b.earned) "✓ " else "") + b.title, fontWeight = FontWeight.Medium,
                                color = if (b.earned) GREEN else MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                            Text("${b.progress} من ${b.target}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(b.hint, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                            Box(Modifier.fillMaxWidth(b.progress.toFloat() / b.target).height(6.dp).background(if (b.earned) GREEN else Color(0xFF16B8A6)))
                        }
                    }
                }
            }
        }
        Text("السجل محفوظ على هذا الجهاز فقط ولا يُرسل إلى أي جهة.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RingCell(ring: DayRing, isSelected: Boolean, isFuture: Boolean, onClick: () -> Unit) {
    val track = MaterialTheme.colorScheme.outline
    val selectedColor = MaterialTheme.colorScheme.onSurface
    val colors = ring.segments.map { statusColor(it) }
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(50)).clickable(enabled = !isFuture, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).padding(3.dp)) {
            val stroke = 4.dp.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val gap = 14f
            colors.forEachIndexed { i, c ->
                drawArc(
                    color = if (isFuture) track.copy(alpha = 0.3f) else c,
                    startAngle = -90f + i * 72f + gap / 2, sweepAngle = 72f - gap, useCenter = false,
                    topLeft = Offset(inset, inset), size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
            if (isSelected) drawCircle(selectedColor, radius = size.minDimension / 2 - 0.5f, style = Stroke(width = 1.5.dp.toPx()))
        }
        Text(
            ring.date.dayOfMonth.toString(), fontSize = 12.sp,
            color = if (isFuture) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
        )
    }
}
