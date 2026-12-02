package com.focusstudy.poc.desktop

import kotlin.math.abs

/** What the companion says or does. Pure data, so both apps and the tests share the same rules. */
enum class CompanionReaction(val bubble: String?) {
    NONE(null),
    WAVE("أهلًا! 👋"),
    ANNOYED("بس بقى، بتقرصني!"),
    LAUGH("هههه، كفاية دغدغة!"),
    SLEEP("zZz…"),
    PRAYER("قرّب وقت الصلاة 🤍"),
    CELEBRATE("برافو! خلّصت مهمة 🎉"),
    JUMP("سلسلتك ماشية، كمّل!"),
    ENCOURAGE("إنت قدّها، خطوة صغيرة كفاية"),
    CALL("وحشتني، تعالى نبدأ؟"),
    DROPPED("آه… الهبوط كان حلو!"),
}

/** Context the app already knows. Anything unknown stays at its default. */
data class CompanionSignal(
    val hour: Int = 12,
    val prayerSoon: Boolean = false,
    val taskJustDone: Boolean = false,
    val streakDays: Int = 0,
    val mood: Int? = null,
    val idleMinutes: Int = 0,
)

object CompanionRules {
    const val POKE_WINDOW_MS = 1500L
    const val POKE_COUNT = 3
    const val IDLE_CALL_MINUTES = 180

    fun isNight(hour: Int) = hour in 0..4

    /** The strongest reaction for this context; the order is the priority. */
    fun reactionFor(s: CompanionSignal): CompanionReaction = when {
        isNight(s.hour) -> CompanionReaction.SLEEP
        s.taskJustDone -> CompanionReaction.CELEBRATE
        s.prayerSoon -> CompanionReaction.PRAYER
        s.streakDays in setOf(3, 7, 14, 30, 50, 100) -> CompanionReaction.JUMP
        s.mood != null && s.mood <= 2 -> CompanionReaction.ENCOURAGE
        s.idleMinutes >= IDLE_CALL_MINUTES -> CompanionReaction.CALL
        else -> CompanionReaction.NONE
    }
}

/** The small world the companion lives in: a horizontal strip where x runs from 0 to 1. */
class CompanionWorld(seed: Long = 7L, var x: Float = 0.5f) {
    private val random = java.util.Random(seed)
    private var target = x
    private var nextTargetAt = 0L
    private val pokes = ArrayDeque<Long>()

    var holding = false
        private set
    /** Height above the ground in cells while carried or bouncing. */
    var lift = 0f
        private set
    private var bounceUntil = 0L
    var facingRight = true
        private set

    /** Taps in quick succession turn a wave into annoyance, then laughter. */
    fun tap(now: Long): CompanionReaction {
        pokes.addLast(now)
        while (pokes.isNotEmpty() && now - pokes.first() > CompanionRules.POKE_WINDOW_MS) pokes.removeFirst()
        return when {
            pokes.size > CompanionRules.POKE_COUNT -> { pokes.clear(); CompanionReaction.LAUGH }
            pokes.size == CompanionRules.POKE_COUNT -> CompanionReaction.ANNOYED
            else -> CompanionReaction.WAVE
        }
    }

    fun pickUp() { holding = true; lift = 2f }

    fun dragTo(fraction: Float) {
        x = fraction.coerceIn(0.05f, 0.95f)
        target = x
    }

    fun drop(now: Long): CompanionReaction {
        holding = false
        bounceUntil = now + 600L
        return CompanionReaction.DROPPED
    }

    /** Advances the world. Idle wandering only; carried or sleeping companions stay put. */
    fun step(dtMs: Long, now: Long, sleeping: Boolean) {
        lift = when {
            holding -> 2f
            now < bounceUntil -> if (((bounceUntil - now) / 150L) % 2L == 0L) 1f else 0f
            else -> 0f
        }
        if (holding || sleeping) return
        if (now >= nextTargetAt) {
            target = 0.1f + random.nextFloat() * 0.8f
            nextTargetAt = now + 3000L + random.nextInt(4000)
        }
        val speed = 0.05f * dtMs / 1000f
        val diff = target - x
        if (abs(diff) <= speed) x = target else {
            x += if (diff > 0) speed else -speed
            facingRight = diff > 0
        }
    }
}
