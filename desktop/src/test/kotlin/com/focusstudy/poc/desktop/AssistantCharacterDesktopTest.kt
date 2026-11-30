package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/**
 * اختبارات الرفيق ثنائي الأبعاد المتحرك على ويندوز (المرحلة 6، v36):
 * إعدادات الشخصية + مخزنها، مطابقة الحالات، متحكم الحالة، سياسة
 * العرض، تحويل الحركة، وأصول الـ PNG المنقولة من أندرويد.
 *
 * مرآة لاختبارات أندرويد (AssistantCharacterTest) بنفس القواعد —
 * الفرق الوحيد الموثّق: لا GLB على ويندوز، فالوضعيات
 * [DesktopCompanionPose] بدل حالات الـ GLB، والصور PNG بدل الرندر.
 * كل شيء هنا Kotlin/JVM نقي بلا شبكة.
 */
class AssistantCharacterDesktopTest {

    // ------------------------------------------------------------ الإعدادات

    @Test fun characterDefaultsAreTheOriginalForm() {
        val d = DesktopCharacterSettings.DEFAULT
        assertEquals(DesktopCharacterForm.DEFAULT, d.form)
        assertEquals(DesktopCharacterColorTheme.DEFAULT, d.colorTheme)
        assertEquals(DesktopCharacterMotionLevel.MEDIUM, d.motionLevel)
        assertEquals(DesktopCharacterSize.MEDIUM, d.size)
        assertEquals(96, d.size.homeDp)
        assertTrue(d.companionEnabled)
        assertFalse(d.reduceMotion)
    }

    @Test fun fromKeysFallsBackToDefaultForUnknownKeys() {
        val s = DesktopCharacterSettings.fromKeys("nope", "nope", "nope", "nope")
        assertEquals(DesktopCharacterSettings.DEFAULT, s)
        val partial = DesktopCharacterSettings.fromKeys("orbital", null, "low", "large")
        assertEquals(DesktopCharacterForm.ORBITAL, partial.form)
        assertEquals(DesktopCharacterColorTheme.DEFAULT, partial.colorTheme)
        assertEquals(DesktopCharacterMotionLevel.LOW, partial.motionLevel)
        assertEquals(DesktopCharacterSize.LARGE, partial.size)
    }

    @Test fun characterFormKeysAreDistinct() {
        val keys = DesktopCharacterForm.ALL.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(4, DesktopCharacterForm.ALL.size)
        val colorKeys = DesktopCharacterColorTheme.ALL.map { it.key }
        assertEquals(colorKeys.size, colorKeys.toSet().size)
        assertEquals(6, DesktopCharacterColorTheme.ALL.size)
    }

