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
        // Platform ids first: if the launcher lost the widgets themselves,
        // that is the failure (and the Glance check below is meaningless).
        for ((id, receiver) in receivers) {
            val appWidgetIds = appWidgetManager.getAppWidgetIds(ComponentName(ctx, receiver))
            android.util.Log.i("WidgetRebootTest", "widget $id: ${appWidgetIds.size} AppWidget ids after reboot")
            assertTrue(
                "widget $id: no AppWidget ids after reboot (not restored)",
                appWidgetIds.isNotEmpty()
            )
        }
        // Glance 1.2: getGlanceIds takes the widget CLASS, and all 45
        // widgets share one class. The registry is written by the
        // receivers' onUpdate, which the system replays after boot — but
        // Glance may defer it through a worker, so the mapping can lag
        // behind the platform restore (run 46421241808: platform ids were
        // never even checked because this failed first). Poll up to 60s.
        val deadline = System.currentTimeMillis() + 60000
        var glanceIds = runBlocking { glanceManager.getGlanceIds(MonazzemGlanceWidget::class.java) }
        while (glanceIds.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(5000)
            glanceIds = runBlocking { glanceManager.getGlanceIds(MonazzemGlanceWidget::class.java) }
        }
        android.util.Log.i("WidgetRebootTest", "Glance ids after reboot: ${glanceIds.size}")
        assertTrue(
            "no Glance ids at all after reboot (no widget restored)",
            glanceIds.isNotEmpty()
        )
    }
}
