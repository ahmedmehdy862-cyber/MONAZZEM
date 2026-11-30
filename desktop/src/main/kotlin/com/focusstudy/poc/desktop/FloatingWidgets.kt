package com.focusstudy.poc.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import java.io.File

/**
 * الويدجتات العائمة على سطح المكتب — المرحلة 5 (v36).
 *
 * نافذة Compose مستقلة لكل ويدجت، خارج نافذة التطبيق تمامًا (قاعدة أحمد
 * 2026-11-30 06:09: الويدجت خارج التطبيق، ولوحة التحكم داخل التطبيق
 * ليست بديلًا). قابلة للسحب وتغيير الحجم، موضعها وحجمها محفوظان في ملف
 * إعدادات في مجلد بيانات التطبيق، وتُستعاد بعد إعادة التشغيل. «دائمًا
 * في الأعلى» اختياري (متوقف افتراضيًا). هذه نوافذ عائمة خاصة بالتطبيق،
 * وليست ويدجتات لوحة Windows الأصلية (Board) — تلك خارج النطاق (PAR-27).
 *
 * المحتوى يُبنى من نفس مزوّد لقطات لوحة التحكم
 * (DesktopWidgetContentProvider) — بيانات حقيقية، بلا بيانات تجريبية.
 * الويدجتات الخمس ذات الأولوية أولًا (تسبيح، مهام اليوم، إنجاز اليوم،
 * بومودورو، أذكار)، ثم بقية السجل الـ 45 حسب العقد.
 */
data class FloatingGeometry(val x: Int, val y: Int, val width: Int, val height: Int) {
    fun encode(): String = "$x,$y,$width,$height"

    companion object {
        val DEFAULT = FloatingGeometry(120, 120, 300, 220)
        fun parse(raw: String?): FloatingGeometry {
            val parts = raw?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
            if (parts == null || parts.size != 4) return DEFAULT
            val (x, y, w, h) = parts
            return FloatingGeometry(
                x.coerceIn(-2000, 4000), y.coerceIn(-2000, 4000),
                w.coerceIn(180, 900), h.coerceIn(120, 800),
            )
        }
    }
}

/** الويدجتات الخمس ذات الأولوية — ترتيب البناء حسب العقد §1. */
val PRIORITY_FLOATING_WIDGETS = listOf(
    "tasbeeh", "today-tasks", "today-completion", "pomodoro", "adhkar-morning",
)

class FloatingWidgetStore(private val store: DesktopPropsStore) {
    fun openIds(): List<String> =
        (store.get("open", "") ?: "").split(",").map { it.trim() }.filter { it.isNotEmpty() }

    fun setOpenIds(ids: List<String>) = store.put("open", ids.joinToString(","))

    fun geometry(widgetId: String): FloatingGeometry =
        FloatingGeometry.parse(store.get("geom_$widgetId"))

    fun saveGeometry(widgetId: String, geometry: FloatingGeometry) =
        store.put("geom_$widgetId", geometry.encode())

    fun alwaysOnTop(widgetId: String): Boolean =
        store.getBoolean("aot_$widgetId", false)

    fun setAlwaysOnTop(widgetId: String, value: Boolean) =
        store.put("aot_$widgetId", value.toString())

    companion object {
        fun default(dataDir: File): FloatingWidgetStore =
            FloatingWidgetStore(DesktopPropsStore(File(dataDir, "floating-widgets.properties")))
    }
}

class FloatingWidgetManager(dataDir: File) {
    private val store = FloatingWidgetStore.default(dataDir)
    var openIds by mutableStateOf(store.openIds())
        private set

    fun isOpen(widgetId: String): Boolean = widgetId in openIds

    fun toggle(widgetId: String) {
        openIds = if (widgetId in openIds) openIds - widgetId else openIds + widgetId
        store.setOpenIds(openIds)
    }

    fun close(widgetId: String) {
        openIds = openIds - widgetId
        store.setOpenIds(openIds)
    }

