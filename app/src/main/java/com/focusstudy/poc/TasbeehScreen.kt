package com.focusstudy.poc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/**
 * Minimal in-app Tasbeeh counter — v36 Phase 2.
 *
 * The counter data lives in `tasbeeh_counts` (DB v19) and is real and
 * working now: increment / decrement / reset / per-day persistence. The
 * full widget UI (Glance home-screen widget) is Phase 4; this screen is the
 * in-app counter the widget will share its data with. Counts are LOCAL-ONLY
 * (D-3): they are never synced, and the screen says so.
 *
 * Photo/avatar code is untouched here: the counter stores numbers only.
 */
@Composable
internal fun TasbeehScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { StudyDb.get(context) }
    val today = remember { LocalDate.now(AppTimeZone.zone(context)).toString() }
    var selected by rememberSaveable { mutableStateOf(TasbeehDhikrs.DEFAULT_KEY) }
    var state by remember { mutableStateOf(db.tasbeehDay(today)) }

    fun refresh() {
        state = db.tasbeehDay(today)
    }

    val dhikr = TasbeehDhikrs.byKey(selected) ?: TasbeehDhikrs.all.first()
    val count = state.countFor(dhikr.key)
    val target = state.targetFor(dhikr.key)
    val targets = listOf(33, 99, 100, 500)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ رجوع") }
            Text(
                text = "التسبيح",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        TasbeehDhikrs.all.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { item ->
                    val isSelected = item.key == selected
                    if (isSelected) {
                        Button(
                            onClick = { selected = item.key },
                            modifier = Modifier.weight(1f)
                        ) { Text(item.text) }
                    } else {
                        OutlinedButton(
                            onClick = { selected = item.key },
                            modifier = Modifier.weight(1f)
                        ) { Text(item.text) }
                    }
                }
                if (row.size == 1) {
                    Row(modifier = Modifier.weight(1f)) { }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text = dhikr.text, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = count.toString(),
                    fontSize = 64.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(text = "من $target", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (state.isComplete(dhikr.key)) "أكملت الهدف ✓" else "",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Button(
            onClick = {
                db.tasbeehIncrement(dhikr.key, today, target)
                refresh()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
        ) { Text(text = "سبِّح", fontSize = 22.sp) }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TextButton(onClick = {
                db.tasbeehDecrement(dhikr.key, today)
                refresh()
            }) { Text("تراجع") }
            TextButton(onClick = {
                db.tasbeehReset(dhikr.key, today)
                refresh()
            }) { Text("تصفير") }
            TextButton(onClick = {
                db.tasbeehResetDay(today)
                refresh()
            }) { Text("تصفير اليوم") }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "الهدف:")
            targets.forEach { value ->
                if (value == target) {
                    Button(onClick = { }, enabled = false) { Text(value.toString()) }
                } else {
                    OutlinedButton(onClick = {
                        db.tasbeehSetTarget(dhikr.key, today, value)
                        refresh()
                    }) { Text(value.toString()) }
                }
            }
        }

        Text(
            text = "مجموع اليوم: ${state.total} تسبيحة • أُكمل ${state.completedCount} من ${TasbeehDhikrs.all.size} أذكار",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "العدد يُحفظ على جهازك فقط ولا يُزامَن مع أجهزة أخرى.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
