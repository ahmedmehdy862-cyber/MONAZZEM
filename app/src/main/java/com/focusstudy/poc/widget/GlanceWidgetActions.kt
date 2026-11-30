package com.focusstudy.poc.widget

import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import com.focusstudy.poc.AdhkarProgressStore
import com.focusstudy.poc.FocusPreferences
import com.focusstudy.poc.MainActivity
import com.focusstudy.poc.QuranData
import com.focusstudy.poc.SessionEngine
import com.focusstudy.poc.StudyDb
import com.focusstudy.poc.TasbeehDhikrs
import com.focusstudy.poc.TaskStatus
import java.time.LocalDate
import java.time.ZoneId

/**
 * v36 Phase 4 — widget actions (both directions).
 *
 * Every callback writes to the real local store first, then refreshes all
 * placed widgets ([GlanceWidgetUpdater.updateAllNow]) so the home screen
 * and the app never disagree. Nothing here touches sync (D-3: tasbeeh /
 * layouts are local-only), nothing touches blocking, and no credentials
 * or photos are ever read or shown.
 *
 * Honest limits (same as the app itself):
 * - There is NO user-facing stop for a focus session anywhere in the app
 *   (SessionEngine is locked by design; the stop-focus decision is still
 *   open — see decisions-settled.md STOP). The session widgets therefore
 *   offer «فتح الجلسة» instead of a fake «إيقاف» button; nothing here
 *   pretends to stop a session.
 * - Mood has no one-tap value: the widget shows today's mood and opens
 *   the life screen, where the 5-face picker lives.
 */
object GlanceWidgetIntents {
    /** Intent extra carrying the AppRoot route a widget «فتح» action opens. */
    const val EXTRA_WIDGET_ROUTE = "com.focusstudy.poc.WIDGET_ROUTE"

    fun openAppIntent(context: Context, route: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_WIDGET_ROUTE, route)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
}

private val KEY_TASK_ID = ActionParameters.Key<Long>("taskId")
private val KEY_HABIT_ID = ActionParameters.Key<Long>("habitId")
private val KEY_WIDGET_ID = ActionParameters.Key<String>("widgetId")
private val KEY_ADHKAR_SET = ActionParameters.Key<String>("adhkarSet")

fun taskIdParams(taskId: Long): ActionParameters =
    ActionParameters.Builder().add(KEY_TASK_ID, taskId).build()

fun habitIdParams(habitId: Long): ActionParameters =
    ActionParameters.Builder().add(KEY_HABIT_ID, habitId).build()

fun widgetIdParams(widgetId: String): ActionParameters =
    ActionParameters.Builder().add(KEY_WIDGET_ID, widgetId).build()

fun adhkarParams(widgetId: String, set: String): ActionParameters =
    ActionParameters.Builder().add(KEY_WIDGET_ID, widgetId).add(KEY_ADHKAR_SET, set).build()

private fun todayKey(): String = LocalDate.now(ZoneId.systemDefault()).toString()

/** Reads this widget instance's Glance state (defaults applied by the resolvers). */
private suspend fun readState(context: Context, glanceId: GlanceId): Preferences {
    var state: Preferences? = null
    updateAppWidgetState(context, glanceId) { prefs -> state = prefs.toPreferences() }
    return state ?: androidx.datastore.preferences.core.preferencesOf()
}

/** «تسبيحة» — increments today's count for the dhikr in this widget's state. */
class TasbeehIncrementAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val state = readState(app, glanceId)
        val key = resolveDhikrKey(state)
        val target = resolveTarget(state, key)
        runCatching { StudyDb.get(app).tasbeehIncrement(key, todayKey(), target) }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «تراجع» — decrements today's count, never below zero. */
class TasbeehDecrementAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val key = resolveDhikrKey(readState(app, glanceId))
        runCatching { StudyDb.get(app).tasbeehDecrement(key, todayKey()) }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «تصفير» — zeroes this dhikr's count for today (target kept). */
class TasbeehResetAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val key = resolveDhikrKey(readState(app, glanceId))
        runCatching { StudyDb.get(app).tasbeehReset(key, todayKey()) }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «الذكر التالي» — cycles the widget's dhikr to the next phrase in the standard order. */
class TasbeehNextDhikrAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val key = resolveDhikrKey(readState(app, glanceId))
        val next = com.focusstudy.poc.TasbeehCounter.nextDhikr(key)
        updateAppWidgetState(app, glanceId) { prefs ->
            prefs[GlanceWidgetCatalog.KEY_DHIKR] = next.key
        }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «إكمال مهمة» — marks the task DONE from the widget (same as in-app completion). */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val taskId = parameters[KEY_TASK_ID] ?: return
        runCatching { StudyDb.get(app).setTaskStatus(taskId, TaskStatus.DONE) }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «تسجيل إنجاز عادة» — toggles today's completion for one habit. */
class ToggleHabitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val habitId = parameters[KEY_HABIT_ID] ?: return
        val today = todayKey()
        runCatching {
            val db = StudyDb.get(app)
            val done = today in db.habitDoneDays(habitId, today)
            db.setHabitDone(habitId, today, !done)
        }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «تسجيل ورد اليوم» — logs today's wird (pages + surah from the wird settings). */
class LogWirdAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        runCatching {
            val db = StudyDb.get(app)
            val settings = db.wirdSettings()
            db.logWird(todayKey(), settings.pagesPerDay, settings.surah)
        }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «إكمال ذكر» — zeroes the first remaining dhikr in the morning/evening set. */
class AdhkarCompleteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val set = parameters[KEY_ADHKAR_SET] ?: return
        runCatching {
            val index = QuranData.loadAdhkar(app) ?: return@runCatching
            val store = AdhkarProgressStore(app)
            val today = todayKey()
            val size = index.items.size
            val saved = store.load(today, size)
            val morning = saved?.morning?.toMutableList()
                ?: index.items.map { it.repeat }.toMutableList()
            val evening = saved?.evening?.toMutableList()
                ?: index.items.map { it.repeat }.toMutableList()
            val list = if (set == "evening") evening else morning
            val first = list.indexOfFirst { it > 0 }
            if (first >= 0) {
                list[first] = 0
                store.save(today, morning, evening)
            }
        }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/** «الذكر التالي» — advances the adhkar widget's pointer to the next remaining dhikr. */
class AdhkarNextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        updateAppWidgetState(app, glanceId) { prefs ->
            val pos = prefs[GlanceWidgetCatalog.KEY_ADHKAR_POS] ?: 0
            prefs[GlanceWidgetCatalog.KEY_ADHKAR_POS] = pos + 1
        }
        GlanceWidgetUpdater.updateAllNow(app)
    }
}

/**
 * «بدء» (pomodoro / focus-start-stop / next-task) — starts a focus session
 * for the next open task (or a general session when there is none) with the
 * widget's minutes setting. When nothing is blocked, the app opens the
 * session-setup screen instead — the same rule as the in-app assistant
 * start path — because a session with no blocked apps cannot start.
 */
class StartPomodoroAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext
        val minutes = resolveMinutes(readState(app, glanceId))
        val db = StudyDb.get(app)
        val next = runCatching { db.tasks() }.getOrDefault(emptyList())
            .filter { it.status != TaskStatus.DONE && it.status != TaskStatus.CANCELLED }
            .minWithOrNull(compareBy({ it.dueAt ?: Long.MAX_VALUE }, { -it.priority.level }))
        val permanent = runCatching { FocusPreferences.load(app).permanentBlockedPackages }.getOrDefault(emptySet())
        val packages = (next?.blockedPackages.orEmpty() + permanent)
        if (packages.isEmpty()) {
            app.startActivity(GlanceWidgetIntents.openAppIntent(app, "planner"))
            return
        }
        SessionEngine.start(app, next?.id ?: 0L, next?.title ?: "جلسة تركيز", minutes, packages)
        GlanceWidgetUpdater.updateAllNow(app)
    }
}
