package com.focusstudy.poc.desktop

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * اختبارات الشارة الصادقة (v36-sync-fixes (c)) — دالة [honestSyncText]
 * خالصة، بلا شبكة وبلا قاعدة بيانات.
 *
 * القاعدة: لا «تمت المزامنة ✓» لاصقة أبدًا — وقت آخر نجاح + مصدره
 * (تلقائية/يدوية) + الأعداد، والقدم تُعلن صراحةً.
 */
class HonestBadgeTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val now = 1_774_000_000_000L

    private fun last(
        at: Long = now - 60_000,
        ok: Boolean = true,
        trigger: String = "manual",
        pushed: Int = 3,
        applied: Int = 2,
        skipped: Boolean = false,
    ) = LastSync(
        at = at, revision = 7, ok = ok, message = "تمت المزامنة",
        trigger = trigger, pushedCount = pushed, appliedCount = applied,
        skippedPush = skipped,
    )

    @Test
    fun freshManualSyncShowsCountsNotCheckmark() {
        val text = honestSyncText(last(), now)
        assertTrue(text.contains("يدوية"))
        assertTrue(text.contains("رُفع 3"))
        assertTrue(text.contains("طُبّق 2"))
        assertFalse(text.contains("✓"))
        assertFalse(text.contains("قديمة"))
    }

    @Test
    fun autoSyncNamesItsTrigger() {
        val text = honestSyncText(last(trigger = "auto"), now)
        assertTrue(text.contains("تلقائية"))
    }

    @Test
    fun staleLastSyncIsDeclaredStale() {
        // 16 دقيقة منذ آخر نجاح — بعد دورة سحب كاملة بلا نجاح.
        val text = honestSyncText(last(at = now - 16 * 60_000), now)
        assertTrue(text.contains("قديمة"))
        assertTrue(text.contains("15 دقيقة"))
        assertFalse(text.contains("✓"))
    }

    @Test
    fun exactlyOneCycleIsNotStaleYet() {
        val text = honestSyncText(last(at = now - 15 * 60_000), now)
        assertFalse(text.contains("قديمة"))
    }

    @Test
    fun skippedPushSaysNoChanges() {
        val text = honestSyncText(last(skipped = true, pushed = 0, applied = 0), now)
        assertTrue(text.contains("لا تغييرات جديدة"))
    }

    @Test
    fun failedSyncShowsLastAttemptAndMessage() {
        val text = honestSyncText(
            last(ok = false).copy(message = "تعذّر الوصول إلى خادم المزامنة"),
            now,
        )
        assertTrue(text.contains("آخر محاولة"))
        assertTrue(text.contains("تعذّر الوصول إلى خادم المزامنة"))
        assertFalse(text.contains("✓"))
    }

    @Test
    fun oldStoredJsonDecodesWithDefaults() {
        // مخزَّن من إصدار سابق بلا الحقول الجديدة — تُملأ افتراضيًا.
        val old = """{"at":1000,"revision":4,"ok":true,"message":"تمت المزامنة"}"""
        val decoded = json.decodeFromString<LastSync>(old)
        assertEquals("manual", decoded.trigger)
        assertEquals(0, decoded.pushedCount)
        assertEquals(0, decoded.appliedCount)
        assertFalse(decoded.skippedPush)
    }

    @Test
    fun newFieldsRoundTrip() {
        val original = last(trigger = "auto", skipped = true)
        val decoded = json.decodeFromString<LastSync>(json.encodeToString(original))
        assertEquals(original, decoded)
    }

    @Test
    fun isSyncStaleMatchesText() {
        assertFalse(isSyncStale(last(), now))
        assertTrue(isSyncStale(last(at = now - 16 * 60_000), now))
        assertFalse(isSyncStale(last(ok = false), now))
    }
}
