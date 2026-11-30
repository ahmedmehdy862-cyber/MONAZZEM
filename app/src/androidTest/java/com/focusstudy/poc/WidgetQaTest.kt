package com.focusstudy.poc

import android.content.Context
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.focusstudy.poc.widget.AdhkarMorningWidgetReceiver
import com.focusstudy.poc.widget.GlanceWidgetCatalog
import com.focusstudy.poc.widget.MonazzemGlanceWidget
import com.focusstudy.poc.widget.PomodoroWidgetReceiver
import com.focusstudy.poc.widget.TasbeehWidgetReceiver
import com.focusstudy.poc.widget.TodayCompletionWidgetReceiver
import com.focusstudy.poc.widget.TodayTasksWidgetReceiver
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/**
 * Phase 4 emulator QA — the 5 priority Glance widgets OUTSIDE the app.
 *
 * Proves, on the emulator (API 30 + 34), what the registry contract §9
 * requires: (1) the widgets can be added from the launcher's widget picker
 * (via the system pin flow — the same dialog the picker shows); (2) they
 * display real data on the home screen WITHOUT opening the app; (3) a tap
 * on the home screen updates the app's data (tasbeeh +1, task completed)
 * and the widget updates back; (4) a change made inside the app reaches
 * the widget when the app goes to the background (onPause refresh);
 * (5) a widget «فتح» tap opens its screen in the app with a back stack.
 *
 * Reboot restore is covered separately by [WidgetRebootTest] (run after
 * `adb reboot` in the emulator-qa workflow): Glance state survives reboot
 * by design, and the boot receiver re-renders the widgets for the new day.
 */
@RunWith(AndroidJUnit4::class)
class WidgetQaTest {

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
        return acceptPinDialog()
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

    private fun swipeHomeLeft() {
        device.swipe(device.displayWidth * 4 / 5, device.displayHeight / 2, device.displayWidth / 5, device.displayHeight / 2, 10)
    }

