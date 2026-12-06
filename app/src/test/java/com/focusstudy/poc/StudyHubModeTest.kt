package com.focusstudy.poc

import org.junit.Assert.assertEquals
import org.junit.Test

class StudyHubModeTest {
    @Test fun unknownOrMissingKeyShowsEverything() {
        assertEquals(StudyHubMode.ALL, StudyHubMode.fromKey(null))
        assertEquals(StudyHubMode.ALL, StudyHubMode.fromKey("x"))
    }
    @Test fun knownKeysRoundTrip() {
        StudyHubMode.entries.forEach { assertEquals(it, StudyHubMode.fromKey(it.key)) }
    }
}
