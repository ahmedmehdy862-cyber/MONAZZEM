package com.focusstudy.poc

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.focusstudy.poc.widget.AdhkarMorningWidgetReceiver
import com.focusstudy.poc.widget.GlanceWidgetUpdater
import com.focusstudy.poc.widget.MonazzemGlanceWidget
import com.focusstudy.poc.widget.PomodoroWidgetReceiver
import com.focusstudy.poc.widget.TasbeehWidgetReceiver
import com.focusstudy.poc.widget.TodayCompletionWidgetReceiver
import com.focusstudy.poc.widget.TodayTasksWidgetReceiver
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * Phase 4 emulator QA — pin step for the reboot check.
 *
 * WHY A SEPARATE INVOCATION: gradle's connectedDebugAndroidTest uninstalls
 * the app (and the test APK) at the end of EVERY invocation — proven by
 * run 46440491863: PACKAGE_REMOVED for com.focusstudy.poc right after the
 * widget invocation, and the dumpsys appwidget taken before `adb reboot`
 * showed zero MONAZZEM providers and zero hosted widgets
 * (NexusLauncher widgets.size=0). So widgets pinned by WidgetQaTest are
 * deleted long before the reboot test runs, and WidgetRebootTest can never
 * pass — the failure is a workflow artifact, not a widget restore bug.
 *
 * This class pins the same 5 priority widgets in its OWN invocation, which
 * the workflow runs with
 * -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true, so the
 * app stays installed, the widgets survive to the reboot, and
 * WidgetRebootTest (next invocation, plain reinstall with -r, which
 * preserves widget bindings) genuinely verifies restore-after-reboot.
 *
 * The pin helpers are copied verbatim from WidgetQaTest on purpose: that
 * class's tests are passing and must not be touched by a refactor.
 */
