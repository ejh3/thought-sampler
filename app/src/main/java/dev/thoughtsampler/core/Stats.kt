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

data class Benchmark(val study: String, val rate: Double)
data class Measure(val title: String, val estimate: Estimate, val benchmarks: List<Benchmark>)

class Results(prompts: List<Prompt>) {
    private val study = prompts.filter { !it.practice && it.status != Status.SCHEDULED }
    private val answers = study.filter { it.status == Status.ANSWERED }.mapNotNull { it.answer }

    val valid = answers.size
    val elapsed = study.size
    val missed = study.count { it.status == Status.MISSED }
    val noRecall = study.count { it.status == Status.NO_RECALL }
    val notDelivered = study.count { it.status == Status.NOT_DELIVERED }
    val delivered = elapsed - notDelivered

    private fun of(test: (Answer) -> Boolean) = Estimate(answers.count(test), valid)

    val recall = of { it.recall == Recall.YES }
    val uncertain = answers.count { it.recall == Recall.UNCERTAIN }
    /** Memories over every prompt sent, answered or not. This is the ratio Gardner's paper describes. */
    val recallPerPrompt = Estimate(recall.hits, delivered)

    val measures = listOf(
        Measure("Recalling a personal memory", recall, listOf(Benchmark("Gardner 2012", .155))),
        Measure("No temporal aspect", of { it.atemporal }, listOf(Benchmark("Baumeister 2020, S1", .244))),
        Measure("Any past", of { it.past }, listOf(Benchmark("Baumeister 2020, S1", .090))),
        Measure("Only past", of { it.past && !it.present && !it.future }, listOf(Benchmark("Baumeister 2020, S1", .038))),
        Measure("Any future", of { it.future }, listOf(Benchmark("Baumeister 2020, S1", .296))),
        Measure("Mainly past", of { it.dominant == Dominant.PAST },
            listOf(Benchmark("Beaty 2018", .13), Benchmark("Baumeister 2020, S2", .062))),
        Measure("Mainly present or atemporal", of { it.dominant == Dominant.PRESENT_OR_ATEMPORAL },
            listOf(Benchmark("Beaty 2018", .68), Benchmark("Baumeister 2020, S2", .68))),
        Measure("Mainly future", of { it.dominant == Dominant.FUTURE },
            listOf(Benchmark("Beaty 2018", .19), Benchmark("Baumeister 2020, S2", .258))),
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
