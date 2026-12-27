package dev.thoughtsampler

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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

    init {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "Thought prompts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "The random prompts. Vibrates without a sound unless you add one."
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
                setSound(null, null)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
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
        val study = store.study
        if (study != null && !store.endedEarly && store.zone != ZoneId.systemDefault().id) draw(study)

        val now = clock()
        for (p in store.prompts()) {
            val status = Rules.settle(p, now)
            when {
                status != p.status -> {
                    store.status(p.id, status)
                    notifications.cancel(p.id.toInt())
                }
                p.status == Status.SCHEDULED && p.scheduledAt <= now -> deliver(p, now)
            }
        }
        setAlarms(now)
    }

    /** Marks the survey as opened. Returns null if the prompt can no longer be answered. */
    fun open(id: Long): Prompt? {
        tick()
        val p = store.prompt(id)?.takeIf { it.status == Status.PROMPTED } ?: return null
        if (p.openedAt == null) store.opened(id, clock())
        notifications.cancel(id.toInt())
        return p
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
        notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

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
        val open = PendingIntent.getActivity(
            context, p.id.toInt(), surveyIntent(context, p.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        notifications.notify(
            p.id.toInt(),
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(if (p.practice) "Practice: what were you just thinking?" else "What were you just thinking?")
                .setContentText("Tap to answer about the moment before the buzz.")
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(Rules.OPEN_WINDOW)
                .build(),
        )
    }

    private fun setAlarms(now: Long) {
        store.prompts().filter { it.status == Status.SCHEDULED && it.scheduledAt > now }.take(ALARMS_AHEAD).forEach {
            // Not setAlarmClock: that shows the next alarm time in the status bar and would reveal the schedule.
            if (canSetExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.scheduledAt, alarm(it.id))
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.scheduledAt, alarm(it.id))
        }
    }

    private fun cancelAlarms() =
        store.prompts().filter { it.status == Status.SCHEDULED }.forEach { alarms.cancel(alarm(it.id)) }

    private fun alarm(id: Long) = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, AlarmReceiver::class.java).setData(Uri.parse("prompt:$id")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val CHANNEL = "prompts"
        private const val ALARMS_AHEAD = 40

        fun surveyIntent(context: Context, id: Long): Intent =
            Intent(context, SurveyActivity::class.java).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