@RunWith(AndroidJUnit4::class)
class WidgetPinForRebootTest {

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
                life.logMood(today, 4)
            }
            val db = StudyDb.get(ctx)
            val today = LocalDate.now(AppTimeZone.zone(ctx)).toString()
            repeat(12) { db.tasbeehIncrement("subhanallah", today, 33) }
        }
    }

    /** Launches the app once so the DB + prefs exist, then leaves it. */
    private fun launchApp(theme: String) {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        setPrefs(theme)
        seedDataOnce()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        dismissSystemDialogs()
        waitForHome()
    }

    private fun homeVisible(): Boolean {
        if (runCatching {
                composeRule.onAllNodesWithText("اليوم").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)) return true
        return runCatching {
            device.wait(Until.hasObject(By.text("اليوم")), 2000)
        }.getOrDefault(false)
    }

    private fun dismissWelcome() {
        val viaCompose = runCatching {
            composeRule.onAllNodesWithText("نرتّب يومك معًا").onLast().performClick()
            true
        }.getOrDefault(false)
        if (viaCompose) return
        runCatching { device.click(device.displayWidth / 2, device.displayHeight / 2) }
    }

    /**
     * Home must be visible before we leave the app. The 0.35.0 welcome splash
     * is supposed to auto-advance after 1.2s, but under instrumentation it
     * sits there indefinitely — proven by the hierarchy dumps in run
     * 46391327348 (both APIs showed «أهلاً بك يا اختبار» 30s after launch).
     * Same proven pattern as DashboardQaTest.waitForHome: tap it away.
     */
    private fun waitForHome(timeoutMs: Long = 30000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var home = false
        while (System.currentTimeMillis() < deadline) {
            dismissSystemDialogs()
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
        if (!home) {
            runCatching { device.takeScreenshot(File(shotDir, "90-widget-launch-failed.png")) }
            runCatching { device.dumpWindowHierarchy(File(shotDir, "90-widget-launch-hierarchy.xml")) }
        }
        assertTrue("app home did not appear", home)
    }

    private fun dismissSystemDialogs() {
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
            if (device.hasObject(By.textContains("send you notifications"))) {
                device.findObject(By.text("Don't allow"))?.click()
                Thread.sleep(800)
            }
        }
    }

    /** Accepts the system «Add to Home screen» pin dialog (English or Arabic). */
    private fun acceptPinDialog(): Boolean {
        // The dialog's TITLE is «Add to Home screen» and is NOT clickable:
        // matching it by textContains and clicking it (the old code) just
        // taps the title and places nothing — run 46411470325 proved it
        // (5 «accepted» pins, empty home screen). Only click a CLICKABLE
        // node whose text is the Add button.
        val deadline = System.currentTimeMillis() + 30000
        while (System.currentTimeMillis() < deadline) {
            dismissSystemDialogs()
            val add = device.findObject(By.clickable(true).text("Add"))
                ?: device.findObject(By.clickable(true).text("إضافة"))
                ?: device.findObject(
                    By.clickable(true)
                        .text(java.util.regex.Pattern.compile("(?i)^add$"))
                )
                ?: runCatching {
                    // Last resort: the positive action sits bottom-right in
                    // the pin activity; Cancel sits bottom-left. Take the
                    // rightmost clickable node in the lower half.
                    device.findObjects(By.clickable(true))
                        .filter {
                            val b = it.visibleBounds
                            b.centerY() > device.displayHeight / 2 &&
                                it.text?.isNotBlank() == true
                        }
                        .maxByOrNull { it.visibleBounds.centerX() }
                }.getOrNull()
            if (add != null) {
                runCatching { add.click() }
                Thread.sleep(2500)
                return true
            }
            Thread.sleep(500)
        }
        runCatching { device.dumpWindowHierarchy(File(shotDir, "91-pin-dialog-missing.xml")) }
        return false
    }

    private fun pinWidget(
        receiver: Class<out androidx.glance.appwidget.GlanceAppWidgetReceiver>,
        widgetId: String
    ): Boolean {
        // Glance 1.2: requestPin takes the receiver + a preview widget
        // instance; it shows the system pin dialog, and acceptance is the
        // dialog's «Add» button (the same dialog the widget picker shows).
        // The Boolean return matters: false means the launcher refused the
        // request and no dialog will ever appear — fail fast, don't wait.
        val requested = runBlocking {
            runCatching {
                // Named arguments: both overloads have all-default params,
                // so positional nulls are ambiguous to the compiler.
                GlanceAppWidgetManager(appContext()).requestPinGlanceAppWidget(
                    receiver = receiver,
                    preview = MonazzemGlanceWidget(widgetId),
                    previewState = null,
                    successCallback = null
                )
            }.getOrDefault(false)
        }
        if (!requested) return false
        if (!acceptPinDialog()) return false
        // Round-4 gate fix (run 46469700001): the first Glance render is a
        // non-expedited SessionWorker, deferred while the app is
        // backgrounded — on cold API 30 it had still not landed after the
        // full 120 s poll, although the widgets were hosted with RemoteViews
        // by reboot time (and the same test passed in 35 s inside the suite
        // invocation). Kick the just-pinned widget now, while the app is
        // still foregrounded, so its session starts promptly instead of
        // waiting on the deferred worker. The assertion below is unchanged.
        runBlocking { GlanceWidgetUpdater.updateWidgetsNow(appContext(), widgetId) }
        return true
    }

    /** A short signature of the currently shown home page (launcher
     * package + first visible texts), for the sweep's end detection and
     * its per-page log. Two adjacent pages never share a signature while
     * they hold different widgets; identical signatures across a swipe
     * mean the swipe did not change the page (end of the launcher). */
    private fun homePageSignature(): String {
        val pkg = runCatching { device.currentPackageName }.getOrDefault("?") ?: "?"
        val texts = runCatching {
            device.findObjects(By.text(java.util.regex.Pattern.compile(".+")))
                .mapNotNull { it.text?.takeIf { t -> t.isNotBlank() } }
                .distinct().take(6)
        }.getOrDefault(emptyList())
        return "$pkg|${texts.joinToString(",")}"
    }

    /** True when the current page is the Google Discover feed, which is
     * an END page of the launcher: no widget page lies beyond it, and
     * swipes that start on the feed are swallowed by its horizontal
     * carousels, so a sweep stuck here can never page out of it. */
    private fun isDiscoverPage(signature: String): Boolean =
        signature.contains("Updates") || signature.contains("Turn on Discover")

    /** One sweep direction from the current page: checks every page it
     * visits for the text, stops at the end of the launcher (a swipe
     * that does not change the page signature) or at Discover, and logs
     * each visited page so the gate run proves which pages were checked.
     * Returns true as soon as the text is found (the device stays on
     * that page). */
    private fun sweepHomeForText(text: String, left: Boolean, maxPages: Int = 8): Boolean {
        var previousSignature: String? = null
        repeat(maxPages) { page ->
            if (device.hasObject(By.text(text))) return true
            if (device.hasObject(By.textContains(text))) return true
            val signature = homePageSignature()
            android.util.Log.d("WidgetHome", "home sweep dir=${if (left) "L" else "R"} page=$page sig=$signature")
            if (signature == previousSignature) return false
            if (isDiscoverPage(signature)) return false
            previousSignature = signature
            if (left) device.swipe(device.displayWidth * 4 / 5, device.displayHeight / 2, device.displayWidth / 5, device.displayHeight / 2, 10)
            else device.swipe(device.displayWidth / 5, device.displayHeight / 2, device.displayWidth * 4 / 5, device.displayHeight / 2, 10)
            Thread.sleep(800)
        }
        return device.hasObject(By.text(text)) || device.hasObject(By.textContains(text))
    }

    /** Looks for text on the home screen, sweeping every home page.
     * Round-6 (run 46496992184): the round-5 sweep (4 blind swipes
     * right to the leftmost page, then left across 5 pages) is PROVEN
     * to land on the wrong screen — the 95 dumps show API 30 stuck on
     * the Google Discover feed (the feed swallows the swipes, so the
     * leftward sweep never left it) and pages beyond the 5-page window
     * never visited. The replacement never assumes a direction or a
     * page count: pressHome resets to the launcher's default page,
     * then one pass sweeps finger-left (next pages) and a second pass
     * sweeps finger-right (previous pages), each stopping only at a
     * real end of the launcher (unchanged page signature) or at
     * Discover, with every visited page logged. Same assertion (the
     * text must be on a real home-screen page), full traversal. */
    private fun homeHasText(text: String): Boolean {
        device.pressHome()
        Thread.sleep(1200)
        // pressHome must land on the launcher, not on the app (a dialog
        // or a missed Home can leave the app in front): retry once.
        if (runCatching { device.currentPackageName }.getOrDefault(null) == "com.focusstudy.poc") {
            device.pressHome()
            Thread.sleep(1200)
        }
        if (sweepHomeForText(text, left = true)) return true
        device.pressHome()
        Thread.sleep(1200)
        if (sweepHomeForText(text, left = false)) return true
        return false
    }

    /**
     * First Glance render takes ~40 s+ on the emulator: the session worker
     * is a non-expedited JobScheduler job, deferred while the app is
     * backgrounded (run 46450322019: zero SessionWorker completions in the
     * pin leg, and the check ran only ~18 s after the pin — the widget
     * still showed its initial placeholder). Poll until the first real
     * render lands instead of checking once. Same assertion, longer wait —
     * the widget must still render. Same pattern as
     * WidgetQaTest.waitForHomeText.
     */
    private fun waitForHomeText(text: String, timeoutMs: Long = 120000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (homeHasText(text)) return true
        }
        return false
    }

    private fun shot(name: String) {
        dismissSystemDialogs()
        val file = File(shotDir, "$name.png")
        runCatching { device.takeScreenshot(file) }
        Thread.sleep(400)
    }

    @Test
    fun pinPriorityWidgetsForReboot() {
        launchApp("light")
        // The pin flow is the same system dialog the launcher's widget
        // picker shows; each pin must be accepted for the widget to land.
        // These pins are the ones WidgetRebootTest (next invocation, after
        // `adb reboot`) must still find — this invocation leaves the app
        // installed, so they survive to the reboot.
        assertTrue("tasbeeh pin failed", pinWidget(TasbeehWidgetReceiver::class.java, "tasbeeh"))
        assertTrue("today-tasks pin failed", pinWidget(TodayTasksWidgetReceiver::class.java, "today-tasks"))
        assertTrue("today-completion pin failed", pinWidget(TodayCompletionWidgetReceiver::class.java, "today-completion"))
        assertTrue("pomodoro pin failed", pinWidget(PomodoroWidgetReceiver::class.java, "pomodoro"))
        assertTrue("adhkar-morning pin failed", pinWidget(AdhkarMorningWidgetReceiver::class.java, "adhkar-morning"))
        device.pressHome()
        Thread.sleep(2000)
        val visible = waitForHomeText("عداد التسبيح")
        if (!visible) {
            runCatching { device.dumpWindowHierarchy(File(shotDir, "94-pin-visibility-failed.xml")) }
            shot("94-pin-visibility-failed")
        }
        assertTrue("tasbeeh widget not visible on home screen", visible)
        shot("widget-pinned-for-reboot")
    }
}
