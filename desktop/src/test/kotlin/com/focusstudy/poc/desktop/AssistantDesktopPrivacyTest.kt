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

/**
 * اختبارات خصوصية محادثة المساعد على ويندوز (المرحلة 7، v36):
 * DESK-SEC-1 تعقيم السجل، DESK-SEC-2 حد الطول 2000، DESK-SEC-3
 * تأكيد قبل مسح كل شيء. مرآة لاختبارات أندرويد (Phases 2+4 و7)
 * بنفس الأنماط — Kotlin/JVM نقي بلا شبكة.
 */
class AssistantDesktopPrivacyTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var repo: DesktopRepository
    private lateinit var tmpDir: File

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        MonazzemDatabase.Schema.create(driver)
        repo = DesktopRepository(MonazzemDatabase(driver))
        tmpDir = File(System.getProperty("java.io.tmpdir"), "monazzem-privacy-${System.nanoTime()}")
        tmpDir.mkdirs()
    }

    @After
    fun tearDown() {
        runCatching { driver.close() }
        runCatching { tmpDir.deleteRecursively() }
    }

    private fun engine(store: AssistantDesktopStore) =
        AssistantDesktopEngine(repo, store, FocusTimer(CoroutineScope(Dispatchers.Unconfined)))

    private fun store() = AssistantDesktopStore.default(tmpDir)

    // ------------------------------------------------------ DESK-SEC-1: تعقيم

    @Test
    fun arabicPasswordFormsAreSanitized() {
        val s = AssistantHistorySanitizerDesktop
        assertEquals("كلمة السر: [محذوف]", s.sanitize("كلمة السر: s3cr3t!"))
        assertEquals("كلمة السر: [محذوف]", s.sanitize("كلمة السر s3cr3t!"))
        assertEquals("كلمة المرور: [محذوف]", s.sanitize("كلمة المرور = abc123"))
        assertEquals("كلمة المرور: [محذوف]", s.sanitize("كلمة المرور abc123"))
        assertEquals("رمز الدخول: [محذوف]", s.sanitize("رمز الدخول: 9876"))
        assertTrue(s.containsSensitive("كلمة السر: s3cr3t!"))
        assertTrue(s.wasSanitized("كلمة السر: s3cr3t!"))
    }

    @Test
    fun englishPasswordAndTokenFormsAreSanitized() {
        val s = AssistantHistorySanitizerDesktop
        assertEquals("my password: [محذوف]", s.sanitize("my password: hunter2"))
        assertEquals("token: [محذوف]", s.sanitize("token=abc123"))
        assertEquals("api-key: [محذوف]", s.sanitize("api-key: xyz-789"))
        assertEquals("secret: [محذوف]", s.sanitize("secret: topsecret"))
    }

    @Test
    fun bearerAndKeyTokenFormsAreSanitized() {
        val s = AssistantHistorySanitizerDesktop
        assertEquals("Bearer: [محذوف]", s.sanitize("Bearer abcdefghij1234567890"))
        assertEquals("sk-abcd: [محذوف]", s.sanitize("sk-abcdefghijklmnopqrstuvwx"))
        assertEquals("ghp_: [محذوف]", s.sanitize("ghp_" + "a".repeat(36)))
        assertEquals("AKIA: [محذوف]", s.sanitize("AKIAIOSFODNN7EXAMPLE"))
    }

    @Test
    fun cleanTextIsUnchanged() {
        val s = AssistantHistorySanitizerDesktop
        val clean = "أضف مهمة مذاكرة رياضيات 30 دقيقة"
        assertEquals(clean, s.sanitize(clean))
        assertFalse(s.containsSensitive(clean))
        assertFalse(s.wasSanitized(clean))
        assertFalse(s.containsSensitive("ما هي مهامي اليوم؟"))
    }

    @Test
    fun passwordInChatIsStoredSanitizedAndReloadProvesIt() {
        val st = store()
        st.appendHistory("user", "كلمة السر: s3cr3t!")
        st.appendHistory("assistant", "تمام")
        val saved = st.history()
        assertEquals(2, saved.size)
        assertEquals("كلمة السر: [محذوف]", saved[0].text)
        assertFalse(saved[0].text.contains("s3cr3t"))
        // إعادة القراءة بعد الحفظ — الإثبات أن المخزَّن نفسه معقَّم.
        val reloaded = AssistantDesktopStore.default(tmpDir)
        assertEquals("كلمة السر: [محذوف]", reloaded.history()[0].text)
        // وحتى بايتات الملف على القرص لا تحمل السر.
        val raw = File(tmpDir, "assistant.properties").readText()
        assertFalse(raw.contains("s3cr3t"))
    }

    @Test
    fun learnedFactWithSecretIsStoredSanitized() {
        val st = store()
        st.learn("حسابي", "كلمة المرور: abc123")
        assertEquals("كلمة المرور: [محذوف]", st.facts().single().value)
        assertFalse(AssistantDesktopStore.default(tmpDir).facts().single().value.contains("abc123"))
    }

    // ------------------------------------------------------ DESK-SEC-2: حد الطول

    @Test
    fun chatLimitIs2000LikeAndroid() {
        assertEquals(2000, AssistantChatLimits.MAX_CHAT_CHARS)
        assertNull(AssistantChatLimits.validateChatInput("أضف مهمة مذاكرة"))
        assertNull(AssistantChatLimits.validateChatInput("x".repeat(2000)))
        val tooLong = AssistantChatLimits.validateChatInput("x".repeat(2001))
        assertNotNull(tooLong)
        assertTrue(tooLong!!.contains("2000"))
        assertNotNull(AssistantChatLimits.validateChatInput("   "))
        assertNotNull(AssistantChatLimits.validateChatInput("\u0001\u0002"))
        assertEquals("abc", AssistantChatLimits.stripControlChars("a\u0001b\u0002c"))
    }

    @Test
    fun engineRejectsOverlongInputWithoutExecuting() {
        val st = store()
        val eng = engine(st)
        val reply = eng.respond("أضف مهمة " + "x".repeat(2001), "2026-11-30")
        assertTrue(reply.text.contains("طويلة"))
        assertTrue(repo.tasks().isEmpty())
        // 2000 حرف بالضبط تمرّ — لا رفض طول (تقع على الرد الاحتياطي).
        val ok = eng.respond("x".repeat(2000), "2026-11-30")
        assertFalse(ok.text.contains("طويلة"))
    }

    @Test
    fun savePathTruncatesUserMessagesTo2000() {
        val st = store()
        st.appendHistory("user", "y".repeat(2500))
        assertEquals(2000, st.history().single().text.length)
        // ردود المساعد نفسها لا تُقصّ — قد تتجاوز الحد شرعًا (قائمة مهام).
        st.appendHistory("assistant", "z".repeat(2500))
        assertEquals(2500, st.history()[1].text.length)
    }

    // ------------------------------------------------- DESK-SEC-3: تأكيد قبل المسح

    @Test
    fun wipeAllAsksFirstAndWipesOnlyOnYes() {
        val st = store()
        val eng = engine(st)
        st.learn("هوايتي", "القراءة")
        st.appendHistory("user", "مرحبا")
        val ask = eng.respond("انسي كل شيء", "2026-11-30")
        assertTrue(ask.text.contains("متأكد"))
        // لم يُمسح شيء بعد — السؤال فقط.
        assertEquals(1, st.facts().size)
        assertEquals(1, st.history().size)
        val wiped = eng.respond("نعم", "2026-11-30")
        assertTrue(wiped.text.contains("مسحت"))
        assertTrue(st.facts().isEmpty())
        assertTrue(st.history().isEmpty())
    }

    @Test
    fun wipeAllCancelKeepsData() {
        val st = store()
        val eng = engine(st)
        st.learn("هوايتي", "القراءة")
        st.appendHistory("user", "مرحبا")
        eng.respond("امسح ذاكرتك", "2026-11-30")
        val cancelled = eng.respond("لا، تراجعت", "2026-11-30")
        assertTrue(cancelled.text.contains("ألغيت"))
        assertEquals(1, st.facts().size)
        assertEquals(1, st.history().size)
        // وبعد الإلغاء، أمر المسح يعمل من جديد كالمعتاد.
        val askAgain = eng.respond("انسي كل شيء", "2026-11-30")
        assertTrue(askAgain.text.contains("متأكد"))
    }
}
