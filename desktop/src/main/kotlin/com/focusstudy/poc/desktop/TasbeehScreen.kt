package com.focusstudy.poc.desktop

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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * عدّاد التسبيح داخل التطبيق — v36 Phase 2 (مرآة TasbeehScreen في :app).
 *
 * البيانات حقيقية وتعمل الآن: الزيادة / التراجع / التصفير / الحفظ اليومي في
 * جدول `tasbeeh_counts` المحلي. واجهة الويدجت العائم الكاملة هي المرحلة 5؛
 * هذه الشاشة هي العدّاد داخل التطبيق الذي سيشارك الويدجت بياناته. العدّاد
 * محلي فقط (D-3): لا يُزامَن أبدًا، ولا يستدعي أي كود هنا طبقة المزامنة —
 * كل عملية تعيد قراءة حالتها المحلية مباشرة دون refresh() (الذي يبلّغ
 * المزامنة التلقائية عن تغيير محلي). الصورة الشخصية لا تمسّ هنا: العدّاد
 * أرقام فقط، ولا ويدجت للملف الشخصي أبدًا.
 */
@Composable
fun TasbeehScreen(state: DesktopAppState) {
    val repo = state.repo
    val today = remember { todayKey() }
    var selected by remember { mutableStateOf(TasbeehDhikrs.DEFAULT_KEY) }
    var dayState by remember { mutableStateOf(repo.tasbeehDay(today)) }

    fun refresh() {
        dayState = repo.tasbeehDay(today)
    }

    val dhikr = TasbeehDhikrs.byKey(selected) ?: TasbeehDhikrs.all.first()
    val count = dayState.countFor(dhikr.key)
    val target = dayState.targetFor(dhikr.key)
    val targets = listOf(33, 99, 100, 500)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "التسبيح",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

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
                    text = if (dayState.isComplete(dhikr.key)) "أكملت الهدف ✓" else "",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        Button(
            onClick = {
                repo.tasbeehIncrement(dhikr.key, today, target)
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
                repo.tasbeehDecrement(dhikr.key, today)
                refresh()
            }) { Text("تراجع") }
            TextButton(onClick = {
                repo.tasbeehReset(dhikr.key, today)
                refresh()
            }) { Text("تصفير") }
            TextButton(onClick = {
                repo.tasbeehResetDay(today)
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
                        repo.tasbeehSetTarget(dhikr.key, today, value)
                        refresh()
                    }) { Text(value.toString()) }
                }
            }
        }

        Text(
            text = "مجموع اليوم: ${dayState.total} تسبيحة • أُكمل ${dayState.completedCount} من ${TasbeehDhikrs.all.size} أذكار",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "العدد يُحفظ على جهازك فقط ولا يُزامَن مع أجهزة أخرى.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
