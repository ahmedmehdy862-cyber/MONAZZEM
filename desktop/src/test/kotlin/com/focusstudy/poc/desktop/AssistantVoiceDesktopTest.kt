package com.focusstudy.poc.desktop

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * اختبارات النطق الصوتي لردود المساعد على ويندوز (v36 — VOICE-REPLIES).
 *
 * القواعد المثبتة هنا:
 * - كل رد: نص محفوظ AND محاولة نطق — بلا مسار نصي فقط (الاقتران).
 * - إيقاف الصوت لا يحذف النص أبدًا.
 * - سجل الاستدعاء عدّاد/وقت/نتيجة/اسم صوت فقط — بلا محتوى رد.
 * - المحرك المختار (SAPI 5 عبر PowerShell) دون اتصال وبلا مفاتيح.
 */
class AssistantVoiceDesktopTest {

    private lateinit var tmpDir: File

    @Before
    fun setUp() {
        tmpDir = File(System.getProperty("java.io.tmpdir"), "monazzem-voice-${System.nanoTime()}")
        tmpDir.mkdirs()
    }

    @After
    fun tearDown() {
        runCatching { tmpDir.deleteRecursively() }
    }

    private fun store() = AssistantDesktopStore.default(tmpDir)

    /** محرك وهمي يسجّل ما نُطِق ويتحكم في توفر الصوت العربي. */
    private class FakeSpeechEngine(
        override val isWindows: Boolean = true,
        var arabicVoice: String? = "Microsoft Naayf - Arabic (Saudi Arabia)",
        var speakResult: Boolean = true,
    ) : DesktopSpeechEngine {
        val spokenTexts = mutableListOf<String>()
        val stopCalls = AtomicInteger(0)
        /** إن وُضع، يحجب speak() حتى يُفتَح — لاختبار الإيقاف أثناء النطق. */
        var speakLatch: CountDownLatch? = null
        private val speakingNow = AtomicBoolean(false)

        override fun probeArabicVoice(): String? = arabicVoice

        override fun speak(text: String): Boolean {
            speakingNow.set(true)
            try {
                speakLatch?.await(10, TimeUnit.SECONDS)
                spokenTexts.add(text)
                return speakResult
            } finally {
                speakingNow.set(false)
            }
        }

        override fun stop() {
            stopCalls.incrementAndGet()
            // يحرّر القفل فقط إن كان نطق جارٍ فعلًا — فإيقافٌ قبل بدء
            // النطق (داخل speakReply نفسه) لا يلغي النطق التالي.
            if (speakingNow.get()) speakLatch?.countDown()
        }
    }

    /** متحكم بمحرك وهمي وتشغيل متزامن (حتمي في الاختبار). */
    private fun controller(
        engine: DesktopSpeechEngine,
        store: AssistantDesktopStore = store(),
        nowMillis: () -> Long = { 1_700_000_000_000L },
    ) = DesktopVoiceController(engine, store, nowMillis = nowMillis) { it.run() }

    // ------------------------------------------- الإعداد: افتراضيًا يعمل ويُحفَظ

    @Test
    fun speakRepliesDefaultsOnAndPersists() {
        val s = store()
        assertTrue(s.speakReplies())
        s.setSpeakReplies(false)
        assertFalse(s.speakReplies())
        assertFalse(AssistantDesktopStore.default(tmpDir).speakReplies())
        s.setSpeakReplies(true)
        assertTrue(AssistantDesktopStore.default(tmpDir).speakReplies())
    }

    // ------------------------------------------- الاقتران: نص + نطق معًا

