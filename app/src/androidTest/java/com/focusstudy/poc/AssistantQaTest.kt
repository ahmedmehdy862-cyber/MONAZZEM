package com.focusstudy.poc

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 *
 * درس من التشغيل 46392332877 (API 30): عقد Compose المدمجة
 * (شريط «اليوم»، فقاعات المحادثة، أزرار الورقة) لا يراها
 * UiAutomator في شجرة الوصول رغم ظهورها على الشاشة — مثبت
 * بتشغيلي البوابة 45942925142 و45945442894 وموثّق في
 * EmulatorQaTest.waitForHome. لذلك كل كشف/نقر هنا يمرّ عبر
 * دلالات Compose أولًا أو كبديل، وBy.text وحده لا يُعتمد عليه
 * أبدًا — وإلا فشلت الاختبارات الستة كلها في waitForHome رغم أن
 * التطبيق كان على الرئيسية (MainActivity RESUMED وظاهرة في اللوج).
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
        runCatching { File(shotDir, "qa-log-assistant.txt").appendText("$msg\n") }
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
        // مجلد الجولة المشترك نفسه (لا مجلد خاص): QaExport يصدّره إلى
        // Download/qa-screenshots في tearDown، فيرفعها سير العمل ضمن
        // أداة emulator-qa-apiXX — وإلا ضاعت اللقطات والتفريغات كما
        // حدث في التشغيل 46446646148 (مجلد qa-screenshots-assistant
        // المنفصل لم يُصدَّر أبدًا). السجل باسم خاص حتى لا يطغى على
        // qa-log.txt الخاص بالجولة (وكلاهما في المجلد نفسه).
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        File(shotDir, "qa-log-assistant.txt").writeText("")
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

    /** نص ظاهر؟ دلالات Compose أولًا (العقد المدمجة)، ثم UiAutomator. */
    private fun textVisible(text: String): Boolean {
        if (runCatching {
                composeRule.onAllNodesWithText(text, substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)) return true
        return runCatching {
            device.findObject(By.textContains(text)) != null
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

    private fun waitForTextGone(text: String, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!textVisible(text)) return true
            Thread.sleep(500)
        }
        return !textVisible(text)
    }

    /**
     * يشخّص الفشل بدل تخمينه: تفريغ هرمية النافذة + لقطة + أي شاشة
     * نحن عليها فعلًا (رجوع؟ تبويب المحادثة؟ صف «مساعدي»؟ العنصر
     * النائب؟ حقل EditText؟) + كل النصوص الظاهرة فعلًا — وفيها نص
     * رد المساعد نفسه، فيُعرف من الأدلة ماذا قال بدل تخمينه. فشل
     * التشغيل 46412828824 لم يترك أيًّا من هذا، فبقي سببه تخمينًا بين
     * «النقرة لم تنقّل» و«النائب غير مكشوف». يُستدعى قبل رمي أي فشل
     * في openAssistant/sendMessage — وقبل أي فشل بعد الإرسال أيضًا
     * (عبر requireVisibleOrDump)، لأن التشغيل 46446646148 أثبت أن
     * فشل ما بعد الإرسال بلا تفريغ يبقى بلا دليل.
     */
    private fun dumpFailureState(tag: String) {
        runCatching {
            val dump = File(shotDir, "hierarchy-$tag-failure.xml")
            device.dumpWindowHierarchy(dump)
            log("HIERARCHY DUMP [$tag] -> ${dump.name} size=${dump.length()}")
            // كل النصوص الظاهرة في الهرمية — ومنها رد المساعد الفعلي.
            val texts = runCatching {
                Regex("""(?:text|content-desc)="([^"]+)"""")
                    .findAll(dump.readText())
                    .map { it.groupValues[1] }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(40)
                    .toList()
            }.getOrDefault(emptyList())
            log("VISIBLE TEXTS [$tag]: ${texts.joinToString(" | ").take(2000)}")
        }.onFailure { log("hierarchy dump [$tag] failed: ${it.message}") }
        shot("$tag-failure")
        log(
            "FAILURE STATE [$tag]: back=${textVisible("رجوع")} " +
                "chatTab=${textVisible("المحادثة")} " +
                "assistantRow=${textVisible("مساعدي")} " +
                "placeholder=${textVisible("اكتب رسالتك")} " +
                "editText=${runCatching { device.findObject(By.clazz("android.widget.EditText")) != null }.getOrDefault(false)}"
        )
    }

    /**
     * فحص بعد الإرسال مع تفريغ قبل الرمي: أي فشل هنا بلا تفريغ يبقى
     * بلا دليل (درس 46446646148 — ثلاثة فشل بلا أي سطر FAILURE STATE).
     * لا يضعف الفحص: الشرط نفسه يُرمى كما كان، والتفريغ يسبقه فقط.
     */
    private fun requireVisibleOrDump(condition: Boolean, tag: String, message: () -> String) {
        if (!condition) dumpFailureState(tag)
        check(condition, message)
    }

    /** نفس نمط EmulatorQaTest حرفيًا: دلالات Compose أولًا، ثم UiAutomator. */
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

    /**
     * عقدة قابلة للنقر فعلًا: مركز حدودها الظاهرة داخل الشاشة.
     * عقدة موجودة في الشجرة لكنها خارج الشاشة (صف في LazyColumn لم
     * يُمرَّر إليه بعد) لا تُنقر أبدًا — نقرة على إحداثياتها تضرب
     * مكانًا آخر أو ستارة الورقة فلا يحدث تنقّل. يُفضَّل القابل
     * للنقر (clickable) على غيره — نقرة «الأقسام» في 46412828824
     * أصابت عقدة غير قابلة للنقر.
     */
    private fun pickTappable(nodes: List<androidx.test.uiautomator.UiObject2>): androidx.test.uiautomator.UiObject2? {
        val onScreen = nodes.filter { node ->
            val b = node.visibleBounds
            b != null && b.height() > 0 && b.width() > 0 &&
                b.centerX() in 0..device.displayWidth && b.centerY() in 0..device.displayHeight
        }
        return onScreen.firstOrNull { it.isClickable } ?: onScreen.firstOrNull()
    }

    private fun tapVisibleCenter(node: androidx.test.uiautomator.UiObject2) {
        val b = node.visibleBounds
        device.click(b.centerX(), b.centerY())
        log("tapped [${node.text}] at (${b.centerX()}, ${b.centerY()}) clickable=${node.isClickable}")
    }

    /**
     * تمرير حتى يظهر العنوان بحدود ظاهرة داخل الشاشة — لا بمجرد
     * وجوده في الشجرة. درس 46412828824: ورقة «كل الأقسام» LazyColumn
     * وعنصر «الدليل» كله عمود واحد، فدلالات Compose تجد «مساعدي»
     * فور بدء تركيب الدليل بينما الصف نفسه ما زال أسفل المنطقة
     * الظاهرة؛ والنقر حينها لا ينقّل. ونفس الخطر في تبويب «عرّفني
     * عليك» (عمود بتمرير عمودي يُركَّب كاملًا). هذا الفحص (نفس نمط
     * EmulatorQaTest.scrollSheetTo لكن بشرط الظهور على الشاشة)
     * يمنع النقرة المبكرة في الحالتين.
     */
    private fun scrollToVisibleOnScreen(label: String, maxSwipes: Int = 12): Boolean {
        repeat(maxSwipes) {
            val visible = runCatching {
                val node = device.findObject(By.text(label))
                val b = node?.visibleBounds
                node != null && b != null && b.height() > 0 &&
                    b.centerY() in 0..device.displayHeight
            }.getOrDefault(false)
            if (visible) {
                log("SCROLL [$label]: visible on-screen")
                return true
            }
            device.swipe(540, 1500, 540, 800, 20)
            Thread.sleep(500)
            composeRule.waitForIdle()
        }
        return runCatching {
            val node = device.findObject(By.text(label))
            val b = node?.visibleBounds
            node != null && b != null && b.height() > 0 &&
                b.centerY() in 0..device.displayHeight
        }.getOrDefault(false)
    }

    /** نفس نمط EmulatorQaTest: UiAutomator أولًا، ودلالات Compose بديلًا.
     * كل مسار يسجّل فشله — الاستثناءات المبتلَعة صامتة أخفت سبب فشل
     * النقر على تبويب «عرّفني عليك» في تشغيل 46404249531.
     * النقر عبر UiAutomator يضرب مركز الحدود الظاهرة بإحداثيات
     * الجهاز (device.click) بدل UiObject2.click() — فيضمن وصول
     * النقرة حتى لعقدة غير قابلة للنقر (كزر «الأقسام» في الشريط). */
    private fun clickText(label: String): Boolean {
        dismissSystemAnr()
        val clicked = runCatching {
            device.wait(Until.hasObject(By.text(label)), 10000)
            val target = pickTappable(device.findObjects(By.text(label)))
            if (target != null) {
                tapVisibleCenter(target)
                true
            } else {
                log("clickText [$label] uiautomator exact: node present but none on-screen")
                false
            }
        }.onFailure { log("clickText [$label] uiautomator exact failed: ${it.message}") }.getOrDefault(false)
        if (!clicked) {
            val viaContains = runCatching {
                device.wait(Until.hasObject(By.textContains(label)), 5000)
                val target = pickTappable(device.findObjects(By.textContains(label)))
                if (target != null) { tapVisibleCenter(target); true } else false
            }.onFailure { log("clickText [$label] uiautomator contains failed: ${it.message}") }.getOrDefault(false)
            if (viaContains) return true
            runCatching {
                composeRule.onAllNodesWithText(label).onLast().performClick()
                return true
            }.onFailure { log("clickText [$label] compose exact failed: ${it.message}") }
            runCatching {
                composeRule.onAllNodesWithText(label, substring = true).onLast().performClick()
                return true
            }.onFailure { log("clickText [$label] compose substring failed: ${it.message}") }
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
        }.onFailure { log("clickDesc [$desc] uiautomator failed: ${it.message}") }.getOrDefault(false)
        if (!opened) {
            runCatching {
                composeRule.onNodeWithContentDescription(desc).performClick()
                return true
            }.onFailure { log("clickDesc [$desc] compose failed: ${it.message}") }
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
        return opened
    }

    private fun openAssistant() {
        try {
            dismissSystemAnr()
            check(clickText("الأقسام")) { "bottom bar [الأقسام] not found" }
            check(waitForTextContains("كل الأقسام", 10000)) { "sections sheet did not open" }
            // تمرير حتى يظهر «مساعدي» بحدود ظاهرة على الشاشة، لا
            // بمجرد وجوده في شجرة الدلالات (درس 46412828824 أعلاه).
            check(scrollToVisibleOnScreen("مساعدي")) {
                "assistant section [مساعدي] never scrolled into view in sheet"
            }
            check(clickText("مساعدي")) { "could not tap [مساعدي]" }
            // علامة التنقّل أولًا: زر «رجوع» داخل التطبيق — نفس فحص
            // وصول الجولة (EmulatorQaTest.openSection NAV CHECK)،
            // المثبت في التشغيل نفسه على API 30 + 34.
            val arrived = runCatching {
                device.wait(Until.hasObject(By.text("رجوع")), 10000)
            }.getOrDefault(false)
            log("assistant nav arrived=$arrived (in-app back button)")
            check(arrived) {
                "tap on [مساعدي] did not navigate — no in-app back button appeared"
            }
            // علامة الوصول: حقل الإدخال نفسه عبر كلاس EditText —
            // نفس استدعاء الجولة المثبت
            // (EmulatorQaTest.assistantBubbleUnclipped: device.wait
            // Until.hasObject(By.clazz("android.widget.EditText")))،
            // مع التحقق من ظهوره داخل الشاشة. نص العنصر النائب
            // «اكتب رسالتك» ليس بوابة أبدًا: لم يجده بحث Compose
            // ولا بحث UiAutomator في 46412828824 رغم أن النائب
            // موجود في الكود (AssistantScreen.kt:1140) — يُسجَّل
            // كإشارة ثانوية فقط.
            val inputFound = runCatching {
                device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 10000)
            }.getOrDefault(false)
            val input = if (inputFound) device.findObject(By.clazz("android.widget.EditText")) else null
            val inputBounds = input?.visibleBounds
            val inputVisible = input != null && inputBounds != null && inputBounds.height() > 0 &&
                inputBounds.top >= 0 && inputBounds.bottom <= device.displayHeight
            log("assistant input found=$inputFound bounds=$inputBounds visible=$inputVisible")
            val placeholderSeen = textVisible("اكتب رسالتك")
            log("assistant placeholder secondary seen=$placeholderSeen")
            check(inputVisible) {
                "assistant input field missing or off-screen after navigation (bounds=$inputBounds)"
            }
            log("assistant opened")
        } catch (e: Throwable) {
            dumpFailureState("openAssistant")
            throw e
        }
    }

    private fun goBack() {
        if (textVisible("رجوع")) {
            clickText("رجوع")
        }
        composeRule.waitForIdle()
        Thread.sleep(700)
    }

    /**
     * يجد حقل إدخال المحادثة عبر الدلالات. الترتيب مقصود:
     * 1) أي عقدة تحمل إجراء ضبط نص — خاصية دلالية حقيقية لحقل
     * الإدخال نفسه، لا تعتمد على نص ظاهر. إن وُجدت واحدة
     * استُخدمت، وإن وُجدت عدة سُجّل عددها واستُخدمت الأولى الظاهرة.
     * 2) نص العنصر النائب «اكتب رسالتك» — إشارة ثانوية فقط: لم
     * يجده بحث الدلالات ولا UiAutomator في 46412828824 رغم وجوده
     * في الكود، فلا يكون بوابة أبدًا.
     * يعيد null بدل رمي استثناء، ويسجّل السبب — فشل `onNode
     * (hasSetTextAction())` الصامت في تشغيل 46404249531 (كل اختبارات
     * الإرسال الستة) لم يترك أي أثر يُشخَّص به.
     */
    private fun findInputInteraction(): SemanticsNodeInteraction? {
        val setTextNodes = runCatching {
            composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes()
        }.onFailure { log("input lookup set-text failed: ${it.message}") }.getOrDefault(emptyList())
        if (setTextNodes.size == 1) return composeRule.onNode(hasSetTextAction())
        if (setTextNodes.isNotEmpty()) {
            log("input lookup: ${setTextNodes.size} nodes with set-text action; using the first")
            return composeRule.onAllNodes(hasSetTextAction())[0]
        }
        val byPlaceholder = runCatching {
            composeRule.onAllNodesWithText("اكتب رسالتك", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }.onFailure { log("input lookup placeholder failed: ${it.message}") }.getOrDefault(false)
        if (byPlaceholder) {
            log("input lookup: set-text empty, falling back to placeholder node")
            return composeRule.onNodeWithText("اكتب رسالتك", substring = true)
        }
        log("input lookup: no compose node found (set-text + placeholder both empty)")
        return null
    }

    /** يكتب رسالة في حقل إدخال المساعد ويرسلها بزر «إرسال». */
    private fun sendMessage(text: String) {
        var typed = false
        var composeError: String? = null
        val interaction = findInputInteraction()
        if (interaction != null) {
            typed = runCatching {
                interaction.performClick()
                interaction.performTextInput(text)
                true
            }.onFailure {
                composeError = it.message
                log("compose typing failed: ${it.message}")
            }.getOrDefault(false)
        }
        if (!typed) {
            // بديل UiAutomator — بنفس استدعاء EmulatorQaTest المثبت
            // (Until.hasObject، لا Until.findObject).
            val found = runCatching {
                device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 10000)
            }.getOrDefault(false)
            val input = if (found) device.findObject(By.clazz("android.widget.EditText")) else null
            if (input != null) {
                input.text = text
                Thread.sleep(300)
                typed = true
            } else {
                log("uiautomator EditText not found (compose error was: $composeError)")
            }
        }
        if (!typed) dumpFailureState("sendMessage-input")
        check(typed) { "assistant input field not found (compose: $composeError)" }
        val sendClicked = clickDesc("إرسال")
        if (!sendClicked) dumpFailureState("sendMessage-send")
        check(sendClicked) { "send button not found" }
        composeRule.waitForIdle()
        log("sent message: $text")
    }

    /**
     * يقرأ نص حقل الإدخال عبر الدلالات. `fetchSemanticsNode()` عضو
     * في التفاعل نفسه (بلا استيراد)، و`config.getOrNull` غير موجودة
     * في SemanticsConfiguration في BOM 2025.09.01 — لذا `contains`
     * ثم `get`، لا `getOrNull`.
     */
    private fun readInputText(): String? {
        val interaction = findInputInteraction() ?: return null
        return runCatching {
            val config = interaction.fetchSemanticsNode().config
            when {
                config.contains(SemanticsProperties.EditableText) ->
                    config[SemanticsProperties.EditableText].text
                config.contains(SemanticsProperties.Text) ->
                    config[SemanticsProperties.Text].firstOrNull()?.text
                else -> null
            }
        }.onFailure { log("readInputText failed: ${it.message}") }.getOrNull()
    }

    @After
    fun tearDown() {
        runCatching { scenario?.close() }
        scenario = null
        // تصدير اللقطات والتفريغات والسجل إلى التنزيلات المشتركة قبل
        // إلغاء تثبيت التطبيق — نفس نمط AdhanAlertQaTest/EmulatorQaTest،
        // وإلا حُذف مجلد التطبيق الخارجي معها ولم تُرفع (46446646148).
        runCatching {
            if (::shotDir.isInitialized) QaExport.exportDir(appContext(), shotDir)
        }
    }

    @Test
    fun assistantOpensAndSendsMessage() {
        launch("light")
        openAssistant()
        shot("70-assistant-chat-open")
        sendMessage("إيه اللي ورايا النهارده؟")
        // الرد يذكر مهمة اليوم المزروعة («مراجعة»)، وبلا رسالة خطأ.
        val replied = waitForTextContains("مراجعة", 20000)
        log("ASSISTANT REPLY replied=$replied")
        requireVisibleOrDump(replied, "open-send-no-reply") {
            "assistant reply mentioning today's task did not appear"
        }
        check(!textVisible("حصلت مشكلة")) { "error state shown after a plain question" }
        shot("71-assistant-reply")
        log("assistant open+send done")
    }

    @Test
    fun assistantConfirmationThenCancelRunsNothing() {
        launch("light")
        openAssistant()
        sendMessage("امسح كل مهام الأسبوع")
        // مرحلتان، لا مرحلة واحدة — حتى لا يبقى الفشل بلا تشخيص كما
        // في 46446646148: (1) هل ردّ المساعد أصلًا؟ رسالة التفاصيل
        // تُضاف مع البطاقة نفسها من applyOutcome(NeedsConfirmation)،
        // فإن غابت فالمنسّق لم يُرجع NeedsConfirmation أصلًا؛
        // (2) هل ظهرت البطاقة بعنوانها؟ المنسّق نفسه مُثبَت بفحص
        // مستقل بالكود الحقيقي: «امسح كل مهام الأسبوع» تُرجع
        // NeedsConfirmation بعنوان «حذف جماعي» فتُعرض البطاقة
        // «تأكيد: حذف جماعي»، بلا تنفيذ (0 فعل) — فالتوقّع صحيح،
        // والفشل السابق كان في المسار الحي أو الملاحظة، لا في التوقع.
        val replied = waitForTextContains("الحذف الجماعي خطوة كبيرة", 15000)
        log("ASSISTANT CONFIRM replied=$replied")
        requireVisibleOrDump(replied, "confirm-no-reply") {
            "assistant did not reply to bulk-delete at all (no confirmation details)"
        }
        // حالة «محتاج تأكيدك» + بطاقة التأكيد بعنوانها.
        val confirmShown = waitForTextContains("تأكيد: حذف جماعي", 10000)
        log("ASSISTANT CONFIRM shown=$confirmShown")
        requireVisibleOrDump(confirmShown, "confirm-no-card") {
            "bulk-delete confirmation card did not appear"
        }
        requireVisibleOrDump(
            waitForTextContains("محتاج تأكيدك", 10000),
            "confirm-no-state-label"
        ) { "NEEDS_CONFIRMATION state label not shown" }
        shot("72-assistant-confirm")
        // الإلغاء: البطاقة تختفي، والمهام باقية.
        check(clickText("إلغاء")) { "cancel button not found" }
        Thread.sleep(800)
        requireVisibleOrDump(
            waitForTextGone("تأكيد: حذف جماعي", 5000),
            "confirm-card-stuck-after-cancel"
        ) { "confirmation card still visible after cancel" }
        check(clickText("مهامي")) { "bottom tab [مهامي] not found" }
        val taskStillThere = waitForTextContains("مراجعة درس الرياضيات", 10000)
        log("ASSISTANT CANCEL taskStillThere=$taskStillThere")
        requireVisibleOrDump(taskStillThere, "confirm-cancel-deleted-task") {
            "seeded task disappeared after cancel — cancel executed something"
        }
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
        check(scrollToVisibleOnScreen("فتح صفحة شخصية المساعد")) {
            "character settings link never scrolled into view in profile tab"
        }
        check(clickText("فتح صفحة شخصية المساعد")) { "could not tap character settings link" }
        val preview = waitForTextContains("معاينة حية", 10000)
        log("ASSISTANT CHARACTER preview=$preview")
        check(preview) { "character settings screen did not open" }
        // أشكال الروبوت الثلاثة — في بطاقة الشكل أعلى الصفحة.
        check(textVisible("بوت مدمج")) { "Compact form option missing" }
        check(textVisible("بوت مداري")) { "Orbital form option missing" }
        check(textVisible("درويد المساعد")) { "Droid form option missing" }
        // على المحاكي: المعاينة ثابتة (بوابة القدرة) — والواجهة تقول ذلك صراحة.
        val staticNote = textVisible("المعاينة ثابتة على هذا الجهاز")
        log("ASSISTANT CHARACTER staticNoteOnEmulator=$staticNote")
        check(staticNote) { "emulator should show the static-fallback note, not pretend 3D renders" }
        // اختيار شكل آخر لا يكسر الصفحة — وهو أعلى الصفحة، قبل أي تمرير.
        check(clickText("بوت مداري")) { "could not tap Orbital form" }
        Thread.sleep(1000)
        check(textVisible("معاينة حية")) { "preview disappeared after picking Orbital form" }
        // اللون والحركة والاستعادة: أقسام موجودة فعلًا في الصفحة
        // (AssistantCharacterSettings.kt: «السمة اللونية» سطر 324،
        // «الحركة» سطر 382، والاستعادة سطر 464 — بنفس التسميات)،
        // لكن صفحة الإعدادات LazyColumn لا تُركّب إلا العناصر الظاهرة،
        // فالتحقق بلا تمرير يفشل رغم وجود القسم (درس 46446646148:
        // الفشل كان عند «السمة اللونية» بعد نجاح المعاينة والأشكال).
        // لذلك التمرير حتى الظهور على الشاشة قبل كل فحص.
        requireVisibleOrDump(
            scrollToVisibleOnScreen("السمة اللونية"),
            "character-color-theme"
        ) { "color theme section missing" }
        requireVisibleOrDump(
            scrollToVisibleOnScreen("الحركة"),
            "character-motion"
        ) { "motion section missing" }
        requireVisibleOrDump(
            scrollToVisibleOnScreen("استعادة الإعدادات الافتراضية"),
            "character-reset"
        ) { "reset-to-defaults missing" }
        shot("74-assistant-character-settings")
        log("assistant character settings done")
    }

    @Test
    fun assistantRtlMixedText() {
        launch("light")
        openAssistant()
        sendMessage("راجع 25 صفحة الساعة 6")
        // الرسالة المختلطة (عربي + أرقام) تظهر كما كُتبت، بلا قص.
        val shown = waitForTextContains("راجع 25 صفحة الساعة 6", 10000)
        log("ASSISTANT RTL mixedShown=$shown")
        requireVisibleOrDump(shown, "rtl-mixed-not-shown") {
            "mixed Arabic+numerals message not displayed"
        }
        // والرد يصل (أي رد، بلا خطأ).
        Thread.sleep(3000)
        check(!textVisible("حصلت مشكلة")) { "error state shown for mixed text" }
        shot("75-assistant-rtl-mixed")
        log("assistant RTL+mixed done")
    }

    @Test
    fun assistantKeyboardKeepsTypedText() {
        launch("light")
        openAssistant()
        // حقل الإدخال عبر الدلالات (BasicTextField لا يظهر دائمًا
        // كـ EditText في UiAutomator — نفس درس waitForHome) — بنفس
        // باحث الإدخال في sendMessage (نائب أولًا، ثم إجراء ضبط نص).
        val input = findInputInteraction()
        check(input != null) { "typed text lost in input field (no input node found)" }
        val typed = runCatching {
            input.performClick()
            Thread.sleep(800)
            input.performTextInput("اختبار لوحة المفاتيح")
            Thread.sleep(500)
            readInputText() == "اختبار لوحة المفاتيح"
        }.onFailure { log("keyboard typing failed: ${it.message}") }.getOrDefault(false)
        check(typed) { "typed text lost in input field" }
        device.pressBack()
        Thread.sleep(800)
        // بعد إخفاء لوحة المفاتيح: الحقل ظاهر والنص محفوظ.
        val kept = readInputText()
        check(kept == "اختبار لوحة المفاتيح") {
            "input field or typed text lost after dismissing keyboard (kept=$kept)"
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
        val replied = waitForTextContains("مراجعة", 20000)
        val replyMs = System.currentTimeMillis() - sendStart
        log("ASSISTANT-PERF reply-ms=$replyMs replied=$replied")
        requireVisibleOrDump(replied, "timing-no-reply") { "no reply within 20s" }
        check(openMs < 30000) { "assistant open too slow: ${openMs}ms" }
        check(replyMs < 20000) { "assistant reply too slow: ${replyMs}ms" }
        log("assistant timing done openMs=$openMs replyMs=$replyMs")
    }

    /**
     * شريط القبول (أولوية أحمد 2026-11-30 12:53): إنشاء مهمة من المحادثة
     * يظهر فعلًا في قائمة المهام الحقيقية — بإعادة قراءة من
     * TaskRepository ثم بالعين في واجهة «مهامي»، لا من ذاكرة وهمية.
     * العنوان «مراجعة أحياء» مميز عن المهام المزروعة («مراجعة درس
     * الرياضيات»، «حل واجب رياضيات») فلا التباس في المطابقة. علامة
     * الرد «تم إضافة المهمة» من المساعد نفسه، لا فقاعة المستخدم —
     * وهذه صيغة أمر الإضافة الصريح («ضيف») في المحرك
     * (AssistantEngine.addTaskDecision: «تم إضافة المهمة» للإضافة،
     * و«ضفت مهمة» للتذكير فقط — «فكرني/ذكرني»). التشغيل
     * 46446646148 انتظر «ضفت مهمة» ففشل رغم أن المهمة أُنشئت:
     * أثبت فحص مستقل بالكود الحقيقي نفسه (منسّق + محرك + محلل،
     * لقطة 2026-11-30 Africa/Cairo) أن الرد هو «تم إضافة المهمة
     * «مراجعة أحياء»، موعدها بكرة الساعة 18:00…» وأن المخزن يقرأ
     * العنوان والموعد و30 دقيقة — فالخطأ في توقّع الاختبار، لا في
     * التطبيق.
     */
    @Test
    fun assistantCreatesTaskWithDetailsInRealStore() {
        val ctx = appContext()
        val zone = AppTimeZone.zone(ctx)
        launch("light")
        openAssistant()
        sendMessage("ضيف مهمة مراجعة أحياء بكرة الساعة 6")
        val confirmed = waitForTextContains("تم إضافة المهمة", 20_000)
        log("ASSISTANT CREATE confirmed=$confirmed")
        requireVisibleOrDump(confirmed, "create-task-no-confirm") {
            "assistant did not confirm creating the task"
        }
        // إعادة قراءة من المخزن الحقيقي.
        val stored = runBlocking {
            TaskRepository.get(ctx).tasks()
        }.firstOrNull { it.title == "مراجعة أحياء" }
        assertNotNull(
            "لم تظهر «مراجعة أحياء» في TaskRepository بعد الإنشاء من المحادثة",
            stored
        )
        val expectedDue = LocalDateTime.of(2026, 12, 1, 18, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedDue, stored!!.dueAt)
        assertEquals(30, stored.plannedMinutes)
        // وبالعين في قائمة المهام الحقيقية.
        clickText("مهامي")
        waitForTextContains("مراجعة أحياء", 10_000)
        shot("assistant-create-real-store")
    }
}
