package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * اختبارات البديل ثنائي الأبعاد للرفيق على أندرويد (v36 — احتياطي 3D):
 * قرار البوابة (3D مقابل 2D)، وسياسة التحريك، وتحويلات الحركة ثنائية
 * الأبعاد، وأن نفس آلة الحالات تقود العارضين معًا، وأن اختيار الشكل
 * مستقل عن العارض، وأن ملفات PNG لكل شكل موجودة وسليمة.
 *
 * كل شيء هنا Kotlin/JVM نقي بلا Android وبلا شبكة — ما عدا قراءة ملفات
 * الأصول من القرص (مسارات نسبية إلى وحدة :app، كما يشغّلها Gradle).
 */
class AssistantCharacter2DTest {

    // ------------------------------------------------------------ البوابة

    private fun env(
        supported3D: Boolean = true,
        renderFailed: Boolean = false,
        companionEnabled: Boolean = true,
        animationsEnabled: Boolean = true,
        motionLevel: CharacterMotionLevel = CharacterMotionLevel.MEDIUM,
        reduceMotion: Boolean = false,
        systemReduceMotion: Boolean = false
    ) = CharacterRenderEnvironment(
        supported3D, renderFailed, companionEnabled, animationsEnabled,
        motionLevel, reduceMotion, systemReduceMotion
    )

    @Test fun capableDeviceUses3D() {
        assertEquals(CharacterRenderer.THREE_D, CharacterRendererGate.decide(env()))
        assertTrue(CharacterRendererGate.is3D(env()))
    }

    @Test fun lowMotionStillUses3DOnACapableDevice() {
        // LOW حركة هادئة متكررة فقط — لكن العارض يبقى 3D؛ LOW لا تُسقط إلى 2D.
        assertEquals(CharacterRenderer.THREE_D, CharacterRendererGate.decide(env(motionLevel = CharacterMotionLevel.LOW)))
    }

