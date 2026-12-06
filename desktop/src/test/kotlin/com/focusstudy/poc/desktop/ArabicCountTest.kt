package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class ArabicCountTest {

    @Test fun singularDualPlural() {
        assertEquals("مهمة واحدة", taskCount(1))
        assertEquals("مهمتان", taskCount(2))
        assertEquals("3 مهام", taskCount(3))
        assertEquals("10 مهام", taskCount(10))
        assertEquals("11 مهمة", taskCount(11))
        assertEquals("100 مهمة", taskCount(100))
        assertEquals("لا مهام", taskCount(0))
    }

    @Test fun prefixKeepsTheVerbOutsideTheNumber() {
        assertEquals("عندك مهمة واحدة", taskCountWith(1, "عندك"))
        assertEquals("عندك مهمتان", taskCountWith(2, "عندك"))
        assertEquals("عندك 5 مهام", taskCountWith(5, "عندك"))
        assertEquals("بقيت لليوم 12 مهمة", taskCountWith(12, "بقيت لليوم"))
    }

    @Test fun minutesFollowTheSameRule() {
        assertEquals("دقيقة واحدة", minuteCount(1))
        assertEquals("دقيقتان", minuteCount(2))
        assertEquals("5 دقائق", minuteCount(5))
        assertEquals("40 دقيقة", minuteCount(40))
    }

    @Test fun otherNounsFollowTheSameRule() {
        assertEquals("يوم واحد", dayCount(1))
        assertEquals("يومان", dayCount(2))
        assertEquals("يومين", dayCount(2, true))
        assertEquals("7 أيام", dayCount(7))
        assertEquals("21 يومًا", dayCount(21))
        assertEquals("صفحة واحدة", pageCount(1))
        assertEquals("صفحتان", pageCount(2))
        assertEquals("10 صفحات", pageCount(10))
        assertEquals("11 صفحة", pageCount(11))
        assertEquals("جلستان", sessionCount(2))
        assertEquals("4 جلسات", sessionCount(4))
        assertEquals("عادة واحدة", habitCount(1))
        assertEquals("4 دروس", lessonCount(4))
        assertEquals("12 درسًا", lessonCount(12))
        assertEquals("مرة واحدة", timesCount(1))
    }

    @Test fun adjectiveAgreesWithDual() {
        assertEquals("متأخرتان", countAdj(2, "متأخرة"))
        assertEquals("متأخرة", countAdj(1, "متأخرة"))
        assertEquals("متأخرة", countAdj(5, "متأخرة"))
    }
}
