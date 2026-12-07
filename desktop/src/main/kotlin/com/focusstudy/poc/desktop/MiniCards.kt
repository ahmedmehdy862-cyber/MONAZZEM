package com.focusstudy.poc.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** Order a prayer tile cycles through on a click: none, في وقتها, متأخرة, فاتتني, none. */
internal fun nextPrayerStatus(current: PrayerStatus?): PrayerStatus? = when (current) {
    null -> PrayerStatus.ON_TIME
    PrayerStatus.ON_TIME -> PrayerStatus.LATE
    PrayerStatus.LATE -> PrayerStatus.MISSED
    PrayerStatus.MISSED -> null
}

internal fun prayerStatusMark(status: PrayerStatus?): String = when (status) {
    null -> "–"
    PrayerStatus.ON_TIME -> "✓"
    PrayerStatus.LATE -> "◐"
    PrayerStatus.MISSED -> "✗"
}

/** Cards of the always-on-top mini window (the Windows stand-in for home-screen widgets). Data stays on the device. */
@Composable
internal fun MiniPrayerLogCard(repo: DesktopRepository, day: LocalDate) {
    var version by remember { mutableStateOf(0) }
    val log = remember(version, day) { repo.prayerHistory(day, day)[day].orEmpty() }
    MiniCardTitle("سجل الصلاة: ${log.size} من 5")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PrayerSlot.entries.forEach { slot ->
            FilledTonalButton(
                onClick = {
                    val current = log[slot]
                    val next = nextPrayerStatus(current?.status)
                    if (next == null) repo.clearPrayerStatus(day, slot)
                    else repo.setPrayerStatus(day, slot, next, current?.inCongregation == true)
                    version++
                },
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(2.dp),
            ) {
                Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    Text(slot.label, fontSize = 11.sp, maxLines = 1)
                    Text(prayerStatusMark(log[slot]?.status), fontSize = 13.sp)
                }
            }
        }
    }
    Text("✓ في وقتها   ◐ متأخرة   ✗ فاتتني", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun MiniHabitsCard(repo: DesktopRepository, day: LocalDate) {
    var version by remember { mutableStateOf(0) }
    val habits = remember(version) { repo.habits() }
    val done = remember(version, day) { repo.allHabitLogs().filter { it.day == day.toString() }.map { it.habitId }.toSet() }
    MiniCardTitle(if (habits.isEmpty()) "عاداتي: أضف عادة من قسم حياتي" else "عاداتي: ${done.size} من ${habits.size}")
    habits.take(6).chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            pair.forEach { h ->
                val isDone = h.id in done
                FilledTonalButton(
                    onClick = { repo.setHabitDone(h.id, day.toString(), !isDone); version++ },
                    modifier = Modifier.weight(1f),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp),
                ) { Text((if (isDone) "✓ " else "") + h.name, fontSize = 12.sp, maxLines = 1) }
            }
            if (pair.size == 1) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
internal fun MiniTasbihCard() {
    MiniCardTitle("التسبيح اليوم: ${TasbeehDesktop.todayCount}")
    FilledTonalButton(onClick = { TasbeehDesktop.increment() }, modifier = Modifier.fillMaxWidth()) {
        Text("\u202D+١\u202C", fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MiniCardTitle(text: String) {
    HorizontalDivider(Modifier.padding(top = 4.dp))
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
}
