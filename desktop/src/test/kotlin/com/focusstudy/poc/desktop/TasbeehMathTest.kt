package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TasbeehMathTest {
    @Test fun dotsFollowTheTargetUpToOneHundred() {
        assertEquals(33, TasbeehMath.dots(33))
        assertEquals(100, TasbeehMath.dots(100))
        assertEquals(100, TasbeehMath.dots(300))
        assertEquals(24, TasbeehMath.dots(1))
    }

    @Test fun filledDotsReachTheEndOnlyWhenDone() {
        assertEquals(0, TasbeehMath.filledDots(0, 100))
        assertEquals(51, TasbeehMath.filledDots(51, 100))
        assertEquals(100, TasbeehMath.filledDots(100, 100))
        assertEquals(50, TasbeehMath.filledDots(150, 300))
        assertEquals(24, TasbeehMath.filledDots(1, 1))
        assertEquals(0, TasbeehMath.filledDots(0, 0))
    }

    @Test fun hasanatAndHadithOnlyForTheHundredTasbeeh() {
        assertEquals(730, TasbeehMath.hasanat(73))
        assertTrue(TasbeehMath.isHundredTasbeeh("((سُبْحَانَ اللَّهِ وَبِحَمْدِهِ)) (مائة مرَّةٍ).", 100))
        assertFalse(TasbeehMath.isHundredTasbeeh("((أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ)) (مِائَةَ مَرَّةٍ).", 100))
        assertFalse(TasbeehMath.isHundredTasbeeh("سبحان الله", 33))
    }

    @Test fun captionsAtStartHalfwayAndNearTheEnd() {
        assertEquals("قول الذكر مع كل ضغطة", TasbeehMath.caption(0, 100))
        assertNull(TasbeehMath.caption(20, 100))
        assertEquals("نص الطريق خلص، كمّل", TasbeehMath.caption(51, 100))
        assertEquals("إنت أقرب مما تتخيل يا بطل", TasbeehMath.caption(73, 100))
        assertNull(TasbeehMath.caption(100, 100))
        assertNull(TasbeehMath.caption(0, 1))
    }

    @Test fun hadithTextIsTheMuslimWording() {
        assertTrue(TasbeehMath.HADITH_ANSWER.contains("فَيُكْتَبُ لَهُ أَلْفُ حَسَنَةٍ أَوْ يُحَطُّ عَنْهُ أَلْفُ خَطِيئَةٍ"))
        assertTrue(TasbeehMath.HADITH_QUESTION.contains("أَيَعْجِزُ أَحَدُكُمْ أَنْ يَكْسِبَ كُلَّ يَوْمٍ أَلْفَ حَسَنَةٍ"))
    }
}
