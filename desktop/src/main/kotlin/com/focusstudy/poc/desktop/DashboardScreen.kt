package com.focusstudy.poc.desktop

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * «تخصيص واجهتي / My Dashboard» — v36 Phase 3 (Desktop).
 *
 * لوحة تحكم *داخل* نافذة التطبيق: معرض ويدجت، محرر (إضافة/حذف/
 * سحب لإعادة الترتيب/تغيير حجم/إظهار/إخفاء/إعدادات/تراجع/حفظ/
 * استعادة الافتراضي)، قوالب (يومي/دراستي/إنتاجيتي/عبادتي/Minimal +
 * قوالب شخصية)، ولوحات متعددة مع التبديل بينها. كل التخطيطات
 * محفوظة محليًا عبر طبقة Phase 2 (SQLDelight v19) وتُستعاد عند الفتح.
 *
 * هذه ليست ويدجت سطح المكتب العائمة (المرحلة 5) ولا بديل عنها:
 * الويدجت الخارجية تعيش خارج نافذة التطبيق، أما هنا فيُعرض محتوى
 * الويدجت نفسه داخل التطبيق من البيانات الحقيقية. كل تغيير هنا
 * محلي فقط (D-3) ولا يبلّغ المزامنة التلقائية إطلاقًا — لذلك لا
 * يُستدعى `state.refresh()` من هذه الشاشة أبدًا.
 *
 * فأرة/لوحة مفاتيح أولًا (أزرار ↑ ↓ أيضًا)، ولمس حيث يدعمه النظام؛
 * الشبكة 4 أعمدة حسب العقد، والأحجام من السجل فقط.
 */
private enum class DashboardTab(val label: String) {
    View("لوحتي"),
    Gallery("المعرض"),
    Templates("القوالب")
}

