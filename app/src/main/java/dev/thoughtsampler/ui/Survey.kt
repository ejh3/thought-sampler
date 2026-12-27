package dev.thoughtsampler.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.thoughtsampler.core.Answer
import dev.thoughtsampler.core.Company
import dev.thoughtsampler.core.Dominant
import dev.thoughtsampler.core.Recall

private val durations = listOf(5 to "5 s", 10 to "10 s", 20 to "20 s", 30 to "30 s", 60 to "1 min", 120 to "2 min", 300 to "5 min")

/** The questionnaire. [onSubmit] gets null when the thought can no longer be recalled. */
@Composable
fun Survey(time: String, practice: Boolean, onSubmit: (Answer?) -> Unit) {
    var recall by rememberSaveable { mutableStateOf<Recall?>(null) }
    var seconds by rememberSaveable { mutableStateOf("") }
    var past by rememberSaveable { mutableStateOf(false) }
    var present by rememberSaveable { mutableStateOf(false) }
    var future by rememberSaveable { mutableStateOf(false) }
    var none by rememberSaveable { mutableStateOf(false) }
    var dominant by rememberSaveable { mutableStateOf<Dominant?>(null) }
    var company by rememberSaveable { mutableStateOf<Company?>(null) }

    val duration = seconds.toIntOrNull()
    val complete = recall != null && (recall != Recall.YES || duration != null) &&
        (past || present || future || none) && dominant != null && company != null

    Screen {
        Title(if (practice) "Practice prompt" else "Just before the $time buzz")
        Note("What was on your mind in the moment before the first buzz?")
        TextButton(onClick = { onSubmit(null) }) { Text("I don't remember what I was thinking") }

        Section("1. Were you recalling a specific experience from your own life?") {
            Choices {
                Choice("Yes", recall == Recall.YES) { recall = Recall.YES }
                Choice("No", recall == Recall.NO) { recall = Recall.NO }
                Choice("Uncertain", recall == Recall.UNCERTAIN) { recall = Recall.UNCERTAIN }
            }
            if (recall == Recall.YES) {
                Text("For how long, up to the buzz? Your best estimate.", style = MaterialTheme.typography.titleSmall)
                Choices { durations.forEach { (s, label) -> Choice(label, duration == s) { seconds = "$s" } } }
                OutlinedTextField(
                    seconds, { v -> seconds = v.filter(Char::isDigit).take(4) },
                    label = { Text("Seconds") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
        Section("2. What time periods did your thought concern?") {
            Note("Select all that apply.")
            Choices {
                Choice("Past: more than 5 min ago", past, many = true) { past = !past; none = false }
                Choice("Present: within 5 min of now", present, many = true) { present = !present; none = false }
                Choice("Future: more than 5 min ahead", future, many = true) { future = !future; none = false }
                Choice("No temporal aspect", none, many = true) { none = !none; past = false; present = false; future = false }
            }
        }
        Section("3. Which one was dominant?") {
            Choices {
                Choice("Past", dominant == Dominant.PAST) { dominant = Dominant.PAST }
                Choice("Present or atemporal", dominant == Dominant.PRESENT_OR_ATEMPORAL) { dominant = Dominant.PRESENT_OR_ATEMPORAL }
                Choice("Future", dominant == Dominant.FUTURE) { dominant = Dominant.FUTURE }
            }
        }
        Section("4. Were you alone or with others?") {
            Choices {
                Choice("Alone", company == Company.ALONE) { company = Company.ALONE }
                Choice("With others", company == Company.WITH_OTHERS) { company = Company.WITH_OTHERS }
            }
        }
        Button(
            enabled = complete, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            onClick = {
                onSubmit(
                    Answer(recall!!, duration.takeIf { recall == Recall.YES }, past, present, future, none, dominant!!, company!!)
                )
            },
        ) { Text("Save") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(content: @Composable () -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** [many] tells screen readers whether several can be picked. The strong fill keeps it from relying on hue. */
@Composable
private fun Choice(label: String, selected: Boolean, many: Boolean = false, onClick: () -> Unit) = FilterChip(
    selected, onClick, { Text(label, style = MaterialTheme.typography.bodyLarge) },
    Modifier.heightIn(min = 48.dp).semantics { role = if (many) Role.Checkbox else Role.RadioButton },
    colors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    ),
)
