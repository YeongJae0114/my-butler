package com.mybutler.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.time.ZonedDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** @property state ANSWERED, DAILY_LIMIT, MONTHLY_LIMIT or UNAVAILABLE; only the first comes with an [answer] */
data class Reply(val state: String, val answer: String?, val focus: Focus?) {
    companion object {
        fun fromJson(text: String, now: ZonedDateTime): Reply {
            val json = JSONObject(text)
            return Reply(
                json.getString("state"), if (json.isNull("answer")) null else json.getString("answer"),
                if (json.isNull("focus")) null else Focus.fromJson(json.getJSONObject("focus"), now),
            )
        }
    }
}

data class Exchange(val question: String, val answer: String)

/** The question with the last exchanges, so that "왜 올랐어?" can be understood. */
fun questionJson(question: String, previous: List<Exchange>): String = JSONObject()
    .put("question", question.take(300))
    .put("previous", JSONArray(previous.takeLast(4).map { JSONObject().put("question", it.question.take(300)).put("answer", it.answer.take(600)) }))
    .toString()

/** True when the user asked to play the full briefing aloud. */
fun isBriefingCommand(text: String): Boolean {
    val clean = text.replace("\\s+".toRegex(), "")
    return "브리핑" in clean && ("해줘" in clean || "들려줘" in clean || "시작" in clean || "틀어줘" in clean || clean == "오늘브리핑" || clean == "아침브리핑")
}

