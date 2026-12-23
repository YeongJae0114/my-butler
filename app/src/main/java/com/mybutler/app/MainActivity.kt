package com.mybutler.app

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Screen { Welcome, Setup, Clock, Talk, Connect, Briefing, Alarms, Editor, VoiceSettings, Ringing }

class MainActivity : ComponentActivity() {
    private var checks by mutableStateOf(emptyList<SetupCheck>())
    /** "끄기" was pressed on the notification. */
    private var stopAsked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) stopAsked = intent.action == ACTION_STOP
        fillScreen()
        volumeControlStream = AudioManager.STREAM_ALARM
        checks = setupChecks(this)
        setContent {
            val alarms by Alarms.all.collectAsState()
            val ringing by RingingService.current.collectAsState()
            var open by rememberSaveable { mutableStateOf(if (Alarms.welcomed) Screen.Clock else Screen.Welcome) }
            var draft by remember { mutableStateOf(Alarm()) }
            var deleting by remember { mutableStateOf<Alarm?>(null) }
            var opening by remember { mutableStateOf(ASK) }
            var awake by rememberSaveable { mutableStateOf(false) }
            // Remembered, so the wording does not flip while the ringing screen fades out.
            var test by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(ringing) {
                ringing?.let {
                    test = it.test
                    // Whatever was left open last night, the morning goes on at the clock.
                    if (!it.test) {
                        deleting = null
                        open = Screen.Clock
                        // Fetched while it rings, so that Alex can start talking as soon as it is stopped.
                        if (Server.briefingDue(ZonedDateTime.now())) scope.launch { Server.briefing() }
                    }
                }
            }
            val now by produceState(currentMinute()) {
                while (true) {
                    value = currentMinute()
                    // Intents never compare equal, so compare what is done to avoid redrawing every second.
                    val latest = setupChecks(this@MainActivity)
                    if (latest.map { it.done } != checks.map { it.done }) checks = latest
                    delay(1_000 - System.currentTimeMillis() % 1_000)
                }
            }
            val stop = {
                if (ringing?.test == false && Server.briefingDue(now)) {
                    Server.briefingHeard(now)
                    open = Screen.Briefing
                }
                RingingService.stopRinging(this)
            }
            // After the effect above, which takes a ringing alarm to the clock.
            LaunchedEffect(stopAsked) {
                if (stopAsked) {
                    stopAsked = false
                    stop()
                }
            }
            val next = alarms.mapNotNull { it.nextAt }.minOrNull()?.let { Instant.ofEpochMilli(it).atZone(now.zone) }
            val night = isNight(now.toLocalDateTime(), next?.toLocalDateTime()) && !awake
            val screen = if (ringing != null) Screen.Ringing else open

            LaunchedEffect(awake, open) {
                if (open != Screen.Clock) {
                    // Left open by mistake, a bright page would stay on all night.
                    delay(if (open == Screen.Talk && !Server.connected.value) AWAKE_MS else EDITING_MS)
                    deleting = null
                    open = Screen.Clock
                } else if (awake) {
                    delay(AWAKE_MS)
                    awake = false
                }
            }
            val connected by Server.connected.collectAsState()
            val answer by Server.market.collectAsState()
            // Not while the prices are hidden at night; the first look in the morning gets new ones.
            LaunchedEffect(connected, night) {
                while (connected && !night) {
                    Server.refresh()
                    delay(MARKET_MS)
                }
            }
            val dark = screen == Screen.Clock && night
            LaunchedEffect(screen, dark) {
                setBrightness(if (screen == Screen.Ringing) 1f else if (dark) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            }
            val fix = { check: SetupCheck -> openSettings(this, check.fix) }
            val edit = { alarm: Alarm -> draft = alarm; open = Screen.Editor }
            val back = {
                when {
                    // A bedside clock has nowhere to go back to, and a ringing alarm must be stopped on purpose.
                    ringing != null -> Unit
                    deleting != null -> deleting = null
                    open == Screen.Welcome -> Unit
                    open == Screen.Editor || open == Screen.VoiceSettings -> open = Screen.Alarms
                    else -> open = Screen.Clock
                }
            }

            MaterialTheme(darkColorScheme(primary = Tone.text, background = Color.Black, surface = Color.Black, onSurface = Tone.text)) {
                AnimatedContent(
                    screen, Modifier.background(Color.Black),
                    transitionSpec = { fadeIn(tween(350, delayMillis = 150)) togetherWith fadeOut(tween(150)) }, label = "screen",
                ) { shown ->
                    when (shown) {
                        Screen.Welcome -> WelcomeScreen(checks) { Alarms.welcomed = true; open = Screen.Setup }
                        Screen.Setup -> SetupScreen(checks, fix, onLater = { open = Screen.Clock }, onFirstAlarm = { edit(Alarm()) })
                        Screen.Clock -> IdleScreen(
                            now, next, night, answer?.market(now) ?: NO_MARKET, checks.firstOrNull { !it.done } ?: NO_SERVER.takeIf { !connected },
                            onPress = { if (night) awake = true else { opening = ASK; open = Screen.Talk } },
                            onAlarms = { open = Screen.Alarms }, onFix = { if (it === NO_SERVER) open = Screen.Connect else fix(it) },
                        )
                        Screen.Talk -> if (connected) {
                            Conversation(opening, next, now, onAlarms = { open = Screen.Alarms }, onDone = { open = Screen.Clock })
                        } else {
                            TalkScreen(NOT_CONNECTED, next, now, onAlarms = { open = Screen.Alarms }) { open = if (it == 0) Screen.Clock else Screen.Connect }
                        }
                        Screen.Connect -> ConnectScreen(Server.address, Server::connect, onDone = { open = Screen.Clock }, onBack = back)
                        Screen.Briefing -> BriefingPlayer(
                            next, now, onAlarms = { open = Screen.Alarms },
                            // Without the microphone the morning ends here instead of at a request for it.
                            onHeard = { opening = MORE; open = if (mayListen(this@MainActivity)) Screen.Talk else Screen.Clock },
                            onDone = { open = Screen.Clock },
                        )
                        Screen.Alarms -> {
                            AlarmsScreen(
                                alarms, next, now, onEdit = edit, onToggle = { alarm, on -> Alarms.setEnabled(alarm.id, on) },
                                briefing = connected,
                                onVoiceSettings = if (connected) ({ open = Screen.VoiceSettings }) else null,
                                onListen = {
                                    if (connected) {
                                        open = Screen.Briefing
                                        return@AlarmsScreen
                                    }
                                    val volume = alarms.filter { it.nextAt != null }.minByOrNull { it.nextAt!! }?.volume ?: Alarm().volume
                                    RingingService.start(this@MainActivity, volume, test = true)
                                },
                                onBack = back,
                            )
                            deleting?.let { alarm ->
                                DeleteSheet(alarm, now, onDelete = { Alarms.delete(alarm.id); deleting = null }, onKeep = { deleting = null })
                            }
                        }
                        Screen.VoiceSettings -> VoiceSettingsScreen(onBack = back)
                        Screen.Editor -> AlarmEditor(
                            draft, onChange = { draft = it },
                            // Asked over the list, where the alarm can be seen going away.
                            onDelete = { deleting = alarms.find { it.id == draft.id }; open = Screen.Alarms },
                            onSave = { Alarms.save(draft); open = Screen.Alarms },
                            onBack = back,
                        )
                        Screen.Ringing -> RingingScreen(
                            now, test, onStop = stop, onSnooze = { RingingService.snooze(this@MainActivity) },
                        )
                    }
                }
                BackHandler(onBack = back)
            }
        }
    }

    private fun setBrightness(level: Float) {
        window.attributes = window.attributes.apply { screenBrightness = level }
    }

    private fun currentMinute(): ZonedDateTime = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_STOP) stopAsked = true
    }

    override fun onStart() {
        super.onStart()
        onScreen = true
        RingingService.hushBanner(this)
    }

    override fun onStop() {
        onScreen = false
        super.onStop()
    }

    companion object {
        private const val ACTION_STOP = "com.mybutler.app.STOP_AND_OPEN"

        fun stopAlarm(context: Context): PendingIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )

        private const val AWAKE_MS = 15_000L
        private const val MARKET_MS = 5 * 60_000L
        private const val EDITING_MS = 10 * 60_000L

        /** Whether the user can see the app right now. False while the phone's screen is off. */
        var onScreen = false
            private set
    }
}

/** Black to the edges, no system bars, and the screen stays on. */
fun ComponentActivity.fillScreen() {
    enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    WindowCompat.getInsetsController(window, window.decorView).apply {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}
