package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionPhrasesTest {
    @Test fun greetingUsesTheNameWhenKnown() {
        assertEquals(
            "إنت أقوى مما تتخيل يا أحمد، وأقرب مما بتفتكر.",
            CompanionPhrases.pick(CompanionMoment.GREETING_MORNING, "أحمد", 1)
        )
    }

    @Test fun greetingWithoutNameLeavesNoGap() {
        val text = CompanionPhrases.pick(CompanionMoment.GREETING_MORNING, "  ", 0)
        assertEquals("صباح الخير يا بطل. يوم جديد وبداية هادية، ويلا نبدأ.", text)
        assertFalse(text.contains("  "))
        assertFalse(text.contains("{"))
    }

    @Test fun hourPicksMorningOrEvening() {
        assertEquals(CompanionMoment.GREETING_MORNING, CompanionPhrases.greetingFor(8))
        assertEquals(CompanionMoment.GREETING_EVENING, CompanionPhrases.greetingFor(20))
        assertEquals(CompanionMoment.GREETING_EVENING, CompanionPhrases.greetingFor(3))
    }

    @Test fun everyMomentHasCleanPhrases() {
        CompanionMoment.entries.forEach { m ->
            CompanionPhrases.options(m).forEachIndexed { i, _ ->
                val t = CompanionPhrases.pick(m, "سارة", i)
                assertTrue(t.isNotBlank())
                assertFalse(t.contains("{"))
                assertFalse(t.contains("  "))
                assertFalse(t.contains(" ،") || t.contains(" ."))
            }
        }
    }

    @Test fun boyIsLowerThanGirl() {
        assertTrue(CompanionVoiceStyle.BOY.pitch < 1f)
        assertTrue(CompanionVoiceStyle.GIRL.pitch > 1f)
        assertEquals(CompanionVoiceStyle.GIRL, CompanionVoiceStyle.fromKey("girl"))
    }
}