    @Test fun incapableDeviceFallsBackTo2D() {
        assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(supported3D = false)))
        assertFalse(CharacterRendererGate.is3D(env(supported3D = false)))
    }

    @Test fun renderFailureFallsBackTo2DAutomatically() {
        // فشل تحميل النموذج / انتهاء المهلة — يُبدَّل تلقائيًا، بلا إعادة بناء.
        assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(renderFailed = true)))
    }

    @Test fun reducedMotionFallsBackTo2D() {
        assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(reduceMotion = true)))
        assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(systemReduceMotion = true)))
    }

    @Test fun motionOffOrAnimationsOffOrCompanionOffFallsBackTo2D() {
        assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(motionLevel = CharacterMotionLevel.OFF)))
        assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(animationsEnabled = false)))
        assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(companionEnabled = false)))
    }

    @Test fun eachSingleBlockerAloneForces2D() {
        // كل سبب وحده يكفي — لا حاجة لاجتماع سببين.
        val blockers = listOf(
            env(supported3D = false),
            env(renderFailed = true),
            env(companionEnabled = false),
            env(animationsEnabled = false),
            env(motionLevel = CharacterMotionLevel.OFF),
            env(reduceMotion = true),
            env(systemReduceMotion = true)
        )
        assertTrue(blockers.all { CharacterRendererGate.decide(it) == CharacterRenderer.TWO_D })
    }

    @Test fun formChoiceIsIndependentOfRenderer() {
        // الشكل اختيار المستخدم؛ العارض قرار البوابة — نفس البيئة تعطي
        // نفس العارض مهما كان الشكل المختار.
        for (form in CharacterForm.ALL) {
            val settings = CharacterSettings(form = form)
            assertEquals(form, settings.form)
            assertEquals(CharacterRenderer.THREE_D, CharacterRendererGate.decide(env()))
            assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(supported3D = false)))
            assertEquals(CharacterRenderer.TWO_D, CharacterRendererGate.decide(env(renderFailed = true)))
        }
    }

    @Test fun rendererLabelsAreDistinctAndArabic() {
        assertNotEquals(CharacterRenderer.THREE_D.label, CharacterRenderer.TWO_D.label)
        assertTrue(CharacterRenderer.THREE_D.label.contains("ثلاثي"))
        assertTrue(CharacterRenderer.TWO_D.label.contains("ثنائي"))
    }

    // ------------------------------------------------------- سياسة التحريك

    private fun shouldAnimate(
        companionEnabled: Boolean = true,
        animationsEnabled: Boolean = true,
        motionLevel: CharacterMotionLevel = CharacterMotionLevel.MEDIUM,
        reduceMotion: Boolean = false,
        systemReduceMotion: Boolean = false,
        sleeping: Boolean = false,
        userPaused: Boolean = false
    ) = CharacterAnimationPolicy2D.shouldAnimate(
        companionEnabled, animationsEnabled, motionLevel,
        reduceMotion, systemReduceMotion, sleeping, userPaused
    )

    @Test fun animationRunsWhenNothingBlocksIt() {
        assertTrue(shouldAnimate())
        assertTrue(shouldAnimate(motionLevel = CharacterMotionLevel.LOW))
    }

    @Test fun everyAnimationBlockerAloneStopsMotion() {
        assertFalse(shouldAnimate(companionEnabled = false))
        assertFalse(shouldAnimate(animationsEnabled = false))
        assertFalse(shouldAnimate(motionLevel = CharacterMotionLevel.OFF))
        assertFalse(shouldAnimate(reduceMotion = true))
        assertFalse(shouldAnimate(systemReduceMotion = true))
        assertFalse(shouldAnimate(sleeping = true))
        assertFalse(shouldAnimate(userPaused = true))
    }

    @Test fun oneShotsAllowedOnlyAtMediumWithoutReduceMotion2D() {
        val p = CharacterAnimationPolicy2D
        assertTrue(p.oneShotsAllowed(CharacterMotionLevel.MEDIUM, false, false))
        assertFalse(p.oneShotsAllowed(CharacterMotionLevel.LOW, false, false))
        assertFalse(p.oneShotsAllowed(CharacterMotionLevel.OFF, false, false))
        assertFalse(p.oneShotsAllowed(CharacterMotionLevel.MEDIUM, true, false))
        assertFalse(p.oneShotsAllowed(CharacterMotionLevel.MEDIUM, false, true))
    }

    // ----------------------------------------------------- تحويلات الحركة

    private fun assertNear(expected: Float, actual: Float, delta: Float = 0.01f) {
        assertTrue("expected=$expected actual=$actual", abs(expected - actual) <= delta)
    }

    @Test fun motionOffIsIdentityForEveryState() {
        for (state in CharacterState.entries) {
            val t = characterTransform2D(state, CharacterMotionLevel.OFF, 600L, 450L)
            assertEquals(CompanionTransform2D.IDENTITY, t)
        }
    }

    @Test fun idleBobsWithA2400msSine() {
        val t = characterTransform2D(CharacterState.IDLE, CharacterMotionLevel.MEDIUM, 600L)
        assertNear(4f, t.offsetYDp) // sin(π/2) * 4
        assertNear(0f, characterTransform2D(CharacterState.IDLE, CharacterMotionLevel.MEDIUM, 0L).offsetYDp)
        assertNear(1f, t.scale)
        assertNear(0f, t.rotationDeg)
        assertNear(1f, t.alpha)
    }

    @Test fun lowMotionHalvesTheIdleBob() {
        val t = characterTransform2D(CharacterState.IDLE, CharacterMotionLevel.LOW, 600L)
        assertNear(2f, t.offsetYDp)
    }

    @Test fun listeningIsAGentleBobWithSlightScale() {
        val t = characterTransform2D(CharacterState.LISTENING, CharacterMotionLevel.MEDIUM, 600L)
        assertNear(2f, t.offsetYDp) // sin(π/2) * 2
        assertNear(1.02f, t.scale)
    }

    @Test fun thinkingTiltsAndBobsFaster() {
        val t = characterTransform2D(CharacterState.THINKING, CharacterMotionLevel.MEDIUM, 300L)
        assertNear(3f, t.offsetYDp) // sin(π/2) * 3
        assertNear(2f, t.rotationDeg) // sin(π/2) * 2
        // التنفيذ يُطابَق للتفكير (نفس التحويل).
        val e = characterTransform2D(CharacterState.EXECUTING, CharacterMotionLevel.MEDIUM, 300L)
        assertEquals(t, e)
    }

    @Test fun speakingPulsesGentlyWithoutLipSync() {
        val t = characterTransform2D(CharacterState.SPEAKING, CharacterMotionLevel.MEDIUM, 200L)
        assertNear(1.02f, t.scale) // 1 + sin(π/2) * 0.02
        assertNear(3f, t.offsetYDp)
    }

    @Test fun successBouncesUpMidFlight() {
        val t = characterTransform2D(CharacterState.SUCCESS, CharacterMotionLevel.MEDIUM, 0L, 450L)
        assertNear(-14f, t.offsetYDp) // -14 * sin(π/2)
        assertNear(1.10f, t.scale) // 1 + 0.10 * sin(π/2)
        // الاحتفال نفس قفزة النجاح.
        val c = characterTransform2D(CharacterState.CELEBRATING, CharacterMotionLevel.MEDIUM, 0L, 450L)
        assertEquals(t, c)
        // البداية والنهاية بلا قفزة.
        assertNear(0f, characterTransform2D(CharacterState.SUCCESS, CharacterMotionLevel.MEDIUM, 0L, 0L).offsetYDp)
        assertNear(0f, characterTransform2D(CharacterState.SUCCESS, CharacterMotionLevel.MEDIUM, 0L, 900L).offsetYDp)
    }

    @Test fun successAtLowMotionDegradesToIdleBob() {
        // LOW: بلا قفزة مفاجئة — تمايل خمول بنصف السعة.
        val t = characterTransform2D(CharacterState.SUCCESS, CharacterMotionLevel.LOW, 600L, 450L)
        assertNear(2f, t.offsetYDp)
        assertNear(1f, t.scale)
    }

    @Test fun encouragingBouncesHalfAsHighAsSuccess() {
        val t = characterTransform2D(CharacterState.ENCOURAGING, CharacterMotionLevel.MEDIUM, 0L, 300L)
        assertNear(-8f, t.offsetYDp)
        assertNear(1.05f, t.scale)
    }

    @Test fun errorShakesHorizontallyThenRestsNeverCelebrating() {
        val t = characterTransform2D(CharacterState.ERROR, CharacterMotionLevel.MEDIUM, 0L, 37L)
        assertTrue("error must shake sideways, got offsetX=${t.offsetXDp}", t.offsetXDp > 3.5f)
        assertNear(0f, t.offsetYDp)
        assertNear(1f, t.scale)
        // بعد 600ms: ثبات — بلا احتفال أبدًا.
        assertEquals(
            CompanionTransform2D.IDENTITY,
            characterTransform2D(CharacterState.ERROR, CharacterMotionLevel.MEDIUM, 0L, 600L)
        )
    }

    @Test fun sleepingDimsTheImage() {
        val t = characterTransform2D(CharacterState.SLEEPING, CharacterMotionLevel.MEDIUM, 0L)
        assertNear(0.7f, t.alpha)
        assertNear(0f, t.offsetYDp)
        assertNear(1f, t.scale)
    }

    @Test fun loopAndOneShotDurationsMatchWindows() {
        assertEquals(2400, loopPeriodMillis2D(CharacterState.IDLE))
        assertEquals(2400, loopPeriodMillis2D(CharacterState.LISTENING))
        assertEquals(1200, loopPeriodMillis2D(CharacterState.THINKING))
        assertEquals(1200, loopPeriodMillis2D(CharacterState.EXECUTING))
        assertEquals(800, loopPeriodMillis2D(CharacterState.SPEAKING))
        assertEquals(900, oneShotDurationMillis2D(CharacterState.SUCCESS))
        assertEquals(900, oneShotDurationMillis2D(CharacterState.CELEBRATING))
        assertEquals(600, oneShotDurationMillis2D(CharacterState.ENCOURAGING))
        assertEquals(600, oneShotDurationMillis2D(CharacterState.ERROR))
        assertEquals(0, oneShotDurationMillis2D(CharacterState.IDLE))
        assertEquals(0, oneShotDurationMillis2D(CharacterState.THINKING))
    }

    // ------------------------------------------- نفس الآلة تقود العارضين

    private class RecordingSink(override var isEnabled: Boolean = true) : CharacterAnimationSink {
        val played = mutableListOf<CompanionState>()
        override fun play(state: CompanionState) {
            played.add(state)
        }
    }

    private var fakeNow = 1_000_000L
    private fun controller(
        sink: RecordingSink,
        level: CharacterMotionLevel = CharacterMotionLevel.MEDIUM
    ) = CharacterStateController(sink, nowMillis = { fakeNow }, motionLevel = level)

    @Test fun sameStateMachineDrivesBothRenderersOnSuccess() {
        val sink = RecordingSink()
        val c = controller(sink)
        assertEquals(CharacterState.IDLE, c.stateFlow.value)
        c.apply(CharacterState.SUCCESS)
        // العارض 3D: المقطع عبر الـ sink.
        assertEquals(CharacterState.SUCCESS, c.current)
        assertEquals(listOf(CompanionState.ACHIEVEMENT), sink.played)
        // العارض 2D: نفس الحالة المنطقية عبر التدفق + قفزة النجاح.
        assertEquals(CharacterState.SUCCESS, c.stateFlow.value)
        val t = characterTransform2D(c.stateFlow.value, CharacterMotionLevel.MEDIUM, 0L, 450L)
        assertNear(-14f, t.offsetYDp)
        assertNear(1.10f, t.scale)
        // عودة المرة الواحدة إلى الخمول تصل للعارضين معًا.
        c.onReturnedToIdle()
        assertEquals(CharacterState.IDLE, c.current)
        assertEquals(CharacterState.IDLE, c.stateFlow.value)
    }

    @Test fun errorNeverCelebratesInEitherRenderer() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.ERROR)
        assertEquals(CharacterState.ERROR, c.current)
        assertEquals(CharacterState.ERROR, c.stateFlow.value)
        assertFalse(sink.played.contains(CompanionState.ACHIEVEMENT))
        // 2D: اهتزاز خطأ، لا قفزة نجاح.
        val t = characterTransform2D(c.stateFlow.value, CharacterMotionLevel.MEDIUM, 0L, 37L)
        assertTrue(t.offsetXDp > 3.5f)
        assertNear(1f, t.scale)
    }

    @Test fun stateFlowMirrorsControllerThroughSleepAndWake() {
        val sink = RecordingSink()
        val c = controller(sink)
        fakeNow += 6 * 60 * 1_000L
        c.tick()
        assertEquals(CharacterState.SLEEPING, c.current)
        assertEquals(CharacterState.SLEEPING, c.stateFlow.value)
        assertNear(0.7f, characterTransform2D(c.stateFlow.value, CharacterMotionLevel.MEDIUM, 0L).alpha)
        c.wake()
        assertEquals(CharacterState.IDLE, c.stateFlow.value)
    }

    @Test fun stateFlowMirrorsMotionOffCut() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.SUCCESS)
        assertEquals(CharacterState.SUCCESS, c.stateFlow.value)
        c.motionLevel = CharacterMotionLevel.OFF
        assertEquals(CharacterState.IDLE, c.stateFlow.value)
    }

    @Test fun conversationStateDrivesBothRenderers() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.applyConversationState(AssistantConversationState.THINKING, speaking = false)
        assertEquals(CharacterState.THINKING, c.stateFlow.value)
        assertEquals(listOf(CompanionState.THINKING), sink.played)
        assertNear(2f, characterTransform2D(c.stateFlow.value, CharacterMotionLevel.MEDIUM, 300L).rotationDeg)
        c.applyConversationState(AssistantConversationState.SUCCESS, speaking = false)
        assertEquals(CharacterState.SUCCESS, c.stateFlow.value)
        assertEquals(CompanionState.ACHIEVEMENT, sink.played.last())
    }

    // ------------------------------------------------------- أصول PNG لكل شكل

    private fun assetFile(relative: String): File {
        val candidates = listOf(
            File("src/main/assets/$relative"),
            File("app/src/main/assets/$relative"),
            File(System.getProperty("user.dir"), "src/main/assets/$relative")
        )
        return candidates.firstOrNull { it.exists() }
            ?: throw AssertionError(
                "asset not found: $relative (user.dir=${System.getProperty("user.dir")}; " +
                    "tried: ${candidates.joinToString()})"
            )
    }

    /** أبعاد PNG من ترويسة IHDR (العرض والارتفاع big-endian عند البايتين 16 و20). */
    private fun pngSize(file: File): Pair<Int, Int> {
        val bytes = file.readBytes()
        assertTrue("not a PNG: ${file.name}", bytes.size > 24 &&
            bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte())
        fun be(off: Int): Int =
            ((bytes[off].toInt() and 0xFF) shl 24) or
                ((bytes[off + 1].toInt() and 0xFF) shl 16) or
                ((bytes[off + 2].toInt() and 0xFF) shl 8) or
                (bytes[off + 3].toInt() and 0xFF)
        return be(16) to be(20)
    }

    @Test fun everyFormHasADistinctPngFallback() {
        val paths = CharacterForm.ALL.map { it.fallbackAssetPath }
        assertEquals(paths.size, paths.toSet().size)
        for (form in CharacterForm.ALL) {
            assertTrue(form.fallbackAssetPath.endsWith(".png"))
            val file = assetFile(form.fallbackAssetPath)
            assertTrue("fallback PNG empty: ${form.key}", file.length() > 0)
            val (w, h) = pngSize(file)
            // الأصل 1024×1024 (الصورة الأولى)؛ والأشكال الثلاثة 512×512.
            val expected = if (form == CharacterForm.DEFAULT) 1024 else 512
            assertEquals("fallback PNG width for ${form.key}", expected, w)
            assertEquals("fallback PNG height for ${form.key}", expected, h)
        }
    }

    @Test fun fallbackPngsDifferPerForm() {
        // ليست نفس الصورة بأسماء مختلفة: بصمات مختلفة لكل شكل.
        val hashes = CharacterForm.ALL.map { form ->
            val bytes = assetFile(form.fallbackAssetPath).readBytes()
            var h = 0L
            for (b in bytes) h = h * 31 + (b.toInt() and 0xFF)
            h
        }
        assertEquals(hashes.size, hashes.toSet().size)
    }
}
