package dev.thoughtsampler

import dev.thoughtsampler.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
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
        prompt(5, Status.MISSED), prompt(6, Status.NO_RECALL), prompt(7, Status.NOT_DELIVERED), prompt(8, Status.SCHEDULED),
        prompt(9, Status.ANSWERED, answer(Recall.YES, 99, "p", Dominant.PAST), practice = true),
    )

    @Test fun `results count the right things`() {
        val r = Results(sample)
        assertEquals(listOf(4, 6, 1, 1, 1), listOf(r.valid, r.delivered, r.missed, r.noRecall, r.notDelivered))
        assertEquals(Estimate(1, 4), r.recall)
        assertEquals(Estimate(1, 6), r.recallPerPrompt)
        assertEquals(listOf(1, 1, 2, 1, 1, 1, 2, 1), r.measures.map { it.estimate.hits })
        assertEquals(Estimate(1, 2), r.futureVsPast)
        assertEquals(10.0, r.meanRecallSeconds!!, 0.0)
        assertEquals(0, Results(emptyList()).valid)
    }

    @Test fun `csv has settled study prompts only`() {
        val lines = Csv.write(sample + prompt(10, Status.PROMPTED)).trim().lines()
        assertEquals(8, lines.size)
        assertTrue(lines.all { it.split(",").size == Csv.header.size })
        assertEquals(
            "1,1,2,answered,1969-12-31T19:00:00-06:00,1969-12-31T19:00:00-06:00,1969-12-31T19:00:03-06:00,1969-12-31T19:00:09-06:00,3,9,yes,10,1,0,1,0,future,alone,0,America/Chicago",
            lines[1],
        )
    }
}
