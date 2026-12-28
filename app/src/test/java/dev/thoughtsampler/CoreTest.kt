package dev.thoughtsampler

import dev.thoughtsampler.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Random

class CoreTest {
    private val hour = 3_600_000L

    @Test fun `one prompt per block, never too close, close to uniform`() {
        val random = Random(1)
        val offsets = mutableListOf<Double>()
        repeat(20_000) {
            val times = Rules.drawDay(Instant.EPOCH, 14, random)
            times.forEachIndexed { i, t -> assertEquals(i.toLong(), t / hour) }
            assertTrue(times.zipWithNext().all { (a, b) -> b - a >= Rules.MIN_GAP })
            offsets += times.map { (it % hour) / hour.toDouble() }
        }
        val tenths = offsets.groupingBy { (it * 10).toInt() }.eachCount()
        // Uniform would be exactly 10% each. The gap rule may only bend this slightly.
        (0..9).forEach { assertEquals("tenth $it", .10, tenths.getValue(it) / offsets.size.toDouble(), .015) }
    }

    @Test fun `short blocks keep the gap too`() {
        val random = Random(2)
        repeat(200) {
            val times = Rules.drawDay(Instant.EPOCH, 48, random, 30)
            times.forEachIndexed { i, t -> assertEquals(i.toLong(), t / (hour / 2)) }
            assertTrue(times.zipWithNext().all { (a, b) -> b - a >= Rules.MIN_GAP })
        }
    }

    @Test fun `hours by weekday`() {
        val utc = ZoneId.of("UTC")
        val late = Hours(18 * 60, 26 * 60) // 6 PM to 2 AM
        val week = listOf(Hours(), Hours(), null, late, Hours(), null, null)
        assertEquals(week, Hours.decode(Hours.encode(week)))
        val s = Study(LocalDate.of(2027, 3, 1), 7, week) // A Monday.
        assertEquals(listOf(14, 14, 0, 8, 14, 0, 0), (0 until 7).map(s::blocks))
        assertEquals(50, s.total)
        fun at(text: String) = Instant.parse(text)
        assertEquals(3, s.dayAt(at("2027-03-05T01:30:00Z"), utc)) // 1:30 AM still belongs to Thursday.
        assertEquals(at("2027-03-04T18:00:00Z"), s.nextStart(at("2027-03-02T22:30:00Z"), utc)) // Skips the day off.
        assertEquals(at("2027-03-05T08:00:00Z"), s.nextStart(at("2027-03-05T01:30:00Z"), utc))
        assertNull(s.nextStart(at("2027-03-05T12:00:00Z"), utc))
        assertEquals(at("2027-03-05T22:00:00Z"), s.end(utc)) // The last days are off.
        // A change leaves today alone, also when made twice.
        val new = List(7) { Hours(600, 1200) }
        val changed = s.withWeek(List(7) { null }, 0).withWeek(new, 0)
        assertEquals(listOf(Hours(), Hours(600, 1200)), listOf(changed.hours(0), changed.hours(1)))
        assertEquals(Hours(600, 1200), s.withWeek(new, -3).hours(0))
    }

    @Test fun `settling follows the time limits`() {
        val min = 60_000L
        val waiting = Prompt(1, false, 0, 0, 0, "UTC", Status.SCHEDULED)
        assertEquals(Status.SCHEDULED, Rules.settle(waiting, 5 * min))
        assertEquals(Status.NOT_DELIVERED, Rules.settle(waiting, 5 * min + 1))
        val sent = waiting.copy(status = Status.PROMPTED, deliveredAt = 0)
        assertEquals(Status.PROMPTED, Rules.settle(sent, 10 * min))
        assertEquals(Status.MISSED, Rules.settle(sent, 10 * min + 1))
        val opened = sent.copy(openedAt = 9 * min)
        assertEquals(Status.PROMPTED, Rules.settle(opened, 14 * min))
        assertEquals(Status.MISSED, Rules.settle(opened, 14 * min + 1))
        assertTrue(Rules.SUBMIT_WINDOW < Rules.MIN_GAP)
    }

