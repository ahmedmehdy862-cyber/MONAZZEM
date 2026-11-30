package com.focusstudy.poc

import android.app.AlarmManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * v36 gate fix (run 46421241808): AppUpdateManager.schedule() runs on every
 * MainActivity.onCreate, and a plain setAndAllowWhileIdle() threw
 * IllegalStateException («Maximum limit of concurrent alarms 500 reached»)
 * once the uid was at the cap — the suite crashed at start after ~500
 * launches (QuranZoomScreenshotTest.quranZoomLight). schedule() now cancels
 * its own previous alarm first, so repeated calls leave exactly one pending
 * check alarm instead of one per launch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppUpdateManagerTest {

    private fun alarmManager(context: Context) =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @Test
    fun repeatedScheduleCallsLeaveExactlyOneAlarm() {
        val context = RuntimeEnvironment.getApplication()
        val shadow = shadowOf(alarmManager(context))
        repeat(10) { AppUpdateManager.schedule(context) }
        val alarms = shadow.scheduledAlarms
        assertEquals("repeated schedule() must not accumulate alarms", 1, alarms.size)
        // Behaviour unchanged: the single alarm still fires ~10 minutes out.
        val triggerIn = alarms[0].triggerAtMs - System.currentTimeMillis()
        assertTrue(
            "check alarm must fire ~10 minutes out, was ${triggerIn}ms",
            triggerIn in 9 * 60_000L..11 * 60_000L
        )
    }

    @Test
    fun scheduleReplacesRatherThanStacksAlarms() {
        val context = RuntimeEnvironment.getApplication()
        val shadow = shadowOf(alarmManager(context))
        AppUpdateManager.schedule(context)
        assertEquals(1, shadow.scheduledAlarms.size)
        AppUpdateManager.schedule(context)
        assertEquals(1, shadow.scheduledAlarms.size)
        AppUpdateManager.schedule(context)
        assertEquals(1, shadow.scheduledAlarms.size)
    }
}
