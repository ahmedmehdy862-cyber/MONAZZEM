package com.focusstudy.poc

import android.app.NotificationManager
import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v36 notifications fix — emulator proof (API 30 + 34, emulator-qa.yml).
 *
 * For each fixed type: post the REAL notification through the production
 * sender, tap it in the shade like a person would, assert the screen that
 * opens, press back and assert Home. The adhkar case is covered twice:
 * warm (app already running → onNewIntent) and cold (activity destroyed →
 * onCreate). A true killed-process relaunch cannot be driven from
 * in-process instrumentation (`am force-stop` kills the test runner
 * itself), so the cold test verifies the onCreate routing path, not a
 * dead-process relaunch. The tone test loads both sounds through
 * MediaPlayer/RingtoneManager, the same path the notification uses.
 *
 * Honest limits (see the audit doc): the emulator runs with -noaudio, so this
 * proves the tone resolves and is longer — not that it sounds pleasant, and
 * not lock-screen behaviour. Those need a real device.
 */
@RunWith(AndroidJUnit4::class)
class NotificationDeepLinkQaTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var device: UiDevice
    private lateinit var shotDir: File
    private lateinit var logFile: File
    private var scenario: ActivityScenario<MainActivity>? = null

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

    private fun log(line: String) {
        Log.i("NotifQA", line)
        runCatching { logFile.appendText(line + "\n") }
    }

    private fun grantNotifications() {
        runCatching {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand(
                    "pm grant ${appContext().packageName} android.permission.POST_NOTIFICATIONS"
                )
            Thread.sleep(800)
        }
    }

    private fun setPrefs() {
        val ctx = appContext()
        ctx.getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .putString("student_name", "اختبار")
            .putString("theme_mode", "light")
            .putString("bottom_tabs", "today,tasks,calendar,subjects,more")
            .putBoolean("companion_3d_enabled", false)
            .apply()
        // The exam dispatch below must not be deferred by quiet hours.
        FocusPreferences.save(
            ctx,
            FocusPreferences.load(ctx).copy(
                smartRemindersEnabled = true,
                quietHoursEnabled = false
            )
        )
    }

    private fun launch() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        logFile = File(shotDir, "qa-log.txt")
        grantNotifications()
        setPrefs()
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancelAll()
        ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        dismissSystemAnr()
        waitForHome()
        log("launched MainActivity")
    }

    private fun dismissSystemAnr() {
        runCatching {
            val anr = device.findObject(By.textContains("isn't responding"))
                ?: device.findObject(By.textContains("لا يستجيب"))
            if (anr != null) {
                (device.findObject(By.text("Wait")) ?: device.findObject(By.text("انتظار")))?.click()
                Thread.sleep(1000)
            }
        }
        runCatching {
            if (device.hasObject(By.textContains("keeps stopping"))) {
                (device.findObject(By.text("Close app")) ?: device.findObject(By.text("OK")))?.click()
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
        log("HOME reached=$home")
        check(home) { "home screen did not appear within ${timeoutMs}ms" }
    }

    private fun waitForText(text: String, timeoutMs: Long = 15000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            dismissSystemAnr()
            val seen = runCatching {
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false) || runCatching {
                device.findObject(By.text(text)) != null
            }.getOrDefault(false) || runCatching {
                // Compose semantics text is not always exposed to UiAutomator
                // as an exact text node (merged nodes, styled spans), so a
                // substring match is the last resort before giving up.
                device.findObject(By.textContains(text)) != null
            }.getOrDefault(false)
            if (seen) return true
            val welcome = runCatching {
                composeRule.onAllNodesWithText("نرتّب يومك معًا").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false) || runCatching {
                // The compose rule is bound to the scenario-launched activity;
                // after a notification tap creates a NEW activity outside the
                // scenario, only the UiAutomator check can see the welcome.
                device.findObject(By.text("نرتّب يومك معًا")) != null
            }.getOrDefault(false)
            if (welcome) {
                dismissWelcome()
                Thread.sleep(800)
            } else {
                Thread.sleep(500)
            }
        }
        // Last resort + diagnosis: the full accessibility hierarchy. If the
        // text is anywhere in the tree (even as a content description or
        // inside a merged node that By.text never matches), this finds it —
        // and if it is absent, the dumped hierarchy proves what was shown.
        val foundInHierarchy = runCatching {
            val out = java.io.ByteArrayOutputStream()
            device.dumpWindowHierarchy(out)
            val xml = out.toString(Charsets.UTF_8.name())
            log("hierarchy dump for '$text': ${xml.length} chars, contains=${xml.contains(text)}")
            xml.contains(text)
        }.getOrDefault(false)
        return foundInHierarchy
    }

    /** Opens the shade and taps the notification whose title contains [titlePart]. */
    private fun tapNotification(titlePart: String): Boolean {
        dismissSystemAnr()
        device.openNotification()
        Thread.sleep(1200)
        val found = device.wait(Until.hasObject(By.textContains(titlePart)), 10000)
        if (!found) {
            log("notification not found in shade: $titlePart")
            device.pressBack()
            return false
        }
        val target = device.findObjects(By.textContains(titlePart)).firstOrNull()
        if (target == null) {
            device.pressBack()
            return false
        }
        target.click()
        Thread.sleep(1500)
        composeRule.waitForIdle()
        return true
    }

    private fun shot(name: String) {
        dismissSystemAnr()
        val file = File(shotDir, "$name.png")
        val ok = runCatching { device.takeScreenshot(file) }.getOrDefault(false)
        log("shot $name ok=$ok size=${if (file.exists()) file.length() else -1}")
    }

    /** Tap a notification, assert the screen, back out and assert Home. */
    private fun tapOpensScreenThenBackHome(
        titlePart: String,
        screenMarker: String,
        shotPrefix: String
    ) {
        assertTrue("notification not found in shade: $titlePart", tapNotification(titlePart))
        assertTrue(
            "screen '$screenMarker' did not open after tapping '$titlePart'",
            waitForText(screenMarker)
        )
        shot("$shotPrefix-opened")
        device.pressBack()
        Thread.sleep(1000)
        waitForHome(15000)
        assertTrue("back did not return to Home after '$screenMarker'", homeVisible())
        shot("$shotPrefix-back-home")
    }

    @Test
    fun adhkarNotificationWarmTapOpensAdhkar() {
        launch()
        DhikrReminderScheduler.notifyTest(appContext())
        tapOpensScreenThenBackHome("تذكيرات الأذكار", "أذكار الصباح", "notif-adhkar-warm")
    }

    @Test
    fun adhkarNotificationColdTapOpensAdhkar() {
        launch()
        // Destroy the activity WITHOUT killing the process: `am force-stop`
        // kills the instrumentation process itself (the tests run inside
        // the app's process), which aborts the run with status -1. Closing
        // the scenario leaves no live activity, so the tap below creates a
        // fresh MainActivity through onCreate — the cold-start routing path
        // — rather than delivering to a running activity via onNewIntent.
        // A true killed-process relaunch cannot be driven from in-process
        // instrumentation; the onCreate intent handling is identical either
        // way (see the audit doc).
        runCatching { scenario?.close() }
        scenario = null
        Thread.sleep(1000)
        DhikrReminderScheduler.notifyTest(appContext())
        assertTrue("notification not found in shade", tapNotification("تذكيرات الأذكار"))
        // Screenshot BEFORE asserting: if the screen is not adhkar, the
        // artifact shows what actually opened instead of leaving no evidence.
        shot("notif-adhkar-cold-before-assert")
        val opened = waitForText("أذكار الصباح", 20000)
        // Screenshot AFTER the wait too: the welcome splash auto-advances
        // after 1.2 s, so this shot shows the settled post-welcome screen —
        // the ground truth about whether the tap landed on adhkar.
        shot("notif-adhkar-cold-after-wait")
        assertTrue("adhkar screen did not open on cold tap", opened)
        shot("notif-adhkar-cold-opened")
        device.pressBack()
        Thread.sleep(1000)
        assertTrue("back did not return to Home after cold adhkar tap", waitForText("اليوم"))
        shot("notif-adhkar-cold-back-home")
    }

    @Test
    fun adhkarNotificationColdStartIntentOpensAdhkar() {
        // The same cold-start path, exercised deterministically: launch
        // MainActivity with the exact intent the notification carries, so
        // onCreate (not onNewIntent) routes it — with the compose rule
        // bound to the scenario, so the observation cannot go blind the
        // way a shade tap on a non-scenario activity can.
        val ctx = appContext()
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        logFile = File(shotDir, "qa-log.txt")
        grantNotifications()
        setPrefs()
        val intent = android.content.Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_ADHKAR, true)
            .addFlags(
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
        ActivityScenario.launch<MainActivity>(intent).also { scenario = it }
        composeRule.waitForIdle()
        assertTrue(
            "adhkar screen did not open on cold-start intent",
            waitForText("أذكار الصباح", 20000)
        )
        shot("notif-adhkar-cold-intent-opened")
        device.pressBack()
        Thread.sleep(1000)
        assertTrue("back did not return to Home after cold-start intent", waitForText("اليوم"))
        shot("notif-adhkar-cold-intent-back-home")
    }

    @Test
    fun teamMessageOpensMessages() {
        launch()
        val posted = TeamNotifier.notify(
            appContext(),
            TeamMessage(
                id = "qa-team-1",
                title = "اختبار رسالة الفريق",
                body = "نص تجريبي لاختبار فتح رسائل الفريق من الإشعار.",
                at = "2026-11-30T07:00"
            )
        )
        assertTrue("team notification did not post", posted)
        tapOpensScreenThenBackHome("اختبار رسالة الفريق", "رسائل الفريق", "notif-team")
    }

    @Test
    fun examNotificationOpensSubjects() {
        launch()
        val subjectId = runBlocking {
            SubjectRepository.get(appContext()).add(
                name = "رياضيات",
                instructor = "",
                goalMinutes = 60,
                examAt = System.currentTimeMillis() + 2 * 24 * 3600_000L
            )
        }
        assertTrue("subject seed failed", subjectId > 0)
        ReminderEngine.dispatch(appContext(), 0L, -subjectId, "exam")
        val nm = appContext().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val titles = nm.activeNotifications.mapNotNull { it.notification.extras.getString("android.title") }
        log("active notifications after exam dispatch: $titles")
        assertTrue("exam notification did not post (titles: $titles)", titles.any { it.contains("امتحان") })
        tapOpensScreenThenBackHome("امتحان رياضيات", "موادي الدراسية", "notif-exam")
    }

    @Test
    fun silentAdhanNoticeOpensPrayerTimes() {
        launch()
        postSilentAdhanNotice(
            appContext(),
            9101,
            "حان وقت صلاة الفجر",
            "الأذان مؤجل — مكالمة جارية. سيُعاد بعد ١٥ دقيقة."
        )
        tapOpensScreenThenBackHome("حان وقت صلاة الفجر", "مواقيت الصلاة", "notif-silent-adhan")
    }

    @Test
    fun notificationToneIsLonger() {
        val ctx = appContext()
        val gentle = MediaPlayer.create(ctx, R.raw.notification_gentle)
        val chime = MediaPlayer.create(ctx, R.raw.notification_chime)
        try {
            assertNotNull("gentle tone did not resolve via MediaPlayer", gentle)
            assertNotNull("chime did not resolve via MediaPlayer", chime)
            val gentleMs = gentle!!.duration
            val chimeMs = chime!!.duration
            log("tone durations: gentle=${gentleMs}ms chime=${chimeMs}ms")
            assertTrue("gentle tone should be 2000-3000ms, was $gentleMs", gentleMs in 2000..3000)
            assertTrue("chime should stay ~1000ms, was $chimeMs", chimeMs in 800..1300)
            assertTrue("gentle tone must exceed the chime", gentleMs > chimeMs)
            val ringtone = RingtoneManager.getRingtone(
                ctx,
                AppNotifications.soundUri(ctx, R.raw.notification_gentle)
            )
            assertNotNull("gentle tone did not resolve via RingtoneManager", ringtone)
        } finally {
            runCatching { gentle?.release() }
            runCatching { chime?.release() }
        }
    }
}
