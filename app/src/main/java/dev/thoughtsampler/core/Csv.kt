package dev.thoughtsampler.core

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Csv {
    val header = listOf(
        "prompt_id", "study_day", "block", "status", "scheduled_at", "delivered_at", "opened_at", "submitted_at",
        "seconds_to_open", "seconds_to_submit", "autobiographical_recall", "recall_duration_s",
        "past", "present", "future", "no_temporal_aspect", "dominant_orientation", "company",
        "do_not_disturb", "time_zone",
    )

    /** Finished study prompts only. Pending ones are left out so an export cannot reveal the schedule. */
    fun write(prompts: List<Prompt>): String = buildString {
        appendLine(header.joinToString(","))
        prompts.filter { !it.practice && it.status != Status.SCHEDULED && it.status != Status.PROMPTED }
            .sortedBy { it.scheduledAt }
            .forEach { appendLine(row(it).joinToString(",") { v -> v?.toString() ?: "" }) }
    }

    private fun row(p: Prompt): List<Any?> {
        val zone = ZoneId.of(p.zone)
        fun time(ms: Long?) = ms?.let {
            DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochMilli(it / 1000 * 1000).atZone(zone))
        }
        fun since(ms: Long?) = if (ms == null || p.deliveredAt == null) null else (ms - p.deliveredAt) / 1000
        fun bit(b: Boolean?) = b?.let { if (it) 1 else 0 }
        val a = p.answer
        return listOf(
            p.id, p.day + 1, p.block + 1, p.status.name.lowercase(),
            time(p.scheduledAt), time(p.deliveredAt), time(p.openedAt), time(p.submittedAt),
            since(p.openedAt), since(p.submittedAt),
            a?.recall?.name?.lowercase(), a?.recallSeconds,
            bit(a?.past), bit(a?.present), bit(a?.future), bit(a?.atemporal),
            a?.dominant?.name?.lowercase(), a?.company?.name?.lowercase(),
            bit(p.dnd), p.zone,
        )
    }
}
