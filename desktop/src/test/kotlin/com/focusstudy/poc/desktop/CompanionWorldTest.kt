package com.focusstudy.poc.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionWorldTest {
    @Test fun threeQuickTapsAnnoyThenLaugh() {
        val w = CompanionWorld()
        assertEquals(CompanionReaction.WAVE, w.tap(0))
        assertEquals(CompanionReaction.WAVE, w.tap(300))
        assertEquals(CompanionReaction.ANNOYED, w.tap(600))
        assertEquals(CompanionReaction.LAUGH, w.tap(900))
    }

    @Test fun slowTapsOnlyWave() {
        val w = CompanionWorld()
        for (i in 0..5) assertEquals(CompanionReaction.WAVE, w.tap(i * 2000L))
    }

    @Test fun wanderStaysInsideTheStrip() {
        val w = CompanionWorld(seed = 3)
        var now = 0L
        repeat(2000) { now += 125; w.step(125, now, sleeping = false); assertTrue(w.x in 0f..1f) }
    }

    @Test fun carriedOrSleepingDoesNotWander() {
        val w = CompanionWorld(x = 0.5f)
        w.pickUp(); w.step(5000, 5000, false); assertEquals(0.5f, w.x, 0f)
        w.drop(5000); w.step(5000, 20000, sleeping = true); assertEquals(0.5f, w.x, 0f)
    }

    @Test fun dragIsClamped() {
        val w = CompanionWorld(); w.dragTo(5f); assertEquals(0.95f, w.x, 0f)
    }

    @Test fun contextPriority() {
        assertEquals(CompanionReaction.SLEEP, CompanionRules.reactionFor(CompanionSignal(hour = 2, taskJustDone = true)))
        assertEquals(CompanionReaction.CELEBRATE, CompanionRules.reactionFor(CompanionSignal(taskJustDone = true, prayerSoon = true)))
        assertEquals(CompanionReaction.PRAYER, CompanionRules.reactionFor(CompanionSignal(prayerSoon = true)))
        assertEquals(CompanionReaction.JUMP, CompanionRules.reactionFor(CompanionSignal(streakDays = 7)))
        assertEquals(CompanionReaction.ENCOURAGE, CompanionRules.reactionFor(CompanionSignal(mood = 1)))
        assertEquals(CompanionReaction.CALL, CompanionRules.reactionFor(CompanionSignal(idleMinutes = 200)))
        assertEquals(CompanionReaction.NONE, CompanionRules.reactionFor(CompanionSignal()))
    }
}
