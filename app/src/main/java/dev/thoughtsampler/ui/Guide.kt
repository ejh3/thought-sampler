package dev.thoughtsampler.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.unit.dp

private data class Item(val text: String, val yes: Boolean, val why: String)

// Prompts are from Gardner et al. (2012), Supporting Information S1, section F ("Your Turn").
// The paper leaves them unanswered. The answers here apply its stated definition.
private val quiz = listOf(
    Item("You remember that earlier today, heading out for lunch, you saw a deer so calm you could have pet it.", true,
        "A specific moment that happened to you, even though it was only today."),
    Item("You remember that every 4th of July as a child you went to your grandparents' house and had your favorite dish.", false,
        "A repeated event. It would count if you were recalling one particular year."),
    Item("You remember your car breaking down last year, finding a loose battery cable, and your relief.", true,
        "Particular moments from one event you experienced."),
    Item("You remember that you went to Jefferson High and your locker combination was 23-44-02.", false,
        "Facts about your life, not an experience you are recalling."),
    Item("You remember a story your parents always tell about you at age 10.", false,
        "A story you know from being told. It would count if you were recalling the event itself."),
)

@Composable
fun Guide(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Screen {
        Title("How to answer")
        Section("When it buzzes") {
            Text("Notice what was on your mind just before the first buzz, then answer right away.")
            Text("If the thought is gone, tap \"I don't remember\". Don't search for it.")
            Text("Answer during ordinary activities too: working, eating, gaming, doing nothing.")
            Text("Don't try to reminisce more or less than usual.")
            Note("You have 10 minutes to open a prompt. After that it is logged as missed.")
        }
        Section("When you can't answer") {
            Text("Never answer while driving or when it isn't safe.")
            Text("In a meeting or conversation, tap Silence and notice what you were thinking. If you're free within 10 minutes and still remember it, answer then.")
            Text("Otherwise let it go. A missed prompt is better than a guess, and you never need to make one up.")
            Note("The studies missed plenty too: people answered about 57% of prompts in Beaty and 75% in Baumeister. Don't skip prompts because of what you were thinking about, as that would skew your results.")
        }
        Section("What counts as recalling an experience") {
            Text("Yes: an episode you personally lived through, specific to a time and place. It can be from childhood or seconds ago, and recalled on purpose or not. It does not need to be vivid or nostalgic.")
            Text("No: facts about yourself, repeated or routine events in general, long stretches such as a whole trip, other people's stories, history, ideas you learned, and plans.")
            Note("If you recall one particular moment from a repeated or long event, answer yes. This is Gardner et al.'s definition.")
        }
        Section("Time periods") {
            Text("Mark every period the thought touched, using five minutes as the boundary. An idea with no place in time, such as how an algorithm works, has no temporal aspect.")
            Text("For the dominant one, choose present or atemporal whenever you weren't mainly concerned with your past or future.")
        }
        Section("Try it: is it a yes?") {
            quiz.forEachIndexed { i, item ->
                if (i > 0) HorizontalDivider()
                Question(item)
            }
            Note("Examples from Gardner et al. (2012), lightly shortened, CC BY. The paper gives no answer key, so the answers are this app's reading of its definition.")
        }
        Button(onClick = onBack) { Text("Done") }
    }
}

@Composable
private fun Question(item: Item) {
    var picked by rememberSaveable { mutableStateOf<Boolean?>(null) }
    Text(item.text)
    if (picked == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { picked = true }) { Text("Yes") }
        OutlinedButton(onClick = { picked = false }) { Text("No") }
    } else Text(
        (if (picked == item.yes) "Right. " else "Not quite. ") + (if (item.yes) "Yes: " else "No: ") + item.why,
        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
    )
}
