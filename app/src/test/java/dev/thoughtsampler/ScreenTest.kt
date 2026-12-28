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
@Config(sdk = [34], qualifiers = "w400dp-h3200dp-xhdpi")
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
            ui.onNodeWithText("No time aspect").performClick()
            ui.onNodeWithText("Past: more than 5 min ago").performClick()
            ui.onNodeWithText("Future: more than 5 min ahead").performClick()
            ui.onNodeWithText("No time aspect").assertIsNotSelected()
            ui.onAllNodesWithText("Future")[0].performClick()
            ui.onNodeWithText("Save").assertIsNotEnabled()
            ui.onNodeWithText("With others").performClick()
            ui.onNodeWithText("Save").assertIsEnabled() // The note is optional.
            ui.onNodeWithText("Optional. A few words are enough.").performTextInput(" Whether to call Sam back ")
            shot("survey")
            ui.onNodeWithText("Examples").performClick()
            ui.onNodeWithText("Past + Future").assertExists()
            shot("examples")
            ui.onNodeWithText("Save").assertIsEnabled().performClick()
        }
        assertEquals(
            Answer(Recall.YES, 20, true, false, true, false, Dominant.FUTURE, Company.WITH_OTHERS, "Whether to call Sam back"),
            app.sampler.store.prompt(id)!!.answer,
        )
    }

    @Test @Config(qualifiers = "+h860dp") fun `waking the phone does not count as opening`() {
        app.sampler.begin(Study(LocalDate.now())) // The sleep buttons only show during a study.
        app.sampler.practice(delayMs = 0)
        val id = app.sampler.store.prompts().last { it.practice }.id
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

    /** A study with 80 finished prompts, of which 71 were answered. */
    private fun fakeStudy() {
        val store = app.sampler.store
        app.sampler.begin(Study(LocalDate.now().minusDays(5)))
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
                    if (future) Dominant.FUTURE else if (past) Dominant.PAST else Dominant.PRESENT_OR_ATEMPORAL, Company.ALONE,
                    if (i % 20 == 1) "What to cook tonight" else null))
            }
        }
    }

    @Test fun `running hides results, finished shows them`() {
        fakeStudy()
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onNodeWithText("How to read this").assertDoesNotExist()
            shot("running")
            ui.onNodeWithText("Going to sleep").performClick()
            shot("sleeping")
            ui.onNodeWithText("I'm awake").performClick()
            ui.onNodeWithText("Change hours").performClick()
            ui.onNodeWithText("Different by weekday").performClick()
            ui.onNodeWithText("Mon").assertExists()
            shot("hours")
            ui.onNodeWithText("Save").performClick()
            ui.onNodeWithText("End study early").performClick()
            ui.onNodeWithText("End study").performClick()
            ui.onNodeWithText("How to read this").assertExists()
            ui.onNodeWithText("Show notes (4)").performClick()
            ui.onAllNodesWithText("What to cook tonight")[3].assertExists()
            shot("results")
        }
    }

    private fun everyScreen(name: String) {
        app.sampler.practice(delayMs = 0)
        ActivityScenario.launch<SurveyActivity>(Sampler.surveyIntent(app, app.sampler.openPrompt()!!.id)).use {
            shot("$name-survey")
            ui.onNodeWithText(app.getString(R.string.examples)).performClick()
            shot("$name-examples")
        }
        app.sampler.store.deleteAll()
        ActivityScenario.launch(MainActivity::class.java).use { shot("$name-setup") }
        fakeStudy()
        ActivityScenario.launch(MainActivity::class.java).use { shot("$name-running") }
        app.sampler.endEarly()
        ActivityScenario.launch(MainActivity::class.java).use {
            ui.onAllNodesWithText("Gardner 2012", substring = true)[1].assertExists()
            shot("$name-results")
        }
    }

    @Test @Config(qualifiers = "+night") fun `dark screens`() = everyScreen("dark")
    @Test @Config(fontScale = 1.6f) fun `large text screens`() = everyScreen("large")
    @Test @Config(qualifiers = "+es") fun `Spanish screens`() = everyScreen("es")
    @Test @Config(qualifiers = "+fr") fun `French screens`() = everyScreen("fr")
    @Test @Config(qualifiers = "+de") fun `German screens`() = everyScreen("de")
    @Test @Config(qualifiers = "+pt-rBR") fun `Portuguese screens`() = everyScreen("pt")
    @Test @Config(qualifiers = "+zh-rCN") fun `Chinese screens`() = everyScreen("zh")

    @Test fun `the cover can start a sleep`() {
        app.sampler.begin(Study(LocalDate.now()))
        app.sampler.practice(delayMs = 0)
        val id = app.sampler.store.prompts().last { it.practice }.id
        ActivityScenario.launch<SurveyActivity>(Sampler.surveyIntent(app, id, alarm = true)).use {
            ui.onNodeWithText("Sleep 1 hour").performClick()
        }
        assertEquals(Status.ASLEEP, app.sampler.store.prompt(id)!!.status)
        assertTrue(app.sampler.sleepingUntil!! - System.currentTimeMillis() in 3_590_000..3_600_000)
    }

    @Test fun `opening the app goes to the waiting prompt once`() {
        app.sampler.practice(delayMs = 0)
        val id = app.sampler.openPrompt()!!.id
        ActivityScenario.launch(MainActivity::class.java).use { main ->
            assertEquals(id, shadowOf(app).nextStartedActivity.getLongExtra("id", -1))
            main.moveToState(androidx.lifecycle.Lifecycle.State.CREATED).moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            assertNull(shadowOf(app).nextStartedActivity)
            ui.onNodeWithText("Answer the open prompt by", substring = true).assertExists()
        }
    }

    private fun opened() = shadowOf(app).nextStartedActivity?.getLongExtra("id", -1)
    private fun openApp() = ActivityScenario.launch(MainActivity::class.java).use { opened() }
    private fun wait(ms: Long) = android.os.SystemClock.setCurrentTimeMillis(android.os.SystemClock.uptimeMillis() + ms)

    @Test fun `silencing leaves the questions closed until the app is opened later`() {
        val keyguard = shadowOf(app.getSystemService(android.app.KeyguardManager::class.java))
        for (locked in listOf(false, true)) for (back in listOf(false, true)) {
            app.sampler.practice(delayMs = 0)
            val id = app.sampler.openPrompt()!!.id
            keyguard.setKeyguardLocked(locked)
            ActivityScenario.launch<SurveyActivity>(Sampler.surveyIntent(app, id, alarm = true)).use { cover ->
                if (back) cover.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                else ui.onNodeWithText("Silence").performClick()
            }
            assertEquals(Status.PROMPTED, app.sampler.store.prompt(id)!!.status)
            assertNull(openApp()) // The main screen resuming right behind the cover.
            wait(4_000)
            if (locked) assertNull(openApp()) // Or later, still under the lock screen.
            keyguard.setKeyguardLocked(false)
            assertEquals(id, openApp())
            app.sampler.store.status(id, Status.MISSED)
        }
    }

    @Test fun `unlocking opens the waiting prompt even if the lock screen goes away after the app resumes`() {
        val keyguard = shadowOf(app.getSystemService(android.app.KeyguardManager::class.java))
        app.sampler.practice(delayMs = 0)
        keyguard.setKeyguardLocked(true)
        ActivityScenario.launch(MainActivity::class.java).use {
            assertNull(opened())
            keyguard.setKeyguardLocked(false)
            shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
            assertEquals(app.sampler.openPrompt()!!.id, opened())
        }
    }

    @Test fun `going back from a survey does not reopen it`() {
        app.sampler.practice(delayMs = 0)
        val id = app.sampler.openPrompt()!!.id
        ActivityScenario.launch<SurveyActivity>(Sampler.surveyIntent(app, id)).use { survey ->
            survey.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        }
        assertNull(openApp())
    }

    @Test fun `going back keeps a half-finished survey`() {
        app.sampler.practice(delayMs = 0)
        val intent = Sampler.surveyIntent(app, app.sampler.openPrompt()!!.id)
        ActivityScenario.launch<SurveyActivity>(intent).use { survey ->
            ui.onNodeWithText("Optional. A few words are enough.").performTextInput("Half a")
            survey.onActivity { it.onBackPressedDispatcher.onBackPressed(); assertFalse(it.isFinishing) }
            survey.onActivity { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }
            ui.onNodeWithText("Half a").assertExists()
        }
    }

    /** Fills in every question of a survey that closes in [seconds], waits it out, and returns what was saved. */
    private fun runOut(seconds: Int, complete: Boolean): Prompt {
        val id = app.sampler.store.insert(true, -1, -1, 0, "UTC")
        app.sampler.store.delivered(id, System.currentTimeMillis() - Rules.SUBMIT_WINDOW + seconds * 1000, false)
        app.sampler.store.opened(id, System.currentTimeMillis())
        ActivityScenario.launch<SurveyActivity>(Sampler.surveyIntent(app, id)).use {
            for (text in listOf("No", "No time aspect", "Present, or no time")) ui.onNodeWithText(text).performClick()
            if (complete) ui.onNodeWithText("Alone").performClick()
            ui.onNodeWithText("Optional. A few words are enough.").performTextInput("A long story")
            shot("countdown")
            ui.waitUntil(20_000) { app.sampler.tick(); app.sampler.store.prompt(id)!!.status != Status.PROMPTED }
            if (!complete) ui.waitUntil(5_000) { ui.onAllNodesWithText("This prompt has closed").fetchSemanticsNodes().isNotEmpty() }
        }
        return app.sampler.store.prompt(id)!!
    }

    @Test fun `a complete survey saves itself when time runs out`() = assertEquals("A long story", runOut(8, complete = true).answer?.note)
    @Test fun `an incomplete survey closes when time runs out`() = assertEquals(Status.MISSED, runOut(8, complete = false).status)

    @Test fun `the quick settings button toggles sleep`() {
        val tile = org.robolectric.Robolectric.setupService(SleepTile::class.java)
        tile.onClick()
        assertNull(app.sampler.sleepingUntil) // Nothing to silence without a study.
        app.sampler.begin(Study(LocalDate.now()))
        tile.onClick()
        assertEquals(app.sampler.nextStart(), app.sampler.sleepingUntil)
        tile.onClick()
        assertNull(app.sampler.sleepingUntil)
    }
}
