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
    /** Shorter blocks would leave too few times that respect [MIN_GAP]. */
    const val MIN_BLOCK_MINUTES = 30

    /**
     * One uniformly random time in each block. A day that breaks [MIN_GAP] is redrawn whole,
     * which keeps the times close to uniform (with hour blocks, about two in three draws are accepted).
     */
    fun drawDay(windowStart: Instant, blocks: Int, random: Random, blockMinutes: Int = 60): List<Long> {
        require(blockMinutes >= MIN_BLOCK_MINUTES)
        val length = blockMinutes * MIN
        val start = windowStart.toEpochMilli()
        while (true) {
            val times = List(blocks) { start + it * length + (random.nextDouble() * length).toLong() }
            if (times.zipWithNext().all { (a, b) -> b - a >= MIN_GAP }) return times
        }
    }

    /** When a delivered prompt closes: the time to open it, or to save it once opened. */
    fun deadline(p: Prompt): Long = p.deliveredAt!! + if (p.openedAt == null) OPEN_WINDOW else SUBMIT_WINDOW

    /** What an unresolved prompt becomes at [now], or its current status if nothing changes. */
    fun settle(p: Prompt, now: Long): Status = when (p.status) {
        Status.SCHEDULED -> if (now - p.scheduledAt > MAX_LATENESS) Status.NOT_DELIVERED else p.status
        // Before delivery means the clock was moved back. Expire rather than stay open for hours.
        Status.PROMPTED -> if (now in p.deliveredAt!!..deadline(p)) p.status else Status.MISSED
        else -> p.status
    }
}
