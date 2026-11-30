package com.focusstudy.poc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
 * Widget Gallery — v36 Phase 3.
 *
 * Browse the 45 registry widgets by category, search by name/description,
 * preview one with REAL data before adding, and see per-platform support
 * labels (Android home-screen widget in Phase 4, Windows floating widget
 * in Phase 5, focus widgets needing Phase 5 timer persistence on Windows).
 * Filtering is the pure [galleryFilter] — unit-tested.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DashboardGallery(
    snapshot: DashboardSnapshot?,
    onAddWidget: (WidgetDefinition) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<WidgetCategory?>(null) }
    var preview by remember { mutableStateOf<WidgetDefinition?>(null) }
    val filtered = remember(query, category) { galleryFilter(WidgetRegistry.all, query, category) }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("ابحث عن ويدجت…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = category == null,
                onClick = { category = null },
                label = { Text("الكل (${WidgetRegistry.all.size})") }
            )
            WidgetCategory.entries.forEach { entry ->
                FilterChip(
                    selected = category == entry,
                    onClick = { category = entry },
                    label = { Text(entry.label) }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (filtered.isEmpty()) "لا توجد نتائج مطابقة" else "${filtered.size} ويدجت",
            style = MaterialTheme.typography.bodySmall,
            color = FocusColors.TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filtered, key = { it.id }) { def ->
                GalleryWidgetCard(
                    def = def,
                    onPreview = { preview = def },
                    onAdd = { onAddWidget(def) }
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    val previewDef = preview
    if (previewDef != null && snapshot != null) {
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(previewDef.name, fontWeight = FontWeight.Bold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(previewDef.description, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
                    Spacer(Modifier.height(12.dp))
                    // Live preview with real data, at the widget's first supported size.
                    val tempInstance = WidgetInstance(
                        id = "preview",
                        widgetId = previewDef.id,
                        position = 0,
                        size = previewDef.sizes.first(),
                        visible = true
                    )
                    DashboardWidgetContent(
                        instance = tempInstance,
                        snapshot = snapshot,
                        actions = DashboardWidgetActions(),
                        modifier = Modifier.fillMaxWidth().height(widgetCardHeightDp(previewDef.sizes.first()).dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    platformSupportLabels(previewDef).forEach { label ->
                        Text("• $label", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
                    }
                    Text(
                        text = "هذه المعاينة داخل التطبيق. الويدجت الحقيقي يظهر على الشاشة الرئيسية (أندرويد، المرحلة 4) أو كويدجت عائم على سطح المكتب (ويندوز، المرحلة 5).",
                        style = MaterialTheme.typography.bodySmall,
                        color = FocusColors.TextMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onAddWidget(previewDef); preview = null },
                    colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
                ) { Text("إضافة إلى لوحتي") }
            },
            dismissButton = {
                TextButton(onClick = { preview = null }) { Text("إغلاق") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GalleryWidgetCard(
    def: WidgetDefinition,
    onPreview: () -> Unit,
    onAdd: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(FocusSpacing.radiusCard),
        colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, FocusColors.Outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = def.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = FocusColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = def.category.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.Teal
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(def.description, style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                def.sizes.forEach { size ->
                    Text(
                        text = size.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = FocusColors.TextSecondary,
                        modifier = Modifier
                            .padding(0.dp)
                    )
                }
                if (def.windowsReadiness == WidgetReadiness.NEEDS_PHASE_5) {
                    Text(
                        text = "ويندوز: يحتاج المرحلة 5",
                        style = MaterialTheme.typography.bodySmall,
                        color = FocusColors.Amber
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row {
                OutlinedButton(onClick = onPreview) { Text("معاينة") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onAdd,
                    colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
                ) { Text("إضافة") }
            }
        }
    }
}
