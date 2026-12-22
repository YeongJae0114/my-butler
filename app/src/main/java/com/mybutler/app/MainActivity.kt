package com.mybutler.app

import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay

val Cream = Color(0xFFF3E9DA)
val Apricot = Color(0xFFF0A868)
val Ink = Color(0xFF10142A)
val Panel = Color(0xFF1C2140)

private val ButlerColors = darkColorScheme(
    primary = Apricot,
    onPrimary = Ink,
    background = Ink,
    onBackground = Cream,
    surface = Ink,
    onSurface = Cream,
    surfaceVariant = Panel,
    onSurfaceVariant = Color(0xFFB9B6C6),
    surfaceContainerHighest = Color(0xFF2A3056),
    outline = Color(0xFF7D80A0),
    error = Color(0xFFFF9C8C),
)

class MainActivity : ComponentActivity() {
    private var issues by mutableStateOf(emptyList<SetupIssue>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_ALARM
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            val alarms by Alarms.all.collectAsState()
            val ringing by RingingService.current.collectAsState()
            var editing by rememberSaveable { mutableStateOf(false) }
            var awake by rememberSaveable { mutableStateOf(false) }
            val now by produceState(currentMinute()) {
                while (true) {
                    value = currentMinute()
                    // Intents never compare equal, so compare titles to avoid redrawing every second.
                    val latest = setupIssues(this@MainActivity)
                    if (latest.map { it.title } != issues.map { it.title }) issues = latest
                    delay(1_000 - System.currentTimeMillis() % 1_000)
                }
            }
            val next = alarms.mapNotNull { it.nextAt }.minOrNull()?.let { Instant.ofEpochMilli(it).atZone(now.zone) }
            val night = isNight(now.toLocalDateTime(), next?.toLocalDateTime())
            val dark = night && !awake && !editing && ringing == null

            LaunchedEffect(awake, editing) {
                if (editing) {
                    // Left open by mistake, the bright settings would stay on all night.
                    delay(EDITING_MS)
                    editing = false
                } else if (awake) {
                    delay(AWAKE_MS)
                    awake = false
                }
            }
            LaunchedEffect(dark, ringing != null) {
                setBrightness(if (ringing != null) 1f else if (dark) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            }

            MaterialTheme(colorScheme = ButlerColors) {
                when {
                    ringing != null -> RingingScreen(now, ringing?.test == true) { RingingService.stopRinging(this) }
                    editing -> AlarmsScreen(
                        alarms, issues, now,
                        onTest = { RingingService.start(this, it, test = true) },
                        onFix = { openSettings(this, it) },
                        onClose = { editing = false },
                    )
                    dark -> NightClock(now, next) { awake = true }
                    else -> DayClock(now, next, issues.size) { editing = true }
                }
                BackHandler(enabled = ringing != null || !editing) {
                    // A bedside clock has nowhere to go back to, and a ringing alarm must be stopped on purpose.
                }
            }
        }
    }

    private fun setBrightness(level: Float) {
        window.attributes = window.attributes.apply { screenBrightness = level }
    }

    private fun currentMinute(): ZonedDateTime = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)

    private companion object {
        const val AWAKE_MS = 15_000L
        const val EDITING_MS = 10 * 60_000L
    }
}
