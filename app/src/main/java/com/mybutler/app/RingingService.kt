package com.mybutler.app

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import java.time.LocalTime
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class Ringing(
    val test: Boolean,
    val label: String = "",
    val snoozeMinutes: Int = 5,
    val autoBriefing: Boolean = true,
)

/** Plays the chime, then the built-in alarm sound until stopped. Uses no network and no file outside the app. */
class RingingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var player: MediaPlayer? = null
    private var fade = 0f
    private var previousVolume: Int? = null
    private lateinit var wakeLock: PowerManager.WakeLock

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> return START_NOT_STICKY.also { stopRinging(this) }
            ACTION_SNOOZE -> return START_NOT_STICKY.also { snooze(this) }
            ACTION_HUSH -> {
                if (state.value == null) stopSelf() else getSystemService(NotificationManager::class.java).notify(1, notification())
                return START_NOT_STICKY
            }
        }
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        val request = Ringing(
            test = intent?.getBooleanExtra(EXTRA_TEST, false) ?: false,
            label = intent?.getStringExtra(EXTRA_LABEL).orEmpty(),
            snoozeMinutes = intent?.getIntExtra(EXTRA_SNOOZE_MINUTES, 5)?.coerceIn(1, 30) ?: 5,
            autoBriefing = intent?.getBooleanExtra(EXTRA_AUTO_BRIEFING, true) ?: true,
        )
        val playing = state.value
        // A real alarm takes over from a test; a backup that arrives while already ringing changes nothing.
        if (playing == null || (playing.test && !request.test)) {
            state.value = request
            if (playing == null) ring()
            setVolume(intent?.getIntExtra(EXTRA_VOLUME, 100) ?: 100)
            getSystemService(NotificationManager::class.java).notify(1, notification())
        }
        return START_NOT_STICKY
    }

    private fun ring() {
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "butler:ringing")
            .apply { acquire(GIVE_UP_MS + 60_000) }
        scope.launch {
            repeat(FADE_STEPS) {
                fade = (it + 1f) / FADE_STEPS
                player?.setVolume(fade, fade)
                delay(FADE_MS / FADE_STEPS)
            }
        }
        scope.launch {
            // Waits by the clock, not for "chime finished": a broken chime must not hold back the alarm.
            play(R.raw.chime, loop = false)
            delay(CHIME_MS)
            if (!play(R.raw.alarm, loop = true)) playSystemAlarm()
            vibrate()
            delay(GIVE_UP_MS - CHIME_MS)
            stopRinging(this@RingingService)
        }
    }

    private fun play(sound: Int, loop: Boolean) = play(Uri.parse("android.resource://$packageName/$sound"), loop)

    private fun play(sound: Uri, loop: Boolean): Boolean {
        player?.release()
        player = null
        val next = MediaPlayer()
        return try {
            next.setAudioAttributes(ALARM_AUDIO)
            next.setDataSource(this, sound)
            next.isLooping = loop
            next.setVolume(fade, fade)
            next.prepare()
            next.start()
            player = next
            true
        } catch (exception: Exception) {
            Log.e("RingingService", "Could not play $sound", exception)
            next.release()
            false
        }
    }

    private fun playSystemAlarm() = play(Settings.System.DEFAULT_ALARM_ALERT_URI, loop = true)

    private fun vibrate() {
        getSystemService(Vibrator::class.java)
            ?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 900), 0), ALARM_AUDIO)
    }

    private fun setVolume(percent: Int) {
        val audio = getSystemService(AudioManager::class.java)
        if (previousVolume == null) previousVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        setStream(audio, (max * percent / 100f).roundToInt().coerceIn(1, max))
    }

    private fun setStream(audio: AudioManager, level: Int) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, level, 0)
        } catch (exception: SecurityException) {
            Log.w("RingingService", "Volume change refused", exception)
        }
    }

    private fun notification(): Notification {
        // With the clock already on screen, a banner would only cover the wake-up screen.
        val quiet = MainActivity.onScreen
        val channel = if (quiet) QUIET_CHANNEL else CHANNEL
        ensureChannels(this)
        // Stopping in the app lets the briefing follow. On a locked phone that would ask for the PIN first, while the alarm goes on.
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val active = state.value
        val title = active?.label?.takeIf { it.isNotBlank() } ?: "좋은 아침입니다"
        val snoozeMins = active?.snoozeMinutes ?: 5
        return Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(getColor(R.color.wake))
            .setContentTitle(title)
            .setContentText(LocalTime.now().let { "${clockText(it.hour, it.minute)} 알람이에요" })
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(openApp(this))
            .addAction(if (locked) action("끄기", ACTION_STOP) else Notification.Action.Builder(null, "끄기", MainActivity.stopAlarm(this)).build())
            .addAction(action("${snoozeMins}분 뒤에", ACTION_SNOOZE))
            .apply { if (!quiet) setFullScreenIntent(openApp(this@RingingService), true) }
            .build()
    }

    private fun action(label: String, name: String) = Notification.Action.Builder(
        null, label,
        PendingIntent.getService(this, 0, Intent(this, RingingService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE),
    ).build()

    override fun onDestroy() {
        scope.cancel()
        player?.release()
        getSystemService(Vibrator::class.java)?.cancel()
        previousVolume?.let { setStream(getSystemService(AudioManager::class.java), it) }
        if (::wakeLock.isInitialized && wakeLock.isHeld) wakeLock.release()
        state.value = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "alarm"
        private const val QUIET_CHANNEL = "alarm_on_screen"
        private const val ACTION_STOP = "com.mybutler.app.STOP"
        private const val ACTION_SNOOZE = "com.mybutler.app.SNOOZE"
        private const val ACTION_HUSH = "com.mybutler.app.HUSH"
        private const val EXTRA_VOLUME = "volume"
        private const val EXTRA_TEST = "test"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_SNOOZE_MINUTES = "snooze_minutes"
        private const val EXTRA_AUTO_BRIEFING = "auto_briefing"
        private const val CHIME_MS = 4_000L
        private const val FADE_MS = 5_000L
        private const val FADE_STEPS = 50
        private val ALARM_AUDIO = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        private val state = MutableStateFlow<Ringing?>(null)
        val current: StateFlow<Ringing?> = state.asStateFlow()

        /**
         * Registers alarm channels eagerly at app startup with setBypassDnd(true) so Samsung One UI / Android
         * lists Alex in "Do Not Disturb -> App notifications (exceptions)" even before the first alarm rings.
         */
        fun ensureChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val alarmChannel = NotificationChannel(CHANNEL, "알람", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "방해 금지 모드에서도 울리는 알람 및 모닝 브리핑"
                setSound(null, null)
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val quietChannel = NotificationChannel(QUIET_CHANNEL, "알람 (시계가 켜져 있을 때)", NotificationManager.IMPORTANCE_LOW).apply {
                setBypassDnd(true)
            }
            manager.createNotificationChannel(alarmChannel)
            manager.createNotificationChannel(quietChannel)
        }

        fun start(
            context: Context,
            volume: Int,
            test: Boolean = false,
            label: String = "",
            snoozeMinutes: Int = 5,
            autoBriefing: Boolean = true,
        ) {
            context.startForegroundService(
                Intent(context, RingingService::class.java)
                    .putExtra(EXTRA_VOLUME, volume)
                    .putExtra(EXTRA_TEST, test)
                    .putExtra(EXTRA_LABEL, label)
                    .putExtra(EXTRA_SNOOZE_MINUTES, snoozeMinutes)
                    .putExtra(EXTRA_AUTO_BRIEFING, autoBriefing),
            )
        }

        fun stopRinging(context: Context) {
            if (state.value?.test == false) Alarms.dismiss()
            context.stopService(Intent(context, RingingService::class.java))
        }

        /** Takes the banner away once the wake-up screen itself is on screen; the sound goes on. */
        fun hushBanner(context: Context) {
            if (state.value != null) context.startService(Intent(context, RingingService::class.java).setAction(ACTION_HUSH))
        }

        fun snooze(context: Context) {
            if (state.value?.test == false) Alarms.snooze()
            context.stopService(Intent(context, RingingService::class.java))
        }
    }
}
