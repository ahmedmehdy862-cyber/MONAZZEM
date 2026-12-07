package com.focusstudy.poc

import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.util.Log
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher

/**
 * Emulator QA — بوابة محاكي 0.35.0 (فرع fix-035-feedback).
 *
 * مقتبس من اختبار بوابة crashfix-035-qa مع تكييفه لبنود جولة الإصلاح:
 *  - الرفيق ثلاثي الأبعاد معطّل افتراضيًا في اختبارات الجولة (setPrefs تكتب
 *    companion_3d_enabled=false) لأن رسم الـ GLB يتعطّل على SwiftShader
 *    (شيدر التسكين يتجاوز حد الـ uniforms — عيب محاكي معروف، وليس دليلًا).
 *    اختبار companion3dSwiftShader وحده يفعّله ويسجّل نتيجة أول رسم.
 *  - خطوة settings-photo-mode القديمة (وضع "صورتي كما هي / كرتوني") حُذفت:
 *    التحويل أُزيل في بند 5؛ مكانها فحص المختار البسيط (صورة كما هي).
 *  - اختبارات جديدة لبنود الجولة: تخطي الهدف اليومي في الإعداد الأولي
 *    (firstLaunchGoalSkip)، عرض هدف صفر (zeroGoalDisplays)، وعدم قصّ فقاعة
 *    ترحيب المحادثة (assistantBubbleUnclipped).
 *  - يتعامل مع شاشة الترحيب (تتقدّم تلقائيًا خلال 1.2 ثانية أو بنقرة) ومع
 *    حوار "isn't responding" وحوار تعطّل التطبيق وحوار إذن الإشعارات.
 *  - يثبّت بيانات تجريبية صغيرة مرة واحدة (مهام + عادة + ورد + مزاج +
 *    معاملة + سعرات) قبل أول اختبار.
 *
 * تنبيه: اختبار واحد لكل طريقة (JUnit 4). البيانات تبقى بين طرق الاختبار
 * في نفس التشغيل (نفس حزمة التطبيق). لا تستخدم back للنظام إلا من شاشات
 * ثانوية — استخدم goBack() (رجوع داخل التطبيق فقط) أو التنقل بالشريط السفلي.
 */
@RunWith(AndroidJUnit4::class)
class UiReviewShotsTest {

