package dev.thoughtsampler.ui

import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.thoughtsampler.R
import dev.thoughtsampler.core.Benchmark
import dev.thoughtsampler.core.Estimate
import dev.thoughtsampler.core.Results
import dev.thoughtsampler.core.Source
import dev.thoughtsampler.core.Topic
import java.text.NumberFormat

private fun percent(x: Double, digits: Int) =
    NumberFormat.getPercentInstance().apply { minimumFractionDigits = digits; maximumFractionDigits = digits }.format(x)
private fun pct(x: Double) = percent(x, 1)
/** Ends of a range are whole percents: they are rough, and the extra digits only add noise. */
private fun low(e: Estimate) = percent(e.interval.first, 0)
private fun high(e: Estimate) = percent(e.interval.second, 0)

@StringRes private fun against(e: Estimate, rate: Double) = when {
    e.interval.second < rate -> R.string.res_lower
    e.interval.first > rate -> R.string.res_higher
    else -> R.string.res_same
}

private val Topic.label get() = when (this) {
    Topic.MEMORY -> R.string.t_memory
    Topic.NO_TIME -> R.string.t_no_time
    Topic.ANY_PAST -> R.string.t_any_past
    Topic.ONLY_PAST -> R.string.t_only_past
    Topic.ANY_FUTURE -> R.string.t_any_future
    Topic.MAIN_PAST -> R.string.t_main_past
    Topic.MAIN_PRESENT -> R.string.t_main_present
    Topic.MAIN_FUTURE -> R.string.t_main_future
}

private val Source.label get() = when (this) {
    Source.GARDNER -> "Gardner 2012"
    Source.BEATY -> "Beaty 2018"
    Source.BAUMEISTER_1, Source.BAUMEISTER_2 -> "Baumeister 2020"
}
/** Drawn over the axis or under it, so two studies with the same average never hide each other. */
private val Source.above get() = this == Source.GARDNER || this == Source.BEATY

/** Mark colors, checked for contrast and color blindness. Side and shape carry the same meaning. */
private class Ink(val you: Color, val above: Color, val below: Color)
private val LightInk = Ink(Color(0xFF1A70C8), Color(0xFFC4571D), Color(0xFF009E70))
private val DarkInk = Ink(Color(0xFF3D8FE6), Color(0xFFE07A45), Color(0xFF1FB07A))
@Composable private fun ink() = if (isSystemInDarkTheme()) DarkInk else LightInk

@Composable
fun ResultsView(r: Results) {
    Section(stringResource(R.string.res_samples)) {
        Text(stringResource(R.string.res_valid, r.valid, r.delivered))
        Note(stringResource(R.string.res_other, r.missed, r.noRecall, r.notDelivered, r.asleep))
    }
    if (r.valid == 0) return
    Key()
    r.comparisons.forEach { group ->
        val (title, note) = when (group.question) {
            1 -> R.string.res_g1 to R.string.res_g1_note
            2 -> R.string.res_g2 to R.string.res_g2_note
            else -> R.string.res_g3 to R.string.res_g3_note
        }
        Section(stringResource(title)) {
            Note(stringResource(note))
            group.measures.forEachIndexed { i, m ->
                if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Strip(stringResource(m.topic.label), m.estimate, m.benchmarks)
            }
        }
    }
    Section(stringResource(R.string.res_memory)) {
        r.recallPerPrompt.let { Text(stringResource(R.string.res_memory_all, pct(it.rate), low(it), high(it))) }
        Note(stringResource(R.string.res_memory_all_note))
        if (r.uncertain > 0) {
            Text(stringResource(R.string.res_memory_uncertain, pct(Estimate(r.recall.hits + r.uncertain, r.valid).rate)))
        }
        r.meanRecallSeconds?.let {
            Text(stringResource(R.string.res_memory_seconds, it.toInt(), (it * 2).toInt()))
            Note(stringResource(R.string.res_memory_seconds_note))
        }
    }
    Section(stringResource(R.string.res_fvp)) {
        val f = r.futureVsPast
        if (f.n == 0) Text(stringResource(R.string.res_fvp_none))
        else {
            Text(stringResource(R.string.res_fvp_text, f.n, pct(f.rate), low(f), high(f)))
            Note(stringResource(when {
                f.interval.first > .5 -> R.string.res_fvp_future
                f.interval.second < .5 -> R.string.res_fvp_past
                else -> R.string.res_fvp_unclear
            }))
        }
    }
    if (r.notes.isNotEmpty()) Notes(r.notes)
    Note(stringResource(R.string.res_caveat))
}

@Composable
private fun Notes(notes: List<Pair<Long, String>>) = Section(stringResource(R.string.res_notes)) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    if (!open) OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.res_notes_show, notes.size)) }
    else notes.forEach { (at, text) ->
        Note(DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL))
        Text(text)
    }
}