@Composable
fun DashboardScreen(state: DesktopAppState) {
    val repo = state.repo
    val engine = remember { PersonalizationEngine(SqlitePersonalizationStore(repo)) }
    val provider = remember { DesktopWidgetContentProvider(repo) }
    var version by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(DashboardTab.View) }
    var editMode by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var galleryQuery by remember { mutableStateOf("") }
    var galleryCategory by remember { mutableStateOf<WidgetCategory?>(null) }
    var previewDef by remember { mutableStateOf<WidgetDefinition?>(null) }
    var settingsInstance by remember { mutableStateOf<WidgetInstance?>(null) }
    var newDashboardName by remember { mutableStateOf("") }
    var templateName by remember { mutableStateOf("") }
    var renameName by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }
    var confirmDeleteDashboard by remember { mutableStateOf(false) }

    fun bump() {
        version++
    }

    val active = remember(version) { engine.activeDashboard() }
    val today = remember { todayKey() }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("تخصيص واجهتي", fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(
            "لوحة تحكم داخل التطبيق تعرض محتوى الويدجت من بياناتك الحقيقية. " +
                "الويدجت الخارجية (العائمة على سطح المكتب) تأتي في المرحلة 5 — هذه اللوحة ليست بديلًا عنها.",
            fontSize = 13.sp
        )

        // ---- لوحات متعددة: تبديل + إنشاء + إعادة تسمية + حذف ----
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            for (dashboard in engine.dashboards()) {
                if (dashboard.id == active.id) {
                    Button(onClick = {}) { Text(dashboard.name) }
                } else {
                    OutlinedButton(onClick = {
                        engine.switchDashboard(dashboard.id)
                        confirmDeleteDashboard = false
                        bump()
                    }) { Text(dashboard.name) }
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            OutlinedTextField(
                value = newDashboardName,
                onValueChange = { newDashboardName = it },
                label = { Text("اسم لوحة جديدة") },
                singleLine = true,
                modifier = Modifier.width(200.dp)
            )
            Button(onClick = {
                if (newDashboardName.isBlank()) {
                    message = "اكتب اسم اللوحة أولًا."
                } else {
                    runCatching {
                        val created = engine.createDashboard(newDashboardName.trim())
                        engine.switchDashboard(created.id)
                        newDashboardName = ""
                        message = "أُنشئت لوحة «${created.name}» وبدّلنا إليها."
                        bump()
                    }.onFailure { message = it.message }
                }
            }) { Text("لوحة جديدة") }
            if (renaming) {
                OutlinedTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    label = { Text("الاسم الجديد") },
                    singleLine = true,
                    modifier = Modifier.width(180.dp)
                )
                Button(onClick = {
                    if (renameName.isNotBlank() && engine.renameDashboard(active.id, renameName.trim())) {
                        message = "أُعيدت تسمية اللوحة."
                        renaming = false
                        bump()
                    }
                }) { Text("حفظ الاسم") }
                TextButton(onClick = { renaming = false }) { Text("إلغاء") }
            } else {
                OutlinedButton(onClick = {
                    renameName = active.name
                    renaming = true
                }) { Text("إعادة تسمية") }
            }
            OutlinedButton(
                onClick = {
                    if (!confirmDeleteDashboard) {
                        confirmDeleteDashboard = true
                        message = "حذف اللوحة نهائي — اضغط مجددًا للتأكيد."
                    } else if (engine.deleteDashboard(active.id)) {
                        confirmDeleteDashboard = false
                        message = "حُذفت اللوحة وبدّلنا إلى لوحة أخرى."
                        bump()
                    } else {
                        confirmDeleteDashboard = false
                        message = "لا يمكن حذف اللوحة الأخيرة — يجب أن تبقى لوحة واحدة على الأقل."
                    }
                },
                enabled = engine.dashboards().size > 1
            ) { Text(if (confirmDeleteDashboard) "تأكيد حذف اللوحة" else "حذف اللوحة") }
        }

        // ---- شريط أدوات المحرر ----
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(onClick = { editMode = !editMode }) {
                Text(if (editMode) "إنهاء التحرير" else "تحرير اللوحة")
            }
            OutlinedButton(
                onClick = {
                    if (engine.undo()) {
                        message = "تم التراجع عن آخر تغيير."
                        bump()
                    }
                },
                enabled = engine.canUndo()
            ) { Text("تراجع") }
            OutlinedButton(onClick = {
                engine.restoreDefault(active.id)
                message = "أُعيد التخطيط الافتراضي للوحة «${active.name}»."
                bump()
            }) { Text("استعادة الافتراضي") }
            OutlinedButton(onClick = {
                message = "تم الحفظ على هذا الجهاز ✓ (يُحفظ كل تغيير تلقائيًا ومحليًا فقط)."
            }) { Text("حفظ") }
            message?.let { Text(it, fontSize = 13.sp, modifier = Modifier.weight(1f)) }
        }

        // ---- التبويبات ----
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (item in DashboardTab.entries) {
                if (tab == item) {
                    Button(onClick = { tab = item }) { Text(item.label) }
                } else {
                    OutlinedButton(onClick = { tab = item }) { Text(item.label) }
                }
            }
        }

        when (tab) {
            DashboardTab.View -> DashboardGrid(
                engine = engine,
                provider = provider,
                active = active,
                today = today,
                editMode = editMode,
                onChanged = { bump() },
                onSettings = { settingsInstance = it },
                onMessage = { message = it }
            )
            DashboardTab.Gallery -> WidgetGalleryTab(
                engine = engine,
                provider = provider,
                activeId = active.id,
                query = galleryQuery,
                onQueryChange = { galleryQuery = it },
                category = galleryCategory,
                onCategoryChange = { galleryCategory = it },
                onPreview = { previewDef = it },
                onChanged = { bump() },
                onMessage = { message = it }
            )
            DashboardTab.Templates -> TemplatesTab(
                engine = engine,
                templateName = templateName,
                onTemplateNameChange = { templateName = it },
                onChanged = { bump() },
                onMessage = { message = it }
            )
        }
    }

    previewDef?.let { def ->
        val previewInstance = WidgetInstance("preview", def.id, 0, def.sizes.first())
        val snapshot = provider.snapshot(previewInstance, today)
        val support = platformSupport(def)
        AlertDialog(
            onDismissRequest = { previewDef = null },
            title = { Text("معاينة: ${def.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(def.description, fontSize = 14.sp)
                    Text("الفئة: ${def.category.label} • الأحجام: ${def.sizes.joinToString("، ") { it.label }}", fontSize = 13.sp)
                    Text(support.androidLabel, fontSize = 13.sp)
                    Text(support.windowsLabel, fontSize = 13.sp)
                    snapshot.headline?.let { Text(it, fontWeight = FontWeight.Bold) }
                    snapshot.items.forEach { Text("• ${it.text}", fontSize = 13.sp) }
                    if (snapshot.empty) Text(snapshot.emptyMessage ?: "لا توجد بيانات بعد", fontSize = 13.sp)
                    snapshot.unavailableReason?.let { Text(it, fontSize = 13.sp) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    runCatching {
                        engine.addWidget(engine.activeDashboard().id, def.id)
                        message = "أُضيف «${def.name}» إلى لوحتك."
                        bump()
                    }.onFailure { message = it.message }
                    previewDef = null
                }) { Text("إضافة إلى اللوحة") }
            },
            dismissButton = {
                TextButton(onClick = { previewDef = null }) { Text("إغلاق") }
            }
        )
    }

    settingsInstance?.let { instance ->
        WidgetSettingsDialog(
            instance = instance,
            onDismiss = { settingsInstance = null },
            onSave = { size, visible, settings ->
                if (size != null) engine.resizeWidget(active.id, instance.id, size)
                engine.setWidgetVisible(active.id, instance.id, visible)
                engine.updateWidgetSettings(active.id, instance.id, settings)
                message = "حُفظت إعدادات الويدجت."
                settingsInstance = null
                bump()
            },
            onRemove = {
                engine.removeWidget(active.id, instance.id)
                message = "حُذف الويدجت من اللوحة."
                settingsInstance = null
                bump()
            }
        )
    }
}

