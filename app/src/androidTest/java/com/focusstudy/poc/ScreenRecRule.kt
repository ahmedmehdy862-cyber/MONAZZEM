package com.focusstudy.poc

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Records the emulator screen while a test runs (adb screenrecord through
 * UiAutomator's shell), into Download/qa-screenshots/rec-<test>.mp4 so the
 * CI step that pulls that folder picks it up. Best effort: a recording
 * failure never fails a test.
 */
class ScreenRecRule : TestWatcher() {
    private var thread: Thread? = null
    private var path: String = ""

    override fun starting(description: Description) {
        runCatching {
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.executeShellCommand("mkdir -p /sdcard/Download/qa-screenshots")
            path = "/sdcard/Download/qa-screenshots/rec-${description.methodName}.mp4"
            thread = Thread {
                runCatching {
                    device.executeShellCommand("screenrecord --time-limit 170 --bit-rate 6000000 $path")
                }
            }.also { it.isDaemon = true; it.start() }
            Thread.sleep(1500)
        }
    }

    override fun finished(description: Description) {
        runCatching {
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            Thread.sleep(1000)
            device.executeShellCommand("pkill -2 screenrecord")
            thread?.join(8000)
            Thread.sleep(1500)
        }
    }
}
