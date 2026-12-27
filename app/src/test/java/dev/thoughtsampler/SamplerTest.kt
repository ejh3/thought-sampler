package dev.thoughtsampler

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.thoughtsampler.core.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SamplerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val notes = context.getSystemService(NotificationManager::class.java)
    private val original = TimeZone.getDefault()
    private var now = 0L
    private lateinit var store: Store
    private lateinit var sampler: Sampler
    private val study = Study(LocalDate.of(2027, 3, 1), 8 * 60) // Spans the US change to daylight saving time.
    private val answer = Answer(Recall.NO, null, false, false, false, true, Dominant.PRESENT_OR_ATEMPORAL, Company.ALONE)

    @Before fun setUp() {
        zone("America/Chicago")
        shadowOf(notes).setNotificationsEnabled(true)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        now = study.windowStart(0, ZoneId.systemDefault()).toInstant().toEpochMilli() - 86_400_000
        store = Store(context)
        sampler = Sampler(context, store) { now }
    }

    @After fun tearDown() { store.close(); TimeZone.setDefault(original) }

    private fun zone(id: String) = TimeZone.setDefault(TimeZone.getTimeZone(id))
    private fun real() = store.prompts().filter { !it.practice }
    private fun count(s: Status) = real().count { it.status == s }

    /** Pending alarm times. The fake alarm manager also keeps fired ones, so those are dropped. */
    private fun armed() = alarms.scheduledAlarms.map { it.triggerAtMs }.filter { it > now }

    /** Jumps to the next alarm and fires it, as Android would. Returns false when none are left. */
    private fun nextAlarm(): Boolean {
        val next = armed().minOrNull() ?: return false
        now = next
        sampler.tick()
        return true
    }

    @Test fun `a whole study runs on alarms alone`() {
        sampler.begin(study)
        assertEquals(294, real().size)
        assertTrue(alarms.scheduledAlarms.size <= 40)
        assertTrue(alarms.scheduledAlarms.none { it.alarmClockInfo != null })
        var i = 0
        while (nextAlarm()) {
            val p = sampler.openPrompt()!!
            assertEquals(p.scheduledAt, p.deliveredAt)
            assertFalse(sampler.finished)
            now += 4_000
            when (i++ % 10) {
                0 -> Unit // ignored
                1 -> { sampler.open(p.id); assertTrue(sampler.submit(p.id, null)) }
                2 -> { sampler.open(p.id) } // opened but abandoned
                else -> { assertNotNull(sampler.open(p.id)); now += 8_000; assertTrue(sampler.submit(p.id, answer)) }
            }
        }
        now += 86_400_000
        sampler.tick()
        assertEquals(294, i)
        assertTrue(sampler.finished)
        assertEquals(listOf(204, 30, 60, 0, 0),
            listOf(Status.ANSWERED, Status.NO_RECALL, Status.MISSED, Status.NOT_DELIVERED, Status.SCHEDULED).map(::count))
        // Every prompt fell inside its own local clock hour, also after the clocks changed.
        real().forEach { p ->
            val t = java.time.Instant.ofEpochMilli(p.scheduledAt).atZone(ZoneId.of("America/Chicago"))
            assertEquals(8 + p.block, t.hour)
            assertEquals(study.startDate.plusDays(p.day.toLong()), t.toLocalDate())
        }
        assertEquals(295, Csv.write(store.prompts()).trim().lines().size)
    }

    @Test fun `late answers are refused and logged as missed`() {
        sampler.begin(study); nextAlarm()
        val p = sampler.openPrompt()!!
        now += Rules.OPEN_WINDOW + 1
        assertNull(sampler.open(p.id))
        assertEquals(Status.MISSED, store.prompt(p.id)!!.status)
        nextAlarm()
        val q = sampler.openPrompt()!!
        sampler.open(q.id)
        now += Rules.SUBMIT_WINDOW + 1
        assertFalse(sampler.submit(q.id, answer))
        assertEquals(Status.MISSED, store.prompt(q.id)!!.status)
        assertNull(store.prompt(q.id)!!.answer)
    }

    @Test fun `prompts during a powered-off spell are logged and sampling resumes`() {
        sampler.begin(study); nextAlarm()
        now += 26 * 3_600_000L // Off for over a day, alarms lost. Then the boot receiver ticks.
        sampler.tick()
        assertTrue(count(Status.NOT_DELIVERED) in 13..16)
        assertTrue(nextAlarm())
        assertNotNull(sampler.openPrompt())
    }

    @Test fun `changing time zone moves later prompts to local hours`() {
        sampler.begin(study)
        repeat(20) { nextAlarm(); sampler.openPrompt()!!.let { sampler.open(it.id); sampler.submit(it.id, answer) } }
        zone("America/Los_Angeles")
        sampler.tick()
        assertEquals(294, real().size)
        assertEquals(294, real().map { it.day to it.block }.toSet().size)
        assertEquals(20, count(Status.ANSWERED))
        real().filter { it.status == Status.SCHEDULED }.forEach {
            assertEquals(8 + it.block, java.time.Instant.ofEpochMilli(it.scheduledAt).atZone(ZoneId.systemDefault()).hour)
        }
        assertTrue(armed().all { t -> real().any { it.scheduledAt == t && it.status == Status.SCHEDULED } })
    }

    @Test fun `prompts behave like alarms`() {
        for (sound in listOf(false, true)) {
            store.sound = sound
            sampler.practice(delayMs = 0)
            val n = notes.activeNotifications.last { it.notification.channelId == sampler.channel }.notification
            val c = notes.getNotificationChannel(n.channelId)
            assertEquals(android.media.AudioAttributes.USAGE_ALARM, c.audioAttributes.usage)
            assertEquals(sound, c.sound != null)
            assertEquals(25_000L, c.vibrationPattern.sum())
            assertEquals(android.app.Notification.CATEGORY_ALARM, n.category)
            assertNotNull(n.fullScreenIntent)
            val vibrator = shadowOf(context.getSystemService(android.os.Vibrator::class.java))
            assertTrue(vibrator.isVibrating)
            sampler.open(sampler.openPrompt()!!.id)
            assertTrue(vibrator.isCancelled)
        }
    }

    @Test fun `turned-off notifications are logged as not delivered`() {
        sampler.begin(study)
        shadowOf(notes).setNotificationsEnabled(false)
        nextAlarm()
        assertEquals(1, count(Status.NOT_DELIVERED))
    }

    @Test fun `practice stays out of the data and reset clears everything`() {
        sampler.practice()
        assertTrue(nextAlarm())
        val p = sampler.openPrompt()!!
        assertTrue(p.practice)
        assertEquals(1, notes.activeNotifications.size)
        sampler.open(p.id); sampler.submit(p.id, answer)
        assertEquals(1, Csv.write(store.prompts()).trim().lines().size)
        assertEquals(0, Results(store.prompts()).valid)
        sampler.begin(study); nextAlarm()
        sampler.endEarly()
        assertTrue(sampler.finished)
        assertEquals(0, armed().size)
        assertEquals(1, real().size)
        sampler.reset()
        assertTrue(store.prompts().isEmpty())
        assertNull(store.study)
        shadowOf(Looper.getMainLooper()).idle()
    }
}
