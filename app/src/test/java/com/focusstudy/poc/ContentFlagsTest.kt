package com.focusstudy.poc

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** org.json is an Android class, so this runs under Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ContentFlagsTest {
    @Test fun absentSectionKeepsCurrentState() =
        assertNull(AppUpdateManager.killedFromFeed(JSONObject("""{"packageName":"x"}""")))

    @Test fun knownIdsAreAcceptedAndUnknownDropped() {
        val json = JSONObject("""{"quranAudio":{"killed":["alafasy","r_alafasy","not_in_catalog","BAD ID!"]}}""")
        assertEquals(setOf("alafasy", "r_alafasy"), AppUpdateManager.killedFromFeed(json))
    }

    @Test fun emptyArrayUnhidesEverything() =
        assertEquals(emptySet<String>(), AppUpdateManager.killedFromFeed(JSONObject("""{"quranAudio":{"killed":[]}}""")))

    @Test fun malformedKilledKeepsCurrentState() =
        assertNull(AppUpdateManager.killedFromFeed(JSONObject("""{"quranAudio":{"killed":42}}""")))
}
