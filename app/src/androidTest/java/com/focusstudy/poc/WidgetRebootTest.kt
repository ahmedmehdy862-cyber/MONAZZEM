package com.focusstudy.poc

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.test.platform.app.InstrumentationRegistry
import com.focusstudy.poc.widget.AdhkarMorningWidgetReceiver
import com.focusstudy.poc.widget.MonazzemGlanceWidget
import com.focusstudy.poc.widget.PomodoroWidgetReceiver
import com.focusstudy.poc.widget.TasbeehWidgetReceiver
import com.focusstudy.poc.widget.TodayCompletionWidgetReceiver
import com.focusstudy.poc.widget.TodayTasksWidgetReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * Phase 4 emulator QA — reboot restore (run AFTER `adb reboot`).
 *
 * [WidgetQaTest] pins the 5 priority widgets; the emulator-qa workflow
 * then reboots the emulator and runs this test alone. A pinned widget
 * must still be registered with the AppWidgetManager AND with Glance
 * after the reboot — if either list is empty, the widget did not restore
 * and is reported as NOT done.
 *
 * This test pins nothing itself: if it runs without the pin step first,
 * it fails honestly instead of passing vacuously.
 */
@RunWith(AndroidJUnit4::class)
class WidgetRebootTest {

    private fun appContext(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun priorityWidgetsSurviveReboot() {
        val ctx = appContext()
        val appWidgetManager = AppWidgetManager.getInstance(ctx)
        val glanceManager = GlanceAppWidgetManager(ctx)
        val receivers = listOf(
            "tasbeeh" to TasbeehWidgetReceiver::class.java,
            "today-tasks" to TodayTasksWidgetReceiver::class.java,
            "today-completion" to TodayCompletionWidgetReceiver::class.java,
            "pomodoro" to PomodoroWidgetReceiver::class.java,
            "adhkar-morning" to AdhkarMorningWidgetReceiver::class.java
        )
        // Glance 1.2: getGlanceIds takes the widget CLASS, and all 45
        // widgets share one class — so the per-receiver check is the
        // platform AppWidget ids, and the Glance check is one overall
        // non-empty list for the shared class.
        val glanceIds = runBlocking { glanceManager.getGlanceIds(MonazzemGlanceWidget::class.java) }
        assertTrue(
            "no Glance ids at all after reboot (no widget restored)",
            glanceIds.isNotEmpty()
        )
        for ((id, receiver) in receivers) {
            val appWidgetIds = appWidgetManager.getAppWidgetIds(ComponentName(ctx, receiver))
            assertTrue(
                "widget $id: no AppWidget ids after reboot (not restored)",
                appWidgetIds.isNotEmpty()
            )
        }
    }
}