fun mayListen(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private const val PATIENCE_S = 12
private const val SLOW_MS = 8_000L
private const val NOTICE_MS = 15_000L

private const val LISTENING = "듣고 있어요"
private const val THINKING = "찾아보고 있어요"
private val QUICK_PROMPTS = listOf("오늘 브리핑", "오늘 날씨", "내 종목 어때", "미국 증시")
private val UNCLEAR = Talk(Core.Listening, LISTENING, "잘 못 들었어요.\n다시 말씀해 주시겠어요?")
private val SLOW = Talk(Core.Thinking, THINKING, "조금 더\n걸리고 있어요", "찾는 대로 말씀드릴게요.")
private val NO_ANSWER = Talk(Core.Silent, "No answer", "지금은\n대답하기 어려워요", "잠시 뒤 다시 물어봐 주세요.", "알람은 그대로 울려요.", code = true, buttons = listOf("시계로", "다시 해보기"))
private val NO_RECOGNITION = Talk(Core.Silent, "Speech off", "이 폰에서는\n말을 알아듣지 못해요", "Google 앱의 음성 인식과 한국어 설정을 확인해 주세요.", "알람은 그대로 울려요.", code = true, buttons = listOf("시계로", "다시 해보기"))

private sealed interface Moment {
    data class Saying(val talk: Talk) : Moment
    data class Answering(val question: String, val reply: Reply) : Moment
}

/** Listens, asks the server, says the answer and listens again, until nobody speaks for twelve seconds. */
@Composable
fun Conversation(
    opening: Talk,
    next: ZonedDateTime?,
    now: ZonedDateTime,
    onAlarms: () -> Unit,
    onDone: () -> Unit,
    onBriefing: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val speaker = remember { Speaker(context, scope) }
    DisposableEffect(Unit) { onDispose { speaker.close() } }
    var moment by remember { mutableStateOf<Moment>(Moment.Saying(if (mayListen(context)) opening else NO_MICROPHONE)) }
    var voiceLevel by remember { mutableFloatStateOf(0f) }
    var round by remember { mutableIntStateOf(0) }
    var speaking by remember { mutableStateOf<Job?>(null) }
    var replayRequested by remember { mutableStateOf(false) }
    var pendingPrompt by remember { mutableStateOf<CompletableDeferred<String>?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) round++
        // Refused for good: Android no longer asks, only its settings page can change that.
        else if (activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false) {
            openSettings(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
    }

    LaunchedEffect(round) {
        if (!mayListen(context)) {
            moment = Moment.Saying(NO_MICROPHONE)
            return@LaunchedEffect
        }
        val said = mutableListOf<Exchange>()
        val notice = { talk: Talk -> moment = Moment.Saying(talk) }
        var talk = if (round == 0) opening else ASK
        while (true) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val tapped = CompletableDeferred<String>()
            pendingPrompt = tapped
            val heard = hearOrPrompt(context, talk, notice, { voiceLevel = it }, tapped)
            pendingPrompt = null
            voiceLevel = 0f
            val question = when (heard) {
                is Heard.Words -> heard.text
                is Heard.Unclear -> { talk = UNCLEAR; continue }
                is Heard.Silence -> { onDone(); return@LaunchedEffect }
                is Heard.Failed -> {
                    notice(if (heard.reason == SpeechRecognizer.ERROR_NETWORK || heard.reason == SpeechRecognizer.ERROR_NETWORK_TIMEOUT) OFFLINE else NO_RECOGNITION)
                    break
                }
            }
            if (isBriefingCommand(question)) {
                onBriefing()
                return@LaunchedEffect
            }
            notice(Talk(Core.Thinking, THINKING, question))
            val reply = coroutineScope {
                val slow = launch { delay(SLOW_MS); notice(SLOW) }
                Server.ask(question, said, now).also { slow.cancel() }
            }
            val answer = reply?.answer
            if (reply == null || answer == null) {
                notice(when (reply?.state) { null -> OFFLINE; "DAILY_LIMIT" -> DAILY_LIMIT; "MONTHLY_LIMIT" -> monthlyLimit(now); else -> NO_ANSWER })
                break
            }
            said += Exchange(question, answer)
            HistoryStore.record(question, answer, ZonedDateTime.now())
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            moment = Moment.Answering(question, reply)
            // In a job of its own, so that "그만 듣기" ends the voice and "다시 듣기" replays without leaving the answer.
            var keepAnswering = true
            while (keepAnswering) {
                replayRequested = false
                coroutineScope {
                    speaking = launch { if (!speaker.speak(answer)) delay(3_000L + answer.length * 120L) }
                }
                keepAnswering = replayRequested
            }
            talk = MORE
        }
        delay(NOTICE_MS)
        onDone()
    }
    // Nobody should be listened to by an app they have left. Asking for the permission only pauses it.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onDone() }

    when (val shown = moment) {
        is Moment.Answering -> AnswerScreen(
            shown.question,
            shown.reply.answer.orEmpty(),
            shown.reply.focus,
            onQuiet = {
                replayRequested = false
                speaking?.cancel()
            },
            onReplay = {
                replayRequested = true
                speaking?.cancel()
            },
            onEnd = onDone,
        )
        is Moment.Saying -> TalkScreen(
            shown.talk,
            next,
            now,
            onAlarms,
            level = voiceLevel,
            quickPrompts = if (mayListen(context)) QUICK_PROMPTS else emptyList(),
            onPrompt = { prompt -> pendingPrompt?.complete(prompt) },
        ) { button ->
            when {
                button == 0 -> onDone()
                shown.talk == NO_MICROPHONE -> permission.launch(Manifest.permission.RECORD_AUDIO)
                else -> round++
            }
        }
    }
}

/** Races voice recognition against one-tap quick prompts so the owner can also ask silently. */
private suspend fun hearOrPrompt(
    context: Context,
    talk: Talk,
    show: (Talk) -> Unit,
    onLevel: (Float) -> Unit,
    prompted: CompletableDeferred<String>,
): Heard = coroutineScope {
    val result = CompletableDeferred<Heard>()
    val voiceJob = launch {
        val heard = hear(context, talk, show, onLevel)
        result.complete(heard)
    }
    val tapJob = launch {
        val chosen = prompted.await()
        voiceJob.cancel()
        result.complete(Heard.Words(chosen))
    }
    result.await().also {
        voiceJob.cancel()
        tapJob.cancel()
    }
}

/** Android gives up after a few silent seconds; ask it again until [PATIENCE_S] have passed without a word. */
private suspend fun hear(context: Context, talk: Talk, show: (Talk) -> Unit, onLevel: (Float) -> Unit): Heard = coroutineScope {
    var left = PATIENCE_S
    var words: String? = null
    val draw = { show(words?.let { Talk(Core.Listening, LISTENING, it, typing = true) } ?: talk.copy(seconds = left)) }
    draw()
    val clock = launch {
        while (left > 0) {
            delay(1_000)
            left--
            draw()
        }
    }
    var heard: Heard
    do {
        heard = listen(context, { words = it; draw() }, onLevel)
        // An "unclear" without a single word was only noise.
        if (heard is Heard.Unclear && words == null) heard = Heard.Silence
        val again = heard is Heard.Silence && left > 0
        if (again) delay(300)
    } while (again)
    clock.cancel()
    heard
}