    @Test fun `wilson interval matches the reference example`() {
        val (lo, hi) = Estimate(8, 250).interval // 3.2%, 1.6 to 6.2% in the study plan
        assertEquals(.016, lo, .0005)
        assertEquals(.062, hi, .0005)
        assertEquals(0.0, Estimate(0, 250).interval.first, 1e-9)
    }

    private fun answer(r: Recall, s: Int?, times: String, d: Dominant) =
        Answer(r, s, 'p' in times, 'n' in times, 'f' in times, 'x' in times, d, Company.ALONE)

    private fun prompt(id: Long, status: Status, a: Answer? = null, practice: Boolean = false) =
        Prompt(id, practice, 0, id.toInt(), id * hour, "America/Chicago", status, id * hour + 500, id * hour + 3_500, id * hour + 9_500, false, a)

    private val sample = listOf(
        prompt(1, Status.ANSWERED, answer(Recall.YES, 10, "pf", Dominant.FUTURE)),
        prompt(2, Status.ANSWERED, answer(Recall.NO, null, "x", Dominant.PRESENT_OR_ATEMPORAL)),
        prompt(3, Status.ANSWERED, answer(Recall.UNCERTAIN, null, "p", Dominant.PAST)),
        prompt(4, Status.ANSWERED, answer(Recall.NO, null, "n", Dominant.PRESENT_OR_ATEMPORAL)),
        prompt(5, Status.MISSED), prompt(6, Status.NO_RECALL), prompt(7, Status.NOT_DELIVERED), prompt(8, Status.SCHEDULED), prompt(11, Status.ASLEEP),
        prompt(9, Status.ANSWERED, answer(Recall.YES, 99, "p", Dominant.PAST), practice = true),
    )

    @Test fun `results count the right things`() {
        val r = Results(sample)
        assertEquals(listOf(4, 6, 1, 1, 1, 1), listOf(r.valid, r.delivered, r.missed, r.noRecall, r.notDelivered, r.asleep))
        assertEquals(Estimate(1, 4), r.recall)
        assertEquals(Estimate(1, 6), r.recallPerPrompt)
        assertEquals(listOf(1, 1, 2, 1, 1, 1, 2, 1), r.comparisons.flatMap { it.measures }.map { it.estimate.hits })
        assertEquals(Estimate(1, 2), r.futureVsPast)
        assertEquals(10.0, r.meanRecallSeconds!!, 0.0)
        assertEquals(0, Results(emptyList()).valid)
    }

    @Test fun `notes are quoted, listed, and can be left out`() {
        val a = answer(Recall.NO, null, "n", Dominant.PRESENT_OR_ATEMPORAL)
        val prompts = listOf(prompt(1, Status.ANSWERED, a.copy(note = "Lunch, and \"why\"\nnow")), prompt(2, Status.ANSWERED, a))
        assertTrue(Csv.write(prompts).contains(",America/Chicago,\"Lunch, and \"\"why\"\"\nnow\"\n"))
        assertTrue(Csv.write(listOf(prompt(1, Status.ANSWERED, a.copy(note = "- lunch")))).contains(",America/Chicago, - lunch\n"))
        assertFalse(Csv.write(prompts, notes = false).contains("Lunch"))
        assertFalse(Csv.write(prompts, notes = false).contains("note"))
        assertEquals(listOf(hour to "Lunch, and \"why\"\nnow"), Results(prompts).notes)
    }

    @Test fun `csv has settled study prompts only`() {
        val lines = Csv.write(sample + prompt(10, Status.PROMPTED)).trim().lines()
        assertEquals(9, lines.size)
        assertTrue(lines.all { it.split(",").size == Csv.header.size })
        assertEquals(
            "1,1,2,answered,1969-12-31T19:00:00-06:00,1969-12-31T19:00:00-06:00,1969-12-31T19:00:03-06:00,1969-12-31T19:00:09-06:00,3,9,yes,10,1,0,1,0,future,alone,0,America/Chicago,",
            lines[1],
        )
    }
}
