package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DhikrMatcherTest {
    @Test fun diacriticsAndAlefVariantsAreIgnored() {
        assertTrue(DhikrMatcher.isReply("سُبْحَانَ اللَّهِ", "سبحان الله"))
        assertTrue(DhikrMatcher.isReply("أَسْتَغْفِرُ اللَّهَ", "استغفر الله"))
    }

    @Test fun unrelatedSpeechIsRejected() {
        assertFalse(DhikrMatcher.isReply("سبحان الله", "عايز اشرب شاي"))
        assertFalse(DhikrMatcher.isReply("", "سبحان الله"))
    }

    @Test fun oneLetterSlipInLongWordIsTolerated() {
        assertTrue(DhikrMatcher.isReply("الحمد لله رب العالمين", "الحمد لله رب العالمن"))
    }

    @Test fun repeatsAreCountedInOneUtterance() {
        assertEquals(3, DhikrMatcher.repeats("سبحان الله", "سبحان الله سبحان الله سبحان الله"))
        assertEquals(1, DhikrMatcher.repeats("سبحان الله", "سبحان الله"))
        assertEquals(0, DhikrMatcher.repeats("سبحان الله", "الحمد لله"))
    }
}
