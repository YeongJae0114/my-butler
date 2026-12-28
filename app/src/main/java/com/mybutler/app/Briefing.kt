package com.mybutler.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.delay
import org.json.JSONObject

data class BriefingPart(val caption: String, val speech: String, val focus: Focus?)

data class Briefing(val date: LocalDate, val parts: List<BriefingPart>) {
    companion object {
        fun fromJson(text: String, now: ZonedDateTime): Briefing {
            val json = JSONObject(text)
            return Briefing(LocalDate.parse(json.getString("date")), json.getJSONArray("parts").objects().map { part ->
                BriefingPart(
                    part.getString("caption"), part.getString("speech"),
                    if (part.isNull("focus")) null else Focus.fromJson(part.getJSONObject("focus"), now),
                )
            })
        }
    }
}

/** Null for something a newer server knows and this app does not: the words are still worth hearing. */
fun Focus.Companion.fromJson(json: JSONObject, now: ZonedDateTime): Focus? = when (json.getString("type")) {
    "market" -> MarketFocus(json.getString("basis"), json.getJSONArray("quotes").objects().map { ServerQuote.fromJson(it).shown() })
    "stock" -> {
        val quote = ServerQuote.fromJson(json.getJSONArray("quotes").getJSONObject(0))
        val days = json.getJSONArray("candles").objects()
        val label = { day: JSONObject? -> day?.let { LocalDate.parse(it.getString("date")) }?.let { "%02d.%02d".format(it.monthValue, it.dayOfMonth) } ?: "" }
        StockFocus(
            quote.name, priceText(quote.price, quote.currency), quote.change ?: 0f,
            days.map { Candle(it.getDouble("open").toFloat(), it.getDouble("high").toFloat(), it.getDouble("low").toFloat(), it.getDouble("close").toFloat()) },
            label(days.firstOrNull()), label(days.lastOrNull()), json.getString("basis"),
        )
    }
    "weather" -> WeatherFocus(json.getString("basis"), json.getJSONArray("rows").objects().map { it.getString("label") to it.getString("value") }, json.getString("source"))
    "news" -> NewsFocus(
        json.getString("title"), json.getString("body"), json.getString("source"),
        if (json.isNull("publishedAt")) "" else ageText(Instant.parse(json.getString("publishedAt")), now),
    )
    else -> null
}

fun ageText(moment: Instant, now: ZonedDateTime): String {
    val minutes = Duration.between(moment, now.toInstant()).toMinutes().coerceAtLeast(1)
    return when {
        minutes < 60 -> "${minutes}분 전"
        minutes < 24 * 60 -> "${minutes / 60}시간 전"
        else -> "${minutes / (24 * 60)}일 전"
    }
}

private val LOADING = Talk(Core.Thinking, "브리핑", "브리핑을\n준비하고 있어요", "오늘 처음이면 1분쯤 걸릴 수 있어요.", buttons = listOf("시계로"))
private val NO_BRIEFING = Talk(Core.Silent, "No briefing", "브리핑을\n가져오지 못했어요", "인터넷과 서버를 확인해 주세요.", "알람은 그대로 울려요.", code = true, buttons = listOf("시계로", "다시 해보기"))

/**
 * Loads today's briefing and reads it aloud, one part after the other. Without a voice the words stay long enough to read.
 * @param onHeard it was played to its end; [onDone]: stopped, or there is none
 */
@Composable
fun BriefingPlayer(
    next: ZonedDateTime?,
    now: ZonedDateTime,
    onAlarms: () -> Unit,
    onHeard: () -> Unit,
    onDone: () -> Unit,
    forceRefresh: Boolean = false,
    startIndex: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speaker = remember { Speaker(context, scope) }
    DisposableEffect(Unit) { onDispose { speaker.close() } }
    var talk by remember { mutableStateOf(LOADING) }
    var parts by remember { mutableStateOf<List<BriefingPart>?>(null) }
    var index by remember { mutableIntStateOf(startIndex) }
    var replayTick by remember { mutableIntStateOf(0) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(true) }

    LaunchedEffect(forceRefresh, loadAttempt) {
        talk = LOADING
        parts = Server.briefing(forceRefresh = forceRefresh || loadAttempt > 0)?.parts
        if (parts == null) {
            talk = NO_BRIEFING
        }
    }
    LaunchedEffect(parts, index, paused, replayTick) {
        val part = (parts ?: return@LaunchedEffect).getOrNull(index)
        if (part == null) {
            onHeard()
        } else if (!paused) {
            // ponytail: the phone's voice cannot pause inside a sentence, so going on repeats the part from its start.
            // Prepare the current part first so it always gets Google TTS priority before prefetching the next part.
            preparing = true
            speaker.prepare(part.speech)
            parts?.getOrNull(index + 1)?.let { speaker.prepare(it.speech) }
            val spoke = try {
                speaker.speak(part.speech) { preparing = false }
            } finally {
                preparing = false
            }
            if (!spoke) delay(3_000L + part.speech.length * 120L)
            delay(BREATH_MS)
            index++
        }
    }
    // Nobody should be talked to by an app they have left.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { paused = true }

    val list = parts
    if (list == null) {
        TalkScreen(talk, next, now, onAlarms) { button ->
            if (button == 0) onDone() else loadAttempt++
        }
    } else {
        val clamped = index.coerceIn(0, list.lastIndex)
        val part = list[clamped]
        BriefingScreen(
            clamped,
            list.size,
            clockText(now.hour, now.minute),
            part.caption,
            part.focus,
            onPause = { paused = !paused },
            onSkip = { paused = false; index = clamped + 1 },
            onPrev = {
                paused = false
                if (clamped > 0) index = clamped - 1 else replayTick++
            },
            onJump = { target ->
                paused = false
                val nextIndex = target.coerceIn(0, list.lastIndex)
                if (nextIndex == clamped) replayTick++ else index = nextIndex
            },
            onStop = onDone,
            paused = paused,
            preparing = preparing,
        )
    }
}

private const val BREATH_MS = 350L
private const val NOTICE_MS = 15_000L
