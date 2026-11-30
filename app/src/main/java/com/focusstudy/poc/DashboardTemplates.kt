package com.focusstudy.poc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Dashboard templates — v36 Phase 3.
 *
 * The five built-in templates (يومي، دراستي، إنتاجيتي، عبادتي، Minimal)
 * apply to the active dashboard (fresh instance ids, per the engine). A
 * «user template» is a saved dashboard layout: «حفظ التخطيط الحالي كقالب»
 * stores the active layout as a new dashboard, and the list below switches
 * to any saved dashboard. Applying a template replaces the dashboard's
 * instances — undo restores them.
 */
@Composable
fun DashboardTemplatesSection(
    engine: PersonalizationEngine,
    dashboard: DashboardLayout,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    var saveDialog by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf("") }
    var savedMessage by remember { mutableStateOf<String?>(null) }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text(
            text = "قالب جاهز يرتّب لوحتك بنقرة — ثم عدّل ما شئت من «التحرير».",
            style = MaterialTheme.typography.bodySmall,
            color = FocusColors.TextSecondary
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { saveName = ""; saveDialog = true }, modifier = Modifier.fillMaxWidth()) {
            Text("حفظ التخطيط الحالي كقالب")
        }
        savedMessage?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = FocusColors.Teal)
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
            items(DashboardTemplates.all, key = { it.id }) { template ->
                Card(
                    shape = RoundedCornerShape(FocusSpacing.radiusCard),
                    colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                    border = BorderStroke(1.dp, FocusColors.Outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = template.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = FocusColors.TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    engine.applyTemplate(dashboard.id, template.id)
                                    onChanged()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
                            ) { Text("تطبيق") }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(template.description, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = template.widgets.mapNotNull { WidgetRegistry.byId(it.widgetId)?.name }.joinToString("، "),
                            style = MaterialTheme.typography.bodySmall,
                            color = FocusColors.TextMuted
                        )
                    }
                }
            }
            val others = engine.dashboards().filter { it.id != dashboard.id }
            if (others.isNotEmpty()) {
                item {
                    Text(
                        text = "قوالبي المحفوظة (لوحاتي)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = FocusColors.TextPrimary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                items(others, key = { it.id }) { other ->
                    Card(
                        shape = RoundedCornerShape(FocusSpacing.radiusCard),
                        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                        border = BorderStroke(1.dp, FocusColors.Outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(other.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary)
                                Text(
                                    text = "${other.instances.size} ويدجت",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FocusColors.TextSecondary
                                )
                            }
                            OutlinedButton(onClick = {
                                engine.switchDashboard(other.id)
                                onChanged()
                            }) { Text("فتح") }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (saveDialog) {
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("حفظ التخطيط الحالي كقالب", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text("سيُحفظ تخطيط «${dashboard.name}» الحالي كلوحة جديدة باسم تختاره، وتبقى لوحتك الحالية كما هي.", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { saveName = it },
                        label = { Text("اسم القالب") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = saveName.trim()
                        if (name.isNotEmpty()) {
                            // Copy via the exchange JSON: export → import as a new
                            // dashboard (fresh ids) → rename to the chosen name.
                            val json = engine.exportLayout(dashboard.id)
                            val imported = json?.let { engine.importLayout(it) }
                            if (imported != null) {
                                engine.renameDashboard(imported.id, name)
                                savedMessage = "حُفظ القالب «$name» — تجده في لوحاتك."
                            } else {
                                savedMessage = "تعذّر حفظ القالب — حاول مجددًا."
                            }
                            saveDialog = false
                            onChanged()
                        }
                    },
                    enabled = saveName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { saveDialog = false }) { Text("إلغاء") }
            }
        )
    }
}
