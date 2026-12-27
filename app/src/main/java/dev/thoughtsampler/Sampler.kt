package dev.thoughtsampler

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import dev.thoughtsampler.core.Answer
import dev.thoughtsampler.core.Prompt
import dev.thoughtsampler.core.Rules
import dev.thoughtsampler.core.Status
import dev.thoughtsampler.core.Study
import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId

/**
 * Runs the study: draws the schedule, sets alarms, posts prompts and settles missed ones.
 * Every entry point (alarm, boot, clock change, opening the app) ends in [tick], so a lost alarm
 * can never break the chain.
 */
class Sampler(
    private val context: Context,
    val store: Store,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val random = SecureRandom()

    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val alarm = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    /** Lasts [BUZZ_TIME]. Android repeats nothing by itself, so it is spelled out. */
    private val buzz = longArrayOf(0) + List((BUZZ_TIME / 1000).toInt()) { listOf(600L, 400L) }.flatten()

    init { createChannels() }

    /**
     * Prompts use the alarm stream, so vibrate mode does not weaken them and Do Not Disturb lets them
     * through wherever alarms are allowed. A channel's sound is fixed once created, so each stage of a
     * prompt has its own: buzz, then sound, then a silent reminder until the prompt expires.
     */
    private fun createChannels() {
        fun channel(id: String, name: String, importance: Int, sound: Uri?, vibrate: Boolean) =
            NotificationChannel(id, name, importance).apply {
                enableVibration(vibrate)
                if (vibrate) vibrationPattern = buzz
                setSound(sound, alarm)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                // Ignored by Android unless Do Not Disturb access was granted.
                setBypassDnd(true)
            }
        val high = NotificationManager.IMPORTANCE_HIGH
        notifications.createNotificationChannels(listOf(
            channel(BUZZ, "1. Buzz", high, null, true),
            channel(SOUND, "2. Sound, if you don't react", high, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), true),
            channel(QUIET, "3. Silent reminder", NotificationManager.IMPORTANCE_LOW, null, false),
        ))
    }

    fun begin(study: Study) {
        store.study = study
        store.endedEarly = false
        draw(study)
        tick()
    }

    fun endEarly() {
        cancelAlarms()
        store.deleteScheduled()
        store.endedEarly = true
        tick()
    }

    fun reset() {
        cancelAlarms()
        notifications.cancelAll()
        store.deleteAll()
        store.study = null
    }

    /** Sends one practice prompt shortly. Practice answers are never counted or exported. */
    fun practice(delayMs: Long = 10_000) {
        store.insert(true, -1, -1, clock() + delayMs, ZoneId.systemDefault().id)
        tick()
    }

    val finished: Boolean
        get() {
            if (store.endedEarly) return true
            val study = store.study ?: return false
            return clock() > study.end(ZoneId.systemDefault()).toEpochMilli() + Rules.SUBMIT_WINDOW
        }

    /** Brings everything up to date with the clock: deliver what is due, expire what is overdue, set alarms. */
    fun tick() {
        createChannels() // Picks up Do Not Disturb access granted since.
        val study = store.study
        if (study != null && !store.endedEarly && store.zone != ZoneId.systemDefault().id) draw(study)

        val now = clock()
        for (p in store.prompts()) {
            val status = Rules.settle(p, now)
            when {
                status != p.status -> {
                    store.status(p.id, status)
                    notifications.cancel(p.id.toInt())
                    alarms.cancel(escalation(p.id))
                }
                p.status == Status.SCHEDULED && p.scheduledAt <= now -> deliver(p, now)
            }
        }
        setAlarms(now)
    }

    /** Whether [id] can still be answered, without marking it as opened. */
    fun isOpen(id: Long): Boolean {
        tick()
        return store.prompt(id)?.status == Status.PROMPTED
    }

    /** Marks the survey as opened. Returns null if the prompt can no longer be answered. */
    fun open(id: Long): Prompt? {
        tick()
        val p = store.prompt(id)?.takeIf { it.status == Status.PROMPTED } ?: return null
        if (p.openedAt == null) store.opened(id, clock())
        hush(id)
        notifications.cancel(id.toInt())
        return p
    }

    /** Stops the buzz and any sound to come. The prompt can still be answered until it expires. */
    fun silence(id: Long) {
        hush(id)
        unseen(id)?.let { notify(it, QUIET) }
    }

    /** Moves an ignored prompt on: buzz to sound, then sound to silence. */
    fun escalate(id: Long) {
        val p = unseen(id) ?: return
        if (clock() - p.deliveredAt!! < BUZZ_TIME + SOUND_TIME) {
            buzz()
            notify(p, SOUND)
            setAlarm(p.deliveredAt + BUZZ_TIME + SOUND_TIME, escalation(id))
        } else silence(id) // An alarm sound can loop forever, so it has to be stopped.
    }

    fun hush(id: Long) {
        vibrator.cancel()
        alarms.cancel(escalation(id))
    }

    private fun unseen(id: Long): Prompt? {
        tick()
        return store.prompt(id)?.takeIf { it.status == Status.PROMPTED && it.openedAt == null }
    }

    fun openPrompt(): Prompt? = store.prompts().lastOrNull { it.status == Status.PROMPTED }

    /** Saves an answer, or null for "I don't remember". Returns false if time ran out first. */
    fun submit(id: Long, answer: Answer?): Boolean {
        tick()
        if (store.prompt(id)?.status != Status.PROMPTED) return false
        if (answer == null) store.noRecall(id, clock()) else store.answered(id, clock(), answer)
        return true
    }

    fun canNotify(): Boolean = notifications.areNotificationsEnabled() &&
        notifications.getNotificationChannel(BUZZ)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Without this, a locked phone shows an ordinary notification instead of waking to the prompt. */
    fun canWakeScreen(): Boolean = Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent()

    /** Whether prompts get through Do Not Disturb modes that block alarms. */
    fun canOverrideDnd(): Boolean = notifications.isNotificationPolicyAccessGranted

    fun canSetExactAlarms(): Boolean = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    /** Draws times for every block that has not happened yet, in the current time zone. */
    private fun draw(study: Study) {
        val zone = ZoneId.systemDefault()
        cancelAlarms()
        store.transaction {
            store.deleteScheduled()
            val used = store.prompts().filter { !it.practice }.map { it.day to it.block }.toSet()
            for (day in 0 until study.days) {
                Rules.drawDay(study.windowStart(day, zone).toInstant(), study.blocks, random).forEachIndexed { block, at ->
                    if (day to block !in used) store.insert(false, day, block, at, zone.id)
                }
            }
        }
        store.zone = zone.id
    }

    private fun deliver(p: Prompt, now: Long) {
        if (!canNotify()) {
            store.status(p.id, Status.NOT_DELIVERED)
            return
        }
        val dnd = notifications.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
        store.delivered(p.id, now, dnd)
        buzz()
        notify(p.copy(deliveredAt = now), BUZZ)
        if (store.sound) setAlarm(now + BUZZ_TIME, escalation(p.id))
    }

    /**
     * Android drops a notification's own vibration in silent mode and "alarms only" Do Not Disturb,
     * but lets an app buzz as an alarm. In a mode that blocks alarms it is the other way round.
     * Doing both covers every case, and when both work one simply replaces the other.
     */
    private fun buzz() = vibrator.vibrate(VibrationEffect.createWaveform(buzz, -1), alarm)

    private fun notify(p: Prompt, channel: String) {
        fun open(alarm: Boolean) = PendingIntent.getActivity(
            context, 0, surveyIntent(context, p.id, alarm),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val note = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(if (p.practice) "Practice: what were you just thinking?" else "What were you just thinking?")
            .setContentText("Tap to answer about the moment before the first buzz.")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open(alarm = false))
            .setDeleteIntent(broadcast(AlarmReceiver.HUSH, p.id))
            .setAutoCancel(true)
            .setTimeoutAfter(p.deliveredAt!! + Rules.OPEN_WINDOW - clock())
        if (channel != QUIET) note.setFullScreenIntent(open(alarm = true), true)
            .addAction(Notification.Action.Builder(null, "Silence", broadcast(AlarmReceiver.SILENCE, p.id)).build())
        notifications.notify(p.id.toInt(), note.build())
    }

    private fun setAlarms(now: Long) {
        store.prompts().filter { it.status == Status.SCHEDULED && it.scheduledAt > now }.take(ALARMS_AHEAD).forEach {
            setAlarm(it.scheduledAt, alarm(it.id))
        }
    }

    private fun setAlarm(at: Long, action: PendingIntent) {
        // Not setAlarmClock: that shows the next alarm time in the status bar and would reveal the schedule.
        if (canSetExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, action)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, action)
    }

    private fun cancelAlarms() =
        store.prompts().filter { it.status == Status.SCHEDULED }.forEach { alarms.cancel(alarm(it.id)) }

    private fun alarm(id: Long) = broadcast(null, id)
    private fun escalation(id: Long) = broadcast(AlarmReceiver.ESCALATE, id)

    private fun broadcast(action: String?, id: Long) = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, AlarmReceiver::class.java).setAction(action).setData(Uri.parse("prompt:$id")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val BUZZ = "alarm_buzz"
        const val SOUND = "alarm_sound"
        const val QUIET = "alarm_quiet"
        const val BUZZ_TIME = 30_000L
        const val SOUND_TIME = 30_000L
        private const val ALARMS_AHEAD = 40

        /** With [alarm], the phone woke itself and a cover screen comes first, so nobody has looked at it yet. */
        fun surveyIntent(context: Context, id: Long, alarm: Boolean = false): Intent =
            Intent(context, SurveyActivity::class.java).setData(Uri.parse("survey:$id:$alarm"))
                .putExtra("id", id).putExtra("alarm", alarm).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
