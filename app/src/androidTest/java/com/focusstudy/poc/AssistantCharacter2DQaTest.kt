package com.focusstudy.poc

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.fetchSemanticsNodes
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * اختبارات QA للبديل ثنائي الأبعاد على المحاكي (v36 — احتياطي 3D).
 *
 * المحاكي يفرض المسار 2D عبر بوابة القدرة (SwiftShader → supported3D=false)،
 * فيثبت هذه الاختبارات البديل 2D والثابت — ولا يمكنها إثبات 3D الحقيقي
 * إطلاقًا (يحتاج جهازًا حقيقيًا — فحص Xiaomi على أحمد). لهذا لا يوجد
 * هنا أي ادعاء بأن 3D يُرسم: الاختبار يتحقق صراحةً من غياب دلالات 3D
 * ومن ظهور تسمية «ثنائي الأبعاد متحرك».
 *
 * النمط منسوخ من AssistantQaTest (دلالات Compose أولًا، ثم UiAutomator).
 */
class AssistantCharacter2DQaTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var device: UiDevice
    private lateinit var shotDir: File
    private var scenario: androidx.test.core.app.ActivityScenario<MainActivity>? = null

    private fun appContext(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

    private fun log(msg: String) {
        Log.d("Assistant2DQa", msg)
        runCatching { File(shotDir, "qa-log.txt").appendText("$msg\n") }
    }

    private fun shot(name: String) {
        runCatching {
            val file = File(shotDir, "$name.png")
            device.takeScreenshot(file)
            log("SHOT $name size=${file.length()}")
        }
    }

    private fun setPrefs(theme: String) {
        appContext().getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .putString("student_name", "اختبار")
            .putString("theme_mode", theme)
            .putString("bottom_tabs", "today,tasks,calendar,subjects,more")
            // الرفيق مفعّل عمدًا: على المحاكي يجب أن يظهر البديل 2D، لا أن يختفي.
            .putBoolean("companion_3d_enabled", true)
            .putBoolean("companion_3d_animations_enabled", true)
            .putBoolean("reduce_motion", false)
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
                log("seeded demo data")
            } else {
                log("seed skipped: tasks already present")
            }
        }
    }

    private fun launch(theme: String = "light") {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots-assistant-2d").apply { mkdirs() }
        File(shotDir, "qa-log.txt").writeText("")
        setPrefs(theme)
        seedDataOnce()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        dismissSystemAnr()
        waitForHome()
        log("launched MainActivity theme=$theme")
    }

    private fun dismissSystemAnr() {
        runCatching {
            val anr = device.findObject(By.textContains("isn't responding"))
                ?: device.findObject(By.textContains("لا يستجيب"))
            if (anr != null) {
                val wait = device.findObject(By.text("Wait")) ?: device.findObject(By.text("انتظار"))
                wait?.click()
                Thread.sleep(1000)
                log("dismissed ANR dialog")
            }
        }
    }

    private fun textVisible(text: String): Boolean {
        if (runCatching {
                composeRule.onAllNodesWithText(text, substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)) return true
        return runCatching {
            device.findObject(By.textContains(text)) != null
        }.getOrDefault(false)
    }

    private fun descVisible(desc: String): Boolean {
        if (runCatching {
                composeRule.onAllNodesWithContentDescription(desc, substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)) return true
        return runCatching {
            device.findObject(By.descContains(desc)) != null
        }.getOrDefault(false)
    }

    private fun waitForTextContains(text: String, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (textVisible(text)) return true
            Thread.sleep(500)
        }
        return textVisible(text)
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

    private fun clickText(label: String): Boolean {
        dismissSystemAnr()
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
                return true
            }
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
        return clicked
    }

    private fun clickDesc(desc: String): Boolean {
        dismissSystemAnr()
        val opened = runCatching {
            device.wait(Until.hasObject(By.desc(desc)), 5000)
            device.findObject(By.desc(desc))?.let { it.click(); true } == true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                composeRule.onNodeWithContentDescription(desc).performClick()
                return true
            }
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
        return opened
    }

    private fun openAssistant() {
        dismissSystemAnr()
        check(clickText("الأقسام")) { "bottom bar [الأقسام] not found" }
        check(waitForTextContains("كل الأقسام", 10000)) { "sections sheet did not open" }
        var found = false
        repeat(8) {
            if (textVisible("مساعدي")) { found = true; return@repeat }
            device.swipe(540, 1600, 540, 800, 20)
            Thread.sleep(400)
        }
        check(found) { "assistant section [مساعدي] not found in sheet" }
        check(clickText("مساعدي")) { "could not tap [مساعدي]" }
        check(waitForTextContains("أهلًا", 15000)) { "assistant greeting did not appear" }
        log("assistant opened")
    }

    private fun sendMessage(text: String) {
        val typedViaCompose = runCatching {
            composeRule.onNode(hasSetTextAction()).performClick()
            composeRule.onNode(hasSetTextAction()).performTextInput(text)
            true
        }.getOrDefault(false)
        if (!typedViaCompose) {
            val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 10000)
            check(input != null) { "assistant input field not found" }
            input!!.text = text
            Thread.sleep(300)
        }
        check(clickDesc("إرسال")) { "send button not found" }
        composeRule.waitForIdle()
        log("sent message: $text")
    }

    @After
    fun tearDown() {
        runCatching { scenario?.close() }
        scenario = null
    }

    @Test
    fun homeShows2DCompanionOnEmulator() {
        launch("light")
        // بطاقة المساعد على الرئيسية تعرض الرفيق 2D (دلالة الصورة)،
        // لا العارض 3D (دلالته «منظم — رفيقك ثلاثي الأبعاد»).
        val shown = runCatching {
            composeRule.waitForIdle()
            descVisible("الرفيق منظم")
        }.getOrDefault(false)
        log("2D HOME companionDesc=$shown")
        check(shown) { "2D companion image not found on home card (emulator must show the 2D alternative)" }
        val no3D = runCatching {
            composeRule.onAllNodesWithContentDescription("ثلاثي الأبعاد", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }.getOrDefault(false)
        log("2D HOME no3DSemantics=$no3D")
        check(no3D) { "3D view semantics present on emulator — the gate must not compose SceneView here" }
        shot("80-2d-home")
        log("2D home done")
    }

    @Test
    fun characterSettingsShows2DRendererLabel() {
        launch("light")
        openAssistant()
        check(clickText("عرّفني عليك")) { "profile tab not found" }
        Thread.sleep(800)
        var found = false
        repeat(8) {
            if (textVisible("فتح صفحة شخصية المساعد")) { found = true; return@repeat }
            device.swipe(540, 1600, 540, 700, 20)
            Thread.sleep(400)
        }
        check(found) { "character settings link not found in profile tab" }
        check(clickText("فتح صفحة شخصية المساعد")) { "could not tap character settings link" }
        check(waitForTextContains("معاينة حية", 10000)) { "character settings screen did not open" }
        // على المحاكي والرفيق مفعّل والحركة متوسطة: المعاينة 2D متحركة،
        // لا صورة ثابتة — والنص يقول ذلك صراحة.
        val label2D = waitForTextContains("ثنائي الأبعاد متحرك", 10000)
        log("2D SETTINGS label2D=$label2D")
        check(label2D) { "settings preview must name the 2D animated renderer on the emulator" }
        check(!textVisible("المعاينة ثابتة على هذا الجهاز")) {
            "static-fallback note shown while the 2D animated companion should render"
        }
        check(textVisible("بوت مداري")) { "Orbital form option missing" }
        // اختيار شكل آخر: المعاينة تبقى 2D لنفس الشكل الجديد.
        check(clickText("بوت مداري")) { "could not tap Orbital form" }
        Thread.sleep(1000)
        check(textVisible("معاينة حية")) { "preview disappeared after picking Orbital form" }
        check(textVisible("ثنائي الأبعاد متحرك")) { "2D label lost after picking Orbital form" }
        shot("81-2d-character-settings")
        log("2D settings done")
    }

    @Test
    fun chatMiniShows2DCompanionAndReactsToSend() {
        launch("light")
        openAssistant()
        // الرأس المصغّر 2D ظاهر قبل الإرسال.
        val miniBefore = descVisible("الرفيق منظم")
        log("2D CHAT miniBefore=$miniBefore")
        check(miniBefore) { "2D mini companion not found in chat header" }
        sendMessage("إيه اللي ورايا النهارده؟")
        val replied = waitForTextContains("مراجعة", 20000)
        log("2D CHAT replied=$replied")
        check(replied) { "assistant reply mentioning today's task did not appear" }
        // وبعد الرد: الرأس المصغّر ما زال 2D (بلا تبديل عارض أثناء المحادثة).
        Thread.sleep(1500)
        val miniAfter = descVisible("الرفيق منظم")
        log("2D CHAT miniAfter=$miniAfter")
        check(miniAfter) { "2D mini companion disappeared after the reply" }
        val no3D = runCatching {
            composeRule.onAllNodesWithContentDescription("ثلاثي الأبعاد", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }.getOrDefault(false)
        check(no3D) { "3D view semantics present in chat on emulator" }
        shot("82-2d-chat")
        log("2D chat done")
    }
}
