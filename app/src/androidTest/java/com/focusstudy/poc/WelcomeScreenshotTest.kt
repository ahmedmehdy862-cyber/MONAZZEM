package com.focusstudy.poc

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Welcome-screen screenshot on a real emulator: first launch (onboarding not
 * completed) shows the welcome scene — mosque silhouette + calm evening sky +
 * legibility veil — with the setup header, the first step («ما اسمك؟») and the
 * «متابعة» action readable. Light theme: the lightest sky, the hardest case
 * for the dark texts. No other step is exercised; the screen's behaviour is
 * unchanged, only its background.
 */
@RunWith(AndroidJUnit4::class)
class WelcomeScreenshotTest {

    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var shotDir: File

    @After
    fun tearDown() {
        runCatching { scenario?.close() }
        scenario = null
        runCatching {
            if (::shotDir.isInitialized) QaExport.exportDir(appContext(), shotDir)
        }
        // Leave onboarding completed so later tests / the app are not stuck on setup.
        appContext().getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit().putBoolean("onboarding_completed", true).apply()
    }

    private fun appContext(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun welcomeScreenLight() {
        val ctx = appContext()
        ctx.getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", false)
            .putString("theme_mode", "light")
            .apply()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        assertTrue(
            "welcome first step «ما اسمك؟» not visible",
            device.wait(Until.hasObject(By.text("ما اسمك؟")), 15000)
        )
        assertTrue(
            "welcome header «مُنظِّم» not visible",
            device.hasObject(By.text("مُنظِّم"))
        )
        Thread.sleep(1000)
        val shot = File(shotDir, "welcome-light.png")
        val shotOk = runCatching { device.takeScreenshot(shot) }.getOrDefault(false)
        assertTrue("welcome screenshot failed", shotOk && shot.exists() && shot.length() > 0)
        assertTrue("continue button «متابعة» missing", device.hasObject(By.text("متابعة")))
    }
}
