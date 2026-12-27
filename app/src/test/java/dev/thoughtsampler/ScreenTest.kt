package dev.thoughtsampler

import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import dev.thoughtsampler.core.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.util.Random

/** Drives the real screens, and saves pictures of them to build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h1500dp-xhdpi")
class ScreenTest {
    @get:Rule val ui = createEmptyComposeRule()
    private val app: App = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).setNotificationsEnabled(true)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun shot(name: String) { ui.waitForIdle(); ui.onRoot().captureRoboImage("build/screens/$name.png") }

    @Test fun `answering a prompt saves every field`() {
        app.sampler.practice(delayMs = 0)
        val id = app.sampler.openPrompt()!!.id
        ActivityScenario.launch<SurveyActivity>(Sampler.surveyIntent(app, id)).use {
            ui.onNodeWithText("Save").assertIsNotEnabled()
            ui.onNodeWithText("Yes").performClick()
            ui.onNodeWithText("20 s").performClick()
            ui.onNodeWithText("No temporal aspect").performClick()
            ui.onNodeWithText("Past: more than 5 min ago").performClick()
            ui.onNodeWithText("Future: more than 5 min ahead").performClick()
            ui.onNodeWithText("No temporal aspect").assertIsNotSelected()
            ui.onAllNodesWithText("Future")[0].performClick()
            ui.onNodeWithText("Save").assertIsNotEnabled()
            ui.onNodeWithText("With others").performClick()
            shot("survey")
            ui.onNodeWithText("Save").assertIsEnabled().performClick()
        }
        assertEquals(
            Answer(Recall.YES, 20, true, false, true, false, Dominant.FUTURE, Company.WITH_OTHERS),
            app.sampler.store.prompt(id)!!.answer,
        )
    }

    @Test fun `waking the phone does not count as opening`() {
        app.sampler.practice(delayMs = 0)
        val id = app.sampler.openPrompt()!!.id
        ActivityScenario.launch<SurveyActivity>(Sampler.surveyIntent(app, id, alarm = true)).use {
            shot("cover")
            ui.onNodeWithText("Save").assertDoesNotExist()
            assertNull(app.sampler.store.prompt(id)!!.openedAt)
            ui.onNodeWithText("Answer").performClick()
            ui.onNodeWithText("Save").assertExists()
            assertNotNull(app.sampler.store.prompt(id)!!.openedAt)
        }
    }

    @Test fun `setup and guide`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            shot("setup")
            ui.onNodeWithText("How to answer").performClick()
            ui.onAllNodesWithText("Yes")[0].performScrollTo().performClick()
            shot("guide")
        }
    }

    @Test fun `running hides results, finished shows them`() {
        val store = app.sampler.store
        app.sampler.begin(Study(LocalDate.now().minusDays(5), 0))
        store.deleteAll()
        val r = Random(4)
        val now = System.currentTimeMillis()
        repeat(80) { i ->
            val id = store.insert(false, i / 14, i % 14, now - (80 - i) * 3_600_000L, "UTC")
            store.delivered(id, now - (80 - i) * 3_600_000L, false)
            if (i % 9 == 0) store.status(id, Status.MISSED) else {
                val recall = r.nextDouble() < .06
                val kind = r.nextDouble()
                val past = recall || kind < .05
                val future = kind in .05..<.4
                val none = !past && kind > .65
                store.answered(id, now - (80 - i) * 3_600_000L + 9_000, Answer(
                    if (recall) Recall.YES else Recall.NO, if (recall) 15 else null, past, !past && !future && !none, future, none,
                    if (future) Dominant.FUTURE else if (past) Dominant.PAST else Dominant.PRESENT_OR_ATEMPORAL, Company.ALONE))
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithText("Against the studies").assertDoesNotExist()
            shot("running")
            ui.onNodeWithText("End study early").performClick()
            ui.onNodeWithText("End study").performClick()
            ui.onNodeWithText("Against the studies").assertExists()
            shot("results")
        }
    }
}
