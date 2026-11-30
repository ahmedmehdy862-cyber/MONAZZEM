package com.focusstudy.poc.desktop

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.focusstudy.poc.desktop.db.MonazzemDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

/**
 * اختبارات المرحلة 5 (v36) — التكافؤ + الويدجتات العائمة + Tray + بدء
 * التشغيل + استمرارية المؤقت. كلها منطق خالص أو قاعدة في الذاكرة؛
 * لا شبكة ولا ويندوز حقيقي (JNA/AWT محميان ويُختبران عبر واجهاتهما).
 */
class Phase5Test {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var repo: DesktopRepository
    private lateinit var tmpDir: File

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        MonazzemDatabase.Schema.create(driver)
        repo = DesktopRepository(MonazzemDatabase(driver))
        tmpDir = File(System.getProperty("java.io.tmpdir"), "monazzem-phase5-${System.nanoTime()}")
        tmpDir.mkdirs()
    }

    @After
    fun tearDown() {
        runCatching { driver.close() }
        tmpDir.deleteRecursively()
    }

    // ---------------------------------------------------------- مواقيت

    @Test
    fun prayerTimesCairoOrdered() {
        // منطقة القاهرة صراحةً — الـ runner في CI على UTC، ولو حُسبت
        // بالمنطقة الافتراضية لانزاحت المواقيت ساعتين.
        val cairo = java.time.ZoneId.of("Africa/Cairo")
        val times = PrayerTimes.compute(LocalDate.of(2026, 11, 30), zone = cairo)
        assertTrue(times.fajr < times.sunrise)
        assertTrue(times.sunrise < times.dhuhr)
        assertTrue(times.dhuhr < times.asr)
        assertTrue(times.asr < times.maghrib)
        assertTrue(times.maghrib < times.isha)
        // القاهرة في 30 نوفمبر: الظهر قريب من منتصف النهار، والمغرب مساءً مبكرًا.
        assertTrue(times.dhuhr in LocalTime.of(11, 0)..LocalTime.of(12, 30))
        assertTrue(times.maghrib in LocalTime.of(16, 30)..LocalTime.of(18, 30))
        assertTrue(times.fajr in LocalTime.of(3, 0)..LocalTime.of(6, 0))
    }

    @Test
    fun prayerTimesNextPrayer() {
        val cairo = java.time.ZoneId.of("Africa/Cairo")
        val times = PrayerTimes.compute(LocalDate.of(2026, 11, 30), zone = cairo)
        val (name, _) = times.nextPrayer(LocalTime.of(3, 0))
        assertEquals("الفجر", name)
        val (lateName, _) = times.nextPrayer(LocalTime.of(23, 0))
        assertEquals("الفجر", lateName)
    }

    // ---------------------------------------------------------- مصحف وأذكار

    @Test
    fun quranPageOneIsFatiha() {
        val ayahs = QuranData.pageAyahs(1)
        assertEquals(7, ayahs.size)
        assertTrue(ayahs.all { it.surah == 1 })
        assertEquals(1, ayahs.first().ayah)
        assertEquals(7, ayahs.last().ayah)
        assertEquals(604, QuranData.pageRanges.size)
        assertEquals("الفاتحة", QuranData.surahName(1))
        assertEquals("الناس", QuranData.surahName(114))
    }

    @Test
    fun quranAyahOfDayDeterministic() {
        val date = LocalDate.of(2026, 11, 30)
        val first = QuranData.ayahOfDay(date)
        val second = QuranData.ayahOfDay(date)
        assertNotNull(first)
        assertEquals(first, second)
        assertTrue(first!!.surah in 1..114)
    }

    @Test
    fun adhkarLoadsFromBundledJson() {
        assertEquals(24, QuranData.adhkar.size)
        assertTrue(QuranData.adhkar.all { it.text.isNotBlank() && it.repeat >= 1 })
        assertEquals(1, QuranData.adhkar.first().repeat)
        assertTrue(QuranData.adhkarSource.isNotBlank())
        assertEquals(5, QuranData.ZOOM_LEVELS.size)
        assertEquals(1.0f, QuranData.ZOOM_LEVELS[QuranData.DEFAULT_ZOOM_INDEX])
    }

    @Test
    fun adhkarProgressCountsDownAndResets() {
        val progress = AdhkarProgress.default(tmpDir)
        val item = AdhkarItem(75, "اختبار", 3)
        val day = "2026-11-30"
        assertEquals(3, progress.remaining(item, day))
        assertEquals(2, progress.completeOnce(item, day))
        assertEquals(1, progress.completeOnce(item, day))
        assertEquals(0, progress.completeOnce(item, day))
        assertEquals(0, progress.completeOnce(item, day))
        progress.reset(item, day)
        assertEquals(3, progress.remaining(item, day))
    }

    // ---------------------------------------------------------- مساعد

    @Test
    fun assistantAddsAndCompletesTask() {
        val engine = AssistantDesktopEngine(
            repo,
            AssistantDesktopStore.default(tmpDir),
            FocusTimer(CoroutineScope(Dispatchers.Unconfined)),
        )
        val today = "2026-11-30"
        val added = engine.respond("أضف مهمة مذاكرة رياضيات 30 دقيقة", today)
        assertTrue(added.text.contains("مذاكرة رياضيات"))
        assertEquals(1, repo.tasks().size)
        val done = engine.respond("أكمل مهمة مذاكرة", today)
        assertTrue(done.text.contains("أحسنت"))
        assertTrue(repo.tasks().first().isDone)
    }

    @Test
    fun assistantDeleteNeedsConfirmation() {
        val engine = AssistantDesktopEngine(
            repo,
            AssistantDesktopStore.default(tmpDir),
            FocusTimer(CoroutineScope(Dispatchers.Unconfined)),
        )
        repo.addTask("مهمة للحذف", 10)
        val ask = engine.respond("احذف مهمة للحذف", "2026-11-30")
        assertNotNull(ask.pendingConfirmation)
        assertEquals(1, repo.tasks().size)
        val confirmed = engine.respond("نعم", "2026-11-30")
        assertTrue(confirmed.text.contains("حذفت"))
        assertTrue(repo.tasks().isEmpty())
    }

    @Test
    fun assistantLogsWirdAndMood() {
        val engine = AssistantDesktopEngine(
            repo,
            AssistantDesktopStore.default(tmpDir),
            FocusTimer(CoroutineScope(Dispatchers.Unconfined)),
        )
        val today = "2026-11-30"
        engine.respond("سجل ورد اليوم", today)
        assertTrue(repo.wirdLogged(today))
        engine.respond("مزاجي اليوم جيد", today)
        assertEquals(4, repo.moodFor(today))
    }

    @Test
    fun normalizeArabicDesktop() {
        assertEquals("احمد", normalizeArabicDesktop("أحمد"))
        assertEquals("مذاكره", normalizeArabicDesktop("مُذاكَرَة"))
        assertEquals("السلام عليكم", normalizeArabicDesktop("السـلام عليكم"))
    }

    // ---------------------------------------------------------- مهام: تجميع وفلترة

    private fun task(id: Long, title: String, dueAt: Long? = null, done: Boolean = false) =
        DesktopTask(id, title, 25, 0, done, 0L, "study", null, 1, if (done) "done" else "todo", dueAt)

    @Test
    fun taskGroupsByDueDate() {
        val today = LocalDate.of(2026, 11, 30)
        val zone = java.time.ZoneId.systemDefault()
        fun ms(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val tasks = listOf(
            task(1, "متأخرة", ms(today.minusDays(2))),
            task(2, "اليوم", ms(today)),
            task(3, "غدا", ms(today.plusDays(1))),
            task(4, "لاحقا", ms(today.plusDays(5))),
            task(5, "بلا موعد"),
            task(6, "منجزة", done = true),
        )
        val grouped = groupTasksDesktop(tasks, today)
        assertEquals(TaskGroup.OVERDUE, taskGroupOf(tasks[0], today))
        assertEquals(TaskGroup.TODAY, taskGroupOf(tasks[1], today))
        assertEquals(TaskGroup.TOMORROW, taskGroupOf(tasks[2], today))
        assertEquals(TaskGroup.LATER, taskGroupOf(tasks[3], today))
        assertEquals(TaskGroup.NO_DATE, taskGroupOf(tasks[4], today))
        assertEquals(TaskGroup.DONE, taskGroupOf(tasks[5], today))
        assertEquals(listOf(TaskGroup.OVERDUE, TaskGroup.TODAY, TaskGroup.TOMORROW, TaskGroup.LATER, TaskGroup.NO_DATE, TaskGroup.DONE), grouped.keys.toList())
    }

    @Test
    fun taskFilterAndArabicSearch() {
        val today = LocalDate.of(2026, 11, 30)
        val tasks = listOf(
            task(1, "مذاكرة رياضيات"),
            task(2, "شراء خضار"),
            task(3, "مذاكرة فيزياء", done = true),
        )
        assertEquals(2, filterTasksDesktop(tasks, TaskFilter.ALL, "مذاكره", today).size)
        assertEquals(1, filterTasksDesktop(tasks, TaskFilter.ACTIVE, "مذاكره", today).size)
        assertEquals(1, filterTasksDesktop(tasks, TaskFilter.DONE, "", today).size)
        assertEquals(0, filterTasksDesktop(tasks, TaskFilter.ALL, "غير موجود", today).size)
    }

    // ---------------------------------------------------------- ويدجتات عائمة

    @Test
    fun floatingGeometryRoundTripAndClamp() {
        val store = FloatingWidgetStore.default(tmpDir)
        assertEquals(FloatingGeometry.DEFAULT, store.geometry("tasbeeh"))
        store.saveGeometry("tasbeeh", FloatingGeometry(100, 200, 320, 240))
        assertEquals(FloatingGeometry(100, 200, 320, 240), store.geometry("tasbeeh"))
        assertEquals(FloatingGeometry(0, 0, 180, 120), FloatingGeometry.parse("0,0,10,10"))
        assertEquals(FloatingGeometry.DEFAULT, FloatingGeometry.parse("garbage"))
        store.setOpenIds(listOf("tasbeeh", "pomodoro"))
        assertEquals(listOf("tasbeeh", "pomodoro"), store.openIds())
        assertFalse(store.alwaysOnTop("tasbeeh"))
        store.setAlwaysOnTop("tasbeeh", true)
        assertTrue(store.alwaysOnTop("tasbeeh"))
    }

    @Test
    fun priorityFloatingWidgetsAreFive() {
        assertEquals(
            listOf("tasbeeh", "today-tasks", "today-completion", "pomodoro", "adhkar-morning"),
            PRIORITY_FLOATING_WIDGETS,
        )
        assertTrue(PRIORITY_FLOATING_WIDGETS.all { WidgetRegistry.byId(it) != null })
        assertEquals(45, WidgetRegistry.all.size)
    }

    // ---------------------------------------------------------- Tray وبدء تشغيل

    @Test
    fun trayHasNineQuickActions() {
        assertEquals(9, TrayQuickAction.entries.size)
        assertEquals(
            listOf("SHOW_APP", "QUICK_ADD", "OPEN_TASKS", "OPEN_TASBEEH", "START_FOCUS", "OPEN_PRAYER", "OPEN_DASHBOARD", "SYNC_NOW", "EXIT"),
            TrayQuickAction.entries.map { it.name },
        )
    }

    @Test
    fun autoStartLauncherPath() {
        val install = File(tmpDir, "install")
        val runtime = File(install, "runtime")
        runtime.mkdirs()
        val exe = File(install, AutoStartManager.LAUNCHER_NAME)
        exe.createNewFile()
        assertEquals(exe, AutoStartManager.launcherExePath(runtime.absolutePath))
        assertNull(AutoStartManager.launcherExePath(File(tmpDir, "nope").absolutePath))
    }

    @Test
    fun autoStartApplyIsNoopOffWindows() {
        if (!AutoStartManager.isWindows()) {
            assertEquals(
                "بدء التشغيل التلقائي متاح على ويندوز فقط.",
                AutoStartManager.apply(true),
            )
            assertFalse(AutoStartManager.isEnabled())
        }
    }

    // ---------------------------------------------------------- استمرارية المؤقت

    @Test
    fun focusTimerPersistsAcrossRestart() {
        val store = DesktopPropsStore(File(tmpDir, "focus-timer.properties"))
        val timer = FocusTimer(CoroutineScope(Dispatchers.Unconfined), store)
        timer.setMinutes(45)
        val restored = FocusTimer(CoroutineScope(Dispatchers.Unconfined), store)
        assertEquals(45 * 60, restored.totalSeconds)
        assertEquals(45 * 60, restored.remainingSeconds)
        assertFalse(restored.running)
    }

    // ---------------------------------------------------------- مخازن ورسائل

    @Test
    fun propsStoreRoundTrip() {
        val store = DesktopPropsStore(File(tmpDir, "s.properties"))
        assertNull(store.get("missing"))
        store.put("k", "v")
        assertEquals("v", store.get("k"))
        store.putAll(mapOf("a" to "1", "b" to "2"))
        assertEquals("1", store.get("a"))
        assertTrue(store.getBoolean("missing_bool", true))
        store.put("flag", "true")
        assertTrue(store.getBoolean("flag", false))
    }

    @Test
    fun parseTeamMessagesLenient() {
        val parsed = parseTeamMessages(
            """{"messages":[{"id":"m1","title":"تحديث","body":"إصدار جديد","at":"2026-11-30"},{"id":"m2","title":"","body":"بلا عنوان"}]}""",
        )
        assertEquals(2, parsed.size)
        assertEquals("تحديث", parsed[0].title)
        assertEquals(emptyList<TeamMessageDesktop>(), parseTeamMessages("not json"))
        assertEquals(emptyList<TeamMessageDesktop>(), parseTeamMessages(""))
    }

    @Test
    fun repositoryPhase5Writes() {
        val noteId = repo.addNote("عنوان", "نص الملاحظة")
        assertEquals(1, repo.notes().size)
        repo.deleteNote(noteId)
        assertTrue(repo.notes().isEmpty())
        val subjectId = repo.addSubject("رياضيات")
        assertEquals(1, repo.subjectsFull().size)
        repo.addExam(subjectId, "اختبار شهري", System.currentTimeMillis() + 86400000L)
        assertEquals(1, repo.examsFrom(System.currentTimeMillis()).size)
        val supportId = repo.insertSupportMessage("أحمد", "", "رسالة دعم")
        assertEquals("local", repo.supportMessages().first().status)
        repo.updateSupportStatus(supportId, "sent")
        assertEquals("sent", repo.supportMessages().first().status)
        repo.saveUserName("أحمد")
        assertEquals("أحمد", repo.userName())
        val taskId = repo.addTask("قابلة للتعديل", 25)
        repo.updateTask(taskId, "معدلة", 30, 3, null)
        val updated = repo.task(taskId)!!
        assertEquals("معدلة", updated.title)
        assertEquals(30, updated.plannedMinutes)
        assertEquals(3, updated.priority)
    }
}
