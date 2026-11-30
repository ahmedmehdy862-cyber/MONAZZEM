package com.focusstudy.poc

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «تخصيص واجهتي / My Dashboard» — v36 Phase 3.
 *
 * The in-app Dashboard: view the active dashboard (real widget content),
 * browse the gallery, edit the layout, and apply templates — over the Phase 2
 * engine (SQLite-persisted, local-only). This screen is NOT the home-screen
 * widgets: those are real Glance widgets in Phase 4 (Android) and floating
 * desktop widgets in Phase 5 (Windows). The screen says so, so nobody
 * mistakes the in-app preview for the outside-the-app widget.
 *
 * Photo/avatar code is untouched: no photo is loaded or shown here.
 */
private enum class DashboardTab(val label: String) {
    VIEW("لوحتي"),
    GALLERY("المعرض"),
    EDITOR("التحرير"),
    TEMPLATES("القوالب")
}

@Composable
internal fun DashboardScreen(
    onBack: () -> Unit,
    onOpenSection: (String) -> Unit,
    onStartFocusSetup: (Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember { PersonalizationEngine(SqlitePersonalizationStore(StudyDb.get(context))) }
    var version by remember { mutableStateOf(0) }
    var tab by remember { mutableStateOf(DashboardTab.VIEW) }
    var snapshot by remember { mutableStateOf<DashboardSnapshot?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    fun changed() {
        version++
    }

    fun refresh() {
        refreshKey++
    }

    LaunchedEffect(refreshKey) {
        snapshot = withContext(Dispatchers.IO) {
            runCatching { DashboardDataLoader.load(context) }.getOrNull()
        }
    }

    val dashboards = remember(version) { engine.dashboards() }
    val active = remember(version) { engine.activeDashboard() }
    val loaded = snapshot

    val actions = DashboardWidgetActions(
        onOpen = { route -> onOpenSection(route) },
        onCompleteTask = { taskId ->
            scope.launch(Dispatchers.IO) {
                runCatching {
                    TaskRepository.get(context).setStatus(taskId, TaskStatus.DONE)
                    SessionEngine.notifyTasksChanged()
                }
                refresh()
            }
        },
        onToggleHabit = { habitId, done ->
            scope.launch(Dispatchers.IO) {
                val today = LocalDate.now(AppTimeZone.zone(context)).toString()
                runCatching { LifeRepository.get(context).setHabitDone(habitId, today, done) }
                refresh()
            }
        },
        onTasbeehTap = { dhikrKey ->
            scope.launch(Dispatchers.IO) {
                val db = StudyDb.get(context)
                val today = LocalDate.now(AppTimeZone.zone(context)).toString()
                val target = (loaded?.tasbeeh?.targetFor(dhikrKey)) ?: 100
                runCatching { db.tasbeehIncrement(dhikrKey, today, target) }
                refresh()
            }
        },
        onTasbeehReset = { dhikrKey ->
            scope.launch(Dispatchers.IO) {
                val db = StudyDb.get(context)
                val today = LocalDate.now(AppTimeZone.zone(context)).toString()
                runCatching { db.tasbeehReset(dhikrKey, today) }
                refresh()
            }
        },
        onLogMood = { mood ->
            scope.launch(Dispatchers.IO) {
                val today = LocalDate.now(AppTimeZone.zone(context)).toString()
                runCatching { LifeRepository.get(context).logMood(today, mood) }
                refresh()
            }
        },
        onLogWird = {
            scope.launch(Dispatchers.IO) {
                val today = LocalDate.now(AppTimeZone.zone(context)).toString()
                val life = LifeRepository.get(context)
                val settings = runCatching { life.wirdSettings() }.getOrDefault(WirdSettings())
                runCatching { life.logWird(today, settings.pagesPerDay, settings.surah) }
                refresh()
            }
        },
        onStartFocus = { taskId ->
            if (taskId != null) onStartFocusSetup(taskId) else onOpenSection("planner")
        }
    )

    Column(modifier.fillMaxSize()) {
        // Header.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ رجوع") }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "تخصيص واجهتي",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = FocusColors.TextPrimary
                )
                Text(
                    text = "لوحتك داخل التطبيق — الويدجت الحقيقي يعيش على الشاشة الرئيسية (المرحلة 4)",
                    style = MaterialTheme.typography.bodySmall,
                    color = FocusColors.TextSecondary
                )
            }
            OutlinedButton(
                onClick = { if (engine.undo()) changed() },
                enabled = engine.canUndo()
            ) { Text("تراجع") }
        }

        // Dashboard switcher.
        DashboardSwitcher(
            dashboards = dashboards,
            active = active,
            onSwitch = { id -> engine.switchDashboard(id); changed() },
            onCreate = { name ->
                engine.createDashboard(name)
                changed()
            },
            onRename = { name ->
                engine.renameDashboard(active.id, name)
                changed()
            },
            onDelete = {
                engine.deleteDashboard(active.id)
                changed()
            }
        )

        TabRow(selectedTabIndex = tab.ordinal) {
            DashboardTab.entries.forEach { entry ->
                Tab(
                    selected = tab == entry,
                    onClick = { tab = entry },
                    text = { Text(entry.label) }
                )
            }
        }

        when (tab) {
            DashboardTab.VIEW -> DashboardView(
                dashboard = active,
                snapshot = loaded,
                actions = actions,
                onOpenGallery = { tab = DashboardTab.GALLERY }
            )
            DashboardTab.GALLERY -> DashboardGallery(
                snapshot = loaded,
                onAddWidget = { def ->
                    engine.addWidget(active.id, def.id)
                    changed()
                    tab = DashboardTab.VIEW
                }
            )
            DashboardTab.EDITOR -> DashboardEditor(
                engine = engine,
                dashboard = active,
                onChanged = { changed() }
            )
            DashboardTab.TEMPLATES -> DashboardTemplatesSection(
                engine = engine,
                dashboard = active,
                onChanged = { changed() }
            )
        }
    }
}