@Composable
private fun DashboardGrid(
    engine: PersonalizationEngine,
    provider: WidgetContentProvider,
    active: DashboardLayout,
    today: String,
    editMode: Boolean,
    onChanged: () -> Unit,
    onSettings: (WidgetInstance) -> Unit,
    onMessage: (String) -> Unit
) {
    val repo = (provider as? DesktopWidgetContentProvider)
    val shown = if (editMode) active.orderedInstances else active.visibleInstances
    if (shown.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("اللوحة فارغة — أضف ويدجت من تبويب «المعرض» أو طبّق قالبًا من تبويب «القوالب».", fontSize = 14.sp)
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            shown,
            key = { it.id },
            span = { GridItemSpan(it.size.columns.coerceIn(1, 4)) }
        ) { instance ->
            val def = WidgetRegistry.byId(instance.widgetId) ?: return@items
            val snapshot = provider.snapshot(instance, today)
            WidgetCard(
                instance = instance,
                definition = def,
                snapshot = snapshot,
                editMode = editMode,
                onMove = { steps ->
                    val ordered = engine.activeDashboard().orderedInstances
                    val target = draggedPosition(ordered, instance.id, steps)
                    if (target != null && engine.moveWidget(active.id, instance.id, target)) {
                        onChanged()
                    }
                },
                onDragSteps = { steps ->
                    val ordered = engine.activeDashboard().orderedInstances
                    val target = draggedPosition(ordered, instance.id, steps)
                    if (target != null && engine.moveWidget(active.id, instance.id, target)) {
                        onChanged()
                    }
                },
                onSettings = { onSettings(instance) },
                onToggleVisible = {
                    engine.setWidgetVisible(active.id, instance.id, !instance.visible)
                    onChanged()
                },
                onDuplicate = {
                    engine.duplicateWidget(active.id, instance.id)
                    onMessage("نُسخ الويدجت بإعدادات مستقلة.")
                    onChanged()
                },
                onRemove = {
                    engine.removeWidget(active.id, instance.id)
                    onMessage("حُذف الويدجت من اللوحة.")
                    onChanged()
                },
                onTaskAction = { item ->
                    val r = repo ?: return@WidgetCard
                    when (item.actionKind) {
                        SnapshotActionKind.COMPLETE_TASK -> {
                            val id = item.actionId ?: return@WidgetCard
                            // الوصول للمستودع عبر المزوّد: إكمال/تراجع عن المهمة.
                            r.setTaskDone(id, !item.done)
                            onChanged()
                        }
                        SnapshotActionKind.TOGGLE_HABIT -> {
                            val id = item.actionId ?: return@WidgetCard
                            r.setHabitDone(id, today, !item.done)
                            onChanged()
                        }
                        SnapshotActionKind.NONE -> Unit
                    }
                },
                onTasbeehTap = {
                    val r = repo ?: return@WidgetCard
                    val dhikrKey = instance.setting("dhikr") ?: TasbeehDhikrs.DEFAULT_KEY
                    val target = instance.setting("target")?.toIntOrNull()
                        ?: r.tasbeehDayData(today).targetFor(dhikrKey)
                    r.tasbeehTap(dhikrKey, today, target)
                    onChanged()
                }
            )
        }
    }
}