@Composable
private fun Key() = Section(stringResource(R.string.res_key)) {
    KeyRow(Mark.YOU, stringResource(R.string.res_key_you))
    KeyRow(Mark.RANGE, stringResource(R.string.res_key_range))
    KeyRow(Mark.ABOVE, stringResource(R.string.res_key_above))
    KeyRow(Mark.BELOW, stringResource(R.string.res_key_below))
    Note(stringResource(R.string.res_key_note))
}

@Composable
private fun KeyRow(mark: Mark, text: String) =
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(mark)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }

/** One measure on a 0 to 100% axis, with every mark named and valued underneath. */
@Composable
private fun Strip(title: String, e: Estimate, benchmarks: List<Benchmark>) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    Plot(e, benchmarks)
    ValueRow(Mark.YOU, stringResource(R.string.res_you), pct(e.rate), stringResource(R.string.res_range, low(e), high(e)), strong = true)
    benchmarks.forEach {
        ValueRow(if (it.source.above) Mark.ABOVE else Mark.BELOW, it.source.label, pct(it.rate), stringResource(against(e, it.rate)))
    }
}

@Composable
private fun ValueRow(mark: Mark, name: String, value: String, comment: String, strong: Boolean = false) {
    val weight = if (strong) FontWeight.Bold else null
    val style = MaterialTheme.typography.bodyMedium
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // Large text doesn't fit in three columns, so the comment moves to its own line.
    val stacked = LocalDensity.current.fontScale > 1.2f
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Glyph(mark)
        if (stacked) Column {
            Text("$name: $value", style = style, fontWeight = weight)
            Text(comment, style = style, color = quiet)
        } else {
            Text(name, Modifier.weight(1.1f), style = style, fontWeight = weight)
            Text(value, Modifier.weight(.5f), style = style, fontWeight = weight)
            Text(comment, Modifier.weight(1.3f), style = style, color = quiet)
        }
    }
}

@Composable
private fun Plot(e: Estimate, benchmarks: List<Benchmark>) {
    val ink = ink()
    val card = MaterialTheme.colorScheme.surfaceContainerHighest
    val axis = MaterialTheme.colorScheme.outline
    // The rows below say the same in words, so screen readers skip the picture.
    Column(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxWidth().height(44.dp)) {
            val y = size.height / 2
            // Room for half a dot at 0% and at 100%.
            val pad = 9.dp.toPx()
            fun x(rate: Double) = pad + (size.width - 2 * pad) * rate.toFloat()
            drawLine(axis, Offset(x(.0), y), Offset(x(1.0), y), 1.dp.toPx())
            for (i in 0..4) drawLine(axis, Offset(x(i / 4.0), y - 4.dp.toPx()), Offset(x(i / 4.0), y + 4.dp.toPx()), 1.dp.toPx())
            val (lo, hi) = e.interval
            band(ink.you, card, x(lo), x(hi), y)
            dot(ink.you, card, Offset(x(e.rate), y))
            benchmarks.forEach {
                val up = it.source.above
                triangle(if (up) ink.above else ink.below, Offset(x(it.rate), y + (if (up) -9 else 9).dp.toPx()), down = up)
            }
        }
        Box(Modifier.fillMaxWidth()) {
            listOf(0.0 to -1f, .5 to 0f, 1.0 to 1f).forEach { (rate, bias) ->
                Text(
                    percent(rate, 0), Modifier.align(BiasAlignment(bias, 0f)),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private enum class Mark { YOU, RANGE, ABOVE, BELOW }

@Composable
private fun Glyph(mark: Mark) {
    val ink = ink()
    val card = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.width(24.dp).height(16.dp)) {
        when (mark) {
            Mark.YOU -> dot(ink.you, card, center)
            Mark.RANGE -> band(ink.you, card, 0f, size.width, center.y)
            Mark.ABOVE -> triangle(ink.above, Offset(center.x, center.y + 5.dp.toPx()), down = true)
            Mark.BELOW -> triangle(ink.below, Offset(center.x, center.y - 5.dp.toPx()), down = false)
        }
    }
}

private fun DrawScope.band(color: Color, card: Color, from: Float, to: Float, y: Float) {
    val h = 12.dp.toPx()
    val at = Offset(from, y - h / 2)
    val area = Size(to - from, h)
    // The card color first hides the axis, so the band reads as one flat shape.
    drawRoundRect(card, at, area, CornerRadius(h / 2))
    drawRoundRect(color.copy(alpha = .45f), at, area, CornerRadius(h / 2))
}

private fun DrawScope.dot(color: Color, card: Color, at: Offset) {
    drawCircle(card, 8.dp.toPx(), at)
    drawCircle(color, 6.dp.toPx(), at)
}

/** [tip] is the exact value. */
private fun DrawScope.triangle(color: Color, tip: Offset, down: Boolean) {
    val h = (if (down) -10 else 10).dp.toPx()
    val w = 6.dp.toPx()
    drawPath(Path().apply {
        moveTo(tip.x, tip.y); lineTo(tip.x - w, tip.y + h); lineTo(tip.x + w, tip.y + h); close()
    }, color)
}
