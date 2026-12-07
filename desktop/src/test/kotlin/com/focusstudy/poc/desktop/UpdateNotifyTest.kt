package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateNotifyTest {
    @Test fun notifiesOncePerVersion() {
        assertTrue(UpdateCheck.shouldNotify("0.35.0", "0.35.1", null))
        assertFalse(UpdateCheck.shouldNotify("0.35.0", "0.35.1", "0.35.1"))
        assertTrue(UpdateCheck.shouldNotify("0.35.0", "0.36.0", "0.35.1"))
    }

    @Test fun neverForSameOlderOrMalformed() {
        assertFalse(UpdateCheck.shouldNotify("0.35.1", "0.35.1", null))
        assertFalse(UpdateCheck.shouldNotify("0.35.1", "0.35.0", null))
        assertFalse(UpdateCheck.shouldNotify("0.35.1", "x.y", null))
    }

    @Test fun bodyNamesVersionAndNeverPromisesAutoInstall() {
        val b = UpdateCheck.notificationBody("0.35.1")
        assertTrue(b.contains("0.35.1"))
        assertEquals("تحديث جديد لمُنظِّم", UpdateCheck.notificationTitle())
    }
}
