package com.mybutler.app

import android.app.AlarmManager
import android.app.AlarmManager.AlarmClockInfo
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

/** The saved alarms and the matching system alarms. Every change goes through [update]. Main thread only. */
object Alarms {
    private const val KEY = "alarms"
    private const val WELCOMED = "welcomed"

    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences
    private val state = MutableStateFlow<List<Alarm>>(emptyList())
    val all: StateFlow<List<Alarm>> = state.asStateFlow()

    fun init(app: Context) {
        context = app
        // Readable before the first unlock after a reboot.
        prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("alarms", Context.MODE_PRIVATE)
        val saved = JSONArray(prefs.getString(KEY, "[]"))
        state.value = (0 until saved.length()).map { Alarm.fromJson(saved.getJSONObject(it)) }
        refresh()
    }

    fun refresh(clockChanged: Boolean = false) = update { list, now -> list.map { it.refreshed(now, clockChanged) } }

    /** Adds a new alarm (id 0) or replaces an existing one, switched on. Returns its id. */
    fun save(alarm: Alarm): Int {
        val id = if (alarm.id != 0) alarm.id else (state.value.maxOfOrNull { it.id } ?: 0) + 1
        update { list, now ->
            (list.filter { it.id != id } + alarm.copy(id = id).armed(now)).sortedBy { it.hour * 60 + it.minute }
        }
        return id
    }

    fun setEnabled(id: Int, enabled: Boolean) =
        update { list, now -> list.map { if (it.id != id) it else if (enabled) it.armed(now) else it.off() } }

    fun delete(id: Int) {
        listOf(false, true).forEach { alarmManager.cancel(ringIntent(id, it)) }
        update { list, _ -> list.filter { it.id != id } }
    }

    /** Returns the alarm to ring, or null when it was switched off or deleted in the meantime. */
    fun fire(id: Int): Alarm? {
        update(ringing = true) { list, now -> list.map { if (it.id == id) it.fired(now) else it } }
        return state.value.find { it.id == id && it.firedAt != null }
    }

    /** One tap stops everything that is ringing, including two alarms set close together. */
    fun dismiss() = update { list, _ -> list.map { it.dismissed() } }

    /** Like [dismiss], but rings again in five minutes. */
    fun snooze() = update { list, now -> list.map { it.snoozed(now) } }

    /** False until the user has been through the first greeting. */
    var welcomed: Boolean
        get() = prefs.getBoolean(WELCOMED, false) || state.value.isNotEmpty()
        set(value) = prefs.edit().putBoolean(WELCOMED, value).apply()

    private fun update(
        ringing: Boolean = RingingService.current.value?.test == false,
        change: (List<Alarm>, ZonedDateTime) -> List<Alarm>,
    ) {
        val now = ZonedDateTime.now()
        val alarms = change(state.value, now)
        // commit, not apply: the state must be on disk before the process can die.
        prefs.edit().putString(KEY, JSONArray(alarms.map { it.toJson() }).toString()).commit()
        state.value = alarms
        alarms.forEach { alarm ->
            val wakeups = alarm.wakeups(now, ringing)
            schedule(ringIntent(alarm.id, backup = false), wakeups.main)
            schedule(ringIntent(alarm.id, backup = true), wakeups.backup)
        }
    }

    private fun schedule(ring: PendingIntent, at: Long?) {
        if (at == null) {
            alarmManager.cancel(ring)
        } else if (canScheduleExact()) {
            // The only alarm type the system delivers on time even in deep sleep.
            alarmManager.setAlarmClock(AlarmClockInfo(at, openApp(context)), ring)
        } else {
            Log.w("Alarms", "Exact alarms are not allowed; the alarm may ring late.")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, ring)
        }
    }

    fun canScheduleExact() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    private val alarmManager get() = context.getSystemService(AlarmManager::class.java)

    private fun ringIntent(id: Int, backup: Boolean): PendingIntent = PendingIntent.getBroadcast(
        context,
        id * 2 + if (backup) 1 else 0,
        Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_RING).putExtra(AlarmReceiver.EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
)
