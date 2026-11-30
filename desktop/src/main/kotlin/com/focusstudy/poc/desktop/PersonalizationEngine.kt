package com.focusstudy.poc.desktop

import java.util.ArrayDeque
import java.util.UUID

/**
 * Personalization Engine — v36 Phase 2.
 *
 * The central manager for dashboards, widget instances, order, size,
 * per-instance settings, show/hide, themes, templates and undo (prompt §4).
 * The engine is pure logic over a [PersonalizationStore]: the SQLite store
 * (SQLDelight, v19 tables) is the real one, the in-memory store is for tests and previews.
 * Nothing here touches sync — layouts, instances and themes are LOCAL-ONLY
 * (D-3), and no mutation ever calls the sync layer.
 *
 * Rules enforced here (and tested):
 * - a widget ID must exist in [WidgetRegistry], or the add is rejected;
 * - a size must be one the widget supports, or the widget's first size wins;
 * - settings are sanitized against the registry definition: unknown keys are
 *   dropped, invalid choice values fall back to the default, numbers are
 *   clamped to their range, booleans must be "true"/"false";
 * - every instance has its own ID and settings: two instances of one widget
 *   may show different lists;
 * - there is always at least one dashboard; deleting the active dashboard
 *   switches to another one first;
 * - every mutation snapshots the state first, so undo restores exactly.
 */
interface PersonalizationStore {
    fun loadDashboards(): List<DashboardLayout>
    fun saveDashboard(layout: DashboardLayout)
    fun deleteDashboard(id: String)
    fun loadActiveDashboardId(): String?
    fun saveActiveDashboardId(id: String)
    fun loadTheme(): ThemeSettings
    fun saveTheme(settings: ThemeSettings)
}

/** Non-persisted store for tests and previews. */
class InMemoryPersonalizationStore : PersonalizationStore {
    private val dashboards = LinkedHashMap<String, DashboardLayout>()
    private var activeId: String? = null
    private var theme = ThemeSettings()

    override fun loadDashboards(): List<DashboardLayout> = dashboards.values.toList()
    override fun saveDashboard(layout: DashboardLayout) { dashboards[layout.id] = layout }
    override fun deleteDashboard(id: String) { dashboards.remove(id) }
    override fun loadActiveDashboardId(): String? = activeId
    override fun saveActiveDashboardId(id: String) { activeId = id }
    override fun loadTheme(): ThemeSettings = theme
    override fun saveTheme(settings: ThemeSettings) { theme = settings }
}

/** SQLite-backed store: the v19 tables in [DesktopRepository] (SQLDelight). */
class SqlitePersonalizationStore(private val repo: DesktopRepository) : PersonalizationStore {
    override fun loadDashboards(): List<DashboardLayout> = repo.dashboards()
    override fun saveDashboard(layout: DashboardLayout) = repo.saveDashboard(layout)
    override fun deleteDashboard(id: String) = repo.deleteDashboard(id)
    override fun loadActiveDashboardId(): String? = repo.activeDashboardId()
    override fun saveActiveDashboardId(id: String) = repo.setActiveDashboardId(id)
    override fun loadTheme(): ThemeSettings = repo.themeSettings()
    override fun saveTheme(settings: ThemeSettings) = repo.saveThemeSettings(settings)
}

