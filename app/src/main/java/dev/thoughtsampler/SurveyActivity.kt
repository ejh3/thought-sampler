package dev.thoughtsampler

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import dev.thoughtsampler.ui.Cover
import dev.thoughtsampler.ui.Note
import dev.thoughtsampler.ui.Screen
import dev.thoughtsampler.ui.Survey
import dev.thoughtsampler.ui.Title
import java.util.Date

class SurveyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        show()
    }

    override fun onStart() {
        super.onStart()
        // An unanswered cover should not greet the next unlock after its prompt has expired.
        if (covering && !sampler.isOpen(intent.getLongExtra("id", -1))) finishAndRemoveTask()
    }

    private var covering = false

    /** Volume keys silence a prompt, as they do for an alarm or a call. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!covering || keyCode != KeyEvent.KEYCODE_VOLUME_DOWN && keyCode != KeyEvent.KEYCODE_VOLUME_UP) {
            return super.onKeyDown(keyCode, event)
        }
        sampler.silence(intent.getLongExtra("id", -1))
        return true
    }

    private fun show() {
        val id = intent.getLongExtra("id", -1)
        val unseen = sampler.isOpen(id) && sampler.store.prompt(id)?.openedAt == null
        covering = unseen && intent.getBooleanExtra("alarm", false)
        if (covering) setContent {
            Cover(
                onAnswer = { intent.removeExtra("alarm"); show() },
                onSilence = { sampler.silence(id); finishAndRemoveTask() },
            )
        } else showSurvey(id)
    }

    private fun showSurvey(id: Long) {
        val prompt = sampler.open(id)
        setContent {
            if (prompt == null) {
                Screen {
                    Title("This prompt has closed")
                    Note("It was logged as missed. Missing some is normal, so just answer the next one.")
                    Button(onClick = { finishAndRemoveTask() }) { Text("Close") }
                }
            } else key(id) {
                Survey(DateFormat.getTimeFormat(this).format(Date(prompt.deliveredAt!!)), prompt.practice) { answer ->
                    val saved = sampler.submit(id, answer)
                    Toast.makeText(this, if (saved) "Saved" else "Too late, logged as missed", Toast.LENGTH_SHORT).show()
                    finishAndRemoveTask()
                }
            }
        }
    }
}
