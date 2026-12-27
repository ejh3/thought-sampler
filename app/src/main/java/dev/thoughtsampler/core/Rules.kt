package dev.thoughtsampler.core

import java.time.Instant
import java.util.Random

/** Timing rules, kept free of Android so they can be tested directly. */
object Rules {
    private const val MIN = 60_000L

    /** Two prompts are never closer than this, so one prompt always expires before the next. */
    const val MIN_GAP = 15 * MIN
    /** A prompt must be opened within this time of the vibration. */
    const val OPEN_WINDOW = 10 * MIN
    /** An opened survey must be submitted within this time of the vibration. */
    const val SUBMIT_WINDOW = 14 * MIN
    /** An alarm later than this is logged as not delivered instead of being shown. */
    const val MAX_LATENESS = 5 * MIN
    private const val BLOCK = 60 * MIN

    /**
     * One uniformly random time in each hour block. A day that breaks [MIN_GAP] is redrawn whole,
     * which keeps the times close to uniform (about two in three draws are accepted).
     */
    fun drawDay(windowStart: Instant, blocks: Int, random: Random): List<Long> {
        val start = windowStart.toEpochMilli()
        while (true) {
            val times = List(blocks) { start + it * BLOCK + (random.nextDouble() * BLOCK).toLong() }
            if (times.zipWithNext().all { (a, b) -> b - a >= MIN_GAP }) return times
        }
    }

    /** What an unresolved prompt becomes at [now], or its current status if nothing changes. */
    fun settle(p: Prompt, now: Long): Status = when (p.status) {
        Status.SCHEDULED -> if (now - p.scheduledAt > MAX_LATENESS) Status.NOT_DELIVERED else p.status
        Status.PROMPTED -> {
            val limit = if (p.openedAt == null) OPEN_WINDOW else SUBMIT_WINDOW
            // A negative age means the clock was moved back. Expire rather than stay open for hours.
            if (now - p.deliveredAt!! !in 0..limit) Status.MISSED else p.status
        }
        else -> p.status
    }
}
