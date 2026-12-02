package com.focusstudy.poc

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The store lives in SharedPreferences, so this runs under Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OpenHourStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun clear() {
        context.getSharedPreferences("open_hours", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun recordCapsAtSixtyAndSkipsRepeatHour() {
        clear()
        repeat(70) { OpenHourStore.record(context, it % 24) }
        OpenHourStore.record(context, 5)
        OpenHourStore.record(context, 5)
        val hours = OpenHourStore.hours(context)
        assertEquals(60, hours.size)
        assertEquals(listOf(5), hours.takeLast(1))
    }

    @Test fun adjustedHourAnchorsFirstThenLearnsOneStep() {
        clear()
        repeat(4) {
            OpenHourStore.record(context, 9)
            OpenHourStore.record(context, 10)
        }
        assertEquals(8, OpenHourStore.adjustedHour(context, 8, morning = true))
        assertEquals(9, OpenHourStore.adjustedHour(context, 8, morning = true))
    }

    @Test fun pickingANewHourResetsTheLearning() {
        clear()
        repeat(4) {
            OpenHourStore.record(context, 9)
            OpenHourStore.record(context, 10)
        }
        OpenHourStore.adjustedHour(context, 8, morning = true)
        OpenHourStore.adjustedHour(context, 8, morning = true)
        assertEquals(7, OpenHourStore.adjustedHour(context, 7, morning = true))
    }
}
