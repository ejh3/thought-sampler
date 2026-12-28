package dev.thoughtsampler.core

import kotlin.math.sqrt

data class Estimate(val hits: Int, val n: Int) {
    val rate get() = if (n == 0) 0.0 else hits.toDouble() / n
    /** 95% Wilson score interval. */
    val interval: Pair<Double, Double>
        get() {
            if (n == 0) return 0.0 to 1.0
            val z = 1.959964
            val z2 = z * z
            val centre = (rate + z2 / (2 * n)) / (1 + z2 / n)
            val half = z * sqrt(rate * (1 - rate) / n + z2 / (4.0 * n * n)) / (1 + z2 / n)
            return (centre - half).coerceAtLeast(0.0) to (centre + half).coerceAtMost(1.0)
        }
}

enum class Source { GARDNER, BEATY, BAUMEISTER_1, BAUMEISTER_2 }
data class Benchmark(val source: Source, val rate: Double)

enum class Topic { MEMORY, NO_TIME, ANY_PAST, ONLY_PAST, ANY_FUTURE, MAIN_PAST, MAIN_PRESENT, MAIN_FUTURE }
data class Measure(val topic: Topic, val estimate: Estimate, val benchmarks: List<Benchmark>)

/** Measures that come from one question, and so are compared with the same studies. */
data class Comparison(val question: Int, val measures: List<Measure>)

class Results(prompts: List<Prompt>) {
    private val study = prompts.filter { !it.practice && it.status != Status.SCHEDULED }
    private val answers = study.filter { it.status == Status.ANSWERED }.mapNotNull { it.answer }

    val valid = answers.size
    val missed = study.count { it.status == Status.MISSED }
    val noRecall = study.count { it.status == Status.NO_RECALL }
    val notDelivered = study.count { it.status == Status.NOT_DELIVERED }
    val asleep = study.count { it.status == Status.ASLEEP }
    /** Leaves out sleep, which the studies also kept outside their calling hours. */
    val delivered = study.size - notDelivered - asleep

    /** Written notes with the time of their prompt, oldest first. */
    val notes = study.sortedBy { it.scheduledAt }.mapNotNull { p -> p.answer?.note?.let { p.scheduledAt to it } }

    private fun of(test: (Answer) -> Boolean) = Estimate(answers.count(test), answers.size)

    val recall = of { it.recall == Recall.YES }
    val uncertain = answers.count { it.recall == Recall.UNCERTAIN }
    /** Memories over every prompt sent, answered or not. This is the ratio Gardner's paper describes. */
    val recallPerPrompt = Estimate(recall.hits, delivered)

    val comparisons = listOf(
        Comparison(1, listOf(
            Measure(Topic.MEMORY, recall, listOf(Benchmark(Source.GARDNER, .155))),
        )),
        Comparison(2, listOf(
            Measure(Topic.NO_TIME, of { it.atemporal }, listOf(Benchmark(Source.BAUMEISTER_1, .244))),
            Measure(Topic.ANY_PAST, of { it.past }, listOf(Benchmark(Source.BAUMEISTER_1, .090))),
            Measure(Topic.ONLY_PAST, of { it.past && !it.present && !it.future }, listOf(Benchmark(Source.BAUMEISTER_1, .038))),
            Measure(Topic.ANY_FUTURE, of { it.future }, listOf(Benchmark(Source.BAUMEISTER_1, .296))),
        )),
        Comparison(3, listOf(
            Measure(Topic.MAIN_PAST, of { it.dominant == Dominant.PAST },
                listOf(Benchmark(Source.BEATY, .13), Benchmark(Source.BAUMEISTER_2, .062))),
            Measure(Topic.MAIN_PRESENT, of { it.dominant == Dominant.PRESENT_OR_ATEMPORAL },
                listOf(Benchmark(Source.BEATY, .68), Benchmark(Source.BAUMEISTER_2, .68))),
            Measure(Topic.MAIN_FUTURE, of { it.dominant == Dominant.FUTURE },
                listOf(Benchmark(Source.BEATY, .19), Benchmark(Source.BAUMEISTER_2, .258))),
        )),
    )

    /** Of thoughts that were mainly past or mainly future, the share that were future. */
    val futureVsPast = Estimate(
        answers.count { it.dominant == Dominant.FUTURE },
        answers.count { it.dominant != Dominant.PRESENT_OR_ATEMPORAL },
    )

    /** Mean seconds of recall up to the prompt, or null without any. */
    val meanRecallSeconds: Double? =
        answers.mapNotNull { it.recallSeconds }.takeIf { it.isNotEmpty() }?.average()
}