    @Test fun characterSettingsStoreRoundTripAndReset() {
        val dir = File.createTempFile("monazzem-char-", "").apply { delete(); mkdirs() }
        try {
            val store = DesktopCharacterSettingsStore.default(dir)
            assertEquals(DesktopCharacterSettings.DEFAULT, store.load())
            val saved = DesktopCharacterSettings(
                form = DesktopCharacterForm.DROID,
                colorTheme = DesktopCharacterColorTheme.ROSE,
                motionLevel = DesktopCharacterMotionLevel.LOW,
                size = DesktopCharacterSize.LARGE,
                companionEnabled = false,
                reduceMotion = true
            )
            store.save(saved)
            assertEquals(saved, DesktopCharacterSettingsStore.default(dir).load())
            store.reset()
            assertEquals(DesktopCharacterSettings.DEFAULT, store.load())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun characterSettingsStoreToleratesCorruptFile() {
        val dir = File.createTempFile("monazzem-char-", "").apply { delete(); mkdirs() }
        try {
            File(dir, "assistant-character.properties").writeText("character.form=orbital\ncharacter.motion=bogus\n")
            val loaded = DesktopCharacterSettingsStore.default(dir).load()
            assertEquals(DesktopCharacterForm.ORBITAL, loaded.form)
            assertEquals(DesktopCharacterMotionLevel.MEDIUM, loaded.motionLevel)
        } finally {
            dir.deleteRecursively()
        }
    }

    // ------------------------------------------------- مطابقة الرد للحالة

    @Test fun replyMapsToConversationState() {
        assertEquals(
            DesktopConversationState.NEEDS_CONFIRMATION,
            AssistantDesktopReply("هل أنت متأكد؟", pendingConfirmation = "مهمة").toConversationState()
        )
        assertEquals(
            DesktopConversationState.SUCCESS,
            AssistantDesktopReply("أضفت المهمة.", listOf(AssistantDesktopAction.AddedTask("x"))).toConversationState()
        )
        assertEquals(
            DesktopConversationState.ERROR,
            AssistantDesktopReply("لم أجد مهمة تطابق «س».").toConversationState()
        )
        assertEquals(
            DesktopConversationState.ERROR,
            AssistantDesktopReply("تعذّر حفظ الوزن.").toConversationState()
        )
        assertEquals(
            DesktopConversationState.IDLE,
            AssistantDesktopReply("مهامك النشطة (2):\n• مذاكرة").toConversationState()
        )
        assertEquals(
            DesktopConversationState.IDLE,
            AssistantDesktopReply("لم أفهم الطلب تمامًا.").toConversationState()
        )
    }

    @Test fun conversationStateMapsToCharacterState() {
        assertEquals(DesktopCharacterState.IDLE, DesktopConversationState.IDLE.toCharacterState(false))
        assertEquals(DesktopCharacterState.SPEAKING, DesktopConversationState.IDLE.toCharacterState(true))
        assertEquals(DesktopCharacterState.THINKING, DesktopConversationState.THINKING.toCharacterState(false))
        assertEquals(DesktopCharacterState.SUCCESS, DesktopConversationState.SUCCESS.toCharacterState(false))
        assertEquals(DesktopCharacterState.LISTENING, DesktopConversationState.NEEDS_CONFIRMATION.toCharacterState(false))
        assertEquals(DesktopCharacterState.ERROR, DesktopConversationState.ERROR.toCharacterState(false))
    }

    @Test fun speakingNeverCutsASuccessCelebrationOrHidesAnError() {
        assertEquals(DesktopCharacterState.SUCCESS, DesktopConversationState.SUCCESS.toCharacterState(true))
        assertEquals(DesktopCharacterState.ERROR, DesktopConversationState.ERROR.toCharacterState(true))
        assertEquals(DesktopCharacterState.THINKING, DesktopConversationState.THINKING.toCharacterState(true))
    }

    @Test fun characterStateMapsToTheNearestPose() {
        assertEquals(DesktopCompanionPose.IDLE, DesktopCharacterState.IDLE.toCompanionPose())
        assertEquals(DesktopCompanionPose.IDLE, DesktopCharacterState.LISTENING.toCompanionPose())
        assertEquals(DesktopCompanionPose.THINKING, DesktopCharacterState.THINKING.toCompanionPose())
        // لا Lip Sync: التحدث خمول (تمايل بصري فقط).
        assertEquals(DesktopCompanionPose.IDLE, DesktopCharacterState.SPEAKING.toCompanionPose())
        assertEquals(DesktopCompanionPose.THINKING, DesktopCharacterState.EXECUTING.toCompanionPose())
        assertEquals(DesktopCompanionPose.ACHIEVEMENT, DesktopCharacterState.SUCCESS.toCompanionPose())
        assertEquals(DesktopCompanionPose.ENCOURAGEMENT, DesktopCharacterState.ENCOURAGING.toCompanionPose())
        // الخطأ خمول + نص — بلا احتفال أبدًا.
        assertEquals(DesktopCompanionPose.IDLE, DesktopCharacterState.ERROR.toCompanionPose())
        assertEquals(DesktopCompanionPose.IDLE, DesktopCharacterState.SLEEPING.toCompanionPose())
        assertEquals(DesktopCompanionPose.ACHIEVEMENT, DesktopCharacterState.CELEBRATING.toCompanionPose())
    }

    // ------------------------------------------------------- متحكم الشخصية

    private class RecordingSink(override var isEnabled: Boolean = true) : DesktopCharacterAnimationSink {
        val played = mutableListOf<DesktopCompanionPose>()
        override fun play(pose: DesktopCompanionPose) {
            played.add(pose)
        }
    }

    private var fakeNow = 1_000_000L
    private fun controller(
        sink: RecordingSink,
        level: DesktopCharacterMotionLevel = DesktopCharacterMotionLevel.MEDIUM
    ) = DesktopCharacterStateController(sink, nowMillis = { fakeNow }, motionLevel = level)

    @Test fun successAnimatesAchievementOnlyOnRealSuccess() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(DesktopCharacterState.SUCCESS)
        assertEquals(DesktopCharacterState.SUCCESS, c.current)
        assertEquals(listOf(DesktopCompanionPose.ACHIEVEMENT), sink.played)
    }

    @Test fun errorNeverAnimatesSuccess() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(DesktopCharacterState.ERROR)
        assertEquals(DesktopCharacterState.ERROR, c.current)
        assertFalse(sink.played.contains(DesktopCompanionPose.ACHIEVEMENT))
        assertEquals(listOf(DesktopCompanionPose.IDLE), sink.played)
    }