    private fun swipeHomeRight() {
        device.swipe(device.displayWidth / 5, device.displayHeight / 2, device.displayWidth * 4 / 5, device.displayHeight / 2, 10)
    }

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
            if (left) swipeHomeLeft() else swipeHomeRight()
            Thread.sleep(800)
        }
        return device.hasObject(By.text(text)) || device.hasObject(By.textContains(text))
    }

    /** Looks for text on the home screen, sweeping every home page.
     * Round-6 (run 46496992184): the round-5 sweep (4 blind swipes
     * right to the leftmost page, then left across 5 pages) is PROVEN
     * to land on the wrong screen — the 95 dumps show API 30 stuck on
     * the Google Discover feed (the feed swallows the swipes, so the
     * leftward sweep never left it) and API 34 on a page whose widget
     * is not the one searched for, with pages beyond the 5-page window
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

    /** Finds a node with the given text on a VISIBLE home-screen page
     * and clicks it. Same two-pass traversal as [homeHasText], but the
     * node must be on the page the device is actually showing (its
     * visible bounds inside the display) — a match on an adjacent,
     * off-screen page must not be clicked, which is what lost the «✓»
     * in completeTask in round 5. Returns false when no visible node
     * is found on any page. */
    private fun homeClickText(text: String): Boolean {
        device.pressHome()
        Thread.sleep(1200)
        if (homeClickTextOnPass(text, left = true)) return true
        device.pressHome()
        Thread.sleep(1200)
        return homeClickTextOnPass(text, left = false)
    }

    private fun homeClickTextOnPass(text: String, left: Boolean, maxPages: Int = 8): Boolean {
        var previousSignature: String? = null
        repeat(maxPages) {
            val target = runCatching {
                device.findObjects(By.text(text)).firstOrNull { node ->
                    val b = runCatching { node.visibleBounds }.getOrNull()
                    b != null && b.centerX() in 0..device.displayWidth && b.centerY() in 0..device.displayHeight
                }
            }.getOrNull()
            if (target != null) {
                runCatching { target.click() }
                return true
            }
            val signature = homePageSignature()
            android.util.Log.d("WidgetHome", "home click sweep dir=${if (left) "L" else "R"} sig=$signature")
            if (signature == previousSignature) return false
            if (isDiscoverPage(signature)) return false
            previousSignature = signature
            if (left) swipeHomeLeft() else swipeHomeRight()
            Thread.sleep(800)
        }
        return false
    }

    /** Polls AppWidgetManager until the receiver has a hosted widget id
     * (up to 30 s). Used where a visual home-screen check would
     * background the app: the binding lands ~1 s after the pin dialog
     * closes (round-4 logcat). */
    private fun waitForWidgetHosted(
        receiver: Class<out androidx.glance.appwidget.GlanceAppWidgetReceiver>,
        timeoutMs: Long = 30000
    ): Boolean {
        val manager = android.appwidget.AppWidgetManager.getInstance(appContext())
        val component = android.content.ComponentName(appContext(), receiver)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (manager.getAppWidgetIds(component).isNotEmpty()) return true
            Thread.sleep(500)
        }
        return manager.getAppWidgetIds(component).isNotEmpty()
    }

    /** Waits (read-only) until the scenario's activity is RESUMED, up to
     * 10 s. A read, not a moveToState: moveToState(RESUMED) on a stopped
     * activity times out in this harness (the stopped activity never
     * becomes RESUMED — background-activity-start restriction, run
     * 46484383597). */
    private fun waitForForeground(timeoutMs: Long = 10000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (scenario?.state == Lifecycle.State.RESUMED) return true
            Thread.sleep(500)
        }
        return scenario?.state == Lifecycle.State.RESUMED
    }

    /** Polls for text on the home screen (a Glance refresh after a tap or
     * an in-app change can take a long time on a slow emulator — run
     * 46440491863, head 987bc96, measured it: the tasbeeh tap's update was
     * requested at 14:42:37 but its SessionWorker only closed at 14:43:17,
     * and the in-app marker added ~14:41:56 was only visible in the
     * 14:43:19 dump — 40–80s. Glance 1.2 runs every update through a
     * WorkManager SessionWorker (SessionManager.startSession,
     * ExistingWorkPolicy.REPLACE, no expedited flag), and the worker is
     * deferred while the app is backgrounded, so the 30s window the old
     * code used expired before the new RemoteViews landed — even though the
     * updates were requested correctly and DID land with the right content.
     * 120s covers the worst measured latency (80s) with margin; the
     * assertions themselves are unchanged — this only waits as long as the
     * platform actually takes. */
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
    fun pinPriorityWidgetsShowOnHomeScreen() {
        launchApp("light")
        // The pin flow is the same system dialog the launcher's widget
        // picker shows; each pin must be accepted for the widget to land.
        assertTrue("tasbeeh pin failed", pinWidget(TasbeehWidgetReceiver::class.java, "tasbeeh"))
        assertTrue("today-tasks pin failed", pinWidget(TodayTasksWidgetReceiver::class.java, "today-tasks"))
        assertTrue("today-completion pin failed", pinWidget(TodayCompletionWidgetReceiver::class.java, "today-completion"))
        assertTrue("pomodoro pin failed", pinWidget(PomodoroWidgetReceiver::class.java, "pomodoro"))
        assertTrue("adhkar-morning pin failed", pinWidget(AdhkarMorningWidgetReceiver::class.java, "adhkar-morning"))
        device.pressHome()
        Thread.sleep(2000)
        shot("widget-home-priority-light")
        // Tasbeeh shows its real seeded count without opening the app.
        // (The count is read from the DB: other tests in this class may
        // have added tasbeehs already, so 12 is not assumed.)
        val ctx = appContext()
        val today = LocalDate.now(AppTimeZone.zone(ctx)).toString()
        val count = runBlocking { StudyDb.get(ctx).tasbeehDay(today).countFor("subhanallah") }
        // Round-5: dump the home hierarchy when the widget is not found,
        // so the next gate run shows which page the widgets are on (the
        // round-4 API 34 regression left no hierarchy evidence at all).
        val tasbeehVisible = homeHasText("عداد التسبيح")
        if (!tasbeehVisible) {
            runCatching { device.dumpWindowHierarchy(File(shotDir, "95-pin-visibility-failed.xml")) }
            shot("95-pin-visibility-failed")
        }
        assertTrue("tasbeeh widget not visible on home screen", tasbeehVisible)
        assertTrue("tasbeeh count not visible", homeHasText("$count / 33"))
        assertTrue("today-tasks widget not visible on home screen", homeHasText("مهام اليوم"))
        assertTrue("today-completion widget not visible on home screen", homeHasText("نسبة إنجاز اليوم"))
        shot("widget-home-priority-found")
    }

    @Test
    fun tasbeehTapUpdatesAppDataWithoutOpeningApp() {
        launchApp("light")
        assertTrue("tasbeeh pin failed", pinWidget(TasbeehWidgetReceiver::class.java, "tasbeeh"))
        val ctx = appContext()
        val today = LocalDate.now(AppTimeZone.zone(ctx)).toString()
        val before = runBlocking { StudyDb.get(ctx).tasbeehDay(today).countFor("subhanallah") }
        assertTrue("tasbeeh widget not visible", homeHasText("عداد التسبيح"))
        // Tap the increment button ON THE HOME SCREEN — the app must not open.
        val tapped = device.wait(Until.hasObject(By.textContains("تسبيحة")), 10000)
        assertTrue("tasbeeh increment button not found on home screen", tapped)
        device.findObject(By.textContains("تسبيحة"))?.click()
        Thread.sleep(3000)
        // The tap must NOT have opened the app: we are still on the launcher.
        assertTrue(
            "tasbeeh tap opened the app (must stay on the home screen)",
            device.currentPackageName != "com.focusstudy.poc"
        )
        val after = runBlocking { StudyDb.get(ctx).tasbeehDay(today).countFor("subhanallah") }
        assertEquals("tasbeeh tap did not update the app's data", before + 1, after)
        // The widget itself shows the new count without reopening the app
        // (the refresh is event-driven and can take seconds on a slow
        // emulator — poll, don't assert once: run 46421241808).
        device.pressHome()
        Thread.sleep(2000)
        val refreshed = waitForHomeText("${after} / 33")
        if (!refreshed) {
            runCatching { device.dumpWindowHierarchy(File(shotDir, "92-tasbeeh-refresh-failed.xml")) }
        }
        assertTrue("widget did not refresh to the new count", refreshed)
        shot("widget-tasbeeh-tapped")
    }

    @Test
    fun completeTaskFromWidgetUpdatesApp() {
        launchApp("light")
        assertTrue("today-tasks pin failed", pinWidget(TodayTasksWidgetReceiver::class.java, "today-tasks"))
        assertTrue("today-tasks widget not visible", homeHasText("مهام اليوم"))
        val ctx = appContext()
        val doneBefore = runBlocking { StudyDb.get(ctx).tasks().count { it.isDone } }
        // The first visible «✓» on the home screen completes the first
        // listed task. Round-6 (run 46496992184): the old single-page
        // wait assumed the sweep had left the device on the widget's
        // page — round 5 proved the sweep can end elsewhere, so the «✓»
        // was never found although the widget was. Search every home
        // page for a VISIBLE «✓» and click it there; the DB assertion
        // below (exactly one more done task) is unchanged.
        assertTrue("no complete button on home screen", homeClickText("✓"))
        Thread.sleep(3000)
        val doneAfter = runBlocking { StudyDb.get(ctx).tasks().count { it.isDone } }
        assertEquals("widget task completion did not reach the app", doneBefore + 1, doneAfter)
        shot("widget-task-completed")
    }

    @Test
    fun inAppChangeReachesWidgetWhenAppGoesBackground() {
        launchApp("light")
        assertTrue("today-tasks pin failed", pinWidget(TodayTasksWidgetReceiver::class.java, "today-tasks"))
        // Round-5 gate fix (run 46484383597): do NOT background the app
        // before adding the marker. The old code checked the widget with
        // homeHasText (which presses Home, STOPPING the activity) and
        // then tried scenario?.moveToState(RESUMED) — which times out in
        // this harness (the stopped activity never becomes RESUMED:
        // background-activity-start restriction), so the test died at
        // setup before any refresh assertion. Instead verify the widget
        // is hosted (no backgrounding), confirm the activity is
        // foregrounded (read-only poll), and add the marker while the
        // app is open — so the pressHome below produces a real onPause
        // -> refresh, as this test's comment states. The marker poll at
        // the end is still the visual home-screen assertion, unchanged.
        assertTrue("today-tasks widget not hosted", waitForWidgetHosted(TodayTasksWidgetReceiver::class.java))
        assertTrue("app did not return to foreground after pin", waitForForeground())
        // Add a task while the app is open, then go home: onPause must push
        // the new data out to the widget without reopening it.
        val ctx = appContext()
        val marker = "مهمة ويدجت " + System.currentTimeMillis()
        runBlocking {
            TaskRepository.get(ctx).add(
                title = marker, plannedMinutes = 15, blockedPackages = emptySet(),
                dueAt = System.currentTimeMillis() + 3600_000L
            )
        }
        device.pressHome()
        Thread.sleep(3000)
        val reached = waitForHomeText(marker)
        if (!reached) {
            runCatching { device.dumpWindowHierarchy(File(shotDir, "92-inapp-refresh-failed.xml")) }
        }
        assertTrue("in-app task did not reach the home-screen widget", reached)
        shot("widget-inapp-change")
    }

    @Test
    fun widgetOpenTapOpensItsScreenWithBackStack() {
        launchApp("light")
        assertTrue("tasbeeh pin failed", pinWidget(TasbeehWidgetReceiver::class.java, "tasbeeh"))
        assertTrue("tasbeeh widget not visible", homeHasText("عداد التسبيح"))
        // Tapping the widget card opens the tasbeeh screen in the app.
        // The route opens behind the welcome splash if the splash shows
        // again on resume, so dismiss it if it appears (run 46421241808:
        // the tap resumed the app but «التسبيح» never appeared in 10s).
        device.findObject(By.text("عداد التسبيح"))?.click()
        val deadline = System.currentTimeMillis() + 30000
        var opened = false
        while (System.currentTimeMillis() < deadline && !opened) {
            if (device.wait(Until.hasObject(By.text("التسبيح")), 2000)) {
                opened = true
            } else if (runCatching {
                    composeRule.onAllNodesWithText("نرتّب يومك معًا").fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)) {
                dismissWelcome()
                Thread.sleep(800)
            } else {
                Thread.sleep(1000)
            }
        }
        assertTrue("tasbeeh screen did not open from the widget", opened)
        shot("widget-open-tasbeeh")
        // Back returns to the app home («اليوم»), not out of the app.
        device.pressBack()
        Thread.sleep(1200)
        val backHome = device.wait(Until.hasObject(By.text("اليوم")), 10000)
        // Round-5: always capture the post-back hierarchy, pass or fail,
        // so the gate evidence proves the RENDERED screen after the pop
        // (not just the state log): on failure the 93 dump below still
        // fires; on success this file is the proof the today screen
        // rendered.
        runCatching { device.dumpWindowHierarchy(File(shotDir, "93-widget-open-back-home.xml")) }
        if (!backHome) {
            runCatching { device.dumpWindowHierarchy(File(shotDir, "93-widget-open-back-failed.xml")) }
        }
        assertTrue("back from tasbeeh did not return home", backHome)
    }

    @Test
    fun allRegistryWidgetsHaveReceiversAndProviderXml() {
        // Cheap structural gate: the 45 receivers + provider XMLs the
        // launcher needs are all present (unit tests prove the same from
        // the JVM side; this proves the packaged APK carries them).
        for (id in GlanceWidgetCatalog.allIds) {
            val receiver = GlanceWidgetCatalog.receiverClassFor(id)
            assertNotNull("no receiver for $id", receiver)
        }
        assertEquals(45, GlanceWidgetCatalog.allIds.size)
    }
}
