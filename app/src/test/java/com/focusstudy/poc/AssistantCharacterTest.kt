package com.focusstudy.poc

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * اختبارات نظام الشخصية الروبوت (المرحلة 5، v36): إعدادات الشخصية،
 * مطابقة الحالات، متحكم الحالة، سياسة العرض، وأصول الـ GLB الثلاثة.
 *
 * كل شيء هنا Kotlin/JVM نقي بلا Android وبلا شبكة — ما عدا قراءة ملفات
 * الأصول من القرص (مسارات نسبية إلى وحدة :app، كما يشغّلها Gradle).
 */
class AssistantCharacterTest {

    // ------------------------------------------------------------ الإعدادات

    @Test fun characterDefaultsAreTheOriginalForm() {
        val d = CharacterSettings.DEFAULT
        assertEquals(CharacterForm.DEFAULT, d.form)
        assertEquals(CharacterColorTheme.DEFAULT, d.colorTheme)
        assertEquals(CharacterMotionLevel.MEDIUM, d.motionLevel)
        assertEquals(CharacterSize.MEDIUM, d.size)
        assertEquals(96, d.size.homeDp)
    }

    @Test fun fromKeysFallsBackToDefaultForUnknownKeys() {
        val s = CharacterSettings.fromKeys("nope", "nope", "nope", "nope")
        assertEquals(CharacterSettings.DEFAULT, s)
        val partial = CharacterSettings.fromKeys("orbital", null, "low", "large")
        assertEquals(CharacterForm.ORBITAL, partial.form)
        assertEquals(CharacterColorTheme.DEFAULT, partial.colorTheme)
        assertEquals(CharacterMotionLevel.LOW, partial.motionLevel)
        assertEquals(CharacterSize.LARGE, partial.size)
    }

    @Test fun assistantSettingsRoundTripPreservesCharacterFieldsAndTheRest() {
        val base = AssistantSettings(
            name = "اختبار", tone = AssistantTone.CALM, historySavingEnabled = false
        )
        val character = CharacterSettings(
            form = CharacterForm.ORBITAL,
            colorTheme = CharacterColorTheme.ROSE,
            motionLevel = CharacterMotionLevel.LOW,
            size = CharacterSize.LARGE
        )
        val saved = character.toAssistantSettings(base)
        assertEquals("orbital", saved.characterForm)
        assertEquals("rose", saved.characterColor)
        assertEquals("low", saved.characterMotionLevel)
        assertEquals("large", saved.characterSize)
        // باقي الحقول بلا تغيير.
        assertEquals("اختبار", saved.name)
        assertEquals(AssistantTone.CALM, saved.tone)
        assertFalse(saved.historySavingEnabled)
        assertEquals(character, saved.toCharacterSettings())
    }

    @Test fun characterFormKeysAreDistinct() {
        val keys = CharacterForm.ALL.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(4, CharacterForm.ALL.size)
        val colorKeys = CharacterColorTheme.ALL.map { it.key }
        assertEquals(colorKeys.size, colorKeys.toSet().size)
        assertEquals(6, CharacterColorTheme.ALL.size)
    }

    // ------------------------------------------------- مطابقة حالة المحادثة

    @Test fun conversationStateMapsToCharacterState() {
        assertEquals(CharacterState.IDLE, AssistantConversationState.IDLE.toCharacterState(false))
        assertEquals(CharacterState.SPEAKING, AssistantConversationState.IDLE.toCharacterState(true))
        assertEquals(CharacterState.LISTENING, AssistantConversationState.LISTENING.toCharacterState(false))
        assertEquals(CharacterState.THINKING, AssistantConversationState.THINKING.toCharacterState(false))
        assertEquals(CharacterState.EXECUTING, AssistantConversationState.EXECUTING.toCharacterState(false))
        assertEquals(CharacterState.SUCCESS, AssistantConversationState.SUCCESS.toCharacterState(false))
        assertEquals(CharacterState.LISTENING, AssistantConversationState.NEEDS_CONFIRMATION.toCharacterState(false))
        assertEquals(CharacterState.ERROR, AssistantConversationState.ERROR.toCharacterState(false))
        assertEquals(CharacterState.IDLE, AssistantConversationState.OFFLINE.toCharacterState(false))
        assertEquals(CharacterState.SPEAKING, AssistantConversationState.OFFLINE.toCharacterState(true))
    }

