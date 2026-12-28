package com.mybutler.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ButlerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RingingService.ensureChannels(this)
        AppPrefs.init(this)
        Alarms.init(this)
        Server.init(this)
        HistoryStore.init(this)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_RING -> Alarms.fire(intent.getIntExtra(EXTRA_ID, 0))?.let {
                RingingService.start(context, it.volume, test = false, label = it.label, snoozeMinutes = it.snoozeMinutes, autoBriefing = it.autoBriefing)
            }
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> Alarms.refresh(clockChanged = true)
            // Reboot, app update, or permission change: the system has dropped our alarms.
            else -> Alarms.refresh()
        }
    }

    companion object {
        const val ACTION_RING = "com.mybutler.app.RING"
        const val EXTRA_ID = "id"
    }
}
