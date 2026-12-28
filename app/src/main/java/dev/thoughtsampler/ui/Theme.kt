package dev.thoughtsampler.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.thoughtsampler.R

private val Light = lightColorScheme(
    primary = Color(0xFF1F4E5F), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE4EC), onPrimaryContainer = Color(0xFF0B2A35),
    secondaryContainer = Color(0xFFCFE4EC), onSecondaryContainer = Color(0xFF0B2A35),
    tertiary = Color(0xFFB4531F),
    background = Color(0xFFF7F8F8), surface = Color(0xFFF7F8F8),
    surfaceContainerHighest = Color.White, surfaceContainerHigh = Color.White, onSurface = Color(0xFF1A2023), onSurfaceVariant = Color(0xFF4C585D),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9CCBDB), onPrimary = Color(0xFF06303F),
    primaryContainer = Color(0xFF24505F), onPrimaryContainer = Color(0xFFD5ECF4),
    secondaryContainer = Color(0xFF24505F), onSecondaryContainer = Color(0xFFD5ECF4),
    tertiary = Color(0xFFF2A277),
    background = Color(0xFF101416), surface = Color(0xFF101416),
    surfaceContainerHighest = Color(0xFF1C2326), surfaceContainerHigh = Color(0xFF1C2326), onSurface = Color(0xFFE2E7E9), onSurfaceVariant = Color(0xFFAAB6BB),
)

@Composable
fun Screen(/** Stays in place while the rest scrolls. */ top: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().imePadding()) {
                top?.invoke()
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content,
                )
            }
        }
    }
}

/** What a locked phone wakes to. The extra tap keeps a pocket from opening or answering a prompt. */
@Composable
fun Cover(
    /** When a night's sleep would end, or null to leave the sleep buttons out. */
    sleepUntil: String?,
    answerBy: String,
    onAnswer: () -> Unit, onSilence: () -> Unit, onSleepHour: () -> Unit, onSleepNight: () -> Unit,
) {
    MaterialTheme(colorScheme = Dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.safeDrawingPadding().padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.prompt_title), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
                Text(stringResource(R.string.cover_hold), textAlign = TextAlign.Center)
                Button(onAnswer, Modifier.fillMaxWidth().heightIn(min = 72.dp)) {
                    Text(stringResource(R.string.answer), style = MaterialTheme.typography.titleLarge)
                }
                OutlinedButton(onSilence, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.silence)) }
                if (sleepUntil != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onSleepHour, Modifier.weight(1f).heightIn(min = 64.dp)) {
                        Text(stringResource(R.string.sleep_1h), textAlign = TextAlign.Center)
                    }
                    OutlinedButton(onSleepNight, Modifier.weight(1f).heightIn(min = 64.dp)) {
                        Text(stringResource(R.string.sleep_until, sleepUntil), textAlign = TextAlign.Center)
                    }
                }
                Text(
                    stringResource(R.string.cover_busy, answerBy),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun Title(text: String) =
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)

@Composable
fun Note(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