    @Test fun speakingNeverCutsASuccessCelebrationOrHidesAnError() {
        // الرد المنطوق بعد نجاح لا يقطع حركة الاحتفال، والخطأ يبقى خطأ أثناء نطقه.
        assertEquals(CharacterState.SUCCESS, AssistantConversationState.SUCCESS.toCharacterState(true))
        assertEquals(CharacterState.ERROR, AssistantConversationState.ERROR.toCharacterState(true))
        assertEquals(CharacterState.THINKING, AssistantConversationState.THINKING.toCharacterState(true))
        assertEquals(CharacterState.EXECUTING, AssistantConversationState.EXECUTING.toCharacterState(true))
    }

    @Test fun characterStateMapsToTheNearestRealGlbClip() {
        assertEquals(CompanionState.IDLE, CharacterState.IDLE.toCompanionState())
        // لا حركة «استماع» في الملف: خمول + مؤشر واجهة.
        assertEquals(CompanionState.IDLE, CharacterState.LISTENING.toCompanionState())
        assertEquals(CompanionState.THINKING, CharacterState.THINKING.toCompanionState())
        // لا Lip Sync: التحدث خمول (تمايل بصري فقط).
        assertEquals(CompanionState.IDLE, CharacterState.SPEAKING.toCompanionState())
        assertEquals(CompanionState.THINKING, CharacterState.EXECUTING.toCompanionState())
        assertEquals(CompanionState.ACHIEVEMENT, CharacterState.SUCCESS.toCompanionState())
        assertEquals(CompanionState.ENCOURAGEMENT, CharacterState.ENCOURAGING.toCompanionState())
        // الخطأ خمول + نص — بلا احتفال أبدًا.
        assertEquals(CompanionState.IDLE, CharacterState.ERROR.toCompanionState())
        assertEquals(CompanionState.IDLE, CharacterState.SLEEPING.toCompanionState())
        assertEquals(CompanionState.ACHIEVEMENT, CharacterState.CELEBRATING.toCompanionState())
    }

    // ------------------------------------------------------- متحكم الشخصية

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

