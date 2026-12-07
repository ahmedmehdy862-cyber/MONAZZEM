package com.focusstudy.poc

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** اختبار تقليب المصحف المطبوع: السحب لليمين يفتح الصفحة التالية. */
@RunWith(AndroidJUnit4::class)
class MushafPageTurnTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var device: UiDevice
    private lateinit var shotDir: File
    private lateinit var logFile: File
    private var scenario: androidx.test.core.app.ActivityScenario<MainActivity>? = null

    @After
    fun tearDown() {
        runCatching { scenario?.close() }
        scenario = null
        runCatching { if (::shotDir.isInitialized) QaExport.exportDir(appContext(), shotDir) }
    }

    private fun appContext(): Context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun log(line: String) {
        Log.i("MushafTurnQA", line)
        runCatching { logFile.appendText(line + "\n") }
    }

    private fun shot(name: String) {
        val file = File(shotDir, "$name.png")
        val ok = runCatching { device.takeScreenshot(file) }.getOrDefault(false)
        log("shot $name ok=$ok")
    }

    private fun header(): String? = runCatching {
        device.findObjects(By.textContains("من ٦٠٤")).firstOrNull()?.text
    }.getOrNull()

    private fun waitHeader(page: String): Boolean =
        device.wait(Until.hasObject(By.textContains("صفحة $page من ٦٠٤")), 8000)

