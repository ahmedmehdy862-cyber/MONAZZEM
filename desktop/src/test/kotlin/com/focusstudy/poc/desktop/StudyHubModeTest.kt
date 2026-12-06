package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Test

class StudyHubModeTest {
    @Test fun unknownOrMissingKeyShowsEverything() {
        assertEquals(StudyHubMode.All, StudyHubMode.fromKey(null))
        assertEquals(StudyHubMode.All, StudyHubMode.fromKey("x"))
    }
    @Test fun knownKeysRoundTrip() {
        StudyHubMode.entries.forEach { assertEquals(it, StudyHubMode.fromKey(it.key)) }
    }
}