    @Test fun successAnimatesAchievementOnlyOnRealSuccess() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.SUCCESS)
        assertEquals(CharacterState.SUCCESS, c.current)
        assertEquals(listOf(CompanionState.ACHIEVEMENT), sink.played)
    }

    @Test fun errorNeverAnimatesSuccess() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.ERROR)
        assertEquals(CharacterState.ERROR, c.current)
        assertFalse(sink.played.contains(CompanionState.ACHIEVEMENT))
        assertEquals(listOf(CompanionState.IDLE), sink.played)
    }

    @Test fun failureAfterSuccessDoesNotReplayOrKeepSuccess() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.SUCCESS)
        c.onReturnedToIdle()
        assertEquals(CharacterState.IDLE, c.current)
        c.apply(CharacterState.ERROR)
        assertEquals(CharacterState.ERROR, c.current)
        assertEquals(listOf(CompanionState.ACHIEVEMENT, CompanionState.IDLE), sink.played)
    }

    @Test fun staleReturnToIdleDoesNotCancelANewerError() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.SUCCESS)
        c.apply(CharacterState.ERROR)
        c.onReturnedToIdle()
        assertEquals(CharacterState.ERROR, c.current)
    }

    @Test fun sameStateDoesNotRestartItsAnimation() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.THINKING)
        c.apply(CharacterState.THINKING)
        assertEquals(listOf(CompanionState.THINKING), sink.played)
    }

    @Test fun lowMotionSuppressesOneShotsButKeepsTheLogicalState() {
        val sink = RecordingSink()
        val c = controller(sink, CharacterMotionLevel.LOW)
        c.apply(CharacterState.SUCCESS)
        assertEquals(CharacterState.SUCCESS, c.current)
        assertEquals(listOf(CompanionState.IDLE), sink.played)
        c.apply(CharacterState.THINKING)
        assertEquals(listOf(CompanionState.IDLE, CompanionState.THINKING), sink.played)
    }

    @Test fun offMotionCutsARunningOneShotImmediately() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.SUCCESS)
        c.motionLevel = CharacterMotionLevel.OFF
        assertEquals(CharacterState.IDLE, c.current)
        assertEquals(CompanionState.IDLE, sink.played.last())
    }

    @Test fun disabledSinkBlocksAnimationRequestsButTracksState() {
        val sink = RecordingSink(isEnabled = false)
        val c = controller(sink)
        c.apply(CharacterState.SUCCESS)
        assertEquals(CharacterState.SUCCESS, c.current)
        assertTrue(sink.played.isEmpty())
    }

    @Test fun sleepAfterFiveIdleMinutesAndWakeOnEvent() {
        val sink = RecordingSink()
        val c = controller(sink)
        fakeNow += 4 * 60 * 1_000L
        c.tick()
        assertEquals(CharacterState.IDLE, c.current)
        fakeNow += 60 * 1_000L + 1
        c.tick()
        assertEquals(CharacterState.SLEEPING, c.current)
        c.apply(CharacterState.THINKING)
        assertEquals(CharacterState.THINKING, c.current)
        assertEquals(CompanionState.THINKING, sink.played.last())
    }

    @Test fun wakeReturnsSleepingToIdle() {
        val sink = RecordingSink()
        val c = controller(sink)
        fakeNow += 6 * 60 * 1_000L
        c.tick()
        assertEquals(CharacterState.SLEEPING, c.current)
        c.wake()
        assertEquals(CharacterState.IDLE, c.current)
    }

    @Test fun tickDoesNotSleepWhileBusy() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.apply(CharacterState.THINKING)
        fakeNow += 10 * 60 * 1_000L
        c.tick()
        assertEquals(CharacterState.THINKING, c.current)
    }

    @Test fun conversationStateDrivesTheController() {
        val sink = RecordingSink()
        val c = controller(sink)
        c.applyConversationState(AssistantConversationState.THINKING, speaking = false)
        assertEquals(CharacterState.THINKING, c.current)
        c.applyConversationState(AssistantConversationState.ERROR, speaking = false)
        assertEquals(CharacterState.ERROR, c.current)
        assertFalse(sink.played.contains(CompanionState.ACHIEVEMENT))
    }

    // --------------------------------------------------------- سياسة العرض

    private fun shouldShowStatic(
        supported3D: Boolean = true,
        companionEnabled: Boolean = true,
        animationsEnabled: Boolean = true,
        motionLevel: CharacterMotionLevel = CharacterMotionLevel.MEDIUM,
        reduceMotion: Boolean = false,
        systemReduceMotion: Boolean = false,
        sleeping: Boolean = false,
        userPaused: Boolean = false
    ) = CharacterDisplayPolicy.shouldShowStatic(
        supported3D, companionEnabled, animationsEnabled, motionLevel,
        reduceMotion, systemReduceMotion, sleeping, userPaused
    )

    @Test fun gateFailureShowsStaticNeverCrashes() {
        assertTrue(shouldShowStatic(supported3D = false))
    }

    @Test fun reduceMotionShowsStatic() {
        assertTrue(shouldShowStatic(reduceMotion = true))
        assertTrue(shouldShowStatic(systemReduceMotion = true))
    }

    @Test fun motionOffOrCompanionOffShowsStatic() {
        assertTrue(shouldShowStatic(motionLevel = CharacterMotionLevel.OFF))
        assertTrue(shouldShowStatic(companionEnabled = false))
        assertTrue(shouldShowStatic(animationsEnabled = false))
    }

    @Test fun sleepingOrUserPausedShowsStatic() {
        assertTrue(shouldShowStatic(sleeping = true))
        assertTrue(shouldShowStatic(userPaused = true))
    }

    @Test fun healthyDeviceShows3DForBothMotionLevels() {
        assertFalse(shouldShowStatic())
        assertFalse(shouldShowStatic(motionLevel = CharacterMotionLevel.LOW))
    }

    @Test fun oneShotsAllowedOnlyAtMediumWithoutReduceMotion() {
        assertTrue(CharacterDisplayPolicy.oneShotsAllowed(CharacterMotionLevel.MEDIUM, false, false))
        assertFalse(CharacterDisplayPolicy.oneShotsAllowed(CharacterMotionLevel.LOW, false, false))
        assertFalse(CharacterDisplayPolicy.oneShotsAllowed(CharacterMotionLevel.OFF, false, false))
        assertFalse(CharacterDisplayPolicy.oneShotsAllowed(CharacterMotionLevel.MEDIUM, true, false))
        assertFalse(CharacterDisplayPolicy.oneShotsAllowed(CharacterMotionLevel.MEDIUM, false, true))
    }

    // ------------------------------------------------------------ أصول الـ GLB

    private data class GlbStats(
        val size: Long,
        val anims: List<String>,
        val joints: Int,
        val tris: Int,
        val width: Double,
        val height: Double,
        val depth: Double,
        val minY: Double,
        val sha256: String
    )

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

    private fun intLE(bytes: ByteArray, off: Int): Int =
        (bytes[off].toInt() and 0xFF) or
            ((bytes[off + 1].toInt() and 0xFF) shl 8) or
            ((bytes[off + 2].toInt() and 0xFF) shl 16) or
            ((bytes[off + 3].toInt() and 0xFF) shl 24)

    private fun intBE(bytes: ByteArray, off: Int): Int =
        ((bytes[off].toInt() and 0xFF) shl 24) or
            ((bytes[off + 1].toInt() and 0xFF) shl 16) or
            ((bytes[off + 2].toInt() and 0xFF) shl 8) or
            (bytes[off + 3].toInt() and 0xFF)

    private fun glbStats(form: CharacterForm): GlbStats {
        val file = assetFile(form.glbAssetPath)
        val bytes = file.readBytes()
        assertEquals("glTF", String(bytes.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals(2, intLE(bytes, 4))
        val jsonLen = intLE(bytes, 12)
        val json = JSONObject(String(bytes.copyOfRange(20, 20 + jsonLen), Charsets.UTF_8))
        val anims = mutableListOf<String>()
        val animArr = json.optJSONArray("animations")
        if (animArr != null) {
            for (i in 0 until animArr.length()) {
                anims.add(animArr.getJSONObject(i).optString("name"))
            }
        }
        val skins = json.optJSONArray("skins")
        val joints = if (skins != null && skins.length() > 0) {
            skins.getJSONObject(0).optJSONArray("joints")?.length() ?: 0
        } else 0
        val accessors = json.getJSONArray("accessors")
        var tris = 0
        var min = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE)
        var max = doubleArrayOf(-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        val meshes = json.getJSONArray("meshes")
        for (m in 0 until meshes.length()) {
            val prims = meshes.getJSONObject(m).getJSONArray("primitives")
            for (p in 0 until prims.length()) {
                val prim = prims.getJSONObject(p)
                val idxAcc = accessors.getJSONObject(prim.getInt("indices"))
                tris += idxAcc.getInt("count") / 3
                val posAcc = accessors.getJSONObject(
                    prim.getJSONObject("attributes").getInt("POSITION")
                )
                val lo = posAcc.getJSONArray("min")
                val hi = posAcc.getJSONArray("max")
                for (axis in 0..2) {
                    min[axis] = minOf(min[axis], lo.getDouble(axis))
                    max[axis] = maxOf(max[axis], hi.getDouble(axis))
                }
            }
        }
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        return GlbStats(
            size = file.length(), anims = anims, joints = joints, tris = tris,
            width = max[0] - min[0], height = max[1] - min[1], depth = max[2] - min[2],
            minY = min[1], sha256 = sha
        )
    }

    @Test fun originalGlbIsUntouched() {
        val f = assetFile(CharacterForm.DEFAULT.glbAssetPath)
        assertEquals(1_375_736L, f.length())
    }

    @Test fun allVariantGlbsExistWithFiveAnimationsAnd22Joints() {
        for (form in listOf(CharacterForm.COMPACT, CharacterForm.ORBITAL, CharacterForm.DROID)) {
            val st = glbStats(form)
            assertEquals(
                listOf("ACHIEVEMENT", "ENCOURAGEMENT", "GREETING", "IDLE", "THINKING"),
                st.anims.sorted()
            )
            assertEquals(22, st.joints)
            assertTrue("size ${st.size} for ${form.key}", st.size in 500_000L..3_000_000L)
            assertTrue("tris ${st.tris} for ${form.key}", st.tris in 15_000..30_000)
        }
    }

    @Test fun variantFilesAreReallyDifferentBlobs() {
        val shas = CharacterForm.ALL.map { glbStats(it).sha256 }
        assertEquals(shas.size, shas.toSet().size)
    }

    @Test fun variantSilhouettesReallyDiffer() {
        val orig = glbStats(CharacterForm.DEFAULT)
        val compact = glbStats(CharacterForm.COMPACT)
        val orbital = glbStats(CharacterForm.ORBITAL)
        val droid = glbStats(CharacterForm.DROID)
        // المدمج أقصر بوضوح وأعرض قليلًا (الارتفاع محور Y في glTF).
        assertTrue("compact height ${compact.height} vs ${orig.height}", compact.height < orig.height * 0.85)
        assertTrue(compact.width > orig.width)
        // المداري أعرض بوضوح وأعمق (الحلقة)، وقدماه فوق الأرض (عائم).
        assertTrue(orbital.width > orig.width * 1.15)
        assertTrue(orbital.depth > orig.depth * 2.0)
        assertTrue("orbital minY ${orbital.minY}", orbital.minY > 0.1)
        // الدرويد أطول (الهوائي) وأكثر مثلثات (الأجزاء المضافة).
        assertTrue(droid.height > orig.height * 1.05)
        assertTrue(droid.tris > orig.tris)
        // الأبعاد المقاسة في الـ enum تطابق الملفات (بهامش 2 سم).
        for (form in CharacterForm.ALL) {
            val st = glbStats(form)
            assertEquals(form.measuredDims.first, st.width, 0.02)
            assertEquals(form.measuredDims.second, st.height, 0.02)
            assertEquals(form.measuredDims.third, st.depth, 0.02)
        }
    }

    @Test fun fallbackPngsExistAreSizedAndTransparent() {
        for (form in CharacterForm.ALL) {
            val f = assetFile(form.fallbackAssetPath)
            assertTrue("${form.key} fallback too small: ${f.length()}", f.length() > 50_000L)
            val bytes = f.readBytes()
            // توقيع PNG + IHDR.
            assertEquals(0x89.toByte(), bytes[0])
            assertEquals('P'.code.toByte(), bytes[1])
            assertEquals('N'.code.toByte(), bytes[2])
            assertEquals('G'.code.toByte(), bytes[3])
            val w = intBE(bytes, 16)
            val h = intBE(bytes, 20)
            assertEquals(w, h)
            // نوع اللون 6 = RGBA (خلفية شفافة).
            assertEquals(6, bytes[25].toInt())
            if (form == CharacterForm.DEFAULT) {
                assertEquals(1024, w)
            } else {
                assertEquals(512, w)
            }
        }
    }
}
