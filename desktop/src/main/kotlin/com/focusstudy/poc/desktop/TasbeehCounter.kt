package com.focusstudy.poc.desktop

/**
 * Tasbeeh counter — v36 Phase 2 (NEW feature; no counter existed before).
 *
 * The phrases are the standard, canonical tasbeeh phrases (سبحان الله،
 * الحمد لله، الله أكبر، …) — no invented religious text, no attribution
 * claims. Counts are per dhikr per day, stored locally in `tasbeeh_counts`
 * (DB v19), and NEVER synced (D-3: local-only).
 *
 * This file is pure Kotlin: the counter is an immutable day-state plus
 * operations that return a new state, so unit tests can prove the rules
 * without a database or a device. [StudyDb] is the persistence behind it.
 */
data class Dhikr(val key: String, val text: String, val defaultTarget: Int)

object TasbeehDhikrs {
    val all: List<Dhikr> = listOf(
        Dhikr("subhanallah", "سبحان الله", 33),
        Dhikr("alhamdulillah", "الحمد لله", 33),
        Dhikr("allahu-akbar", "الله أكبر", 33),
        Dhikr("la-ilaha-illa-allah", "لا إله إلا الله", 100),
        Dhikr("astaghfirullah", "أستغفر الله", 100),
        Dhikr("la-hawla", "لا حول ولا قوة إلا بالله", 100),
        Dhikr("salawat", "اللهم صلِّ على محمد", 100),
        Dhikr("subhanallah-wa-bihamdihi", "سبحان الله وبحمده", 100)
    )

    const val DEFAULT_KEY = "subhanallah"

    fun byKey(key: String): Dhikr? = all.firstOrNull { it.key == key }

    fun requireKey(key: String): Dhikr =
        byKey(key) ?: throw IllegalArgumentException("ذكر غير معروف: $key")
}

/** One day of tasbeeh: counts and targets per dhikr. Immutable. */
data class TasbeehDayData(
    val day: String,
    val counts: Map<String, Int> = emptyMap(),
    val targets: Map<String, Int> = emptyMap()
) {
    fun countFor(key: String): Int {
        TasbeehDhikrs.requireKey(key)
        return counts[key]?.coerceAtLeast(0) ?: 0
    }

    fun targetFor(key: String): Int {
        val dhikr = TasbeehDhikrs.requireKey(key)
        return targets[key]?.coerceIn(1, TasbeehCounter.MAX_TARGET) ?: dhikr.defaultTarget
    }

    /** Total tasbeehs today, across all phrases. */
    val total: Int get() = counts.values.sum()

    fun isComplete(key: String): Boolean = countFor(key) >= targetFor(key)

    /** How many phrases reached their target today. */
    val completedCount: Int get() = TasbeehDhikrs.all.count { isComplete(it.key) }
}

object TasbeehCounter {
    const val MAX_TARGET = 100000
    const val MIN_TARGET = 1

    fun coerceTarget(target: Int): Int = target.coerceIn(MIN_TARGET, MAX_TARGET)

    /** A fresh (empty) day. Counts never carry over: a new day starts at zero. */
    fun emptyDay(day: String): TasbeehDayData = TasbeehDayData(day = day)

    fun increment(state: TasbeehDayData, key: String, day: String): TasbeehDayData {
        TasbeehDhikrs.requireKey(key)
        val base = if (state.day == day) state else emptyDay(day)
        return base.copy(counts = base.counts + (key to (base.countFor(key) + 1)))
    }

    /** Never goes below zero. */
    fun decrement(state: TasbeehDayData, key: String, day: String): TasbeehDayData {
        TasbeehDhikrs.requireKey(key)
        val base = if (state.day == day) state else emptyDay(day)
        val next = (base.countFor(key) - 1).coerceAtLeast(0)
        return base.copy(counts = base.counts + (key to next))
    }

    fun reset(state: TasbeehDayData, key: String, day: String): TasbeehDayData {
        TasbeehDhikrs.requireKey(key)
        val base = if (state.day == day) state else emptyDay(day)
        return base.copy(counts = base.counts + (key to 0))
    }

    /** Reset every phrase for the day (the «تصفير اليوم» action). */
    fun resetDay(state: TasbeehDayData, day: String): TasbeehDayData = emptyDay(day)

    fun setTarget(state: TasbeehDayData, key: String, day: String, target: Int): TasbeehDayData {
        TasbeehDhikrs.requireKey(key)
        val base = if (state.day == day) state else emptyDay(day)
        return base.copy(targets = base.targets + (key to coerceTarget(target)))
    }

    /** Next phrase after [key] in the standard order (wraps around). */
    fun nextDhikr(key: String): Dhikr {
        val index = TasbeehDhikrs.all.indexOfFirst { it.key == key }
        if (index < 0) return TasbeehDhikrs.all.first()
        return TasbeehDhikrs.all[(index + 1) % TasbeehDhikrs.all.size]
    }
}
