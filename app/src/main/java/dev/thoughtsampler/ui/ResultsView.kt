package dev.thoughtsampler.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import dev.thoughtsampler.core.Estimate
import dev.thoughtsampler.core.Measure
import dev.thoughtsampler.core.Results
import java.util.Locale

private fun pct(x: Double) = String.format(Locale.US, "%.1f%%", x * 100)
private fun range(e: Estimate) = e.interval.let { (a, b) -> "${pct(a)} to ${pct(b)}" }

private fun against(e: Estimate, rate: Double) = when {
    e.interval.second < rate -> "you are lower"
    e.interval.first > rate -> "you are higher"
    else -> "no clear difference"
}

@Composable
fun ResultsView(r: Results) {
    Section("Your samples") {
        Text("${r.valid} valid answers from ${r.delivered} prompts delivered.")
        Note("${r.missed} missed, ${r.noRecall} not remembered, ${r.notDelivered} never delivered.")
    }
    if (r.valid == 0) return
    Section("Against the studies") {
        Note("Bar: your rate. Line: 95% interval. Orange marks: study averages.")
        r.measures.forEachIndexed { i, m ->
            if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
            MeasureRow(m)
        }
    }
    Section("More on memory recall") {
        Text("Counting unanswered prompts too: ${pct(r.recallPerPrompt.rate)} (${range(r.recallPerPrompt)}).")
        Note("Gardner et al. divided memories by all calls made and did not report how many calls went unanswered, so their 15.5% may sit closer to this number.")
        if (r.uncertain > 0) Text("If every uncertain answer were a yes: ${pct(Estimate(r.recall.hits + r.uncertain, r.valid).rate)}.")
        r.meanRecallSeconds?.let {
            Text("Average recall before the buzz: ${it.toInt()} s, so about ${(it * 2).toInt()} s in full.")
            Note("A buzz lands midway through a memory on average, so the paper doubles the estimate. It reports a mean of about 30 s.")
        }
    }
    Section("Future or past?") {
        val f = r.futureVsPast
        if (f.n == 0) Text("No thoughts were mainly past or mainly future.")
        else {
            Text("Of ${f.n} thoughts that were mainly past or future, ${pct(f.rate)} were future (${range(f)}).")
            Note(when {
                f.interval.first > .5 -> "You think about the future more than the past."
                f.interval.second < .5 -> "You think about the past more than the future."
                else -> "The data don't clearly favor either."
            })
        }
    }
    Note("Intervals treat samples as independent. Thoughts close in time are related, so the true uncertainty is somewhat larger. The study averages come from small samples, mostly students in Gardner and Beaty, and have uncertainty of their own.")
}

@Composable
private fun MeasureRow(m: Measure) {
    Text(m.title, style = MaterialTheme.typography.titleSmall)
    Text("${pct(m.estimate.rate)}  (${range(m.estimate)})")
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.primaryContainer
    val whisker = MaterialTheme.colorScheme.onSurface
    val gap = MaterialTheme.colorScheme.surfaceContainerHighest
    val mark = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxWidth().height(22.dp)) {
        val y = size.height / 2
        val h = 8.dp.toPx()
        val round = CornerRadius(h / 2)
        drawRoundRect(track, Offset(0f, y - h / 2), Size(size.width, h), round)
        drawRoundRect(bar, Offset(0f, y - h / 2), Size(size.width * m.estimate.rate.toFloat(), h), round)
        val (lo, hi) = m.estimate.interval
        // A gap in the card's color keeps the line readable on top of the bar.
        drawLine(gap, Offset(size.width * lo.toFloat(), y), Offset(size.width * hi.toFloat(), y), 5.dp.toPx())
        drawLine(whisker, Offset(size.width * lo.toFloat(), y), Offset(size.width * hi.toFloat(), y), 2.dp.toPx())
        m.benchmarks.forEach {
            val x = size.width * it.rate.toFloat()
            drawLine(mark, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx(), StrokeCap.Round)
        }
    }
    m.benchmarks.forEach { Note("${it.study}: ${pct(it.rate)}, ${against(m.estimate, it.rate)}") }
}
