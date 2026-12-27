package dev.thoughtsampler

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class App : Application() {
    val sampler by lazy { Sampler(this, Store(this)) }
}

val Context.sampler get() = (applicationContext as App).sampler

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        if (intent.action == HUSH) context.sampler.hush() else context.sampler.tick()

    companion object {
        /** Sent when a prompt is swiped away. */
        const val HUSH = "hush"
    }
}

/** Alarms are lost on reboot and update, and must move when the clock or time zone changes. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = context.sampler.tick()
}
