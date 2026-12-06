package com.focusstudy.poc

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class CompanionSizeTest {
    @Test
    fun followsScreenWidthWithinLimits() {
        assertEquals(62f, companionSizeFor(62.dp, 360).value, 0.01f)
        assertEquals(62f * 0.8f, companionSizeFor(62.dp, 200).value, 0.01f)
        assertEquals(62f * 1.6f, companionSizeFor(62.dp, 1000).value, 0.01f)
        assertEquals(62f * 1.2f, companionSizeFor(62.dp, 432).value, 0.01f)
    }
}