    @Test fun failureAfterSuccessDoesNotReplayOrKeepSuccess() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(DesktopCharacterState.SUCCESS)
        c.onReturnedToIdle()
        assertEquals(DesktopCharacterState.IDLE, c.current)
        c.apply(DesktopCharacterState.ERROR)
        assertEquals(DesktopCharacterState.ERROR, c.current)
        assertEquals(listOf(DesktopCompanionPose.ACHIEVEMENT, DesktopCompanionPose.IDLE), sink.played)
    }

    @Test fun staleReturnToIdleDoesNotCancelANewerError() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(DesktopCharacterState.SUCCESS)
        c.apply(DesktopCharacterState.ERROR)
        c.onReturnedToIdle()
        assertEquals(DesktopCharacterState.ERROR, c.current)
    }

    @Test fun sameStateDoesNotRestartItsAnimation() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(DesktopCharacterState.THINKING)
        c.apply(DesktopCharacterState.THINKING)
        assertEquals(listOf(DesktopCompanionPose.THINKING), sink.played)
    }

    @Test fun lowMotionSuppressesOneShotsButKeepsTheLogicalState() {
        val sink = RecordingSink()
        val c = controller(sink, DesktopCharacterMotionLevel.LOW)
        c.apply(DesktopCharacterState.SUCCESS)
        assertEquals(DesktopCharacterState.SUCCESS, c.current)
        assertEquals(listOf(DesktopCompanionPose.IDLE), sink.played)
        c.apply(DesktopCharacterState.THINKING)
        assertEquals(listOf(DesktopCompanionPose.IDLE, DesktopCompanionPose.THINKING), sink.played)
    }

    @Test fun offMotionCutsARunningOneShotImmediately() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(DesktopCharacterState.SUCCESS)
        c.motionLevel = DesktopCharacterMotionLevel.OFF
        assertEquals(DesktopCharacterState.IDLE, c.current)
        assertEquals(DesktopCompanionPose.IDLE, sink.played.last())
    }

    @Test fun disabledSinkBlocksAnimationRequestsButTracksState() {
        val sink = RecordingSink(isEnabled = false)
        val c = controller(sink)
        c.apply(DesktopCharacterState.SUCCESS)
        assertEquals(DesktopCharacterState.SUCCESS, c.current)
        assertTrue(sink.played.isEmpty())
    }

    @Test fun sleepAfterFiveIdleMinutesAndWakeOnEvent() {
        val sink = RecordingSink()
        val c = controller(sink)
        fakeNow += 4 * 60 * 1_000L
        c.tick()
        assertEquals(DesktopCharacterState.IDLE, c.current)
        fakeNow += 60 * 1_000L + 1
        c.tick()
        assertEquals(DesktopCharacterState.SLEEPING, c.current)
        c.apply(DesktopCharacterState.THINKING)
        assertEquals(DesktopCharacterState.THINKING, c.current)
        assertEquals(DesktopCompanionPose.THINKING, sink.played.last())
    }

    @Test fun wakeReturnsSleepingToIdle() {
        val sink = RecordingSink()
        val c = controller(sink)
        fakeNow += 6 * 60 * 1_000L
        c.tick()
        assertEquals(DesktopCharacterState.SLEEPING, c.current)
        c.wake()
        assertEquals(DesktopCharacterState.IDLE, c.current)
    }

    @Test fun tickDoesNotSleepWhileBusy() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(DesktopCharacterState.THINKING)
        fakeNow += 10 * 60 * 1_000L
        c.tick()
        assertEquals(DesktopCharacterState.THINKING, c.current)
    }

    @Test fun conversationStateDrivesTheController() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.applyConversationState(DesktopConversationState.THINKING)
        assertEquals(DesktopCharacterState.THINKING, c.current)
        c.applyConversationState(DesktopConversationState.ERROR)
        assertEquals(DesktopCharacterState.ERROR, c.current)
        assertFalse(sink.played.contains(DesktopCompanionPose.ACHIEVEMENT))
    }

    // --------------------------------------------------------- سياسة العرض

    private fun shouldAnimate(
        companionEnabled: Boolean = true,
        motionLevel: DesktopCharacterMotionLevel = DesktopCharacterMotionLevel.MEDIUM,
        reduceMotion: Boolean = false,
        sleeping: Boolean = false,
        userPaused: Boolean = false
    ) = DesktopCharacterDisplayPolicy.shouldAnimate(
        companionEnabled, motionLevel, reduceMotion, sleeping, userPaused
    )

    @Test fun companionOffShowsStaticNeverCrashes() {
        assertFalse(shouldAnimate(companionEnabled = false))
        assertTrue(
            DesktopCharacterDisplayPolicy.shouldShowStatic(false, DesktopCharacterMotionLevel.MEDIUM, false, false, false)
        )
    }

    @Test fun reduceMotionShowsStatic() {
        assertFalse(shouldAnimate(reduceMotion = true))
    }

    @Test fun motionOffShowsStatic() {
        assertFalse(shouldAnimate(motionLevel = DesktopCharacterMotionLevel.OFF))
    }

    @Test fun sleepingOrUserPausedShowsStatic() {
        assertFalse(shouldAnimate(sleeping = true))
        assertFalse(shouldAnimate(userPaused = true))
    }

    @Test fun healthyDeviceAnimatesForBothMotionLevels() {
        assertTrue(shouldAnimate())
        assertTrue(shouldAnimate(motionLevel = DesktopCharacterMotionLevel.LOW))
    }

    @Test fun oneShotsAllowedOnlyAtMediumWithoutReduceMotion() {
        assertTrue(DesktopCharacterDisplayPolicy.oneShotsAllowed(DesktopCharacterMotionLevel.MEDIUM, false))
        assertFalse(DesktopCharacterDisplayPolicy.oneShotsAllowed(DesktopCharacterMotionLevel.LOW, false))
        assertFalse(DesktopCharacterDisplayPolicy.oneShotsAllowed(DesktopCharacterMotionLevel.OFF, false))
        assertFalse(DesktopCharacterDisplayPolicy.oneShotsAllowed(DesktopCharacterMotionLevel.MEDIUM, true))
    }

    // -------------------------------------------------------- تحويل الحركة

    @Test fun motionOffIsAlwaysIdentity() {
        for (state in DesktopCharacterState.entries) {
            val t = companionTransform(state, DesktopCharacterMotionLevel.OFF, 600L, 450L)
            assertEquals(CompanionTransform.IDENTITY, t)
        }
    }

    @Test fun idleBobPeaksAtQuarterPeriodAndLowHalvesAmplitude() {
        val medium = companionTransform(DesktopCharacterState.IDLE, DesktopCharacterMotionLevel.MEDIUM, 600L)
        assertEquals(4f, medium.offsetYDp, 0.001f)
        val low = companionTransform(DesktopCharacterState.IDLE, DesktopCharacterMotionLevel.LOW, 600L)
        assertEquals(2f, low.offsetYDp, 0.001f)
        val zero = companionTransform(DesktopCharacterState.IDLE, DesktopCharacterMotionLevel.MEDIUM, 0L)
        assertEquals(0f, zero.offsetYDp, 0.001f)
    }

    @Test fun successBouncePeaksMidwayOnlyAtMedium() {
        val mid = companionTransform(
            DesktopCharacterState.SUCCESS, DesktopCharacterMotionLevel.MEDIUM, 0L, 450L
        )
        assertEquals(-14f, mid.offsetYDp, 0.001f)
        assertEquals(1.10f, mid.scale, 0.001f)
        val low = companionTransform(
            DesktopCharacterState.SUCCESS, DesktopCharacterMotionLevel.LOW, 600L, 450L
        )
        assertEquals(2f, low.offsetYDp, 0.001f)
        assertEquals(1f, low.scale, 0.001f)
        val end = companionTransform(
            DesktopCharacterState.CELEBRATING, DesktopCharacterMotionLevel.MEDIUM, 0L, 900L
        )
        assertEquals(0f, end.offsetYDp, 0.001f)
        assertEquals(1f, end.scale, 0.001f)
    }

    @Test fun encouragingBounceIsSmallerThanSuccess() {
        val mid = companionTransform(
            DesktopCharacterState.ENCOURAGING, DesktopCharacterMotionLevel.MEDIUM, 0L, 300L
        )
        assertEquals(-8f, mid.offsetYDp, 0.001f)
        assertEquals(1.05f, mid.scale, 0.001f)
    }

    @Test fun errorShakesHorizontallyThenSettles() {
        // ربع دورة الاهتزاز (37ms من 150ms) ≈ ذروة الإزاحة الأفقية؛
        // 75ms نقطة عبور صفرية (sin(π) ≈ 0) فلا تُستخدم كنقطة اختبار.
        val shake = companionTransform(
            DesktopCharacterState.ERROR, DesktopCharacterMotionLevel.MEDIUM, 0L, 37L
        )
        assertTrue("expected horizontal shake, got ${shake.offsetXDp}", abs(shake.offsetXDp) > 0.1f)
        assertEquals(0f, shake.offsetYDp, 0.001f)
        val settled = companionTransform(
            DesktopCharacterState.ERROR, DesktopCharacterMotionLevel.MEDIUM, 0L, 600L
        )
        assertEquals(CompanionTransform.IDENTITY, settled)
    }

    @Test fun thinkingTiltsAndSpeakingPulses() {
        val thinking = companionTransform(DesktopCharacterState.THINKING, DesktopCharacterMotionLevel.MEDIUM, 300L)
        assertTrue("expected tilt, got ${thinking.rotationDeg}", abs(thinking.rotationDeg) > 0.1f)
        val speaking = companionTransform(DesktopCharacterState.SPEAKING, DesktopCharacterMotionLevel.MEDIUM, 200L)
        assertTrue("expected pulse, got ${speaking.scale}", abs(speaking.scale - 1f) > 0.001f)
    }

    @Test fun sleepingDimsTheImage() {
        val t = companionTransform(DesktopCharacterState.SLEEPING, DesktopCharacterMotionLevel.MEDIUM, 0L)
        assertEquals(0.7f, t.alpha, 0.001f)
        assertEquals(CompanionTransform.IDENTITY.copy(alpha = 0.7f), t)
    }

    // ------------------------------------------------------------ أصول الـ PNG

    private fun intBE(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0xFF) shl 24) or
            ((bytes[off + 1].toInt() and 0xFF) shl 16) or
            ((bytes[off + 2].toInt() and 0xFF) shl 8) or
            (bytes[off + 3].toInt() and 0xFF)

    private fun resourceBytes(form: DesktopCharacterForm): ByteArray {
        val stream = object {}.javaClass.classLoader?.getResourceAsStream(form.resourcePath)
            ?: throw AssertionError("resource not found on classpath: ${form.resourcePath}")
        return stream.use { it.readBytes() }
    }

    @Test fun fallbackPngsExistAreSizedAndTransparent() {
        for (form in DesktopCharacterForm.ALL) {
            val bytes = resourceBytes(form)
            assertTrue("${form.key} png too small: ${bytes.size}", bytes.size > 50_000)
            assertEquals(0x89.toByte(), bytes[0])
            assertEquals('P'.code.toByte(), bytes[1])
            assertEquals('N'.code.toByte(), bytes[2])
            assertEquals('G'.code.toByte(), bytes[3])
            val w = intBE(bytes, 16)
            val h = intBE(bytes, 20)
            assertEquals(w, h)
            // نوع اللون 6 = RGBA (خلفية شفافة).
            assertEquals(6, bytes[25].toInt())
            if (form == DesktopCharacterForm.DEFAULT) {
                assertEquals(1024, w)
            } else {
                assertEquals(512, w)
            }
        }
    }

    @Test fun fallbackPngFilesAreReallyDifferentBlobs() {
        val shas = DesktopCharacterForm.ALL.map {
            MessageDigest.getInstance("SHA-256").digest(resourceBytes(it))
                .joinToString("") { b -> "%02x".format(b) }
        }
        assertEquals(shas.size, shas.toSet().size)
    }

    @Test fun companionBitmapsLoadForEveryForm() {
        for (form in DesktopCharacterForm.ALL) {
            assertNotNull("bitmap failed to load for ${form.key}", loadCompanionBitmap(form))
        }
    }

    @Test fun measuredDimsMatchTheAndroidForms() {
        // نفس الأبعاد المقاسة من الـ GLB في أندرويد — الصور رندرات لنفس النماذج.
        assertEquals(Triple(0.784, 1.747, 0.327), DesktopCharacterForm.DEFAULT.measuredDims)
        assertEquals(Triple(0.847, 1.310, 0.353), DesktopCharacterForm.COMPACT.measuredDims)
        assertEquals(Triple(0.990, 1.457, 0.932), DesktopCharacterForm.ORBITAL.measuredDims)
        assertEquals(Triple(0.784, 1.934, 0.390), DesktopCharacterForm.DROID.measuredDims)
        assertNotEquals(
            DesktopCharacterForm.COMPACT.measuredDims,
            DesktopCharacterForm.ORBITAL.measuredDims
        )
    }
}
