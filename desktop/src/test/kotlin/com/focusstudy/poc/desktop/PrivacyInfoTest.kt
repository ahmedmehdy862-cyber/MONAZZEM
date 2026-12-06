package com.focusstudy.poc.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyInfoTest {
    private val all = listOf(PrivacyInfo.INTRO) + PrivacyInfo.sections.flatMap { listOf(it.first) + it.second }

    @Test fun coversTheCorePromises() {
        val text = all.joinToString(" ")
        assertTrue(text.contains("مشفّرة"))
        assertTrue(text.contains("لا نبيع"))
        assertTrue(text.contains("دون إنترنت"))
    }

    @Test fun noBlankOrDoubleSpacedLines() {
        for (l in all) {
            assertTrue(l.isNotBlank())
            assertFalse(l, l.contains("  "))
        }
    }
}