private fun setPrefs(theme: String, zoomLevel: Int = 100) {
        appContext().getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .putString("student_name", "اختبار")
            .putString("theme_mode", theme)
            .putString("bottom_tabs", "today,tasks,calendar,subjects,more")
            .putInt("quran_zoom_level", zoomLevel)
            .apply()
    }

    private fun seedDataOnce() {
        val ctx = appContext()
        runBlocking {
            val tasks = TaskRepository.get(ctx)
            if (tasks.tasks().isEmpty()) {
                val now = System.currentTimeMillis()
                val h = 3600_000L
                tasks.add(
                    title = "مراجعة درس الرياضيات",
                    plannedMinutes = 45,
                    blockedPackages = emptySet(),
                    dueAt = now + 2 * h,
                    priority = TaskPriority.HIGH,
                )
                val life = LifeRepository.get(ctx)
                val today = LocalDate.now().toString()
                val habitId = life.addHabit("قراءة ١٠ صفحات")
                life.setHabitDone(habitId, today, true)
                val wird = life.wirdSettings()
                life.logWird(today, wird.pagesPerDay, wird.surah)
                life.logMood(today, 4)
                log("seeded demo data")
            } else {
                log("seed skipped: tasks already present")
            }
        }
    }

    private fun launch(theme: String, zoomLevel: Int = QuranZoom.DEFAULT_LEVEL) {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        logFile = File(shotDir, "qa-log.txt")
        setPrefs(theme, zoomLevel)
        seedDataOnce()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        log("launched MainActivity theme=$theme zoom=$zoomLevel")
    }

    private fun relaunchKeepPrefs() {
        runCatching { scenario?.close() }
        scenario = null
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        log("relaunched without touching prefs")
    }

        private fun clickText(label: String) {
        val clicked = runCatching {
            device.wait(Until.hasObject(By.text(label)), 10000)
            val target = device.findObjects(By.text(label)).lastOrNull()
            if (target != null) {
                target.click()
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!clicked) {
            runCatching {
                composeRule.onAllNodesWithText(label).onLast().performClick()
            }
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
    }

    private fun scrollSheetTo(label: String, maxSwipes: Int = 12): Boolean {
        repeat(maxSwipes) {
            val found = runCatching {
                device.wait(Until.hasObject(By.text(label)), 1500)
            }.getOrDefault(false)
            if (found) return true
            device.swipe(540, 1500, 540, 800, 20)
            Thread.sleep(500)
            composeRule.waitForIdle()
        }
        return runCatching {
            device.wait(Until.hasObject(By.text(label)), 1500)
        }.getOrDefault(false)
    }

    private fun openSection(title: String) {
        clickText("الأقسام")
        val sheetOpen = runCatching {
            device.wait(Until.hasObject(By.text("كل الأقسام")), 10000)
        }.getOrDefault(false)
        log("SHEET CHECK after [الأقسام]: open=$sheetOpen")
        val visible = scrollSheetTo(title)
        log("SHEET SCROLL [$title]: visible=$visible")
        clickText(title)
        val arrived = runCatching {
            device.wait(Until.hasObject(By.text("رجوع")), 10000)
        }.getOrDefault(false)
        log("NAV CHECK [$title]: arrived=$arrived")
    }

    /** النقر على زرّي الزوم «−» / «+» في صف الزوم أعلى نص المصحف. */
    private fun zoomTap(label: String, times: Int) {
        repeat(times) {
            clickText(label)
            Thread.sleep(400)
        }
        composeRule.waitForIdle()
    }

    // التطبيق يعرض النسبة بأرقام غربية («حجم الخط 100٪») اتساقًا مع ترويسة
    // القارئ («صفحة 4 من 604») — لا بأرقام مشرقية؛ توقّع الأرقام الغربية.
    // الكشف عبر UiAutomator أولًا ثم دلالات Compose: التسمية نص داخل
    // صف أزرار، وشجرة الوصول على API 34 لا تراها دائمًا رغم ظهورها في
    // اللقطات (مثبت: found=false للملصق الافتراضي 100٪ في تشغيل البوابة
    // 45951038278 بينما اللقطة تظهره) — نفس نمط «اليوم» في waitForHome.
    private fun assertZoomLabel(percentDigits: String) {
        val label = "حجم الخط $percentDigits٪"
        val found = device.wait(Until.hasObject(By.text(label)), 5000) ||
            runCatching {
                composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        log("ZOOM LABEL [$label]: found=$found")
        assertTrue("zoom label [$label] must be visible", found)
    }

    @Test
    fun swipeRightTurnsToNextPage() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        logFile = File(shotDir, "qa-log.txt")
        setPrefs("light")
        PrivacyConsent.accept(ctx)
        GuidedTourPrefs.markSeen(ctx)
        MushafPrefs.saveImageMode(ctx, true)
        MushafPrefs.savePage(ctx, 10)
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        // المحاكي بطيء: نغلق نافذة «لا يستجيب» ونتخطى الترحيب وننتظر ظهور شريط الأقسام.
        var homeReady = false
        repeat(30) {
            if (homeReady) return@repeat
            runCatching { device.findObject(By.text("Wait"))?.click() }
            if (device.hasObject(By.text("الأقسام"))) { homeReady = true; return@repeat }
            if (device.hasObject(By.textContains("اضغط في أي مكان"))) device.click(device.displayWidth / 2, device.displayHeight / 2)
            Thread.sleep(1500)
        }
        log("home ready: $homeReady")
        Thread.sleep(2000)
        clickText("الأقسام")
        device.wait(Until.hasObject(By.text("كل الأقسام")), 30000)
        val visible = scrollSheetTo("المصحف")
        log("sheet item visible: $visible")
        clickText("المصحف")
        val opened = device.wait(Until.hasObject(By.textContains("من ٦٠٤")), 40000)
        log("mushaf header appeared: $opened")
        log("header at open: " + header())
        shot("mushaf-turn-0-open")
        val w = device.displayWidth
        val h = device.displayHeight
        val startPage = header()
        // سحب من اليسار إلى اليمين = الصفحة التالية في المصحف.
        device.swipe((w * 0.25).toInt(), h / 2, (w * 0.8).toInt(), h / 2, 25)
        Thread.sleep(1200)
        val after = header()
        log("after swipe right: " + after)
        shot("mushaf-turn-1-after-right")
        device.swipe((w * 0.8).toInt(), h / 2, (w * 0.25).toInt(), h / 2, 25)
        Thread.sleep(1200)
        val back = header()
        log("after swipe left: " + back)
        shot("mushaf-turn-2-after-left")
        assertTrue("start header: $startPage", startPage != null && startPage.contains("١٠"))
        assertTrue("swipe right must go to 11, got: $after", after != null && after.contains("صفحة ١١ "))
        assertTrue("swipe left must return to 10, got: $back", back != null && back.contains("صفحة ١٠ "))
    }
}