class PersonalizationEngine(
    private val store: PersonalizationStore,
    private val registry: WidgetRegistry = WidgetRegistry,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val newId: () -> String = { "inst-" + UUID.randomUUID().toString().take(8) },
    private val newDashboardId: () -> String = { "dash-" + UUID.randomUUID().toString().take(8) }
) {
    private var dashboards: MutableList<DashboardLayout>
    private var activeDashboardId: String
    private val undoStack = ArrayDeque<String>()

    init {
        val loaded = store.loadDashboards()
        if (loaded.isEmpty()) {
            val default = PersonalizationDefaults.defaultDashboard(now())
            store.saveDashboard(default)
            dashboards = mutableListOf(default)
            activeDashboardId = default.id
            store.saveActiveDashboardId(activeDashboardId)
        } else {
            dashboards = loaded.toMutableList()
            val savedActive = store.loadActiveDashboardId()
            activeDashboardId = if (savedActive != null && dashboards.any { it.id == savedActive }) {
                savedActive
            } else {
                dashboards.first().id.also { store.saveActiveDashboardId(it) }
            }
        }
    }

    fun dashboards(): List<DashboardLayout> = dashboards.toList()

    fun activeDashboard(): DashboardLayout =
        dashboards.firstOrNull { it.id == activeDashboardId } ?: dashboards.first()

    fun dashboard(id: String): DashboardLayout? = dashboards.firstOrNull { it.id == id }

    // ------------------------------------------------------------- widgets

    fun addWidget(
        dashboardId: String,
        widgetId: String,
        size: WidgetSize? = null,
        settings: Map<String, String> = emptyMap()
    ): WidgetInstance {
        val def = registry.byId(widgetId)
            ?: throw IllegalArgumentException("ويدجت غير معروف: $widgetId")
        val dashboard = requireDashboard(dashboardId)
        snapshot()
        val instance = WidgetInstance(
            id = newId(),
            widgetId = widgetId,
            position = dashboard.instances.size,
            size = if (size != null && size in def.sizes) size else def.sizes.first(),
            visible = true,
            settings = sanitizeSettings(def, settings)
        )
        replaceDashboard(dashboard.copy(instances = dashboard.instances + instance, updatedAt = now()))
        return instance
    }

    fun removeWidget(dashboardId: String, instanceId: String): Boolean {
        val dashboard = requireDashboard(dashboardId)
        if (dashboard.instances.none { it.id == instanceId }) return false
        snapshot()
        replaceDashboard(
            dashboard.copy(
                instances = reindex(dashboard.orderedInstances.filter { it.id != instanceId }),
                updatedAt = now()
            )
        )
        return true
    }

    fun moveWidget(dashboardId: String, instanceId: String, newPosition: Int): Boolean {
        val dashboard = requireDashboard(dashboardId)
        val ordered = dashboard.orderedInstances.toMutableList()
        val from = ordered.indexOfFirst { it.id == instanceId }
        if (from < 0) return false
        snapshot()
        val moved = ordered.removeAt(from)
        val to = newPosition.coerceIn(0, ordered.size)
        ordered.add(to, moved)
        replaceDashboard(dashboard.copy(instances = reindex(ordered), updatedAt = now()))
        return true
    }

    fun resizeWidget(dashboardId: String, instanceId: String, size: WidgetSize): Boolean {
        val dashboard = requireDashboard(dashboardId)
        val instance = dashboard.instances.firstOrNull { it.id == instanceId } ?: return false
        val def = registry.byId(instance.widgetId) ?: return false
        if (size !in def.sizes) return false
        snapshot()
        replaceDashboard(
            dashboard.copy(
                instances = dashboard.instances.map {
                    if (it.id == instanceId) it.copy(size = size) else it
                },
                updatedAt = now()
            )
        )
        return true
    }

    fun setWidgetVisible(dashboardId: String, instanceId: String, visible: Boolean): Boolean {
        val dashboard = requireDashboard(dashboardId)
        if (dashboard.instances.none { it.id == instanceId }) return false
        snapshot()
        replaceDashboard(
            dashboard.copy(
                instances = dashboard.instances.map {
                    if (it.id == instanceId) it.copy(visible = visible) else it
                },
                updatedAt = now()
            )
        )
        return true
    }

    fun updateWidgetSettings(
        dashboardId: String,
        instanceId: String,
        settings: Map<String, String>
    ): Boolean {
        val dashboard = requireDashboard(dashboardId)
        val instance = dashboard.instances.firstOrNull { it.id == instanceId } ?: return false
        val def = registry.byId(instance.widgetId) ?: return false
        snapshot()
        val merged = sanitizeSettings(def, instance.settings + settings)
        replaceDashboard(
            dashboard.copy(
                instances = dashboard.instances.map {
                    if (it.id == instanceId) it.copy(settings = merged) else it
                },
                updatedAt = now()
            )
        )
        return true
    }

    /** A second instance of the same widget, with its own ID and settings. */
    fun duplicateWidget(dashboardId: String, instanceId: String): WidgetInstance? {
        val dashboard = requireDashboard(dashboardId)
        val instance = dashboard.instances.firstOrNull { it.id == instanceId } ?: return null
        snapshot()
        val copy = instance.copy(id = newId(), position = dashboard.instances.size)
        val ordered = dashboard.orderedInstances.toMutableList()
        ordered.add(ordered.indexOf(instance) + 1, copy)
        replaceDashboard(dashboard.copy(instances = reindex(ordered), updatedAt = now()))
        return copy
    }

    // ---------------------------------------------------------- dashboards

    fun createDashboard(name: String): DashboardLayout {
        require(name.isNotBlank()) { "اسم لوحة التحكم مطلوب" }
        snapshot()
        val layout = DashboardLayout(
            id = newDashboardId(), name = name.trim(),
            instances = emptyList(), updatedAt = now()
        )
        dashboards.add(layout)
        store.saveDashboard(layout)
        return layout
    }

    fun renameDashboard(id: String, name: String): Boolean {
        require(name.isNotBlank()) { "اسم لوحة التحكم مطلوب" }
        val dashboard = dashboard(id) ?: return false
        snapshot()
        replaceDashboard(dashboard.copy(name = name.trim(), updatedAt = now()))
        return true
    }

    /** Refuses to delete the last dashboard: there must always be one. */
    fun deleteDashboard(id: String): Boolean {
        if (dashboards.size <= 1) return false
        if (dashboards.none { it.id == id }) return false
        snapshot()
        dashboards.removeAll { it.id == id }
        store.deleteDashboard(id)
        if (activeDashboardId == id) {
            activeDashboardId = dashboards.first().id
            store.saveActiveDashboardId(activeDashboardId)
        }
        return true
    }

    fun switchDashboard(id: String): Boolean {
        if (dashboards.none { it.id == id }) return false
        activeDashboardId = id
        store.saveActiveDashboardId(id)
        return true
    }

    /** Back to the shipped default instances (the dashboard keeps its id and name). */
    fun restoreDefault(id: String): Boolean {
        val dashboard = dashboard(id) ?: return false
        snapshot()
        val fresh = PersonalizationDefaults.defaultDashboard(now())
        replaceDashboard(dashboard.copy(instances = fresh.instances, updatedAt = now()))
        return true
    }

    fun applyTemplate(dashboardId: String, templateId: String): Boolean {
        val template = DashboardTemplates.byId(templateId) ?: return false
        val dashboard = requireDashboard(dashboardId)
        snapshot()
        val instances = template.widgets.mapIndexedNotNull { index, widget ->
            if (registry.byId(widget.widgetId) == null) return@mapIndexedNotNull null
            WidgetInstance(
                id = newId(), widgetId = widget.widgetId, position = index,
                size = widget.size, visible = true,
                settings = sanitizeSettings(registry.byId(widget.widgetId)!!, widget.settings)
            )
        }
        replaceDashboard(dashboard.copy(instances = instances, updatedAt = now()))
        return true
    }

    // --------------------------------------------------------- import/export

    fun exportLayout(dashboardId: String): String? {
        val dashboard = dashboard(dashboardId) ?: return null
        return PersonalizationJson.encodeLayout(dashboard)
    }

    /** Imports a layout JSON as a NEW dashboard (fresh ids); null when malformed. */
    fun importLayout(json: String): DashboardLayout? {
        val decoded = PersonalizationJson.decodeLayout(json) ?: return null
        snapshot()
        val layout = decoded.copy(
            id = newDashboardId(),
            instances = decoded.instances.map { it.copy(id = newId()) },
            updatedAt = now()
        )
        dashboards.add(layout)
        store.saveDashboard(layout)
        return layout
    }

    // ---------------------------------------------------------------- undo

    fun canUndo(): Boolean = undoStack.isNotEmpty()

    /** Restores the state before the last mutation; false when nothing to undo. */
    fun undo(): Boolean {
        val snapshot = undoStack.pollLast() ?: return false
        val restored = decodeState(snapshot) ?: return false
        dashboards = restored.first.toMutableList()
        activeDashboardId = restored.second
        dashboards.forEach { store.saveDashboard(it) }
        store.saveActiveDashboardId(activeDashboardId)
        return true
    }

    // ---------------------------------------------------------------- theme

    fun theme(): ThemeSettings = store.loadTheme()

    fun saveTheme(settings: ThemeSettings) = store.saveTheme(settings)

    fun tokens(systemDark: Boolean): DesignTokens {
        val settings = theme()
        return ThemeTokens.tokens(settings.theme, systemDark, settings)
    }

    // ------------------------------------------------------------ internals

    private fun requireDashboard(id: String): DashboardLayout =
        dashboard(id) ?: throw IllegalArgumentException("لوحة تحكم غير معروفة: $id")

    private fun replaceDashboard(layout: DashboardLayout) {
        val index = dashboards.indexOfFirst { it.id == layout.id }
        if (index >= 0) dashboards[index] = layout else dashboards.add(layout)
        store.saveDashboard(layout)
    }

    private fun reindex(instances: List<WidgetInstance>): List<WidgetInstance> =
        // Assign positions by list order: callers pass the display order, so
        // sorting by the (possibly stale) stored position here would undo a move.
        instances.mapIndexed { index, instance ->
            instance.copy(position = index)
        }

    private fun snapshot() {
        undoStack.addLast(encodeState(dashboards, activeDashboardId))
        while (undoStack.size > MAX_UNDO) undoStack.removeFirst()
    }

    private fun encodeState(layouts: List<DashboardLayout>, activeId: String): String =
        activeId + "\n" + layouts.joinToString("\n") { PersonalizationJson.encodeLayout(it) }

    private fun decodeState(snapshot: String): Pair<List<DashboardLayout>, String>? {
        val lines = snapshot.split("\n")
        if (lines.isEmpty()) return null
        val activeId = lines.first()
        if (activeId.isBlank()) return null
        val layouts = lines.drop(1).map { PersonalizationJson.decodeLayout(it) ?: return null }
        if (layouts.isEmpty()) return null
        if (layouts.none { it.id == activeId }) return null
        return layouts to activeId
    }

    /** Keep only known keys; coerce every value to the definition's rules. */
    internal fun sanitizeSettings(
        def: WidgetDefinition,
        settings: Map<String, String>
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (setting in def.settings) {
            val raw = settings[setting.key] ?: continue
            when (setting.type) {
                SettingType.CHOICE -> {
                    val value = if (setting.options.any { it.value == raw }) raw else setting.defaultValue
                    out[setting.key] = value
                }
                SettingType.NUMBER -> {
                    val number = raw.toIntOrNull() ?: setting.defaultValue.toIntOrNull()
                    if (number != null) out[setting.key] = number.coerceIn(setting.minValue, setting.maxValue).toString()
                }
                SettingType.BOOLEAN -> {
                    if (raw == "true" || raw == "false") out[setting.key] = raw
                }
            }
        }
        return out
    }

    companion object {
        const val MAX_UNDO = 20
    }
}
