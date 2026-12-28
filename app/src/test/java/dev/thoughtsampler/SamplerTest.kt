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
    private val study = Study(LocalDate.of(2027, 3, 1)) // Spans the US change to daylight saving time.
    private val answer = Answer(Recall.NO, null, false, false, false, true, Dominant.PRESENT_OR_ATEMPORAL, Company.ALONE)

    @Before fun setUp() {
        zone("America/Chicago")
        shadowOf(notes).setNotificationsEnabled(true)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        now = study.windowStart(0, ZoneId.systemDefault())!!.toInstant().toEpochMilli() - 86_400_000
        store = Store(context).apply { sound = false } // Tests that need the later sound turn it on.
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

    private fun note() = notes.activeNotifications.single().notification
    private fun vibrator() = shadowOf(context.getSystemService(android.os.Vibrator::class.java))

    @Test fun `an ignored prompt buzzes, then sounds, then goes quiet`() {
        store.sound = true
        sampler.practice(delayMs = 0)
        val id = sampler.openPrompt()!!.id
        assertTrue(vibrator().isVibrating)
        assertEquals(Sampler.BUZZ, note().channelId)
        assertNotNull(note().fullScreenIntent)
        val sent = now
        now = armed().single(); sampler.escalate(id)
        assertEquals(30_000L, now - sent)
        assertEquals(Sampler.SOUND, note().channelId)
        now = armed().single(); sampler.escalate(id)
        assertEquals(60_000L, now - sent)
        assertEquals(Sampler.QUIET, note().channelId)
        assertNull(note().fullScreenIntent)
        assertTrue(armed().isEmpty())
        assertNotNull(sampler.open(id)) // Still answerable.
        for (c in listOf(Sampler.BUZZ, Sampler.SOUND)) notes.getNotificationChannel(c).let {
            assertEquals(android.media.AudioAttributes.USAGE_ALARM, it.audioAttributes.usage)
            assertEquals(c == Sampler.SOUND, it.sound != null)
            assertEquals(30_000L, it.vibrationPattern.sum())
        }
    }

    @Test fun `silencing or opening stops the sound from coming`() {
        store.sound = true
        for (react in listOf<(Long) -> Unit>({ sampler.silence(it) }, { sampler.open(it) }, { sampler.hush(it) })) {
            sampler.practice(delayMs = 0)
            val id = sampler.openPrompt()!!.id
            assertEquals(1, armed().size)
            react(id)
            assertTrue(vibrator().isCancelled)
            assertEquals(0, alarms.scheduledAlarms.size)
            assertEquals(Status.PROMPTED, store.prompt(id)!!.status)
            sampler.open(id); assertTrue(sampler.submit(id, answer))
            now += 1_000
        }
    }

    @Test fun `with the sound off a prompt only buzzes`() {
        store.sound = false
        sampler.practice(delayMs = 0)
        assertTrue(armed().isEmpty())
    }

    @Test fun `turned-off notifications are logged as not delivered`() {
        sampler.begin(study)
        shadowOf(notes).setNotificationsEnabled(false)
        nextAlarm()
        assertEquals(1, count(Status.NOT_DELIVERED))
    }

    private fun time(at: Long) = java.time.Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())

    @Test fun `going to sleep quiets everything until the next start`() {
        store.sound = true
        sampler.begin(study); nextAlarm()
        val p = sampler.openPrompt()!!
        val morning = sampler.nextStart()!!
        assertEquals(8 to p.day + 1, time(morning).run { hour to study.dayAt(toInstant(), zone) })
        sampler.sleep(morning)
        assertEquals(Status.ASLEEP, store.prompt(p.id)!!.status)
        assertTrue(vibrator().isCancelled)
        assertEquals(morning, sampler.sleepingUntil)
        assertEquals(1, notes.activeNotifications.size) // Only the note that says so.
        assertTrue(armed().all { it >= morning }) // Also no late sound for the one that was going off.
        // A restart during sleep keeps it.
        sampler = Sampler(context, store) { now }
        now += 3 * 3_600_000L; sampler.tick()
        assertNull(sampler.openPrompt())
        assertTrue(armed().all { it >= morning })
        assertTrue(nextAlarm())
        assertNull(sampler.sleepingUntil)
        assertEquals(p.day + 1, sampler.openPrompt()!!.day)
        assertEquals(14, count(Status.ASLEEP))
        assertEquals(0, count(Status.NOT_DELIVERED))
        assertEquals(15, Csv.write(store.prompts()).trim().lines().size)
        assertEquals(1, Results(store.prompts()).delivered)
    }

    @Test fun `waking early, naps and longer sleep`() {
        sampler.begin(study); nextAlarm(); nextAlarm()
        val start = now
        sampler.sleep(now + Sampler.HOUR)
        sampler.sleep(sampler.sleepingUntil!! + Sampler.HOUR)
        assertEquals(start + 2 * Sampler.HOUR, sampler.sleepingUntil)
        assertTrue(armed().all { it >= start + 2 * Sampler.HOUR })
        now += Sampler.HOUR + 1_800_000
        sampler.wake()
        assertNull(sampler.sleepingUntil)
        assertEquals(0, notes.activeNotifications.size)
        assertTrue(count(Status.ASLEEP) in 2..4)
        nextAlarm()
        assertTrue(now - start < 3 * Sampler.HOUR)
        assertNotNull(sampler.openPrompt())
        assertEquals(0, count(Status.NOT_DELIVERED))
        // Practice still works while asleep.
        sampler.sleep(now + Sampler.HOUR); sampler.practice(delayMs = 0)
        assertTrue(sampler.openPrompt()!!.practice)
    }

    @Test fun `a new prompt closes an older practice prompt`() {
        sampler.practice(delayMs = 0)
        val old = sampler.openPrompt()!!
        sampler.practice(delayMs = 0)
        val new = sampler.openPrompt()!!
        assertTrue(new.id != old.id)
        assertEquals(1, notes.activeNotifications.size)
        assertTrue(sampler.submit(new.id, answer))
        assertNull(sampler.openPrompt())
    }

    @Test fun `an answer in progress survives the sleep button`() {
        sampler.begin(study); nextAlarm()
        val p = sampler.openPrompt()!!
        sampler.open(p.id); sampler.sleep(sampler.nextStart()!!)
        assertTrue(sampler.submit(p.id, answer))
    }

    @Test fun `changed hours apply from tomorrow`() {
        sampler.begin(study)
        repeat(5) { nextAlarm(); sampler.openPrompt()!!.let { sampler.open(it.id); sampler.submit(it.id, answer) } }
        val today = real().filter { it.day == 0 }.map { it.id to it.scheduledAt }
        val week = List(7) { if (it >= 5) null else Hours(10 * 60, 16 * 60) }
        sampler.changeHours(week)
        assertEquals(today, real().filter { it.day == 0 }.map { it.id to it.scheduledAt })
        assertEquals(14 + 14 * 6, real().size) // 14 weekdays are left.
        assertEquals(store.study!!.total, real().size)
        real().filter { it.day > 0 }.forEach { assertTrue(time(it.scheduledAt).hour in 10..15 && time(it.scheduledAt).dayOfWeek.value <= 5) }
        assertTrue(armed().all { t -> real().any { it.scheduledAt == t } })
        zone("America/Los_Angeles"); sampler.tick()
        assertEquals(store.study!!.total, real().size)
    }

    @Test fun `updating a version 1 database keeps its answers`() {
        store.close()
        context.deleteDatabase("samples.db")
        context.openOrCreateDatabase("samples.db", 0, null).use {
            it.execSQL("""CREATE TABLE prompt(
                id INTEGER PRIMARY KEY AUTOINCREMENT, practice INTEGER NOT NULL, day INTEGER NOT NULL,
                block INTEGER NOT NULL, scheduled_at INTEGER NOT NULL, zone TEXT NOT NULL, status TEXT NOT NULL,
                delivered_at INTEGER, opened_at INTEGER, submitted_at INTEGER, dnd INTEGER,
                recall TEXT, recall_s INTEGER, past INTEGER, present INTEGER, future INTEGER, atemporal INTEGER,
                dominant TEXT, company TEXT)""")
            it.execSQL("""INSERT INTO prompt VALUES(1,0,0,0,0,'UTC','ANSWERED',0,1,2,0,'NO',NULL,0,0,0,1,'PRESENT_OR_ATEMPORAL','ALONE')""")
            it.version = 1
        }
        store = Store(context)
        assertEquals(answer, store.prompt(1)!!.answer)
        store.answered(1, 3, answer.copy(note = "x"))
        assertEquals("x", store.prompt(1)!!.answer!!.note)
    }

    @Test fun `a study begun in version 1 keeps its hours`() {
        context.getSharedPreferences("study", Context.MODE_PRIVATE).edit()
            .putString("start", "2027-03-01").putInt("minute", 540).putInt("days", 21).putInt("blocks", 14).commit()
        assertEquals(Study(LocalDate.of(2027, 3, 1), 21, List(7) { Hours(540, 540 + 840) }), store.study)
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
