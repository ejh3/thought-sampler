package dev.thoughtsampler.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.thoughtsampler.R
import dev.thoughtsampler.core.Answer
import dev.thoughtsampler.core.Company
import dev.thoughtsampler.core.Dominant
import dev.thoughtsampler.core.Recall
import kotlinx.coroutines.delay

private val durations = listOf(5, 10, 20, 30, 60, 120, 300)

/**
 * The questionnaire. [onSubmit] gets null when the thought can no longer be recalled. If time runs out at
 * [closes] with every question answered, it submits what is there, so a long note can't cost an answer.
 */
@Composable
fun Survey(
    time: String, practice: Boolean, closes: Long, closesText: String, onExpire: () -> Unit, onSubmit: (Answer?) -> Unit,
) {
    var recall by rememberSaveable { mutableStateOf<Recall?>(null) }
    var seconds by rememberSaveable { mutableStateOf("") }
    var past by rememberSaveable { mutableStateOf(false) }
    var present by rememberSaveable { mutableStateOf(false) }
    var future by rememberSaveable { mutableStateOf(false) }
    var none by rememberSaveable { mutableStateOf(false) }
    var dominant by rememberSaveable { mutableStateOf<Dominant?>(null) }
    var company by rememberSaveable { mutableStateOf<Company?>(null) }

    var examples by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }

    val duration = seconds.toIntOrNull()
    val complete = recall != null && (recall != Recall.YES || duration != null) &&
        (past || present || future || none) && dominant != null && company != null
    fun submit() = onSubmit(
        Answer(recall!!, duration.takeIf { recall == Recall.YES }, past, present, future, none, dominant!!, company!!, note.trim().ifEmpty { null })
    )

    var left by remember { mutableLongStateOf(secondsUntil(closes)) }
    val canSave by rememberUpdatedState(complete)
    val save by rememberUpdatedState(::submit)
    LaunchedEffect(closes) {
        // Saves a second early, while an answer is still accepted.
        while (secondsUntil(closes) > 1) { left = secondsUntil(closes); delay(250) }
        left = 0
        if (canSave && System.currentTimeMillis() < closes) return@LaunchedEffect save()
        while (System.currentTimeMillis() <= closes) delay(100)
        onExpire()
    }

    Screen(top = { TimeLeft(left, closesText) }) {
        Title(stringResource(if (practice) R.string.survey_title_practice else R.string.survey_title, time))
        Note(stringResource(R.string.survey_intro))
        Row {
            TextButton(onClick = { onSubmit(null) }, Modifier.weight(1f, fill = false)) { Text(stringResource(R.string.survey_no_recall)) }
            TextButton(onClick = { examples = !examples }) { Text(stringResource(R.string.examples)) }
        }
        if (examples) Section(stringResource(R.string.examples)) { Examples() }

        Section("1. " + stringResource(R.string.q_memory)) {
            Ask(R.string.pick_one, R.string.q_memory_hint)
            Choices {
                Choice(stringResource(R.string.yes), recall == Recall.YES) { recall = Recall.YES }
                Choice(stringResource(R.string.no), recall == Recall.NO) { recall = Recall.NO }
                Choice(stringResource(R.string.uncertain), recall == Recall.UNCERTAIN) { recall = Recall.UNCERTAIN }
            }
            if (recall == Recall.YES) {
                Text(stringResource(R.string.q_duration), style = MaterialTheme.typography.titleSmall)
                Choices {
                    durations.forEach {
                        val label = if (it < 60) stringResource(R.string.dur_s, it) else stringResource(R.string.dur_min, it / 60)
                        Choice(label, duration == it) { seconds = "$it" }
                    }
                }
                OutlinedTextField(
                    seconds, { v -> seconds = v.filter(Char::isDigit).take(4) },
                    label = { Text(stringResource(R.string.seconds)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
        Section("2. " + stringResource(R.string.q_periods)) {
            Ask(R.string.select_all, R.string.q_periods_hint)
            Choices {
                Choice(stringResource(R.string.past_5), past, many = true) { past = !past; none = false }
                Choice(stringResource(R.string.present_5), present, many = true) { present = !present; none = false }
                Choice(stringResource(R.string.future_5), future, many = true) { future = !future; none = false }
                Choice(stringResource(R.string.no_time), none, many = true) { none = !none; past = false; present = false; future = false }
            }
        }
        Section("3. " + stringResource(R.string.q_dominant)) {
            Ask(R.string.pick_one, R.string.q_dominant_hint)
            Choices {
                Choice(stringResource(R.string.past), dominant == Dominant.PAST) { dominant = Dominant.PAST }
                Choice(stringResource(R.string.present_atemporal), dominant == Dominant.PRESENT_OR_ATEMPORAL) { dominant = Dominant.PRESENT_OR_ATEMPORAL }
                Choice(stringResource(R.string.future), dominant == Dominant.FUTURE) { dominant = Dominant.FUTURE }
            }
        }
        Section("4. " + stringResource(R.string.q_company)) {
            Ask(R.string.pick_one)
            Choices {
                Choice(stringResource(R.string.alone), company == Company.ALONE) { company = Company.ALONE }
                Choice(stringResource(R.string.with_others), company == Company.WITH_OTHERS) { company = Company.WITH_OTHERS }
            }
        }
        Section("5. " + stringResource(R.string.q_note)) {
            // Last, so writing can't influence the answers that are compared with the studies.
            OutlinedTextField(
                note, { note = it.take(500) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.note_hint)) }, maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
        Button(
            enabled = complete, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            onClick = ::submit,
        ) { Text(stringResource(R.string.save)) }
    }
}

/** Says how many answers to pick, and what the question means. */
@Composable
private fun Ask(@StringRes pick: Int, @StringRes hint: Int? = null) {
    Text(stringResource(pick), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    if (hint != null) Note(stringResource(hint))
}

private fun secondsUntil(at: Long) = ((at - System.currentTimeMillis()) / 1000).coerceAtLeast(0)

/** The last two minutes stand out by color and weight. */
@Composable
private fun TimeLeft(seconds: Long, closesText: String) {
    val soon = seconds < 120
    val colors = MaterialTheme.colorScheme
    Surface(color = if (soon) colors.errorContainer else colors.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.time_left, "%d:%02d".format(seconds / 60, seconds % 60)),
                fontWeight = if (soon) FontWeight.Bold else FontWeight.Medium,
            )
            Text(stringResource(R.string.save_by, closesText))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Choices(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** A circle means one can be picked, and a box means several. The strong fill keeps it from relying on hue. */
@Composable
internal fun Choice(label: String, selected: Boolean, many: Boolean = false, onClick: () -> Unit) = FilterChip(
    selected, onClick, { Text(label, style = MaterialTheme.typography.bodyLarge) },
    leadingIcon = {
        val on = MaterialTheme.colorScheme.onPrimary
        if (many) Checkbox(
            selected, null, colors = CheckboxDefaults.colors(checkedColor = on, checkmarkColor = MaterialTheme.colorScheme.primary),
        ) else RadioButton(selected, null, colors = RadioButtonDefaults.colors(selectedColor = on))
    },
    modifier = Modifier.heightIn(min = 48.dp).semantics { role = if (many) Role.Checkbox else Role.RadioButton },
    colors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)
