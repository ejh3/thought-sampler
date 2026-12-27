package dev.thoughtsampler.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.thoughtsampler.R

private data class Item(@param:StringRes val text: Int, val yes: Boolean, @param:StringRes val why: Int)

// Prompts are from Gardner et al. (2012), Supporting Information S1, section F ("Your Turn").
// The paper leaves them unanswered. The answers here apply its stated definition.
private val quiz = listOf(
    Item(R.string.quiz_1, true, R.string.why_1),
    Item(R.string.quiz_2, false, R.string.why_2),
    Item(R.string.quiz_3, true, R.string.why_3),
    Item(R.string.quiz_4, false, R.string.why_4),
    Item(R.string.quiz_5, false, R.string.why_5),
)

@Composable
fun Guide(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Screen {
        Title(stringResource(R.string.how_to))
        Section(stringResource(R.string.g_buzz)) {
            for (s in listOf(R.string.g_buzz_1, R.string.g_buzz_2, R.string.g_buzz_3, R.string.g_buzz_4)) Text(stringResource(s))
            Note(stringResource(R.string.g_buzz_5))
        }
        Section(stringResource(R.string.g_cant)) {
            for (s in listOf(R.string.g_cant_1, R.string.g_cant_2, R.string.g_cant_3)) Text(stringResource(s))
            Note(stringResource(R.string.g_cant_4))
        }
        Section(stringResource(R.string.g_counts)) {
            Text(stringResource(R.string.g_counts_1))
            Text(stringResource(R.string.g_counts_2))
            Note(stringResource(R.string.g_counts_3))
        }
        Section(stringResource(R.string.g_time)) {
            Text(stringResource(R.string.g_time_1))
            Text(stringResource(R.string.g_time_2))
        }
        Section(stringResource(R.string.g_quiz)) {
            quiz.forEachIndexed { i, item ->
                if (i > 0) HorizontalDivider()
                Question(item)
            }
            Note(stringResource(R.string.g_quiz_note))
        }
        Button(onClick = onBack) { Text(stringResource(R.string.done)) }
    }
}

@Composable
private fun Question(item: Item) {
    var picked by rememberSaveable { mutableStateOf<Boolean?>(null) }
    Text(stringResource(item.text))
    if (picked == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { picked = true }) { Text(stringResource(R.string.yes)) }
        OutlinedButton(onClick = { picked = false }) { Text(stringResource(R.string.no)) }
    } else Text(
        stringResource(
            if (picked == item.yes) { if (item.yes) R.string.right_yes else R.string.right_no }
            else { if (item.yes) R.string.wrong_yes else R.string.wrong_no },
            stringResource(item.why),
        ),
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
    )
}
