package com.focusstudy.poc

import android.app.AlarmManager
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * انحدار حدّ الـ 500 منبّه (تشغيلا 46412828824 و46421241808):
 * كان `schedule()` يجدول منبّهًا جديدًا عند كل إقلاع دون إلغاء
 * القديم، فتراكمت المنبّهات حتى قتل النظام العملية عند الإقلاع
 * (`Maximum limit of concurrent alarms 500 reached` في
 * `AppUpdateManager.schedule` عند `setAndAllowWhileIdle`).
 * الإصلاح: إلغاء قبل الجدولة. هذه الاختبارات تثبت أن الاستدعاءات
 * المتكررة لا تتراكم — يبقى منبّه واحد فقط مهما تكرر الإقلاع.
 * سلوك فحص التحديثات نفسه لم يتغير.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppUpdateManagerTest {

    private lateinit var context: Context
    private lateinit var alarmManager: AlarmManager

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    }

    @Test
    fun repeatedScheduleKeepsOnlyOneAlarm() {
        // خمس عمليات إقلاع متتالية — كما في جلسة اختبار طويلة.
        repeat(5) { AppUpdateManager.schedule(context) }
        val scheduled = shadowOf(alarmManager).scheduledAlarms
        assertEquals(
            "repeated schedule() must not accumulate alarms (500-alarm cap regression)",
            1, scheduled.size
        )
        assertTrue(
            "the remaining alarm must be the update check (RTC_WAKEUP)",
            scheduled[0].type == AlarmManager.RTC_WAKEUP
        )
    }

    @Test
    fun repeatedDispatchKeepsOnlyOneAlarm() {
        // الفحص المجدول يعيد الجدولة أيضًا — بلا إلغاء يتراكم كذلك.
        // check() يعود Offline فورًا تحت Robolectric (لا شبكة نشطة)،
        // فلا يلمس الشبكة؛ الجدولة وحدها هي ما يُختبَر هنا.
        runBlocking {
            repeat(3) { AppUpdateManager.dispatchScheduledCheck(context) }
        }
        assertEquals(
            "repeated dispatchScheduledCheck() must not accumulate alarms",
            1, shadowOf(alarmManager).scheduledAlarms.size
        )
    }

    @Test
    fun scheduleAfterDispatchStillKeepsOneAlarm() {
        runBlocking { AppUpdateManager.dispatchScheduledCheck(context) }
        repeat(3) { AppUpdateManager.schedule(context) }
        assertEquals(
            "schedule() after a dispatched check must replace, not add, the alarm",
            1, shadowOf(alarmManager).scheduledAlarms.size
        )
    }
}