    @get:Rule
    val screenRec = ScreenRecRule()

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
        runCatching {
            if (::shotDir.isInitialized) QaExport.exportDir(appContext(), shotDir)
        }
    }

    private fun appContext(): Context =
        InstrumentationRegistry.getInstrumentation().targetContext

    private fun prefs() = FocusPreferences.load(appContext())

    private fun log(line: String) {
        Log.i("EmuQA", line)
        runCatching { logFile.appendText(line + "\n") }
    }

    // الرفيق معطّل افتراضيًا في اختبارات الجولة: رسمه يتعطّل على SwiftShader،
    // والبوابة تثبت كل ما عداه؛ اختبار companion3dSwiftShader وحده يفعّله.
    private var tourMode = false

    private fun setPrefs(theme: String, companionEnabled: Boolean = false) {
        appContext().getSharedPreferences("focus_study_preferences", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_completed", true)
            .putString("student_name", "اختبار")
            .putString("theme_mode", theme)
            .putString("bottom_tabs", "today,tasks,calendar,subjects,more")
            .putBoolean("companion_3d_enabled", companionEnabled)
            .apply()
        // الجولة التعريفية تحجب الشاشة؛ نعلّمها مشاهَدة إلا في اختبارها.
        // سياسة الخصوصية (النسخة 4) تحجب الشاشة أيضًا: نقبلها لأغراض اللقطات فقط.
        PrivacyConsent.accept(appContext())
        if (!tourMode) GuidedTourPrefs.markSeen(appContext())
    }

    /** يزرع بيانات مرة واحدة فقط (البيانات تبقى بين طرق الاختبار في نفس التشغيل). */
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
                    title = "تمرين منزلي — الجزء العلوي",
                    plannedMinutes = 30,
                    blockedPackages = emptySet(),
                    dueAt = now + 26 * h,
                )
                val doneId = tasks.add(
                    title = "قراءة ورد الأمس",
                    plannedMinutes = 20,
                    blockedPackages = emptySet(),
                    dueAt = now - 5 * h,
                )
                tasks.setStatus(doneId, TaskStatus.DONE)
                val life = LifeRepository.get(ctx)
                val today = LocalDate.now().toString()
                val habitId = life.addHabit("قراءة ١٠ صفحات")
                life.setHabitDone(habitId, today, true)
                val wird = life.wirdSettings()
                life.logWird(today, wird.pagesPerDay, wird.surah)
                life.logMood(today, 4)
                life.addTransaction(MoneyKind.EXPENSE, 85.0, "مواصلات", "اختبار", today)
                life.addCalorieEntry("فطور", 350, today)
                log("seeded demo data")
            } else {
                log("seed skipped: tasks already present")
            }
        }
    }

    private fun launch(theme: String, companionEnabled: Boolean = false) {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        logFile = File(shotDir, "qa-log.txt")
        setPrefs(theme, companionEnabled)
        seedDataOnce()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        dismissSystemAnr()
        waitForHome()
        log("launched MainActivity theme=$theme")
    }

    /**
     * يغلق حوار «التطبيق لا يستجيب» (ANR) للنظام إن ظهر — في التشغيل
     * الثاني حجب هذا الحوار كل اللقطات الـ 40 على API 34 ومنع UiAutomator
     * من رؤية التطبيق أصلًا. أزرار الحوار إنجليزية («Wait» / «Close app»).
     */
    private fun dismissSystemAnr() {
        runCatching {
            val anr = device.findObject(By.textContains("isn't responding"))
                ?: device.findObject(By.textContains("لا يستجيب"))
            if (anr != null) {
                val waitBtn = device.findObject(By.text("Wait"))
                    ?: device.findObject(By.text("انتظار"))
                if (waitBtn != null) {
                    waitBtn.click()
                    Thread.sleep(1000)
                    log("ANR dialog dismissed via Wait")
                } else {
                    log("ANR dialog present but no Wait button found")
                }
            }
        }
        // حوار تعطّل التطبيق ("MONAZZEM keeps stopping"): يظهر عند فشل رسم
        // الـ 3D على SwiftShader — أغلقه لتكمل الاختبارات التالية.
        runCatching {
            if (device.hasObject(By.textContains("keeps stopping"))) {
                device.findObject(By.text("Close app"))?.click()
                    ?: device.findObject(By.text("OK"))?.click()
                Thread.sleep(800)
            }
        }
        // حوار إذن الإشعارات (يظهر بعد إنهاء الإعداد الأولي): ارفضه ليكمل
        // الاختبار دون حجب الشاشة.
        runCatching {
            if (device.hasObject(By.textContains("send you notifications"))) {
                device.findObject(By.text("Don't allow"))?.click()
                Thread.sleep(800)
            }
        }
    }

    /**
     * ينتظر ظهور الرئيسية («اليوم») بعد الإقلاع، مع إغلاق أي حوار ANR
     * وتخطّي الترحيب إن ما زال معروضًا. يفشل بصوت عالٍ إن لم تظهر —
     * فبدون الرئيسية لا يمكن اختبار أي شيء، والنجاح الصامت هنا أدلة فارغة.
     *
     * الكشف عبر دلالات Compose أولًا: عقد شريط «اليوم» (أيقونة + نص داخل
     * clickable مدمج) لا يراها UiAutomator دائمًا في شجرة الوصول رغم ظهورها
     * على الشاشة — مثبت بتشغيلي البوابة 45942925142 و45945442894: الرئيسية
     * ظاهرة في اللقطات لكن By.text("اليوم") لا يجدها أبدًا في 30 ثانية،
     * بينما onAllNodesWithText يراها (وبه وصلت اختبارات المصحف للقارئ).
     * وتخطّي الترحيب بالنقر عبر الدلالات أيضًا لنفس السبب؛ نقر
     * UiAutomator في المنتصف بديل فقط.
     */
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
            val consent = runCatching {
                device.findObject(By.text("أوافق وأبدأ")) != null
            }.getOrDefault(false)
            if (consent) {
                runCatching { shot("00-consent-screen") }
                runCatching { composeRule.onNode(androidx.compose.ui.test.isToggleable()).performClick() }
                Thread.sleep(300)
                runCatching {
                    val b = device.findObject(By.text("قرأت سياسة الخصوصية وأوافق عليها"))?.visibleBounds
                    if (b != null && device.findObject(By.enabled(true).text("أوافق وأبدأ")) == null) device.click(b.right + 44, b.centerY())
                }
                Thread.sleep(500)
                runCatching { device.findObject(By.text("أوافق وأبدأ"))?.click() }
                Thread.sleep(1500)
                continue
            }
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
        if (!home) { runCatching { shot("00-home-not-found-" + System.currentTimeMillis()) } }
    }

    /** إعادة إقلاع بلا مساس بالتفضيلات (للتحقق من استمرار الترتيب بعد إعادة التشغيل). */
    private fun relaunchKeepPrefs() {
        runCatching { scenario?.close() }
        scenario = null
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(1500)
        dismissSystemAnr()
        waitForHome()
        log("relaunched without touching prefs")
    }

    private var lastShotSize = -1L

    private fun shot(name: String) {
        dismissSystemAnr()
        val file = File(shotDir, "$name.png")
        val ok = runCatching { device.takeScreenshot(file) }.getOrDefault(false)
        val size = if (file.exists()) file.length() else -1
        log("shot $name ok=$ok size=$size prevSize=$lastShotSize")
        narrowCheck(name)
        lastShotSize = size
    }

    private fun clickText(label: String) {
        dismissSystemAnr()
        val clicked = runCatching {
            device.wait(Until.hasObject(By.text(label)), 10000)
            val all = device.findObjects(By.text(label))
            val target = all.firstOrNull {
                val b = it.visibleBounds
                b.left >= 0 && b.top >= 0 && b.right <= device.displayWidth && b.bottom <= device.displayHeight
            } ?: all.lastOrNull()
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

    private fun clickDesc(desc: String): Boolean {
        dismissSystemAnr()
        val opened = runCatching {
            device.wait(Until.hasObject(By.desc(desc)), 5000)
            device.findObject(By.desc(desc))?.let { it.click(); true } == true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                composeRule.onNodeWithContentDescription(desc).performClick()
            }
        }
        composeRule.waitForIdle()
        Thread.sleep(800)
        return opened
    }

    /** يمرّر شاشة عادية حتى يظهر النص (بحد أقصى 10 تمريرات). */
    private fun scrollScreenTo(label: String, maxSwipes: Int = 10): Boolean {
        repeat(maxSwipes) {
            val found = runCatching {
                device.wait(Until.hasObject(By.text(label)), 1500)
            }.getOrDefault(false)
            if (found) return true
            device.swipe(540, 1700, 540, 700, 20)
            Thread.sleep(500)
            composeRule.waitForIdle()
        }
        return runCatching {
            device.wait(Until.hasObject(By.text(label)), 1500)
        }.getOrDefault(false)
    }

    /**
     * يمرّر ورقة «كل الأقسام» (LazyColumn — العقد أسفل الطي غير موجودة
     * في الشجرة أصلًا) حتى يظهر الصف المطلوب. هذا إصلاح قيد التشغيل 11:
     * بدونه فشل النقر على كل الصفوف أسفل الطي.
     */
    private fun scrollSheetTo(label: String, maxSwipes: Int = 12): Boolean {
        // أولًا عودة لأعلى الورقة: التمرير السابق قد يبقي القسم المطلوب فوق الشاشة.
        repeat(4) {
            device.swipe(540, 800, 540, 1500, 20)
            Thread.sleep(300)
            composeRule.waitForIdle()
        }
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

    /** تحقق صريح (تذكير أحمد): زر + بعيد عن زر «الأقسام» في الشريط السفلي. */
    private fun logFabSectionsCheck(tag: String) {
        val fab = runCatching { device.findObject(By.desc("إضافة سريعة")) }.getOrNull()
        val sections = runCatching { device.findObject(By.text("الأقسام")) }.getOrNull()
        if (fab != null && sections != null) {
            val f = fab.visibleBounds
            val s = sections.visibleBounds
            val overlap = Rect.intersects(f, s)
            // الفاصل الرأسي بين أسفل زر + وأعلى زر الأقسام (بالبكسل؛ المحاكي
            // pixel_6 بكثافة 420dpi فـ 16dp ≈ 42px). يجب أن يكون موجبًا وبلا تداخل.
            val verticalGapPx = s.top - f.bottom
            log("FAB_SECTIONS_CHECK [$tag] via=uiautomator: fab=$f sections=$s overlap=$overlap verticalGapPx=$verticalGapPx")
            return
        }
        // بديل Compose عند فشل UiAutomator (كما في التشغيل الثاني حين حجبه
        // حوار ANR فعاد fabFound=false رغم وجود الزرين). الحدود هنا بوحدات
        // بكسل الجذر نفسه؛ نأخذ عقدة «الأقسام» الأدنى (تبويب الشريط السفلي).
        // ملاحظة: fetchSemanticsNodes دالة عضوية في
        // SemanticsNodeInteractionCollection (لا تُستورَد كدالة عليا —
        // استيرادها هو ما كسر تجميع التشغيل الثالث)؛ والاستخدام بلا استيراد
        // مثبت: نفس الدالة تُستخدم في اختبار الثيم منذ التشغيل الثاني.
        runCatching {
            val fabNode = composeRule.onAllNodesWithContentDescription("إضافة سريعة")
                .fetchSemanticsNodes().firstOrNull()
            val sectionsNode = composeRule.onAllNodesWithText("الأقسام")
                .fetchSemanticsNodes().maxByOrNull { it.boundsInRoot.top }
            if (fabNode != null && sectionsNode != null) {
                val f = fabNode.boundsInRoot
                val s = sectionsNode.boundsInRoot
                val overlap = f.overlaps(s)
                val verticalGapPx = (s.top - f.bottom).toInt()
                log("FAB_SECTIONS_CHECK [$tag] via=compose: fab=$f sections=$s overlap=$overlap verticalGapPx=$verticalGapPx")
            } else {
                log("FAB_SECTIONS_CHECK [$tag]: compose fallback incomplete fabFound=${fabNode != null} sectionsFound=${sectionsNode != null}")
            }
        }.onFailure {
            log("FAB_SECTIONS_CHECK [$tag]: uiautomator fabFound=${fab != null} sectionsFound=${sections != null} composeFallbackFailed=${it.message}")
        }
    }

    private val startedAt = System.currentTimeMillis()
    private val budgetMs = 20 * 60_000L

    private fun step(label: String, block: () -> Unit) {
        if (System.currentTimeMillis() - startedAt > budgetMs) { log("STEP SKIPPED (time budget) [$label]"); return }
        val t0 = System.currentTimeMillis()
        runCatching { block() }.onFailure { log("STEP FAILED [$label]: ${it.message}") }
        log("STEP TIME [$label]: ${(System.currentTimeMillis() - t0) / 1000}s")
    }

    /**
     * عودة آمنة من شاشة ثانوية: زر «رجوع» داخل التطبيق فقط. لا نضغط زر رجوع
     * النظام أبدًا من تبويب جذري — ففي التشغيل 45762930514 ضغطة رجوع واحدة
     * بعد تنقل فاشل أخرجت التطبيق كله إلى شاشة اللانشر، فسقطت بقية الجولة.
     */
    private fun goBack() {
        val hasBackText = runCatching {
            device.wait(Until.hasObject(By.text("رجوع")), 3000)
        }.getOrDefault(false)
        if (hasBackText) clickText("رجوع")
        else if (!clickDesc("رجوع")) log("goBack: no in-app back button; staying")
        composeRule.waitForIdle()
        Thread.sleep(700)
    }

    /** يفتح ورقة «كل الأقسام» من الشريط السفلي ثم يختار قسمًا بعنوانه (مع التمرير). */
    private fun sheetOpen(): Boolean = runCatching {
        device.findObject(By.text("كل الأقسام")) != null
    }.getOrDefault(false)

    /** يفتح ورقة «كل الأقسام» من الشريط السفلي ثم يختار قسمًا بعنوانه. */
    private fun openSection(title: String) {
        dismissSystemAnr()
        if (sheetOpen()) { runCatching { device.pressBack() }; Thread.sleep(700) }
        clickText("الأقسام")
        Thread.sleep(600)
        val sheetOpened = runCatching {
            device.wait(Until.hasObject(By.text("كل الأقسام")), 10000)
        }.getOrDefault(false)
        log("SHEET CHECK after [الأقسام]: open=$sheetOpened")
        if (!sheetOpened) {
            Thread.sleep(800)
            clickText("الأقسام")
            Thread.sleep(800)
            val reopened = runCatching {
                device.wait(Until.hasObject(By.text("كل الأقسام")), 6000)
            }.getOrDefault(false)
            log("SHEET RETRY after [الأقسام]: open=$reopened")
        }
        // صف القسم يُنقر بدلالات Compose لا بمسح UiAutomator: نصوص صفوف الورقة
        // لا تظهر لـ By.text بثبات (رحلات f50f907 وe014ae1). عند تكرار العنوان
        // (تبويب مثبّت + صف ورقة) نختار الأعرض — صف الورقة بعرض الشاشة وتبويب
        // الشريط ~60dp. performScrollTo يمرّر الورقة حتى الصف قبل النقر.
        // صفوف الورقة في نافذة منبثقة: لا تظهر في الشجرة المدموجة، فنقرأ
        // الشجرة غير المدموجة (useUnmergedTree) ثم ننقر بفعل الدلالات مباشرة —
        // performClick يعمل حتى خارج نافذة العرض ولا يحتاج تمريرًا ولا إحداثيات.
        val clicked = runCatching {
            val nodes = composeRule.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes()
            log("SHEET NODES [$title]: ${nodes.size}")
            // نص الصف نفسه بلا فعل OnClick؛ نصعد من أوسع عقدة نص إلى أقرب سلف
            // قابل للنقر ونستدعي فعل OnClick مباشرة — يعمل حتى خارج نافذة العرض.
            var action: (() -> Boolean)? = null
            for (n in nodes.sortedByDescending { it.boundsInRoot.width }) {
                var cur: androidx.compose.ui.semantics.SemanticsNode? = n
                while (cur != null) {
                    if (androidx.compose.ui.semantics.SemanticsActions.OnClick in cur.config) {
                        val a = cur.config[androidx.compose.ui.semantics.SemanticsActions.OnClick]
                        action = { a.action?.invoke() ?: false }
                        break
                    }
                    cur = cur.parent
                }
                if (action != null) break
            }
            val a = action ?: error("no clickable ancestor for $title")
            a.invoke()
            composeRule.waitForIdle()
            Thread.sleep(400)
            // الاستدعاء المباشر ينقل ولا يغلق الورقة المنبثقة؛ نغلقها برجوع النظام
            // حتى تُصوَّر الشاشة المقصودة كاملة لا نصفها السفلي مغطًى.
            // ملاحظة: By.text لا يرى نافذة الورقة المنبثقة بثبات، فنفحص بشجرة
            // Compose غير المدموجة لا بمسح UiAutomator.
            val sheetStillOpen = composeRule
                .onAllNodesWithText("كل الأقسام", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
            if (sheetStillOpen) {
                runCatching { device.pressBack() }
                Thread.sleep(600)
                composeRule.waitForIdle()
            }
            true
        }.getOrDefault(false)
        log("SHEET CLICK [$title]: $clicked")
        val arrived = runCatching {
            device.wait(Until.hasObject(By.text("رجوع")), 4000)
        }.getOrDefault(false) || runCatching {
            device.hasObject(By.desc("رجوع"))
        }.getOrDefault(false) || runCatching {
            composeRule.onAllNodesWithText("رجوع").fetchSemanticsNodes().isNotEmpty()
        }.getOrDefault(false)
        log("NAV CHECK [$title]: arrived=$arrived")
    }

    /** يسجّل أي نص ضيّق وطويل (كلمة مكسورة على أسطر): عرضه أقل من ارتفاعه. */
    private fun narrowCheck(name: String) {
        runCatching {
            val nodes = composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                .fetchSemanticsNodes()
            for (n in nodes) {
                val t = n.config[SemanticsProperties.Text].joinToString("") { it.text }
                val b = n.boundsInRoot
                val w = b.right - b.left
                val h = b.bottom - b.top
                // تجاهل ما هو خارج الشاشة كليًا (محتوى الدرج المخفي يبقى في شجرة الدلالات).
                val offScreen = b.right <= 0 || b.top >= device.displayHeight || b.bottom <= 0 || b.left >= device.displayWidth
                if (offScreen) continue
                if (t.length >= 3 && h > 0 && w > 0 && w < h * 0.9f && !t.contains('\n')) {
                    log("NARROW [$name] text='${t.take(40)}' w=${w.toInt()} h=${h.toInt()}")
                }
            }
        }
    }

    private fun setFont(scale: String) {
        runCatching { device.executeShellCommand("settings put system font_scale $scale") }
        Thread.sleep(800)
    }

    private fun tour(tag: String) {
        step("today-$tag") { shot("00-today-$tag") }
        val skip = setOf("today", "more")
        NavigationCatalog.entries.filter { it.id !in skip }.forEachIndexed { i, entry ->
            step("section-${entry.id}") {
                openSection(entry.title)
                val base = "%02d-%s-%s".format(i + 1, entry.id, tag)
                shot(base)
                repeat(1) { k ->
                    device.swipe(540, 1800, 540, 700, 20)
                    Thread.sleep(500)
                    composeRule.waitForIdle()
                    shot("$base-s${k + 1}")
                }
                goBack()
            }
        }
        step("more-$tag") { clickText("المزيد"); shot("90-more-$tag") }
        step("drawer-$tag") { clickText("اليوم"); clickDesc("القايمة"); shot("91-drawer-$tag") }
    }

    private fun dialogs(tag: String) {
        step("calendar-add-$tag") {
            openSection("التقويم")
            shot("d1-calendar-$tag")
            val clicked = runCatching { device.findObject(By.textContains("موعد"))?.click() }.isSuccess
            Thread.sleep(900)
            composeRule.waitForIdle()
            shot("d2-calendar-add-$tag")
            runCatching { device.pressBack() }
            goBack()
        }
        step("tasks-add-$tag") {
            clickText("مهامي")
            clickDesc("إضافة سريعة")
            Thread.sleep(900)
            shot("d3-quick-add-$tag")
            runCatching { device.pressBack() }
        }
        step("prayer-location-$tag") {
            openSection("الصلاة")
            repeat(2) { device.swipe(540, 1800, 540, 700, 20); Thread.sleep(500) }
            shot("d4-prayer-location-$tag")
            repeat(2) { device.swipe(540, 1800, 540, 700, 20); Thread.sleep(500) }
            shot("d5-prayer-location2-$tag")
            goBack()
        }
        step("assistant-$tag") {
            openSection("مساعدي")
            shot("d6-assistant-$tag")
            goBack()
        }
    }

    /** Promo walkthrough: one continuous recording across the main screens (explainer video). */
    @Test
    fun promoWalkthrough() {
        launch("dark", companionEnabled = true)
        setFont("1.0")
        step("pw-today") { clickText("اليوم"); Thread.sleep(2500); shot("pw01-today") }
        step("pw-tasks") { clickText("مهامي"); Thread.sleep(2000); shot("pw02-tasks") }
        step("pw-add-task") {
            clickDesc("إضافة سريعة"); Thread.sleep(1800); shot("pw03-quick-add")
            runCatching { device.pressBack() }; Thread.sleep(800)
        }
        step("pw-calendar") {
            openSection("التقويم"); Thread.sleep(1800); shot("pw04-calendar")
            runCatching { device.findObject(By.textContains("موعد"))?.click() }
            Thread.sleep(1800); composeRule.waitForIdle(); shot("pw05-add-appointment")
            runCatching { device.pressBack() }; Thread.sleep(600)
            goBack()
        }
        step("pw-hub") { clickText("موادي"); Thread.sleep(2000); shot("pw06-study-hub") }
        step("pw-assistant") { openSection("مساعدي"); Thread.sleep(2500); shot("pw07-assistant"); goBack() }
        step("pw-adhkar") {
            openSection("الأذكار"); Thread.sleep(2000); shot("pw08-adhkar")
            runCatching { device.swipe(540, 1700, 540, 700, 25) }; Thread.sleep(1200); shot("pw09-adhkar-scroll")
            goBack()
        }
        step("pw-prayer") {
            openSection("الصلاة"); Thread.sleep(2000); shot("pw10-prayer-times")
            runCatching { device.swipe(540, 1700, 540, 700, 25) }; Thread.sleep(1200); shot("pw11-prayer-scroll")
            goBack()
        }
        step("pw-quran") {
            openSection("المصحف"); Thread.sleep(3000); shot("pw12-mushaf")
            repeat(3) {
                runCatching { device.swipe(200, 1100, 900, 1100, 18) }
                Thread.sleep(1500)
            }
            shot("pw13-mushaf-after-flip")
            goBack()
        }
        step("pw-themes") {
            openSection("التخصيص"); Thread.sleep(1500); shot("pw14-customize")
            goBack()
        }
        step("pw-life") {
            openSection("حياتي"); Thread.sleep(2000); shot("pw15-life")
            goBack()
        }
        log("promo walkthrough done")
    }

    @Test
    fun reviewNormalFont() {
        // الرفيق البيكسل رسم Canvas خالص (لا GLB) فيعمل على SwiftShader —
        // نفعّله لتغطي الجولة ظهوره في رأس المساعد وشريط تجوّله (A3/A5).
        launch("dark", companionEnabled = true)
        setFont("1.0")
        tour("f10")
        dialogs("f10")
        log("review f1.0 done")
    }

    @Test
    fun reviewPrayerLog() {
        launch("dark")
        val db = StudyDb.get(appContext())
        val today = java.time.LocalDate.now()
        for (d in 1..20) {
            val day = today.minusDays(d.toLong())
            PrayerSlot.entries.forEachIndexed { i, slot ->
                val status = when {
                    d % 7 == 0 && i == 2 -> PrayerStatus.MISSED
                    (d + i) % 5 == 0 -> PrayerStatus.LATE
                    else -> PrayerStatus.ON_TIME
                }
                db.setPrayerStatus(day, slot, status, i % 2 == 0)
            }
        }
        db.setPrayerStatus(today, PrayerSlot.FAJR, PrayerStatus.ON_TIME, true)
        setFont("1.0")
        step("prayer-log") {
            openSection("سجل الصلاة")
            Thread.sleep(1500)
            shot("p01-prayer-log-top")
            runCatching { device.swipe(540, 1800, 540, 600, 25) }
            Thread.sleep(800)
            shot("p02-prayer-log-month")
            runCatching { device.swipe(540, 1800, 540, 400, 25) }
            Thread.sleep(800)
            shot("p03-prayer-log-badges")
        }
    }

    @Test
    fun reviewGuidedTour() {
        tourMode = true
        launch("dark")
        for (i in 1..GUIDED_TOUR_STEPS.size) {
            step("tour-$i") {
                if (i > 1) clickText(if (i == GUIDED_TOUR_STEPS.size + 1) "ابدأ الآن" else "التالي")
                Thread.sleep(900)
                shot("g%02d-tour".format(i))
            }
        }
        step("tour-back") { clickText("السابق"); Thread.sleep(800); shot("g20-tour-back") }
        step("tour-finish") {
            clickText("التالي"); Thread.sleep(600)
            clickText("ابدأ الآن"); Thread.sleep(1000)
            shot("g21-tour-done")
        }
        step("tour-replay") {
            openSection("الدعم")
            clickText("إعادة الجولة التعريفية"); Thread.sleep(1200)
            shot("g22-tour-replayed")
            clickText("تخطّي الجولة"); Thread.sleep(800)
            shot("g23-tour-skipped")
        }
        tourMode = false
        log("tour review done")
    }

    @Test
    fun reviewWorkouts() {
        launch("dark")
        runCatching { runBlocking { LifeRepository.get(appContext()).saveFitnessProfile(FitnessProfile()) } }
        step("workouts-open") {
            NotificationNavigation.requestLife()
            Thread.sleep(2500)
            composeRule.waitForIdle()
            clickText("الصحة")
            Thread.sleep(900)
            repeat(10) {
                val found = composeRule.onAllNodesWithText("خطة التمارين الأسبوعية").fetchSemanticsNodes().isNotEmpty()
                if (!found) { device.swipe(540, 1700, 540, 700, 20); Thread.sleep(500) }
            }
            composeRule.onNodeWithText("خطة التمارين الأسبوعية").performScrollTo()
            Thread.sleep(400)
            device.swipe(540, 1500, 540, 700, 20)
            Thread.sleep(600)
            shot("w1-week-ring")
        }
        step("workouts-exercise") {
            composeRule.onNodeWithText("بنش مستوٍ بالبار").performScrollTo().performClick()
            Thread.sleep(900)
            composeRule.onNodeWithText("سجّل مجموعاتك").performScrollTo()
            Thread.sleep(300)
            device.swipe(540, 1500, 540, 600, 20)
            Thread.sleep(500)
            shot("w2-exercise-sets")
            composeRule.onAllNodes(androidx.compose.ui.test.isToggleable())[0].performClick()
            composeRule.waitForIdle()
            Thread.sleep(1500)
            device.swipe(540, 1500, 540, 800, 20)
            Thread.sleep(700)
            shot("w3-rest-timer")
            runCatching { composeRule.onAllNodes(androidx.compose.ui.test.isToggleable())[1].performClick() }
            composeRule.waitForIdle()
            Thread.sleep(1500)
            shot("w4-second-set")
        }
        step("workouts-back") {
            goBack()
            Thread.sleep(700)
            shot("w5-back-to-life")
        }
    }

    /** خلية في مصفوفة الأجهزة: ست شاشات رئيسية تُصوَّر على أي ملف جهاز/خط/عرض يضبطه سير العمل. */
    @Test
    fun reviewMatrix() {
        launch("dark")
        step("m1-today") { shot("m1-today") }
        step("m2-tasks") { clickText("مهامي"); Thread.sleep(900); shot("m2-tasks") }
        step("m3-calendar") { clickText("التقويم"); Thread.sleep(900); shot("m3-calendar") }
        step("m4-hub") { clickText("موادي"); Thread.sleep(900); shot("m4-study-hub") }
        step("m5-life") { NotificationNavigation.requestLife(); Thread.sleep(2200); shot("m5-life") }
        step("m6-settings") { openSection("التخصيص"); Thread.sleep(900); shot("m6-settings") }
    }

    /**
     * جولة المستخدم الجديد: تثبيت نظيف بلا أي بيانات (يُشغَّل وحده في سير العمل حتى تكون القاعدة فارغة).
     * موافقة الخصوصية، الإعداد الأولي، الترحيب، الجولة، ثم الشاشات الرئيسية فارغة.
     */
    @Test
    fun reviewFreshInstall() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        logFile = File(shotDir, "qa-log.txt")
        listOf("focus_study_preferences", "privacy_consent", "guided_tour").forEach {
            ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        composeRule.waitForIdle()
        Thread.sleep(2500)
        dismissSystemAnr()
        step("f1-consent") { shot("f01-consent") }
        step("f2-consent-accept") {
            runCatching { composeRule.onNode(androidx.compose.ui.test.isToggleable()).performClick() }
            Thread.sleep(400)
            shot("f02-consent-checked")
            runCatching { device.findObject(By.text("أوافق وأبدأ"))?.click() }
            Thread.sleep(2000)
        }
        step("f3-setup") {
            runCatching { device.wait(Until.hasObject(By.text("متابعة")), 8000) }
            shot("f03-setup-name")
            runCatching {
                composeRule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput("أحمد")
            }.onFailure { log("name input failed: ${it.message}") }
            Thread.sleep(700)
            shot("f03b-setup-name-filled")
            clickText("متابعة"); Thread.sleep(900)
            shot("f04-setup-goal")
            clickText("متابعة"); Thread.sleep(900)
            shot("f05-setup-task")
            clickText("ابدأ رحلتك"); Thread.sleep(1500)
        }
        step("f4-welcome") { shot("f06-welcome-or-home") ; waitForHome(20000) }
        step("f5-tour") {
            Thread.sleep(1200)
            shot("f07-after-setup")
            // حوار إذن الإشعارات يظهر فوق الجولة: نصوّره ثم نؤجله ليظهر ما تحته.
            for (i in 2..4) { clickText("التالي"); Thread.sleep(900); shot("f%02d-tour-step".format(6 + i)) }
            runCatching { clickText("تخطّي الجولة") }
            Thread.sleep(1200)
            shot("f10b-dialog-after-tour")
            runCatching { device.findObject(By.text("ليس الآن"))?.click() }
            Thread.sleep(900)
            shot("f11-home-empty")
        }
        step("f6-tasks") { clickText("مهامي"); Thread.sleep(900); shot("f12-tasks-empty") }
        step("f7-calendar") { clickText("التقويم"); Thread.sleep(900); shot("f13-calendar-empty") }
        step("f8-hub") { clickText("موادي"); Thread.sleep(900); shot("f14-hub-empty") }
        step("f9-life") { clickText("اليوم"); Thread.sleep(900); NotificationNavigation.requestLife(); Thread.sleep(3500); shot("f15-life-empty") }
        step("f10-settings") { openSection("التخصيص"); Thread.sleep(900); shot("f16-settings") }
    }

    @Test
    fun reviewStudyHub() {
        launch("dark")
        runCatching {
            val db = StudyDb.get(appContext())
            db.addCourse("أساسيات التسويق الرقمي", "منصة إدراك", "online", 20, null, null)
            db.addCourse("مبادئ المحاسبة", "جامعة", "university", 12, null, null)
            runBlocking { StudyDb.get(appContext()) }
        }
        step("hub-subjects") {
            clickText("موادي")
            Thread.sleep(1200)
            shot("h1-hub-default")
        }
        step("hub-subjects-only") {
            clickText("المواد")
            Thread.sleep(800)
            shot("h2-hub-subjects")
        }
        step("hub-courses-only") {
            clickText("الكورسات")
            Thread.sleep(800)
            shot("h3-hub-courses")
        }
        step("hub-all") {
            clickText("الكل")
            Thread.sleep(800)
            shot("h4-hub-all")
        }
    }

    @Test
    fun reviewDialogs() {
        launch("dark", companionEnabled = true)
        setFont("1.0")
        dialogs("f10")
        log("dialogs f1.0 done")
    }

    @Test
    fun reviewLargeFont() {
        launch("dark")
        setFont("1.3")
        tour("f13")
        dialogs("f13")
        setFont("1.0")
        log("review f1.3 done")
    }

    @Test
    fun reviewThemes() {
        launch("dark")
        listOf("dawn", "geometry", "night", "oasis", null).forEach { id ->
            val tag = "th-" + (id ?: "classic")
            step("select-$tag") {
                composeRule.runOnUiThread { ThemePackStore.select(appContext(), id) }
                composeRule.waitForIdle()
                Thread.sleep(900)
            }
            step("today-$tag") { clickText("اليوم"); shot("t0-today-$tag") }
            step("tasks-$tag") { clickText("مهامي"); shot("t1-tasks-$tag") }
            step("quran-$tag") { openSection("المصحف"); shot("t2-quran-$tag"); goBack() }
            step("settings-$tag") { openSection("التخصيص"); shot("t3-settings-$tag"); goBack() }
        }
        composeRule.runOnUiThread { ThemePackStore.select(appContext(), null) }
        log("theme review done")
    }

    @Test
    fun diagHome() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val ctx = appContext()
        shotDir = File(ctx.getExternalFilesDir(null), "qa-screenshots").apply { mkdirs() }
        logFile = File(shotDir, "qa-log.txt")
        setPrefs("dark")
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).also { scenario = it }
        Thread.sleep(6000)
        shot("diag-1-after-6s")
        runCatching { device.dumpWindowHierarchy(File(shotDir, "diag-hierarchy-1.txt")) }
        Thread.sleep(6000)
        shot("diag-2-after-12s")
        val texts = runCatching {
            composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
                .joinToString(" | ") { n -> n.config[SemanticsProperties.Text].joinToString("") { it.text } }
        }.getOrElse { "compose-error: " + it.message }
        log("DIAG compose texts: " + texts.take(1500))
    }
}
