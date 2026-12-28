package dev.thoughtsampler

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.key
import dev.thoughtsampler.core.Rules
import dev.thoughtsampler.ui.Cover
import dev.thoughtsampler.ui.Note
import dev.thoughtsampler.ui.Screen
import dev.thoughtsampler.ui.Survey
import dev.thoughtsampler.ui.Title

class SurveyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Keeps a half-finished survey, so someone can check the main screen and come back to it.
        onBackPressedDispatcher.addCallback(this) {
            surveying?.let { (application as App).handled = it; moveTaskToBack(true) } ?: putOff()
        }
        show()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val id = intent.getLongExtra("id", -1)
        if (id == surveying && sampler.isOpen(id)) return
        setIntent(intent)
        show()
    }

    override fun onStart() {
        super.onStart()
        // An unanswered cover should not greet the next unlock after its prompt has expired.
        if (covering && !sampler.isOpen(intent.getLongExtra("id", -1))) finishAndRemoveTask()
    }

    /** Closes the cover and leaves the prompt for later. */
    private fun putOff() {
        (application as App).putOffAt = SystemClock.elapsedRealtime()
        finishAndRemoveTask()
    }

    private var covering = false
    /** The prompt whose survey is on screen, if any. */
    private var surveying: Long? = null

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
        surveying = null
        if (covering) setContent {
            Cover(
                sampler.nextStart()?.let { dayTime(it) }, clockTime(Rules.deadline(sampler.store.prompt(id)!!)),
                onAnswer = { intent.removeExtra("alarm"); show() },
                onSilence = { sampler.silence(id); putOff() },
                onSleepHour = { sampler.sleep(System.currentTimeMillis() + Sampler.HOUR); finishAndRemoveTask() },
                onSleepNight = { sampler.nextStart()?.let { sampler.sleep(it) }; finishAndRemoveTask() },
            )
        } else showSurvey(id)
    }

    private fun showSurvey(id: Long) {
        val prompt = sampler.open(id)
        surveying = prompt?.id
        setContent {
            if (prompt == null) {
                Screen {
                    Title(getString(R.string.closed_title))
                    Note(getString(R.string.closed_text))
                    Button(onClick = { finishAndRemoveTask() }) { Text(getString(R.string.close)) }
                }
            } else key(id) {
                val closes = prompt.deliveredAt!! + Rules.SUBMIT_WINDOW
                Survey(
                    clockTime(prompt.deliveredAt), prompt.practice, closes, clockTime(closes), onExpire = { showSurvey(id) },
                ) { answer ->
                    val saved = sampler.submit(id, answer)
                    Toast.makeText(this, if (saved) R.string.saved else R.string.too_late, Toast.LENGTH_SHORT).show()
                    finishAndRemoveTask()
                }
            }
        }
    }
}
