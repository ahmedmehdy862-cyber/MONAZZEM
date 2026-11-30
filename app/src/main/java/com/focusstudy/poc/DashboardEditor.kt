package com.focusstudy.poc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/**
 * Dashboard Editor — v36 Phase 3.
 *
 * Add/remove, reorder (long-press drag on the handle, or the up/down
 * buttons), resize (only sizes the registry allows), show/hide, per-instance
 * settings, duplicate, undo (the engine's snapshot stack, max 20) and
 * restore-default. Every mutation persists immediately through the Phase 2
 * engine + SQLite store — there is no separate «save» that can be lost.
 * Hidden instances stay stored and are shown greyed out here.
 */
@Composable
fun DashboardEditor(
    engine: PersonalizationEngine,
    dashboard: DashboardLayout,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmRestore by remember { mutableStateOf(false) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var itemHeights by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val ordered = dashboard.orderedInstances

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { if (engine.undo()) onChanged() },
                enabled = engine.canUndo(),
                modifier = Modifier.weight(1f)
            ) { Text("تراجع") }
            OutlinedButton(
                onClick = { confirmRestore = true },
                modifier = Modifier.weight(1f)
            ) { Text("استعادة الافتراضي") }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "اسحب من المقبض ⋮⋮ لإعادة الترتيب، أو استخدم الأسهم. كل تغيير يُحفظ فورًا، والتراجع يعيده.",
            style = MaterialTheme.typography.bodySmall,
            color = FocusColors.TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        if (ordered.isEmpty()) {
            Text(
                text = "اللوحة فارغة — أضف ويدجت من «المعرض».",
                style = MaterialTheme.typography.bodyMedium,
                color = FocusColors.TextMuted
            )
            return@Column
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(ordered, key = { it.id }) { instance ->
                val def = WidgetRegistry.byId(instance.widgetId)
                val isDragging = draggingId == instance.id
                Card(
                    shape = RoundedCornerShape(FocusSpacing.radiusCard),
                    colors = CardDefaults.cardColors(
                        containerColor = if (instance.visible) FocusColors.Surface else FocusColors.SurfaceHigh
                    ),
                    border = BorderStroke(1.dp, FocusColors.Outline),
                    modifier = Modifier.fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                            scaleX = if (isDragging) 1.02f else 1f
                            scaleY = if (isDragging) 1.02f else 1f
                            shadowElevation = if (isDragging) 12f else 0f
                        }
                        .onSizeChanged { size ->
                            itemHeights = itemHeights + (instance.id to size.height)
                        }
                ) {
                    if (def == null) {
                        Text(
                            text = "ويدجت غير معروف: ${instance.widgetId}",
                            modifier = Modifier.padding(12.dp),
                            color = FocusColors.Error
                        )
                        return@Card
                    }
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.DragHandle,
                                contentDescription = "اسحب لإعادة الترتيب",
                                tint = FocusColors.TextMuted,
                                modifier = Modifier.size(24.dp)
                                    .pointerInput(instance.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                draggingId = instance.id
                                                dragOffsetY = 0f
                                            },
                                            onDragEnd = {
                                                val height = (itemHeights[instance.id] ?: 1).coerceAtLeast(1)
                                                val steps = (dragOffsetY / height).roundToInt()
                                                val from = ordered.indexOfFirst { it.id == instance.id }
                                                val to = (from + steps).coerceIn(0, ordered.size - 1)
                                                if (to != from) {
                                                    engine.moveWidget(dashboard.id, instance.id, to)
                                                    onChanged()
                                                }
                                                draggingId = null
                                                dragOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                draggingId = null
                                                dragOffsetY = 0f
                                            },
                                            onDrag = { _, dragAmount ->
                                                dragOffsetY += dragAmount.y
                                            }
                                        )
                                    }
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = def.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (instance.visible) FocusColors.TextPrimary else FocusColors.TextMuted,
                                modifier = Modifier.weight(1f)
                            )
                            if (!instance.visible) {
                                Text("مخفي", style = MaterialTheme.typography.bodySmall, color = FocusColors.Amber)
                                Spacer(Modifier.width(4.dp))
                            }
                            IconButton(onClick = {
                                val from = instance.position
                                if (from > 0) {
                                    engine.moveWidget(dashboard.id, instance.id, from - 1)
                                    onChanged()
                                }
                            }) {
                                Icon(Icons.Filled.ArrowUpward, contentDescription = "تحريك لأعلى", tint = FocusColors.TextSecondary)
                            }
                            IconButton(onClick = {
                                val from = instance.position
                                if (from < ordered.size - 1) {
                                    engine.moveWidget(dashboard.id, instance.id, from + 1)
                                    onChanged()
                                }
                            }) {
                                Icon(Icons.Filled.ArrowDownward, contentDescription = "تحريك لأسفل", tint = FocusColors.TextSecondary)
                            }
                            IconButton(onClick = {
                                engine.duplicateWidget(dashboard.id, instance.id)
                                onChanged()
                            }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "تكرار", tint = FocusColors.TextSecondary)
                            }
                            IconButton(onClick = {
                                engine.removeWidget(dashboard.id, instance.id)
                                onChanged()
                            }) {
                                Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = FocusColors.Error)
                            }
                        }
                        // Size: only the sizes this widget supports.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("الحجم:", style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
                            Spacer(Modifier.width(8.dp))
                            def.sizes.forEach { size ->
                                FilterChip(
                                    selected = instance.size == size,
                                    onClick = {
                                        engine.resizeWidget(dashboard.id, instance.id, size)
                                        onChanged()
                                    },
                                    label = { Text(size.label) },
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            IconButton(onClick = {
                                engine.setWidgetVisible(dashboard.id, instance.id, !instance.visible)
                                onChanged()
                            }) {
                                Icon(
                                    imageVector = if (instance.visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = if (instance.visible) "إخفاء" else "إظهار",
                                    tint = FocusColors.TextSecondary
                                )
                            }
                        }
                        if (def.settings.isNotEmpty()) {
                            WidgetSettingsEditor(
                                def = def,
                                instance = instance,
                                onUpdate = { key, value ->
                                    engine.updateWidgetSettings(dashboard.id, instance.id, mapOf(key to value))
                                    onChanged()
                                }
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("استعادة التخطيط الافتراضي؟", fontWeight = FontWeight.Bold) },
            text = { Text("سيُستبدل تخطيط هذه اللوحة بالتخطيط الافتراضي (مهام اليوم، التسبيح، مواقيت الصلاة، العادات، الورد، بومودورو). يمكنك التراجع بعدها.") },
            confirmButton = {
                Button(
                    onClick = {
                        engine.restoreDefault(dashboard.id)
                        confirmRestore = false
                        onChanged()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
                ) { Text("استعادة") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text("إلغاء") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WidgetSettingsEditor(
    def: WidgetDefinition,
    instance: WidgetInstance,
    onUpdate: (String, String) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        def.settings.forEach { setting ->
            val current = instance.setting(setting.key) ?: setting.defaultValue
            when (setting.type) {
                SettingType.CHOICE -> {
                    Text(setting.label, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        setting.options.forEach { option ->
                            FilterChip(
                                selected = current == option.value,
                                onClick = { onUpdate(setting.key, option.value) },
                                label = { Text(option.label) }
                            )
                        }
                    }
                }
                SettingType.NUMBER -> {
                    val value = current.toIntOrNull() ?: setting.defaultValue.toIntOrNull() ?: setting.minValue
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(setting.label, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary, modifier = Modifier.weight(1f))
                        OutlinedButton(
                            onClick = { onUpdate(setting.key, (value - 1).coerceAtLeast(setting.minValue).toString()) },
                            modifier = Modifier.size(40.dp).padding(0.dp)
                        ) { Text("−") }
                        Text("$value", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp))
                        OutlinedButton(
                            onClick = { onUpdate(setting.key, (value + 1).coerceAtMost(setting.maxValue).toString()) },
                            modifier = Modifier.size(40.dp).padding(0.dp)
                        ) { Text("+") }
                    }
                }
                SettingType.BOOLEAN -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(setting.label, style = MaterialTheme.typography.bodySmall, color = FocusColors.TextSecondary, modifier = Modifier.weight(1f))
                        Switch(
                            checked = current == "true",
                            onCheckedChange = { onUpdate(setting.key, it.toString()) }
                        )
                    }
                }
            }
        }
    }
}
