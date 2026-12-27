package dev.thoughtsampler.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Study design. One prompt is drawn per one-hour block. */
data class Study(
    val startDate: LocalDate,
    val startMinuteOfDay: Int,
    val days: Int = 21,
    val blocks: Int = 14,
) {
    val total get() = days * blocks
    fun windowStart(day: Int, zone: ZoneId): ZonedDateTime =
        startDate.plusDays(day.toLong()).atTime(LocalTime.ofSecondOfDay(startMinuteOfDay * 60L)).atZone(zone)
    fun end(zone: ZoneId): Instant = windowStart(days - 1, zone).toInstant().plusSeconds(blocks * 3600L)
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
