package dev.thoughtsampler

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import android.text.format.DateUtils
import java.util.Date

class App : Application() {
    val sampler by lazy { Sampler(this, Store(this)) }

    /** The prompt last opened or left on purpose, so the main screen doesn't open it again by itself. */
    var handled = -1L
    /** When a prompt was last put off, in elapsed time. The main screen may come up right behind it. */
    var putOffAt = -PUT_OFF
    val justPutOff get() = SystemClock.elapsedRealtime() - putOffAt < PUT_OFF

    private companion object { const val PUT_OFF = 3_000L }
}

/** Such as "Mon 8:00 AM", in the phone's language and clock style. */
fun Context.dayTime(ms: Long): String =
    DateUtils.formatDateTime(this, ms, DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY)

/** Such as "3:52 PM", in the phone's clock style. */
fun Context.clockTime(ms: Long): String = DateFormat.getTimeFormat(this).format(Date(ms))

val Context.sampler get() = (applicationContext as App).sampler

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.data?.schemeSpecificPart?.toLongOrNull() ?: -1
        when (intent.action) {
            HUSH -> context.sampler.hush(id)
            SILENCE -> context.sampler.silence(id)
            ESCALATE -> context.sampler.escalate(id)
            SLEEP -> context.sampler.run { nextStart()?.let(::sleep) }
            SLEEP_HOUR -> context.sampler.run { sleep(System.currentTimeMillis() + Sampler.HOUR) }
            SLEEP_MORE -> context.sampler.run { sleepingUntil?.let { sleep(it + Sampler.HOUR) } }
            WAKE -> context.sampler.wake()
            else -> context.sampler.tick()
        }
    }

    companion object {
        /** The notification was swiped away. */
        const val HUSH = "hush"
        const val SILENCE = "silence"
        const val ESCALATE = "escalate"
        const val SLEEP = "sleep"
        const val SLEEP_HOUR = "sleep_hour"
        const val SLEEP_MORE = "sleep_more"
        const val WAKE = "wake"
    }
}

/** Alarms are lost on reboot and update, and must move when the clock or time zone changes. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.sampler.run { tick(); showSleep() }
}

/** A Quick Settings button that starts a night's sleep, or ends it. Works from the lock screen. */
class SleepTile : TileService() {
    override fun onStartListening() = show()

    override fun onClick() {
        sampler.run { if (sleepingUntil != null) wake() else nextStart()?.let(::sleep) }
        show()
    }

    private fun show() = qsTile?.run {
        val until = sampler.sleepingUntil
        state = if (until != null) Tile.STATE_ACTIVE else if (sampler.nextStart() != null) Tile.STATE_INACTIVE else Tile.STATE_UNAVAILABLE
        subtitle = until?.let { getString(R.string.sleeping, dayTime(it)) }
        updateTile()
    } ?: Unit
}
