package com.focusstudy.poc

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * اختبارات واجهة المساعد (المرحلة 8، v36) — جديدة كليًا، لا يوجد
 * androidTest للمساعد قبلها.
 *
 * تغطي: فتح/إغلاق المساعد، إرسال رسالة وحالات المحادثة الحقيقية
 * (تفكير/تأكيد/خطأ)، بطاقة التأكيد ثم الإلغاء بلا تنفيذ، اختيار شكل
 * الروبوت ولونه وحركته من صفحة «شخصية المساعد»، RTL + نص مختلط
 * (عربي + أرقام)، لوحة المفاتيح، وزمن الفتح والرد (قياس على الجهاز،
 * يُقرأ من اللوج).
 *
 * يعمل على المحاكي API 30 + 34: بوابة القدرة تفرض الصورة الثابتة
 * بدل الـ 3D الحقيقي، فهذه الاختبارات تثبت الواجهة والحالات، لا
 * الرندر ثلاثي الأبعاد (يحتاج جهازًا حقيقيًا — شياومي أحمد).
 * الرفيق ثلاثي الأبعاد معطّل في التفضيلات هنا لنفس سبب
 * EmulatorQaTest (شيدر SwiftShader).
 */
@RunWith(AndroidJUnit4::class)
class AssistantQaTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var device: UiDevice
    private lateinit var shotDir: File
    private var scenario: androidx.test.core.app.ActivityScenario<MainActivity>? = null

    private fun appContext(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext

    private fun log(msg: String) {
        Log.d("AssistantQa", msg)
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
                tasks.add(
                    title = "مراجعة درس الرياضيات",
                    plannedMinutes = 45,
                    blockedPackages = emptySet(),
                    dueAt = now + 2 * h,
                    priority = TaskPriority.HIGH,
                )
                tasks.add(
                    title = "حل واجب رياضيات",
                    plannedMinutes = 30,
                    blockedPackages = emptySet(),
                    dueAt = now + 26 * h,
                )
                val life = LifeRepository.get(ctx)
                val today = LocalDate.now().toString()
                val habitId = life.addHabit("قراءة ١٠ صفحات")
                life.setHabitDone(habitId, today, true)
                log("seeded demo data")
            } else {
                log("seed skipped: tasks already present")
            }
        }
    }

    private fun launch(theme: String = "light") {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots-assistant").apply { mkdirs() }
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

    private fun homeVisible(): Boolean = runCatching {
        device.findObject(By.text("اليوم")) != null ||
            device.findObject(By.text("مهامي")) != null
    }.getOrDefault(false)

    private fun waitForHome(timeoutMs: Long = 30000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        var home = false
        while (System.currentTimeMillis() < deadline) {
            dismissSystemAnr()
            home = homeVisible()
            if (home) break
            val welcome = runCatching { device.findObject(By.text("نرتّب يومك معًا")) != null }.getOrDefault(false)
            if (welcome) {
                runCatching {
                    device.findObject(By.textContains("تخطي"))?.click()
                        ?: device.findObject(By.textContains("ابدأ"))?.click()
                }
                Thread.sleep(800)
            } else {
                Thread.sleep(1000)
            }
        }
        log("HOME reached=$home")
        check(home) { "home screen did not appear within ${timeoutMs}ms" }
    }

    private fun clickText(text: String): Boolean {
        val obj = device.findObject(By.text(text)) ?: return false
        return runCatching { obj.click(); true }.getOrDefault(false)
    }

    private fun openAssistant() {
        dismissSystemAnr()
        check(clickText("الأقسام")) { "bottom bar [الأقسام] not found" }
        check(device.wait(Until.hasObject(By.text("كل الأقسام")), 10000)) { "sections sheet did not open" }
        // تمرير الورقة حتى يظهر «مساعدي» ثم النقر عليه.
        var found = false
        repeat(6) {
            if (device.findObject(By.text("مساعدي")) != null) { found = true; return@repeat }
            device.swipe(540, 1600, 540, 800, 20)
            Thread.sleep(400)
        }
        check(found) { "assistant section [مساعدي] not found in sheet" }
        check(clickText("مساعدي")) { "could not tap [مساعدي]" }
        check(device.wait(Until.hasObject(By.textContains("أهلًا")), 15000)) { "assistant greeting did not appear" }
        log("assistant opened")
    }

    private fun goBack() {
        if (runCatching { device.wait(Until.hasObject(By.text("رجوع")), 3000) }.getOrDefault(false)) {
            clickText("رجوع")
        }
        composeRule.waitForIdle()
        Thread.sleep(700)
    }

    /** يكتب رسالة في حقل إدخال المساعد ويرسلها بزر «إرسال». */
    private fun sendMessage(text: String) {
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 10000)
        check(input != null) { "assistant input field not found" }
        input!!.text = text
        Thread.sleep(300)
        val send = device.findObject(By.desc("إرسال"))
        check(send != null) { "send button not found" }
        send!!.click()
        composeRule.waitForIdle()
        log("sent message: $text")
    }

    @After
    fun tearDown() {
        runCatching { scenario?.close() }
        scenario = null
    }

    @Test
    fun assistantOpensAndSendsMessage() {
        launch("light")
        openAssistant()
        shot("70-assistant-chat-open")
        sendMessage("إيه اللي ورايا النهارده؟")
        // الرد يذكر مهمة اليوم المزروعة («مراجعة»)، وبلا رسالة خطأ.
        val replied = device.wait(Until.hasObject(By.textContains("مراجعة")), 20000)
        log("ASSISTANT REPLY replied=$replied")
        check(replied) { "assistant reply mentioning today's task did not appear" }
        check(device.findObject(By.textContains("حصلت مشكلة")) == null) { "error state shown after a plain question" }
        shot("71-assistant-reply")
        log("assistant open+send done")
    }

    @Test
    fun assistantConfirmationThenCancelRunsNothing() {
        launch("light")
        openAssistant()
        sendMessage("امسح كل مهام الأسبوع")
        // حالة «محتاج تأكيدك» + بطاقة التأكيد بعنوانها.
        val confirmShown = device.wait(Until.hasObject(By.textContains("تأكيد: حذف جماعي")), 15000)
        log("ASSISTANT CONFIRM shown=$confirmShown")
        check(confirmShown) { "bulk-delete confirmation card did not appear" }
        check(device.wait(Until.hasObject(By.text("محتاج تأكيدك")), 10000)) { "NEEDS_CONFIRMATION state label not shown" }
        shot("72-assistant-confirm")
        // الإلغاء: البطاقة تختفي، والمهام باقية.
        check(clickText("إلغاء")) { "cancel button not found" }
        Thread.sleep(800)
        check(device.wait(Until.gone(By.textContains("تأكيد: حذف جماعي")), 5000)) { "confirmation card still visible after cancel" }
        check(clickText("مهامي")) { "bottom tab [مهامي] not found" }
        val taskStillThere = device.wait(Until.hasObject(By.textContains("مراجعة درس الرياضيات")), 10000)
        log("ASSISTANT CANCEL taskStillThere=$taskStillThere")
        check(taskStillThere) { "seeded task disappeared after cancel — cancel executed something" }
        shot("73-assistant-cancel-kept-tasks")
        log("assistant confirm+cancel done")
    }

    @Test
    fun assistantCharacterSettingsFormAndMotion() {
        launch("light")
        openAssistant()
        // تبويب «عرّفني عليك» → بطاقة «شخصية المساعد» → الصفحة.
        check(clickText("عرّفني عليك")) { "profile tab not found" }
        Thread.sleep(800)
        var found = false
        repeat(6) {
            if (device.findObject(By.text("فتح صفحة شخصية المساعد")) != null) { found = true; return@repeat }
            device.swipe(540, 1600, 540, 700, 20)
            Thread.sleep(400)
        }
        check(found) { "character settings link not found in profile tab" }
        check(clickText("فتح صفحة شخصية المساعد")) { "could not tap character settings link" }
        val preview = device.wait(Until.hasObject(By.text("معاينة حية")), 10000)
        log("ASSISTANT CHARACTER preview=$preview")
        check(preview) { "character settings screen did not open" }
        // أشكال الروبوت الثلاثة + اللون + الحركة + الاستعادة.
        check(device.wait(Until.hasObject(By.text("بوت مدمج")), 5000)) { "Compact form option missing" }
        check(device.findObject(By.text("بوت مداري")) != null) { "Orbital form option missing" }
        check(device.findObject(By.text("درويد المساعد")) != null) { "Droid form option missing" }
        check(device.findObject(By.text("السمة اللونية")) != null) { "color theme section missing" }
        check(device.findObject(By.text("الحركة")) != null) { "motion section missing" }
        check(device.findObject(By.text("استعادة الإعدادات الافتراضية")) != null) { "reset-to-defaults missing" }
        // على المحاكي: المعاينة ثابتة (بوابة القدرة) — والواجهة تقول ذلك صراحة.
        val staticNote = device.findObject(By.textContains("المعاينة ثابتة على هذا الجهاز")) != null
        log("ASSISTANT CHARACTER staticNoteOnEmulator=$staticNote")
        check(staticNote) { "emulator should show the static-fallback note, not pretend 3D renders" }
        // اختيار شكل آخر لا يكسر الصفحة.
        check(clickText("بوت مداري")) { "could not tap Orbital form" }
        Thread.sleep(1000)
        check(device.findObject(By.text("معاينة حية")) != null) { "preview disappeared after picking Orbital form" }
        shot("74-assistant-character-settings")
        log("assistant character settings done")
    }

    @Test
    fun assistantRtlMixedText() {
        launch("light")
        openAssistant()
        sendMessage("راجع 25 صفحة الساعة 6")
        // الرسالة المختلطة (عربي + أرقام) تظهر كما كُتبت، بلا قص.
        val shown = device.wait(Until.hasObject(By.textContains("راجع 25 صفحة الساعة 6")), 10000)
        log("ASSISTANT RTL mixedShown=$shown")
        check(shown) { "mixed Arabic+numerals message not displayed" }
        // والرد يصل (أي رد، بلا خطأ).
        Thread.sleep(3000)
        check(device.findObject(By.textContains("حصلت مشكلة")) == null) { "error state shown for mixed text" }
        shot("75-assistant-rtl-mixed")
        log("assistant RTL+mixed done")
    }

    @Test
    fun assistantKeyboardKeepsTypedText() {
        launch("light")
        openAssistant()
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 10000)
        check(input != null) { "assistant input field not found" }
        input!!.click()
        Thread.sleep(800)
        input.text = "اختبار لوحة المفاتيح"
        Thread.sleep(500)
        check(input.text == "اختبار لوحة المفاتيح") { "typed text lost in input field" }
        device.pressBack()
        Thread.sleep(800)
        // بعد إخفاء لوحة المفاتيح: الحقل ظاهر والنص محفوظ.
        val inputAfter = device.findObject(By.clazz("android.widget.EditText"))
        check(inputAfter != null && inputAfter.text == "اختبار لوحة المفاتيح") {
            "input field or typed text lost after dismissing keyboard"
        }
        shot("76-assistant-keyboard")
        log("assistant keyboard done")
    }

    @Test
    fun assistantOpenAndReplyTiming() {
        launch("light")
        val openStart = System.currentTimeMillis()
        openAssistant()
        val openMs = System.currentTimeMillis() - openStart
        log("ASSISTANT-PERF open-ms=$openMs")
        val sendStart = System.currentTimeMillis()
        sendMessage("إيه اللي ورايا النهارده؟")
        val replied = device.wait(Until.hasObject(By.textContains("مراجعة")), 20000)
        val replyMs = System.currentTimeMillis() - sendStart
        log("ASSISTANT-PERF reply-ms=$replyMs replied=$replied")
        check(replied) { "no reply within 20s" }
        check(openMs < 30000) { "assistant open too slow: ${openMs}ms" }
        check(replyMs < 20000) { "assistant reply too slow: ${replyMs}ms" }
        log("assistant timing done openMs=$openMs replyMs=$replyMs")
    }
}