/** وصول المزوّد إلى المستودع لإجراءات الويدجت — دوال عامة في المزوّد نفسه. */
@Composable
private fun WidgetCard(
    instance: WidgetInstance,
    definition: WidgetDefinition,
    snapshot: WidgetSnapshot,
    editMode: Boolean,
    onMove: (Int) -> Unit,
    onDragSteps: (Int) -> Unit,
    onSettings: () -> Unit,
    onToggleVisible: () -> Unit,
    onDuplicate: () -> Unit,
    onRemove: () -> Unit,
    onTaskAction: (SnapshotItem) -> Unit,
    onTasbeehTap: () -> Unit
) {
    val heightDp = (instance.size.rows * 120).dp
    var dragTotal by remember { mutableStateOf(0f) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = heightDp)
            .then(
                if (editMode) {
                    Modifier.pointerInput(instance.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { dragTotal = 0f },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragTotal += dragAmount.y
                            },
                            onDragEnd = {
                                val steps = dragSteps(dragTotal)
                                if (steps != 0) onDragSteps(steps)
                                dragTotal = 0f
                            },
                            onDragCancel = { dragTotal = 0f }
                        )
                    }
                } else Modifier
            )
    ) {
        Column(
            Modifier
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    definition.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                Text(definition.sizes.firstOrNull { it == instance.size }?.label ?: instance.size.label, fontSize = 12.sp)
                if (editMode && !instance.visible) {
                    Text(" • مخفي", fontSize = 12.sp)
                }
            }
            if (editMode) {
                Text("اسحب مطولًا لنقل الويدجت، أو استخدم الأسهم.", fontSize = 11.sp)
            }
            snapshot.headline?.let { Text(it, fontSize = 18.sp, fontWeight = FontWeight.Medium) }
            snapshot.progress?.let {
                LinearProgressIndicator(progress = it.coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth())
            }
            if (snapshot.unavailableReason != null) {
                Text(snapshot.unavailableReason, fontSize = 13.sp)
            } else if (snapshot.empty) {
                Text(snapshot.emptyMessage ?: "لا توجد بيانات بعد", fontSize = 13.sp)
            } else {
                for (item in snapshot.items) {
                    if (item.actionKind == SnapshotActionKind.NONE) {
                        Text("• ${item.text}", fontSize = 13.sp)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = item.done,
                                onCheckedChange = { onTaskAction(item) }
                            )
                            Text(item.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            snapshot.note?.let { Text(it, fontSize = 12.sp) }
            if (instance.widgetId == "tasbeeh") {
                Button(onClick = onTasbeehTap, modifier = Modifier.fillMaxWidth()) { Text("سبِّح") }
            }
            if (editMode) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { onMove(-1) }) { Text("↑") }
                    OutlinedButton(onClick = { onMove(1) }) { Text("↓") }
                    OutlinedButton(onClick = onSettings) { Text("إعدادات") }
                    OutlinedButton(onClick = onToggleVisible) {
                        Text(if (instance.visible) "إخفاء" else "إظهار")
                    }
                    OutlinedButton(onClick = onDuplicate) { Text("نسخ") }
                    TextButton(onClick = onRemove) { Text("حذف") }
                }
            }
        }
    }
}

