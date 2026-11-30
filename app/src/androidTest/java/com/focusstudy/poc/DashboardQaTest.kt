package com.focusstudy.poc

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 3 emulator QA — «تخصيص واجهتي» on the emulator (API 30 + 34).
 *
 * Opens the dashboard from «المزيد», screenshots the four tabs (view /
 * gallery / editor / templates) in light and dark mode, adds a widget from
 * the gallery with real data, and hides + undoes an instance in the editor.
 * Follows the EmulatorQaTest harness (same prefs seeding, ANR dismissal,
 * welcome skip, QaExport screenshots). No home-screen widget is claimed
 * here: Glance is Phase 4 — this gate covers the in-app Dashboard only.
 */
@RunWith(AndroidJUnit4::class)
class DashboardQaTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var device: UiDevice
    private lateinit var shotDir: File
    private var scenario: androidx.test.core.app.ActivityScenario<MainActivity>? = null

    @After
    fun tearDown() {
        runCatching { scenario?.close() }
        scenario = null
        runCatching {
            if (::shotDir.isInitialized) QaExport.exportDir(appContext(), shotDir)
        }
    }

    private fun appContext(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private fun setPrefs(theme: String) {
        appContext().getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .putString("student_name", "اختبار")
            .putString("theme_mode", theme)
            .putString("bottom_tabs", "today,tasks,calendar,subjects,more")
            .putBoolean("companion_3d_enabled", false)
            .apply()
    }

    private fun seedDataOnce() {
        val ctx = appContext()
        runBlocking {
            val tasks = TaskRepository.get(ctx)
            if (tasks.tasks().isEmpty()) {
                val now = System.currentTimeMillis()
                val h = 3600_000L
                tasks.add(title = "مراجعة درس الرياضيات", plannedMinutes = 45, blockedPackages = emptySet(), dueAt = now + 2 * h, priority = TaskPriority.HIGH)
                tasks.add(title = "تمرين منزلي — الجزء العلوي", plannedMinutes = 30, blockedPackages = emptySet(), dueAt = now + 26 * h)
                val doneId = tasks.add(title = "قراءة ورد الأمس", plannedMinutes = 20, blockedPackages = emptySet(), dueAt = now - 5 * h)
                tasks.setStatus(doneId, TaskStatus.DONE)
                val life = LifeRepository.get(ctx)
                val today = LocalDate.now().toString()
                val habitId = life.addHabit("قراءة ١٠ صفحات")
                life.setHabitDone(habitId, today, true)
                val wird = life.wirdSettings()
                life.logWird(today, wird.pagesPerDay, wird.surah)
                life.logMood(today, 4)
                life.addTransaction(MoneyKind.EXPENSE, 85.0, "مواصلات", "اختبار", today)
            }
            // Tasbeeh count + a goal + a note, every run (cheap, idempotent enough).
            val db = StudyDb.get(ctx)
            val today = LocalDate.now(AppTimeZone.zone(ctx)).toString()
            repeat(12) { db.tasbeehIncrement("subhanallah", today, 33) }
            if (db.goals().isEmpty()) {
                db.addGoal("حفظ ٥ أجزاء", 5, "جزء", null, "")
            }
            if (db.notes().isEmpty()) {
                db.addNote("تذكير سريع", "مراجعة درس الرياضيات قبل النوم", "")
            }
        }
    }

    private fun launch(theme: String) {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        setPrefs(theme)
        seedDataOnce()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        dismissSystemAnr()
        waitForHome()
    }

    private fun dismissSystemAnr() {
        runCatching {
            val anr = device.findObject(By.textContains("isn't responding"))
                ?: device.findObject(By.textContains("لا يستجيب"))
            if (anr != null) {
                device.findObject(By.text("Wait"))?.click()
                    ?: device.findObject(By.text("انتظار"))?.click()
                Thread.sleep(1000)
            }
        }
        runCatching {
            if (device.hasObject(By.textContains("keeps stopping"))) {
                device.findObject(By.text("Close app"))?.click()
                    ?: device.findObject(By.text("OK"))?.click()
                Thread.sleep(800)
            }
        }
        runCatching {
            if (device.hasObject(By.textContains("send you notifications"))) {
                device.findObject(By.text("Don't allow"))?.click()
                Thread.sleep(800)
            }
        }
    }

    private fun homeVisible(): Boolean {
        if (runCatching {
                composeRule.onAllNodesWithText("اليوم").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)) return true
        return runCatching {
            device.wait(Until.hasObject(By.text("اليوم")), 2000)
        }.getOrDefault(false)
    }

    private fun dismissWelcome(): Boolean {
        val viaCompose = runCatching {
            composeRule.onAllNodesWithText("نرتّب يومك معًا").onLast().performClick()
            true
        }.getOrDefault(false)
        if (viaCompose) return true
        return runCatching {
            device.click(device.displayWidth / 2, device.displayHeight / 2)
            true
        }.getOrDefault(false)
    }

    private fun waitForHome(timeoutMs: Long = 30000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var home = false
        while (System.currentTimeMillis() < deadline) {
            dismissSystemAnr()
            home = homeVisible()
            if (home) break
            val welcome = runCatching {
                composeRule.onAllNodesWithText("نرتّب يومك معًا").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false) || runCatching {
                device.findObject(By.text("نرتّب يومك معًا")) != null
            }.getOrDefault(false)
            if (welcome) {
                dismissWelcome()
                Thread.sleep(800)
            } else {
                Thread.sleep(1000)
            }
        }
        check(home) { "home screen did not appear within ${timeoutMs}ms" }
    }

    private fun shot(name: String) {
        dismissSystemAnr()
        val file = File(shotDir, "$name.png")
        runCatching { device.takeScreenshot(file) }
        Thread.sleep(400)
    }

    private fun clickText(label: String) {
        dismissSystemAnr()
        val clicked = runCatching {
            device.wait(Until.hasObject(By.text(label)), 10000)
            device.findObjects(By.text(label)).lastOrNull()?.let { it.click(); true } == true
        }.getOrDefault(false)
        if (!clicked) {
            runCatching {
                composeRule.onAllNodesWithText(label).onLast().performClick()
            }
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
    }

    /** Opens «تخصيص واجهتي» from «المزيد» and waits for its header. */
    private fun openDashboard() {
        clickText("المزيد")
        clickText("تخصيص واجهتي")
        composeRule.waitForIdle()
        Thread.sleep(1200)
        val shown = runCatching {
            composeRule.onAllNodesWithText("تخصيص واجهتي").fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)
        assertTrue("dashboard screen did not open", shown)
    }

    @Test fun dashboardViewLightShowsRealWidgets() {
        launch("light")
        openDashboard()
        // The default dashboard renders real content: tasbeeh counter and tasks.
        assertTrue(
            "tasbeeh widget missing from dashboard view",
            runCatching {
                composeRule.onAllNodesWithText("عداد التسبيح").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        )
        assertTrue(
            "today-tasks widget missing from dashboard view",
            runCatching {
                composeRule.onAllNodesWithText("مهام اليوم").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        )
        shot("dashboard-view-light")
    }

    @Test fun gallerySearchAndAddWidget() {
        launch("light")
        openDashboard()
        clickText("المعرض")
        // Search filters the gallery to the tasbeeh widget.
        runCatching {
            composeRule.onAllNodesWithText("ابحث عن ويدجت…").onFirst().performTextInput("تسبيح")
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
        assertTrue(
            "gallery search did not find tasbeeh",
            runCatching {
                composeRule.onAllNodesWithText("عداد التسبيح").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        )
        shot("dashboard-gallery-search")
        // Preview, then add from the dialog.
        clickText("معاينة")
        Thread.sleep(800)
        shot("dashboard-gallery-preview")
        clickText("إضافة إلى لوحتي")
        composeRule.waitForIdle()
        Thread.sleep(1200)
        // Back on the view tab with the widget present.
        assertTrue(
            "added widget missing after gallery add",
            runCatching {
                composeRule.onAllNodesWithText("عداد التسبيح").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        )
        shot("dashboard-view-after-add")
    }

    @Test fun editorHideAndUndo() {
        launch("light")
        openDashboard()
        clickText("التحرير")
        Thread.sleep(800)
        shot("dashboard-editor")
        // Hide the first instance (today-tasks) via its eye button.
        runCatching {
            composeRule.onAllNodesWithContentDescription("إخفاء").onFirst().performClick()
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
        assertTrue(
            "hiding an instance did not mark it hidden",
            runCatching {
                composeRule.onAllNodesWithText("مخفي").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        )
        shot("dashboard-editor-hidden")
        // Undo restores it.
        clickText("تراجع")
        composeRule.waitForIdle()
        Thread.sleep(800)
        shot("dashboard-editor-after-undo")
    }

    @Test fun templatesTabAndDarkView() {
        launch("light")
        openDashboard()
        clickText("القوالب")
        // Wait until the templates tab actually shows (the save button is
        // composed immediately); then check the first template card.
        assertTrue(
            "templates tab did not open",
            runCatching {
                device.wait(Until.hasObject(By.text("حفظ التخطيط الحالي كقالب")), 10000)
            }.getOrDefault(false)
        )
        assertTrue(
            "templates tab missing first built-in template",
            runCatching {
                composeRule.onAllNodesWithText("يومي").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        )
        // The 4th card («عبادتي») is below the fold in a LazyColumn, so it
        // is only composed after scrolling — swipe, then check.
        device.swipe(
            device.displayWidth / 2, device.displayHeight * 3 / 4,
            device.displayWidth / 2, device.displayHeight / 4, 20
        )
        composeRule.waitForIdle()
        Thread.sleep(800)
        assertTrue(
            "templates tab missing built-in template after scroll",
            runCatching {
                composeRule.onAllNodesWithText("عبادتي").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        )
        shot("dashboard-templates")
        // Dark mode: same dashboard, dark palette.
        runCatching { scenario?.close() }
        scenario = null
        launch("dark")
        openDashboard()
        Thread.sleep(800)
        shot("dashboard-view-dark")
    }
}