@Composable
private fun DashboardSwitcher(
    dashboards: List<DashboardLayout>,
    active: DashboardLayout,
    onSwitch: (String) -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit
) {
    var newDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renameDialog by remember { mutableStateOf(false) }
    var renameName by remember { mutableStateOf(active.name) }
    var deleteDialog by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            dashboards.forEach { dashboard ->
                FilterChip(
                    selected = dashboard.id == active.id,
                    onClick = { onSwitch(dashboard.id) },
                    label = { Text(dashboard.name) }
                )
            }
            FilterChip(selected = false, onClick = { newName = ""; newDialog = true }, label = { Text("+ لوحة جديدة") })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { renameName = active.name; renameDialog = true },
                modifier = Modifier.weight(1f)
            ) { Text("إعادة تسمية") }
            OutlinedButton(
                onClick = { deleteDialog = true },
                enabled = dashboards.size > 1,
                modifier = Modifier.weight(1f)
            ) { Text("حذف اللوحة") }
        }
    }

    if (newDialog) {
        AlertDialog(
            onDismissRequest = { newDialog = false },
            title = { Text("لوحة جديدة", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("اسم اللوحة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreate(newName.trim())
                            newDialog = false
                        }
                    },
                    enabled = newName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
                ) { Text("إنشاء") }
            },
            dismissButton = {
                TextButton(onClick = { newDialog = false }) { Text("إلغاء") }
            }
        )
    }
    if (renameDialog) {
        AlertDialog(
            onDismissRequest = { renameDialog = false },
            title = { Text("إعادة تسمية اللوحة", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameName,
                    onValueChange = { renameName = it },
                    label = { Text("اسم اللوحة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameName.isNotBlank()) {
                            onRename(renameName.trim())
                            renameDialog = false
                        }
                    },
                    enabled = renameName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { renameDialog = false }) { Text("إلغاء") }
            }
        )
    }
    if (deleteDialog) {
        AlertDialog(
            onDismissRequest = { deleteDialog = false },
            title = { Text("حذف «${active.name}»؟", fontWeight = FontWeight.Bold) },
            text = { Text("سيُحذف تخطيط هذه اللوحة نهائيًا. يمكنك التراجع بعد الحذف.") },
            confirmButton = {
                Button(
                    onClick = { onDelete(); deleteDialog = false },
                    colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Error, contentColor = Color.White)
                ) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun DashboardView(
    dashboard: DashboardLayout,
    snapshot: DashboardSnapshot?,
    actions: DashboardWidgetActions,
    onOpenGallery: () -> Unit
) {
    val visible = dashboard.visibleInstances
    if (snapshot == null) {
        // Loading state (contract §2): skeleton with widget names, never blank.
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("جارٍ تحميل لوحتك…", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
            visible.forEach { instance ->
                val def = WidgetRegistry.byId(instance.widgetId)
                Card(
                    shape = RoundedCornerShape(FocusSpacing.radiusCard),
                    colors = CardDefaults.cardColors(containerColor = FocusColors.Surface),
                    border = BorderStroke(1.dp, FocusColors.Outline),
                    modifier = Modifier.fillMaxWidth().height(96.dp)
                ) {
                    Text(
                        text = def?.name ?: instance.widgetId,
                        modifier = Modifier.padding(16.dp),
                        color = FocusColors.TextMuted
                    )
                }
            }
        }
        return
    }
    if (visible.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("لوحتك فارغة", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = FocusColors.TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text("أضف ويدجت من المعرض، أو طبّق قالبًا جاهزًا.", style = MaterialTheme.typography.bodyMedium, color = FocusColors.TextSecondary)
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onOpenGallery,
                colors = ButtonDefaults.buttonColors(containerColor = FocusColors.Teal, contentColor = Color.White)
            ) { Text("فتح المعرض") }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(visible, key = { it.id }, span = { instance ->
            GridItemSpan(if (instance.size.columns >= 4) 2 else 1)
        }) { instance ->
            DashboardWidgetContent(
                instance = instance,
                snapshot = snapshot,
                actions = actions,
                modifier = Modifier.height(widgetCardHeightDp(instance.size).dp)
            )
        }
    }
}
