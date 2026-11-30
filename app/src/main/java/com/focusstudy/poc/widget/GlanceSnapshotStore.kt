package com.focusstudy.poc.widget

import android.content.Context
import com.focusstudy.poc.DashboardDataLoader
import com.focusstudy.poc.DashboardSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * v36 Phase 4 (round-3 gate fix) — the live dashboard snapshot every widget
 * observes.
 *
 * WHY THIS EXISTS: Glance 1.2's `GlanceAppWidget.update()` does NOT restart
 * `provideGlance` while a widget session is already running — it only
 * recomposes with the data captured at session start (run 46450322019:
 * updates logged «ok», SessionWorkers completed SUCCESS, yet the tasbeeh
 * widget stayed at 48 and the marker task never appeared — the snapshot
 * was stale for the whole ~45 s session). The Glance-sanctioned fix is to
 * observe the data inside the composition (`collectAsState`): a running
 * session then recomposes with fresh data on every `update()`.
 *
 * - [refresh] is called once per update batch by [GlanceWidgetUpdater]
 *   (never per widget), so a 45-widget refresh loads the snapshot once.
 * - [publishIfNewer] lets a fresh `provideGlance` session publish the
 *   snapshot it just loaded, so the store is never staler than the latest
 *   session start; the `now` guard keeps a slow load from overwriting a
 *   fresher publish (last-writer-wins by load time).
 * - No avatar/photo data ever passes through here (photo safety hard rule).
 */
internal object GlanceSnapshotStore {

    private val _snapshot = MutableStateFlow<DashboardSnapshot?>(null)

    /** The latest snapshot, or null before the first load. */
    val snapshot: StateFlow<DashboardSnapshot?> = _snapshot.asStateFlow()

    private val refreshMutex = Mutex()

    /** Publish [snapshot] only when it was loaded no earlier than the one held. */
    fun publishIfNewer(snapshot: DashboardSnapshot?) {
        if (snapshot == null) return
        _snapshot.update { current ->
            if (current == null || snapshot.now >= current.now) snapshot else current
        }
        // Round-4 gate diagnostic (run 46469700001): the store had no logging
        // at all, so the log could not tell whether a refresh ran, whether a
        // publish was dropped by the guard, or what the snapshot held.
        val held = _snapshot.value
        if (held === snapshot) {
            android.util.Log.i(
                "GlanceSnapshotStore",
                "publishIfNewer: published now=${snapshot.now} tasks=${snapshot.tasks.size} todayOpen=${snapshot.todayOpenTasks.size}"
            )
        } else {
            android.util.Log.w(
                "GlanceSnapshotStore",
                "publishIfNewer: DROPPED now=${snapshot.now} tasks=${snapshot.tasks.size} (held now=${held?.now} tasks=${held?.tasks?.size})"
            )
        }
    }

    /**
     * Load the snapshot fresh from the real stores and publish it.
     * Serialised so concurrent refreshes publish in load order; a failed
     * load keeps the previous snapshot instead of blanking the widgets.
     */
    suspend fun refresh(context: Context) {
        refreshMutex.withLock {
            android.util.Log.i("GlanceSnapshotStore", "refresh: loading fresh snapshot")
            val fresh = runCatching { DashboardDataLoader.load(context) }.getOrNull()
            if (fresh == null) {
                android.util.Log.w(
                    "GlanceSnapshotStore",
                    "refresh: DashboardDataLoader.load failed, keeping previous snapshot"
                )
            } else {
                android.util.Log.i(
                    "GlanceSnapshotStore",
                    "refresh: loaded now=${fresh.now} tasks=${fresh.tasks.size} todayOpen=${fresh.todayOpenTasks.size}"
                )
                publishIfNewer(fresh)
            }
        }
    }
}
