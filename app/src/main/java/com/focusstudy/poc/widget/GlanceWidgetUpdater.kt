package com.focusstudy.poc.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * v36 Phase 4 — event-driven widget refresh.
 *
 * Glance has no per-second updates and WorkManager's floor is 15 minutes,
 * so widgets are refreshed only when something actually changed:
 * - a widget action runs (tasbeeh tap, task completed, habit logged…)
 *   — the callback itself calls [updateAll] after writing to the DB;
 * - the app goes to the background ([refreshOnAppHidden], wired in
 *   MainActivity.onPause) — an in-app change is pushed to the home screen
 *   the moment the person leaves the app, without reopening the widget;
 * - a focus session starts or finishes (wired in SessionEngine);
 * - boot / date / timezone change (wired in FocusBootReceiver) — Glance
 *   state survives reboot, but the content is re-rendered for the new day.
 *
 * No polling, no periodic work: a widget that only re-renders on events
 * cannot drain the battery (§12 of the prompt).
 */
object GlanceWidgetUpdater {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Refresh every placed instance of every registry widget. Safe to call from any thread. */
    fun updateAll(context: Context) {
        scope.launch { updateAllNow(context.applicationContext) }
    }

    /** Refresh every placed instance of one widget id. */
    fun updateWidget(context: Context, widgetId: String) {
        scope.launch {
            GlanceSnapshotStore.refresh(context.applicationContext)
            updateOneNow(context.applicationContext, widgetId)
        }
    }

    /** Called when the app goes to the background: push in-app changes out to the home screen. */
    fun refreshOnAppHidden(context: Context) = updateAll(context)

    /** Synchronous (suspending) refresh — used by tests and by callbacks that already run off-main. */
    suspend fun updateAllNow(context: Context) {
        // Round-3 gate fix (run 46450322019): refresh the observed snapshot
        // ONCE per batch, before any widget.update() — a running Glance
        // session only recomposes with the data the composition observes,
        // so updating without a fresh snapshot re-rendered stale data.
        GlanceSnapshotStore.refresh(context)
        // Updates run concurrently: a sequential 45-widget loop re-loads
        // the full dashboard snapshot per widget and takes far longer than
        // any test or user wait on a slow emulator (run 46421241808: the
        // tasbeeh widget is 31st of 45, so its refresh never landed inside
        // the test's window). Each update is independent.
        coroutineScope {
            GlanceWidgetCatalog.allIds.map { widgetId ->
                async { runCatching { updateOneNow(context, widgetId) } }
            }.awaitAll()
        }
    }

    /** Synchronous refresh of only the given widget ids (widget actions). */
    suspend fun updateWidgetsNow(context: Context, vararg widgetIds: String) {
        // Same round-3 fix as updateAllNow: one fresh snapshot per batch,
        // then the running sessions recompose with it.
        GlanceSnapshotStore.refresh(context)
        coroutineScope {
            widgetIds.map { widgetId ->
                async { runCatching { updateOneNow(context, widgetId) } }
            }.awaitAll()
        }
    }

    suspend fun updateOneNow(context: Context, widgetId: String) {
        // Glance 1.2: getGlanceIds takes the widget CLASS, and all 45
        // widgets share one class — so per-widget updates go through the
        // platform AppWidget ids of this widget's own receiver instead.
        val receiver = GlanceWidgetCatalog.receiverClassFor(widgetId) ?: return
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val appWidgetIds = runCatching {
            appWidgetManager.getAppWidgetIds(ComponentName(context, receiver))
        }.getOrDefault(intArrayOf())
        if (appWidgetIds.isEmpty()) {
            android.util.Log.w("GlanceWidgetUpdater", "update $widgetId: no AppWidget ids (not pinned?)")
            return
        }
        val glanceManager = GlanceAppWidgetManager(context)
        val widget = MonazzemGlanceWidget(widgetId)
        for (appWidgetId in appWidgetIds) {
            val glanceId = runCatching { glanceManager.getGlanceIdBy(appWidgetId) }.getOrNull()
            if (glanceId == null) {
                android.util.Log.w("GlanceWidgetUpdater", "update $widgetId: no GlanceId for appWidgetId $appWidgetId")
                continue
            }
            runCatching { widget.update(context, glanceId) }
                .onFailure { android.util.Log.w("GlanceWidgetUpdater", "update $widgetId/$appWidgetId failed", it) }
                .onSuccess { android.util.Log.i("GlanceWidgetUpdater", "update $widgetId/$appWidgetId ok") }
        }
    }
}