@Composable
private fun WidgetGalleryTab(
    engine: PersonalizationEngine,
    provider: WidgetContentProvider,
    activeId: String,
    query: String,
    onQueryChange: (String) -> Unit,
    category: WidgetCategory?,
    onCategoryChange: (WidgetCategory?) -> Unit,
    onPreview: (WidgetDefinition) -> Unit,
    onChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            label = { Text("ابحث عن ويدجت…") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (category == null) {
                Button(onClick = { onCategoryChange(null) }) { Text("الكل (${WidgetRegistry.all.size})") }
            } else {
                OutlinedButton(onClick = { onCategoryChange(null) }) { Text("الكل") }
            }
            for (cat in WidgetCategory.entries) {
                val count = WidgetRegistry.byCategory(cat).size
                if (category == cat) {
                    Button(onClick = { onCategoryChange(cat) }) { Text("${cat.label} ($count)") }
                } else {
                    OutlinedButton(onClick = { onCategoryChange(cat) }) { Text("${cat.label} ($count)") }
                }
            }
        }
        val results = filterGallery(query = query, category = category)
        Text("${results.size} ويدجت", fontSize = 13.sp)
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(results, key = { it.id }) { def ->
                val support = platformSupport(def)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(def.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(def.description, fontSize = 13.sp)
                        Text(
                            "الفئة: ${def.category.label} • الأحجام: ${def.sizes.joinToString("، ") { it.label }}",
                            fontSize = 12.sp
                        )
                        Text(support.androidLabel, fontSize = 12.sp)
                        Text(support.windowsLabel, fontSize = 12.sp)
                        if (def.settings.isNotEmpty()) {
                            Text(
                                "الإعدادات: ${def.settings.joinToString("، ") { it.label }}",
                                fontSize = 12.sp
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onPreview(def) }) { Text("معاينة") }
                            Button(onClick = {
                                runCatching {
                                    engine.addWidget(activeId, def.id)
                                    onMessage("أُضيف «${def.name}» إلى لوحتك.")
                                    onChanged()
                                }.onFailure { onMessage(it.message ?: "تعذّرت الإضافة") }
                            }) { Text("إضافة إلى اللوحة") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplatesTab(
    engine: PersonalizationEngine,
    templateName: String,
    onTemplateNameChange: (String) -> Unit,
    onChanged: () -> Unit,
    onMessage: (String) -> Unit
) {
    val active = engine.activeDashboard()
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text("قوالب جاهزة", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("تطبيق قالب يستبدل مثيلات اللوحة الحالية «${active.name}» — ويمكن التراجع عنه بزر «تراجع».", fontSize = 13.sp)
        }
        items(DashboardTemplates.all, key = { it.id }) { template ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(template.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(template.description, fontSize = 13.sp)
                    Text(
                        "الويدجت: ${template.widgets.joinToString("، ") { WidgetRegistry.byId(it.widgetId)?.name ?: it.widgetId }}",
                        fontSize = 12.sp
                    )
                    Button(onClick = {
                        if (engine.applyTemplate(active.id, template.id)) {
                            onMessage("طُبّق قالب «${template.name}» على لوحتك.")
                            onChanged()
                        }
                    }) { Text("تطبيق القالب") }
                }
            }
        }
        item {
            Text("قالب شخصي من لوحتك الحالية", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text("يُحفظ تخطيط لوحتك الحالية كلوحة جديدة بالاسم الذي تختاره، ثم يمكنك تطبيقه على أي لوحة لاحقًا.", fontSize = 13.sp)
        }
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = templateName,
                    onValueChange = onTemplateNameChange,
                    label = { Text("اسم القالب الشخصي") },
                    singleLine = true,
                    modifier = Modifier.width(240.dp)
                )
                Button(onClick = {
                    val saved = saveCurrentLayoutAsTemplate(engine, templateName)
                    if (saved != null) {
                        onTemplateNameChange("")
                        onMessage("حُفظ القالب «${saved.name}» — تجده بين لوحاتك في الأعلى.")
                        onChanged()
                    } else {
                        onMessage("اكتب اسمًا للقالب أولًا.")
                    }
                }) { Text("حفظ التخطيط الحالي كقالب") }
            }
        }
        item {
            Text("قوالبي المحفوظة (لوحاتي)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
        items(engine.dashboards().filter { it.id != active.id }, key = { it.id }) { saved ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(saved.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "${saved.instances.size} ويدجت: ${saved.orderedInstances.joinToString("، ") { WidgetRegistry.byId(it.widgetId)?.name ?: it.widgetId }}",
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (applyLayoutAsTemplate(engine, saved.id, active.id)) {
                                onMessage("طُبّق «${saved.name}» على لوحتك الحالية.")
                                onChanged()
                            }
                        }) { Text("تطبيق على لوحتي") }
                        OutlinedButton(onClick = {
                            engine.switchDashboard(saved.id)
                            onChanged()
                        }) { Text("فتح اللوحة") }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetSettingsDialog(
    instance: WidgetInstance,
    onDismiss: () -> Unit,
    onSave: (WidgetSize?, Boolean, Map<String, String>) -> Unit,
    onRemove: () -> Unit
) {
    val def = WidgetRegistry.byId(instance.widgetId) ?: run {
        onDismiss()
        return
    }
    var size by remember { mutableStateOf(instance.size) }
    var visible by remember { mutableStateOf(instance.visible) }
    var settings by remember { mutableStateOf(instance.settings.toMutableMap()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إعدادات: ${def.name}") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("الحجم", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in def.sizes) {
                        if (option == size) {
                            Button(onClick = { size = option }) { Text(option.label) }
                        } else {
                            OutlinedButton(onClick = { size = option }) { Text(option.label) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = visible, onCheckedChange = { visible = it })
                    Text(if (visible) "ظاهر على اللوحة" else "مخفي (يبقى محفوظًا في اللوحة)")
                }
                for (setting in def.settings) {
                    val current = settings[setting.key] ?: setting.defaultValue
                    Text(setting.label, fontWeight = FontWeight.Bold)
                    when (setting.type) {
                        SettingType.CHOICE -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (option in setting.options) {
                                    if (option.value == current) {
                                        Button(onClick = {
                                            settings = settings.toMutableMap().also { it[setting.key] = option.value }
                                        }) { Text(option.label) }
                                    } else {
                                        OutlinedButton(onClick = {
                                            settings = settings.toMutableMap().also { it[setting.key] = option.value }
                                        }) { Text(option.label) }
                                    }
                                }
                            }
                        }
                        SettingType.NUMBER -> {
                            OutlinedTextField(
                                value = current,
                                onValueChange = { raw ->
                                    settings = settings.toMutableMap().also {
                                        it[setting.key] = digitsToLatin(raw).filter { ch -> ch.isDigit() }
                                    }
                                },
                                label = { Text("${setting.label} (${setting.minValue}–${setting.maxValue})") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        SettingType.BOOLEAN -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = current == "true",
                                    onCheckedChange = { checked ->
                                        settings = settings.toMutableMap().also {
                                            it[setting.key] = checked.toString()
                                        }
                                    }
                                )
                                Text(if (current == "true") "مفعّل" else "غير مفعّل")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(size, visible, settings) }) { Text("حفظ") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRemove) { Text("حذف الويدجت") }
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        }
    )
}
