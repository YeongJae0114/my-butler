package com.mybutler.app

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lightweight local preferences for bedside UX behavior (night mode schedule & post-briefing listening). */
object AppPrefs {
    private const val KEY_NIGHT_START = "night_start_hour"
    private const val KEY_ASK_AFTER_BRIEFING = "ask_after_briefing"

    private var prefs: SharedPreferences? = null
    private val nightHourState = MutableStateFlow(23)
    private val askAfterState = MutableStateFlow(false)

    /** 23 = 23:00, 0 = 00:00, 1 = 01:00, -1 = night mode off. */
    val nightStartHour: StateFlow<Int> = nightHourState.asStateFlow()

    /** Whether to automatically start voice listening for 12s right after a briefing ends. */
    val askAfterBriefing: StateFlow<Boolean> = askAfterState.asStateFlow()

    fun init(app: Context) {
        prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        nightHourState.value = prefs?.getInt(KEY_NIGHT_START, 23) ?: 23
        askAfterState.value = prefs?.getBoolean(KEY_ASK_AFTER_BRIEFING, false) ?: false
    }

    fun setNightStartHour(hour: Int) {
        nightHourState.value = hour
        prefs?.edit()?.putInt(KEY_NIGHT_START, hour)?.apply()
    }

    fun setAskAfterBriefing(enabled: Boolean) {
        askAfterState.value = enabled
        prefs?.edit()?.putBoolean(KEY_ASK_AFTER_BRIEFING, enabled)?.apply()
    }
}