    fun geometry(widgetId: String): FloatingGeometry = store.geometry(widgetId)
    fun saveGeometry(widgetId: String, geometry: FloatingGeometry) = store.saveGeometry(widgetId, geometry)
    fun alwaysOnTop(widgetId: String): Boolean = store.alwaysOnTop(widgetId)
    fun setAlwaysOnTop(widgetId: String, value: Boolean) = store.setAlwaysOnTop(widgetId, value)
}

/** نافذة عائمة واحدة — تُستدعى من Main داخل application{} بجانب نافذة التطبيق. */
@Composable
fun FloatingWidgetWindow(
    state: DesktopAppState,
    manager: FloatingWidgetManager,
    widgetId: String,
) {
    val def = WidgetRegistry.byId(widgetId) ?: return
    val geometry = manager.geometry(widgetId)
    val windowState = rememberWindowState(
        position = WindowPosition(geometry.x.dp, geometry.y.dp),
        width = geometry.width.dp,
        height = geometry.height.dp,
    )
    val density = LocalDensity.current
    Window(
        onCloseRequest = { manager.close(widgetId) },
        title = def.name,
        state = windowState,
        undecorated = true,
        transparent = true,
        resizable = true,
        focusable = true,
        alwaysOnTop = manager.alwaysOnTop(widgetId),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            MonazzemDesktopTheme(dark = state.dark) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(8.dp)) {
                        // شريط السحب: اسم الويدجت + إغلاق + دائمًا في الأعلى.
                        Row(
                            Modifier.fillMaxWidth()
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragEnd = {
                                            val pos = windowState.position
                                            if (pos is WindowPosition.Absolute) {
                                                with(density) {
                                                    manager.saveGeometry(
                                                        widgetId,
                                                        FloatingGeometry(
                                                            pos.x.toPx().toInt(), pos.y.toPx().toInt(),
                                                            windowState.size.width.toPx().toInt(),
                                                            windowState.size.height.toPx().toInt(),
                                                        ),
                                                    )
                                                }
                                            }
                                        },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        val pos = windowState.position
                                        if (pos is WindowPosition.Absolute) {
                                            with(density) {
                                                windowState.position = WindowPosition(
                                                    pos.x + dragAmount.x.toDp(),
                                                    pos.y + dragAmount.y.toDp(),
                                                )
                                            }
                                        }
                                    }
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(def.name, modifier = Modifier.weight(1f))
                            var aot by remember { mutableStateOf(manager.alwaysOnTop(widgetId)) }
                            TextButton(onClick = {
                                aot = !aot
                                manager.setAlwaysOnTop(widgetId, aot)
                            }) { Text(if (aot) "مثبّتة ▲" else "تثبيت") }
                            TextButton(onClick = { manager.close(widgetId) }) { Text("✕") }
                        }
                        FloatingWidgetContent(state, widgetId)
                        // مقبض تغيير الحجم (الزاوية السفلية).
                        Box(
                            Modifier.fillMaxWidth().height(12.dp)
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragEnd = {
                                            with(density) {
                                                val pos = windowState.position
                                                val x = if (pos is WindowPosition.Absolute) pos.x.toPx().toInt() else geometry.x
                                                val y = if (pos is WindowPosition.Absolute) pos.y.toPx().toInt() else geometry.y
                                                manager.saveGeometry(
                                                    widgetId,
                                                    FloatingGeometry(
                                                        x, y,
                                                        windowState.size.width.toPx().toInt(),
                                                        windowState.size.height.toPx().toInt(),
                                                    ),
                                                )
                                            }
                                        },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        with(density) {
                                            windowState.size = androidx.compose.ui.unit.DpSize(
                                                (windowState.size.width + dragAmount.x.toDp()).coerceAtLeast(180.dp),
                                                (windowState.size.height + dragAmount.y.toDp()).coerceAtLeast(120.dp),
                                            )
                                        }
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingWidgetContent(state: DesktopAppState, widgetId: String) {
    val provider = remember { DesktopWidgetContentProvider(state.repo) }
    var tick by remember { mutableStateOf(0) }
    val snapshot = remember(state.dataVersion, tick) {
        provider.snapshot(WidgetInstance("float-$widgetId", widgetId, 0, WidgetSize.MEDIUM))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(snapshot.title)
        snapshot.headline?.let { Text(it) }
        snapshot.progress?.let {
            LinearProgressIndicator(progress = it, modifier = Modifier.fillMaxWidth())
        }
        if (snapshot.unavailableReason != null) {
            Text(snapshot.unavailableReason!!)
        } else if (snapshot.empty) {
            Text(snapshot.emptyMessage ?: "لا توجد بيانات بعد")
        } else {
            for (item in snapshot.items.take(5)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (item.actionKind) {
                        SnapshotActionKind.COMPLETE_TASK -> Checkbox(
                            checked = item.done,
                            onCheckedChange = { checked ->
                                item.actionId?.let { id -> provider.setTaskDone(id, checked) }
                                state.refresh()
                                tick++
                            },
                        )
                        SnapshotActionKind.TOGGLE_HABIT -> Checkbox(
                            checked = item.done,
                            onCheckedChange = { checked ->
                                item.actionId?.let { id -> provider.setHabitDone(id, todayKey(), checked) }
                                state.refresh()
                                tick++
                            },
                        )
                        else -> Unit
                    }
                    Text(item.text, modifier = Modifier.weight(1f))
                }
            }
        }
        // إجراءات حية للويدجتات ذات الأولوية.
        if (widgetId == "tasbeeh") {
            val dhikr = TasbeehDhikrs.all.first()
            val day = provider.tasbeehDayData(todayKey())
            Button(onClick = {
                provider.tasbeehTap(dhikr.key, todayKey(), dhikr.defaultTarget)
                tick++
            }) { Text("تسبيحة (${day.countFor(dhikr.key)})") }
        }
        if (widgetId == "pomodoro") {
            val timer = state.focusTimer
            Button(onClick = {
                if (timer.running) timer.pause() else timer.start()
                tick++
            }) { Text(if (timer.running) "إيقاف ${timer.display()}" else "بدء ${timer.display()}") }
        }
        Row {
            TextButton(onClick = {
                state.screen = when (widgetId) {
                    "tasbeeh" -> Screen.Tasbeeh
                    "prayer-times", "next-prayer-countdown" -> Screen.Prayer
                    "adhkar-morning", "adhkar-evening" -> Screen.Adhkar
                    "quran-wird-progress", "ayah-of-day" -> Screen.Quran
                    else -> Screen.Tasks
                }
            }) { Text("فتح في التطبيق") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { tick++ }) { Text("تحديث") }
        }
    }
}

/** منتقي الويدجتات العائمة — يُستخدم في شاشة الإعدادات. */
@Composable
fun FloatingWidgetPicker(state: DesktopAppState) {
    val manager = state.floatingManager
    val priority = PRIORITY_FLOATING_WIDGETS.mapNotNull { WidgetRegistry.byId(it) }
    val rest = WidgetRegistry.all.filter { it.id !in PRIORITY_FLOATING_WIDGETS }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("ذات الأولوية:", fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        for (def in priority) {
            FloatingWidgetPickerRow(manager, def)
        }
        Text("بقية الويدجتات:", fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
        for (def in rest) {
            FloatingWidgetPickerRow(manager, def)
        }
    }
}

@Composable
private fun FloatingWidgetPickerRow(manager: FloatingWidgetManager, def: WidgetDefinition) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(def.name, modifier = Modifier.weight(1f))
        if (manager.isOpen(def.id)) {
            OutlinedButton(onClick = { manager.toggle(def.id) }) { Text("إغلاق النافذة") }
        } else {
            Button(onClick = { manager.toggle(def.id) }) { Text("فتح عائمة") }
        }
    }
}
