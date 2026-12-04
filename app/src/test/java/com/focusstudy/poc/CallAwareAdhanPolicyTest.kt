package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * الأذان بعد انتهاء المكالمة: يبدأ فورًا داخل نافذته (10 دقائق من وقته المجدول)،
 * وبعدها إشعار خفيف فقط. الكشف عن المكالمة نفسه (AudioManager.mode) يحتاج هاتفًا حقيقيًا.
 */
class CallAwareAdhanPolicyTest {
    private val at = 1_000_000_000L
    private val minute = 60_000L

    @Test fun callEndingRightAfterAdhanTimePlaysNow() {
        assertEquals(AdhanAfterCall.PLAY_NOW, CallAwareAdhanPolicy.afterCall(at + 5_000L, at))
    }

    @Test fun callEndingAtTheLastSecondOfTheWindowStillPlays() {
        assertEquals(AdhanAfterCall.PLAY_NOW, CallAwareAdhanPolicy.afterCall(at + 10 * minute, at))
    }

    @Test fun callEndingAfterTheWindowOnlyNotifies() {
        assertEquals(AdhanAfterCall.NOTIFY_ONLY, CallAwareAdhanPolicy.afterCall(at + 10 * minute + 1L, at))
        assertEquals(AdhanAfterCall.NOTIFY_ONLY, CallAwareAdhanPolicy.afterCall(at + 45 * minute, at))
    }

    @Test fun callThatEndedBeforeTheAdhanTimeIsInsideTheWindow() {
        assertEquals(AdhanAfterCall.PLAY_NOW, CallAwareAdhanPolicy.afterCall(at - minute, at))
    }

    @Test fun windowIsTenMinutesAndPollIsOneSecond() {
        assertEquals(at + 10 * minute, CallAwareAdhanPolicy.windowEnd(at))
        assertEquals(1_000L, CallAwareAdhanPolicy.POLL_MILLIS)
    }

    @Test fun companionAlertsKeepTheirFifteenMinuteDeferral() {
        assertEquals(15 * minute, CallAwareAdhanPolicy.DEFER_INTERVAL_MILLIS)
    }
}