    @Test
    fun deliverAssistantReplySavesTextAndSpeaks() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine()
        val voice = controller(engine, s)
        deliverAssistantReply(AssistantDesktopReply("أضفت المهمة «مذاكرة»."), s, voice)
        assertEquals(listOf("أضفت المهمة «مذاكرة»."), s.history().map { it.text })
        assertEquals(listOf("أضفت المهمة «مذاكرة»."), engine.spokenTexts)
        val record = voice.record.first()
        assertEquals(1, record.count)
        assertEquals(DesktopVoiceOutcome.SPOKEN, record.lastOutcome)
        assertEquals(1_700_000_000_000L, record.lastAtMillis)
        assertEquals("Microsoft Naayf - Arabic (Saudi Arabia)", record.lastVoiceName)
        assertFalse(voice.speaking.first())
    }

    @Test
    fun deliverAssistantReplySpeaksEveryReplyKind() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine()
        val voice = controller(engine, s)
        val replies = listOf(
            AssistantDesktopReply("أهلًا بك! أنا منظم."),
            AssistantDesktopReply("لم أجد مهمة تطابق «فيزياء»."),
            AssistantDesktopReply("هل أنت متأكد من الحذف؟", pendingConfirmation = "فيزياء"),
            AssistantDesktopReply("سجّلت ورد اليوم (صفحتان)."),
        )
        replies.forEach { deliverAssistantReply(it, s, voice) }
        assertEquals(4, s.history().size)
        assertEquals(4, engine.spokenTexts.size)
        assertEquals(4, voice.record.first().count)
    }

    // ------------------------------------------- إيقاف الصوت لا يحذف النص

    @Test
    fun voiceOffStillSavesTextAndSkipsSpeaking() = runBlocking {
        val s = store()
        s.setSpeakReplies(false)
        val engine = FakeSpeechEngine()
        val voice = controller(engine, s)
        assertFalse(voice.speakReplies.first())
        deliverAssistantReply(AssistantDesktopReply("أضفت المهمة «مذاكرة»."), s, voice)
        assertEquals(listOf("أضفت المهمة «مذاكرة»."), s.history().map { it.text })
        assertTrue(engine.spokenTexts.isEmpty())
        val record = voice.record.first()
        assertEquals(1, record.count)
        assertEquals(DesktopVoiceOutcome.SKIPPED_DISABLED, record.lastOutcome)
    }

    @Test
    fun togglingVoiceOffStopsOngoingSpeech() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine()
        val voice = DesktopVoiceController(engine, s) { Thread(it, "voice-test").start() }
        engine.speakLatch = CountDownLatch(1)
        voice.speakReply("رد طويل يُنطَق الآن.")
        // انتظر حتى يبدأ النطق فعلًا.
        var waited = 0
        while (!voice.speaking.first() && waited < 50) {
            Thread.sleep(100)
            waited++
        }
        assertTrue(voice.speaking.first())
        voice.setSpeakReplies(false)
        assertTrue(engine.stopCalls.get() >= 1)
        assertFalse(voice.speaking.first())
    }

    // ------------------------------------------- عدم التوفر: نص باقٍ، بلا نطق إنجليزي

    @Test
    fun noArabicVoiceStillSavesTextAndRecordsSkip() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine(arabicVoice = null)
        val voice = controller(engine, s)
        deliverAssistantReply(AssistantDesktopReply("أضفت المهمة «مذاكرة»."), s, voice)
        assertEquals(listOf("أضفت المهمة «مذاكرة»."), s.history().map { it.text })
        assertTrue(engine.spokenTexts.isEmpty())
        assertEquals(DesktopVoiceOutcome.SKIPPED_NO_ARABIC_VOICE, voice.record.first().lastOutcome)
        assertTrue(voice.status.first() is DesktopVoiceStatus.NoArabicVoice)
    }

    @Test
    fun nonWindowsStillSavesTextAndRecordsSkip() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine(isWindows = false)
        val voice = controller(engine, s)
        deliverAssistantReply(AssistantDesktopReply("أضفت المهمة «مذاكرة»."), s, voice)
        assertEquals(listOf("أضفت المهمة «مذاكرة»."), s.history().map { it.text })
        assertTrue(engine.spokenTexts.isEmpty())
        assertEquals(DesktopVoiceOutcome.SKIPPED_NOT_WINDOWS, voice.record.first().lastOutcome)
        assertTrue(voice.status.first() is DesktopVoiceStatus.NotWindows)
    }

    @Test
    fun speakFailureStillSavesTextAndRecordsFailed() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine(speakResult = false)
        val voice = controller(engine, s)
        deliverAssistantReply(AssistantDesktopReply("أضفت المهمة «مذاكرة»."), s, voice)
        assertEquals(listOf("أضفت المهمة «مذاكرة»."), s.history().map { it.text })
        assertEquals(DesktopVoiceOutcome.FAILED, voice.record.first().lastOutcome)
    }

    @Test
    fun blankReplyIsNeverSpokenNorRecorded() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine()
        val voice = controller(engine, s)
        voice.speakReply("   ")
        voice.speakReply("")
        assertTrue(engine.spokenTexts.isEmpty())
        assertEquals(0, voice.record.first().count)
        assertFalse(voice.speaking.first())
    }

    // ------------------------------------------- سجل الاستدعاء: بلا محتوى رد

    @Test
    fun invocationRecordNeverContainsReplyText() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine()
        val voice = controller(engine, s)
        val secretReply = "مهمتك السرية «مشروع القاهرة ٧٧» أُضيفت."
        deliverAssistantReply(AssistantDesktopReply(secretReply), s, voice)
        val record = voice.record.first()
        // السجل بنيويًا بلا حقل نص: التمثيل الكامل لا يحمل الرد.
        assertFalse(record.toString().contains(secretReply))
        assertFalse(record.toString().contains("القاهرة"))
        assertNull(record.lastVoiceName?.let { if (it.contains(secretReply)) it else null })
        assertEquals(1, record.count)
        assertNotNull(record.lastAtMillis)
    }

    @Test
    fun stopClearsSpeakingState() = runBlocking {
        val s = store()
        val engine = FakeSpeechEngine()
        val voice = DesktopVoiceController(engine, s) { Thread(it, "voice-test").start() }
        engine.speakLatch = CountDownLatch(1)
        voice.speakReply("رد طويل.")
        var waited = 0
        while (!voice.speaking.first() && waited < 50) {
            Thread.sleep(100)
            waited++
        }
        assertTrue(voice.speaking.first())
        voice.stop()
        // النطق الوهمي يتحرر من القفل عند الإيقاف، فينتهي نظيفًا —
        // ويُنتظَر ظهور النص المنطوق نفسه قبل الحكم (لا سباق خيوط).
        waited = 0
        while (engine.spokenTexts.size < 1 && waited < 50) {
            Thread.sleep(100)
            waited++
        }
        assertFalse(voice.speaking.first())
        assertEquals(1, engine.spokenTexts.size)
    }

    // ------------------------------------------- المحرك المختار: SAPI دون اتصال

    @Test
    fun sapiEngineIsUnavailableOffWindowsAndNeverThrows() {
        val engine = SapiPowerShellSpeechEngine()
        // مشغّل CI لينكس: لا ويندوز، فلا فحص ولا نطق — وبلا استثناء.
        assertFalse(engine.isWindows)
        assertNull(engine.probeArabicVoice())
        assertFalse(engine.speak("مرحبًا"))
        engine.stop()
    }

    @Test
    fun sapiScriptsUseOnlyLocalSapiAndNoNetwork() {
        val probe = SapiPowerShellSpeechEngine.buildProbeScript()
        val speak = SapiPowerShellSpeechEngine.buildSpeakScript()
        for (script in listOf(probe, speak)) {
            assertTrue(script.contains("SAPI.SpVoice"))
            assertTrue(script.contains("GetVoices"))
            assertTrue(script.contains("Language"))
            assertFalse(script.contains("http"))
            assertFalse(script.contains("Invoke-WebRequest"))
            assertFalse(script.contains("Download"))
            assertFalse(script.contains("Invoke-RestMethod"))
        }
        assertTrue(speak.contains("Speak("))
        assertTrue(speak.contains("NO_ARABIC_VOICE"))
        assertTrue(probe.contains("VOICE:"))
    }

    @Test
    fun probeOutputParsingFindsArabicVoiceName() {
        assertEquals(
            "Microsoft Naayf - Arabic (Saudi Arabia)",
            SapiPowerShellSpeechEngine.parseProbeOutput("VOICE:Microsoft Naayf - Arabic (Saudi Arabia)\n")
        )
        assertNull(SapiPowerShellSpeechEngine.parseProbeOutput("NO_ARABIC_VOICE\n"))
        assertNull(SapiPowerShellSpeechEngine.parseProbeOutput(""))
    }

    // ------------------------------------------- حالة SPEAKING الحقيقية للرفيق

    @Test
    fun speakingOnlyOverridesIdleNeverSuccessOrError() {
        assertEquals(
            DesktopCharacterState.SPEAKING,
            DesktopConversationState.IDLE.toCharacterState(speaking = true)
        )
        assertEquals(
            DesktopCharacterState.IDLE,
            DesktopConversationState.IDLE.toCharacterState(speaking = false)
        )
        assertEquals(
            DesktopCharacterState.SUCCESS,
            DesktopConversationState.SUCCESS.toCharacterState(speaking = true)
        )
        assertEquals(
            DesktopCharacterState.ERROR,
            DesktopConversationState.ERROR.toCharacterState(speaking = true)
        )
        assertEquals(
            DesktopCharacterState.LISTENING,
            DesktopConversationState.NEEDS_CONFIRMATION.toCharacterState(speaking = true)
        )
    }

    @Test
    fun speakingTransformIsARealPulseNotIdentity() {
        val t = companionTransform(
            DesktopCharacterState.SPEAKING,
            DesktopCharacterMotionLevel.MEDIUM,
            elapsedMillis = 400L
        )
        assertTrue(t.scale != 1f || t.offsetYDp != 0f)
        // إيقاف الحركة يلغي النبض — بلا ادعاء حركة.
        assertEquals(
            CompanionTransform.IDENTITY,
            companionTransform(
                DesktopCharacterState.SPEAKING,
                DesktopCharacterMotionLevel.OFF,
                elapsedMillis = 400L
            )
        )
    }
}
