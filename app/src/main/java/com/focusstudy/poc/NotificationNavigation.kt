package com.focusstudy.poc

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Carries notification taps into the live composition.
 *
 * A notification tapped while the app is already alive arrives through onNewIntent, and Compose
 * never re-reads the activity intent on its own, so the tab or session setup would stay unchanged.
 * AppRoot watches these values and reacts whenever they move.
 */
internal object NotificationNavigation {
    var openTasksRequest by mutableStateOf(0)
        private set

    var openUpdatesRequest by mutableStateOf(0)
        private set

    /** The wird reminder opens the reader on today's wird page. */
    var openQuranRequest by mutableStateOf(0)
        private set

    /** The skills/goals reminder opens the skills screen. */
    var openSkillsRequest by mutableStateOf(0)
        private set

    /** The redesigned prayer alert opens the prayer-times screen. */
    var openPrayerTimesRequest by mutableStateOf(0)
        private set

    /** The exercise reminder opens the life tracker (health section). */
    var openLifeRequest by mutableStateOf(0)
        private set

    var requestedTaskId by mutableStateOf<Long?>(null)
        private set

    /**
     * v36 Phase 4 — a home-screen widget «فتح» action asks for an AppRoot
     * route (see widgetOpenRoute). MainActivity watches this and opens the
     * route with openSecondary, so back returns to the previous screen.
     */
    var requestedRoute by mutableStateOf<String?>(null)
        private set

    /**
     * Round-6 gate fix (run 46496992184): a system-back pop that the
     * composition demonstrably did not observe. MainActivity's back
     * watchdog bumps this when the rendered screen still shows the
     * secondary tab 600 ms after the pop; AppRoot's LaunchedEffect then
     * applies the pop itself, inside the composition. The `fromRoot` /
     * `expectedRoot` pair makes the re-issue precise: it pops ONLY if the
     * live root is still the screen the pop was leaving (`fromRoot`) — so
     * a merely slow render (already on `expectedRoot`) or a meanwhile
     * navigation elsewhere can never double-pop or pop the wrong screen.
     * Round 3 bumped a bare counter from the back-dispatch callback and
     * its effect never ran; the round-6 watchdog bumps from a delayed
     * main-loop turn instead, outside the dispatch (see MainActivity).
     */
    var backRequest by mutableStateOf(0)
        private set

    var backFromRoot by mutableStateOf<String?>(null)
        private set

    var backExpectedRoot by mutableStateOf<String?>(null)
        private set

    fun requestBack(fromRoot: String, expectedRoot: String) {
        backFromRoot = fromRoot
        backExpectedRoot = expectedRoot
        backRequest += 1
    }

    fun requestRoute(route: String) {
        requestedRoute = route
    }

    fun clearRouteRequest() {
        requestedRoute = null
    }

    fun requestTasks() {
        openTasksRequest += 1
    }

    fun requestUpdates() {
        openUpdatesRequest += 1
    }

    fun requestQuran() {
        openQuranRequest += 1
    }

    fun requestSkills() {
        openSkillsRequest += 1
    }

    fun requestPrayerTimes() {
        openPrayerTimesRequest += 1
    }

    fun requestLife() {
        openLifeRequest += 1
    }

    fun requestTask(taskId: Long) {
        requestedTaskId = taskId
    }

    fun clearTaskRequest() {
        requestedTaskId = null
    }
}
