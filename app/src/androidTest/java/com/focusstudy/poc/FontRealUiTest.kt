package com.focusstudy.poc

import android.content.Context
import android.graphics.Typeface
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * مقارنة خطوط على الواجهة الحقيقية (بند ٣ من صوت أحمد 2026-12-05): هو ميله Rakkas
 * للعناوين، ويطلب مقارنته بـ Noto Kufi على شاشتين حقيقيتين (اليوم/مهامي)، وجسم النص
 * بـ Noto Kufi العادي مقابل Cairo الحالي. [FontPreviewTest] يرسم نصوصًا مجردة؛ هنا
 * الواجهة نفسها تُعرض بكل تركيبة عبر [FontTestOverrides] قبل إطلاق النشاط، وتُصدَّر
 * اللقطات إلى qa-screenshots مثل باقي الجولة. الخطوط في أصول الاختبار فقط.
 */
class FontRealUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var device: UiDevice
    private lateinit var shotDir: File
    private var scenario: ActivityScenario<MainActivity>? = null

    @After
    fun tearDown() {
        FontTestOverrides.heading = null
        FontTestOverrides.body = null
        runCatching { scenario?.close() }
        scenario = null
        runCatching {
            if (::shotDir.isInitialized) QaExport.exportDir(appContext(), shotDir)
        }
    }

    private fun appContext(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private fun log(line: String) {
        Log.i("FontRealUI", line)
    }

    private data class Combo(val tag: String, val headingAsset: String, val bodyAsset: String?)

    /** ملاحظة لأحمد في التقرير: body=null يعني Cairo الحالي. */
    private val combos = listOf(
        Combo("rakkas-cairo", "Rakkas.ttf", null),
        Combo("rakkas-kufi", "Rakkas.ttf", "NotoKufi-400.ttf"),
        Combo("kufi-cairo", "NotoKufi-700.ttf", null),
        Combo("kufi-kufi", "NotoKufi-700.ttf", "NotoKufi-400.ttf"),
    )

    private fun setPrefs() {
        appContext().getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .putString("student_name", "اختبار")
            .putString("theme_mode", "dark")
            .putString("bottom_tabs", "today,tasks,calendar,subjects,more")
            .putBoolean("companion_3d_enabled", false)
            .apply()
        PrivacyConsent.accept(appContext())
        GuidedTourPrefs.markSeen(appContext())
    }

    private fun dismissAnr() {
        runCatching { device.findObject(By.text("Wait"))?.click() }
    }

    private fun loadFamily(asset: String): androidx.compose.ui.text.font.FontFamily {
        val testCtx = InstrumentationRegistry.getInstrumentation().context
        val tf = Typeface.createFromAsset(testCtx.assets, "fontcandidates/$asset")
        return androidx.compose.ui.text.font.FontFamily(tf)
    }

    private fun shot(name: String) {
        dismissAnr()
        val file = File(shotDir, "$name.png")
        val ok = runCatching { device.takeScreenshot(file) }.getOrDefault(false)
        log("shot $name ok=$ok size=${if (file.exists()) file.length() else -1}")
    }

    private fun waitForHome(timeoutMs: Long = 60000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            dismissAnr()
            runCatching { device.findObject(By.text("نرتّب يومك معًا"))?.click() }
            val home = runCatching {
                composeRule.onAllNodesWithText("مهام اليوم").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false) || runCatching {
                device.wait(Until.hasObject(By.text("مهام اليوم")), 1500) != null
            }.getOrDefault(false)
            if (home) return
            Thread.sleep(1000)
        }
        log("HOME not reached")
    }

    @Test
    fun compareHeadingAndBodyFontsOnRealUi() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        shotDir = File(appContext().getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        runCatching { device.executeShellCommand("settings put global hide_error_dialogs 1") }
        runCatching { device.executeShellCommand("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS") }
        setPrefs()
        for (combo in combos) {
            FontTestOverrides.heading = loadFamily(combo.headingAsset)
            FontTestOverrides.body = combo.bodyAsset?.let { loadFamily(it) }
            runCatching { scenario?.close() }
            scenario = ActivityScenario.launch(MainActivity::class.java)
            composeRule.waitForIdle()
            Thread.sleep(1800)
            waitForHome()
            shot("font-${combo.tag}-today")
            // مهامي: عناوين قسم + بطاقات مهام بجسم النص.
            runCatching {
                device.wait(Until.hasObject(By.text("مهامي")), 8000)
                device.findObjects(By.text("مهامي")).lastOrNull()?.click()
            }
            Thread.sleep(1400)
            composeRule.waitForIdle()
            shot("font-${combo.tag}-tasks")
            runCatching { device.pressBack() }
            Thread.sleep(600)
            log("combo ${combo.tag} done")
        }
    }
}
