package dev.thoughtsampler.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/** Active hours in minutes after midnight. [end] can pass 24:00, up to [LATEST], for people who stay up late. */
data class Hours(val start: Int = 8 * 60, val end: Int = 22 * 60) {
    companion object {
        /** A study day runs from 4 AM to 4 AM, so hours on one day can never overlap the next. */
        const val DAY_BREAK = 4 * 60
        const val LATEST = 24 * 60 + DAY_BREAK

        /** One entry per weekday from Monday, null for a day off. */
        fun encode(week: List<Hours?>) = week.joinToString(",") { if (it == null) "off" else "${it.start}-${it.end}" }
        fun decode(text: String): List<Hours?> = text.split(",").map { day ->
            day.takeIf { it != "off" }?.split("-")?.let { (a, b) -> Hours(a.toInt(), b.toInt()) }
        }
    }
}

/** Study design. Each day's active hours are cut into equal blocks, and one prompt is drawn in each. */
data class Study(
    val startDate: LocalDate,
    val days: Int = 21,
    val week: List<Hours?> = List(7) { Hours() },
    val blockMinutes: Int = 60,
    /** Hours that still apply before day [weekFrom], after a change during the study. */
    val oldWeek: List<Hours?>? = null,
    val weekFrom: Int = 0,
) {
    init { require(week.size == 7) }

    fun date(day: Int): LocalDate = startDate.plusDays(day.toLong())
    fun hours(day: Int): Hours? = (if (oldWeek != null && day < weekFrom) oldWeek else week)[date(day).dayOfWeek.value - 1]
    fun blocks(day: Int): Int = hours(day)?.let { (it.end - it.start) / blockMinutes } ?: 0
    val total get() = (0 until days).sumOf(::blocks)

    /** Null on a day off. */
    fun windowStart(day: Int, zone: ZoneId): ZonedDateTime? =
        hours(day)?.let { date(day).atTime(LocalTime.ofSecondOfDay(it.start * 60L)).atZone(zone) }

    /** The study day at [now], negative before the start. */
    fun dayAt(now: Instant, zone: ZoneId): Int =
        ChronoUnit.DAYS.between(startDate, now.atZone(zone).toLocalDateTime().minusMinutes(Hours.DAY_BREAK.toLong()).toLocalDate()).toInt()

    /** The first start of active hours after [now], or null when none are left. */
    fun nextStart(now: Instant, zone: ZoneId): Instant? =
        (dayAt(now, zone).coerceAtLeast(0) until days).firstNotNullOfOrNull { d -> windowStart(d, zone)?.toInstant()?.takeIf { it > now } }

    fun end(zone: ZoneId): Instant {
        val last = (0 until days).lastOrNull { blocks(it) > 0 } ?: return startDate.atStartOfDay(zone).toInstant()
        return windowStart(last, zone)!!.toInstant().plusSeconds(blocks(last) * blockMinutes * 60L)
    }

    /** New hours from the day after [today], leaving today and the past as they were. */
    fun withWeek(new: List<Hours?>, today: Int): Study {
        val from = (today + 1).coerceAtLeast(0)
        return copy(week = new, oldWeek = if (oldWeek != null && today < weekFrom) oldWeek else week, weekFrom = from)
    }
}

enum class Status {
    /** Waiting to be delivered. Never shown or exported, so the schedule stays hidden. */
    SCHEDULED,
    /** Delivered, still answerable. */
    PROMPTED,
    ANSWERED,
    /** The participant responded but could no longer recall the thought. Not a valid sample. */
    NO_RECALL,
    /** Delivered but not answered in time. */
    MISSED,
    /** The phone was off, or notifications were disabled, at the scheduled moment. */
    NOT_DELIVERED,
    /** Fell in a time the participant had marked as sleep. Never sent, or cut off by the sleep button. */
    ASLEEP,
}

enum class Recall { YES, NO, UNCERTAIN }
enum class Dominant { PAST, PRESENT_OR_ATEMPORAL, FUTURE }
enum class Company { ALONE, WITH_OTHERS }

data class Answer(
    val recall: Recall,
    /** Seconds spent recalling up to the prompt. Only asked when [recall] is YES. */
    val recallSeconds: Int?,
    val past: Boolean,
    val present: Boolean,
    val future: Boolean,
    val atemporal: Boolean,
    val dominant: Dominant,
    val company: Company,
    /** What the thought was, in the participant's words. Optional, and never used in a result. */
    val note: String? = null,
)

data class Prompt(
    val id: Long,
    val practice: Boolean,
    val day: Int,
    val block: Int,
    val scheduledAt: Long,
    val zone: String,
    val status: Status,
    val deliveredAt: Long? = null,
    val openedAt: Long? = null,
    val submittedAt: Long? = null,
    val dnd: Boolean? = null,
    val answer: Answer? = null,
)
