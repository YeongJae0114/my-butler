package com.mybutler.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime

/** Alex in the middle and a few words: beside each other in landscape, below each other in portrait. */
@Composable
fun TalkFrame(
    header: @Composable () -> Unit, core: @Composable () -> Unit, body: @Composable () -> Unit, footer: @Composable () -> Unit,
    top: Dp = if (wide) 8.dp else 16.dp,
) {
    val base = Modifier.fillMaxSize().background(Color.Black)
    if (wide) {
        Row(base.safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = top, bottom = 20.dp)) {
            Box(Modifier.weight(0.45f).fillMaxHeight().padding(top = 20.dp - top), Alignment.Center) { core() }
            Column(Modifier.weight(0.55f).fillMaxHeight(), Arrangement.SpaceBetween) { header(); body(); footer() }
        }
    } else {
        Column(base.safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = top, bottom = 24.dp)) {
            header()
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { core() }
            body()
            footer()
        }
    }
}

/**
 * One moment of a conversation, or a notice why there is none.
 * @property code the label is an English code such as OFFLINE rather than a sentence
 * @property title may hold a line break, used in portrait only
 * @property calm a second line that reassures, brighter than [detail]
 * @property seconds counts down to the clock while Alex waits for an answer
 */
data class Talk(
    val core: Core, val label: String, val title: String, val detail: String? = null, val calm: String? = null,
    val code: Boolean = false, val typing: Boolean = false, val seconds: Int? = null, val buttons: List<String> = listOf("끝내기"),
)

private const val CALM = "알람은 그대로 울려요."

val OFFLINE = Talk(Core.Silent, "Offline", "지금은\n대답하기 어려워요", "인터넷이 끊겼어요.", CALM, code = true, buttons = listOf("시계로", "다시 해보기"))
val DAILY_LIMIT = Talk(Core.Silent, "Daily 50/50", "오늘은 여기까지\n답할 수 있어요", "내일 다시 불러 주세요.", CALM, code = true, buttons = listOf("시계로"))
fun monthlyLimit(now: ZonedDateTime) = Talk(
    Core.Silent, "Budget 3,000 KRW", "이번 달 대화를\n모두 썼어요", "${now.plusMonths(1).monthValue}월 1일부터 다시 답해 드릴게요.", CALM, code = true, buttons = listOf("시계로"),
)
val NO_MICROPHONE = Talk(Core.Silent, "Mic off", "마이크를 쓸 수 없어\n듣지 못해요", "허용해 주시면 말로 물어보실 수 있어요.", CALM, code = true, buttons = listOf("시계로", "허용하기"))

/** Not in the design: without a server there is nobody to ask. */
val NOT_CONNECTED = Talk(Core.Silent, "Not connected", "서버에 연결해야\n대화할 수 있어요", "주소와 토큰을 한 번만 넣으면 돼요.", CALM, code = true, buttons = listOf("시계로", "서버 연결"))

/** How a conversation starts, and how it goes on after an answer or the briefing. */
val ASK = Talk(Core.Listening, "듣고 있어요", "무엇이\n궁금하세요?", "“시장 어때?”처럼 물어보세요.")
val MORE = Talk(Core.Listening, "듣고 있어요", "더 궁금한 점이\n있으신가요?", "“왜 올랐어?”처럼 물어보세요.", buttons = listOf("괜찮아요"))

/** @param onButton called with the position of the pressed button; the last one is the main one */
@Composable
fun TalkScreen(
    talk: Talk,
    next: ZonedDateTime?,
    now: ZonedDateTime,
    onAlarms: () -> Unit,
    level: Float = 0f,
    quickPrompts: List<String> = emptyList(),
    onPrompt: (String) -> Unit = {},
    onButton: (Int) -> Unit,
) {
    val lying = wide
    val haptic = LocalHapticFeedback.current
    val buttons = @Composable { modifier: Modifier ->
        talk.buttons.forEachIndexed { index, label ->
            PressButton(label, modifier, primary = talk.code && index == talk.buttons.lastIndex) { onButton(index) }
        }
    }
    val chips = @Composable {
        if (talk.core == Core.Listening && quickPrompts.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp),
                Arrangement.spacedBy(8.dp),
            ) {
                quickPrompts.forEach { prompt ->
                    val shape = RoundedCornerShape(18.dp)
                    Box(
                        Modifier.clip(shape).background(Tone.surface).border(1.dp, Tone.lineStrong, shape)
                            .clickable(role = Role.Button) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPrompt(prompt)
                            }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        Alignment.Center,
                    ) {
                        Text(prompt, style = Type.note, color = Tone.text, maxLines = 1)
                    }
                }
            }
        }
    }
    TalkFrame(
        header = {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (talk.code) Label(talk.label) else Text(talk.label, color = Tone.secondary, style = Type.strong)
                AlarmBadge(next, now, onClick = onAlarms)
            }
        },
        core = { AlexCore(talk.core, level = level) },
        body = {
            Column(Modifier.fillMaxWidth().padding(bottom = if (lying) 0.dp else if (talk.seconds != null) 20.dp else 32.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (lying) talk.title.replace('\n', ' ') else talk.title, style = Type.title)
                    if (talk.typing) Spacer(Modifier.padding(start = 6.dp).size(2.dp, 28.dp).background(Tone.signal))
                }
                if (talk.detail != null) Text(mixed(talk.detail), Modifier.padding(top = 12.dp), style = Type.body)
                if (talk.calm != null && next != null) Text(talk.calm, style = Type.strong)
            }
        },
        footer = {
            val waiting = @Composable { modifier: Modifier ->
                Row(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    if (talk.seconds != null) {
                        Text(clockText(0, talk.seconds), style = Type.data)
                        Text("말씀이 없으면 시계로 돌아가요", style = Type.note)
                    }
                }
            }
            Column(Modifier.fillMaxWidth()) {
                chips()
                if (lying) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { waiting(Modifier.weight(1f)); buttons(Modifier) }
                } else {
                    if (talk.seconds != null) waiting(Modifier.padding(bottom = 12.dp))
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { buttons(Modifier.weight(1f)) }
                }
            }
        },
    )
}

/** The first thing the user ever sees. */
@Composable
fun WelcomeScreen(checks: List<SetupCheck>, onStart: () -> Unit) = TalkFrame(
    header = { Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Label("Setup ${checks.count { it.done }}/${checks.size}") } },
    core = { AlexCore(Core.Speaking) },
    body = {
        Column(Modifier.padding(bottom = if (wide) 0.dp else 48.dp)) {
            Text("안녕하세요,\nAlex입니다", style = Type.title)
            Text("확실히 깨워드리려면\n폰 설정 ${countText(checks.size)}를 먼저 확인해야 해요.", Modifier.padding(top = 8.dp), style = Type.body)
        }
    },
    footer = { PressButton("확인 시작하기", Modifier.fillMaxWidth(), primary = true, onClick = onStart) },
)

/** What to look at while Alex speaks: always exactly one thing. */
sealed interface Focus {
    companion object
}

data class MarketFocus(val basis: String, val quotes: List<Quote>) : Focus

data class Candle(val open: Float, val high: Float, val low: Float, val close: Float)

/** @property rows a label and its value, as the server words them */
data class WeatherFocus(val basis: String, val rows: List<Pair<String, String>>, val source: String) : Focus

/** @property candles one per trading day, oldest first; [from] and [to] name the first and last day */
data class StockFocus(
    val name: String, val price: String, val change: Float, val candles: List<Candle>, val from: String, val to: String, val basis: String,
) : Focus

data class NewsFocus(val title: String, val body: String, val source: String, val age: String, val quote: Quote? = null) : Focus

/** Part [step] of [steps] of the briefing, counting from 0. */
@Composable
fun BriefingScreen(
    step: Int,
    steps: Int,
    time: String,
    caption: String,
    focus: Focus?,
    onPause: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    paused: Boolean = false,
    onPrev: () -> Unit = {},
    onJump: (Int) -> Unit = {},
    preparing: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val progress = @Composable {
        Row(Modifier.fillMaxWidth().semantics { contentDescription = "브리핑 ${steps}개 중 ${step + 1}번째" }, Arrangement.spacedBy(4.dp)) {
            repeat(steps) { idx ->
                Box(
                    Modifier.weight(1f).height(20.dp)
                        .clickable(interactionSource = null, indication = null, onClickLabel = "${idx + 1}번째 파트로 이동") {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onJump(idx)
                        },
                    Alignment.Center,
                ) {
                    Spacer(Modifier.fillMaxWidth().height(3.dp).background(if (idx < step) Tone.muted else if (idx == step) Tone.text else Tone.lineStrong))
                }
            }
        }
    }
    val controls = @Composable {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            AlexCore(if (paused) Core.Waiting else if (preparing) Core.Thinking else Core.Speaking, 0.7f)
            Spacer(Modifier.weight(1f))
            IconButton(R.drawable.ic_prev, "이전으로") {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPrev()
            }
            if (paused) IconButton(R.drawable.ic_play, "이어서 듣기", onPause) else IconButton(R.drawable.ic_pause, "잠시 멈추기", onPause)
            IconButton(R.drawable.ic_skip, "다음으로") {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onSkip()
            }
        }
    }
    val base = Modifier.fillMaxSize().background(Color.Black)
    if (wide) {
        Column(base.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp), Arrangement.spacedBy(12.dp)) {
            progress()
            Split(
                Modifier.weight(1f),
                left = { controls(); Text(caption, style = Type.title); SlideToStop("밀어서 끄기", Modifier.fillMaxWidth(), onStop = onStop) },
                right = { if (focus != null) FocusWide(focus, time) else Label(time, color = Tone.text) },
            )
        }
    } else {
        Column(base.safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp)) {
            progress()
            Box(Modifier.padding(top = 12.dp, bottom = 16.dp).height(100.dp), Alignment.Center) { controls() }
            Label(time, color = Tone.text)
            Text(caption, Modifier.padding(top = 8.dp), style = Type.title)
            Box(Modifier.weight(1f), Alignment.Center) { if (focus != null) FocusTall(focus) }
            SlideToStop("밀어서 끄기", Modifier.fillMaxWidth(), onStop = onStop)
        }
    }
}

@Composable
fun AnswerScreen(
    question: String,
    answer: String,
    focus: Focus?,
    onQuiet: () -> Unit,
    onEnd: () -> Unit,
    onReplay: () -> Unit = {},
) {
    val words = @Composable { modifier: Modifier ->
        Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text("“$question”", style = Type.body)
            Text(answer, Modifier.padding(top = 8.dp), style = Type.title)
        }
    }
    val buttons = @Composable {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            IconButton(R.drawable.ic_replay, "다시 듣기", onReplay)
            PressButton("그만 듣기", Modifier.weight(1f), onClick = onQuiet)
            PressButton("끝내기", Modifier.weight(1f), onClick = onEnd)
        }
    }
    val base = Modifier.fillMaxSize().background(Color.Black)
    if (wide) {
        Split(
            base.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp),
            left = {
                Box(Modifier.clickable(interactionSource = null, indication = null, onClickLabel = "다음 질문하기", onClick = onQuiet)) {
                    AlexCore(Core.Speaking, 0.7f)
                }
                words(Modifier.weight(1f, fill = false).padding(vertical = 8.dp))
                buttons()
            },
            right = { if (focus != null) FocusWide(focus, null) },
        )
    } else {
        Column(base.safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Box(Modifier.clickable(interactionSource = null, indication = null, onClickLabel = "다음 질문하기", onClick = onQuiet)) {
                    AlexCore(Core.Speaking, 0.7f)
                }
                Text("말하고 있어요", color = Tone.secondary, style = Type.strong)
            }
            words(Modifier.weight(if (focus != null) 0.45f else 1f))
            if (focus != null) {
                Box(Modifier.weight(0.55f).padding(vertical = 8.dp), Alignment.Center) { FocusTall(focus) }
            }
            buttons()
        }
    }
}

/** Fills the right half from top to bottom. */
@Composable
private fun FocusWide(focus: Focus, time: String?) {
    val top = @Composable { left: String, right: String? ->
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Label(left)
            if (right != null) Text(mixed(right), style = Type.note) else if (time != null) Label(time, color = Tone.text)
        }
    }
    when (focus) {
        is MarketFocus -> {
            top("Market", null)
            QuoteTable(Market("", focus.basis, focus.quotes))
            Spacer(Modifier)
        }
        is WeatherFocus -> {
            top("Weather", null)
            WeatherTable(focus)
            Text(focus.source, style = Type.note)
        }
        is StockFocus -> {
            top(focus.name, null)
            Price(focus)
            DailyChart(focus, Modifier.fillMaxWidth().height(150.dp))
            Axis(focus)
        }
        is NewsFocus -> {
            top("News", focus.age)
            Story(focus)
            Source(focus)
        }
    }
}

@Composable
private fun FocusTall(focus: Focus) {
    when (focus) {
        is MarketFocus -> QuoteTable(Market("", focus.basis, focus.quotes))
        is WeatherFocus -> Column(Modifier.fillMaxWidth()) {
            WeatherTable(focus)
            Gap(12.dp)
            Text(focus.source, style = Type.note)
        }
        is StockFocus -> Column(Modifier.fillMaxWidth()) {
            Label(focus.name)
            Gap(6.dp)
            Price(focus)
            Gap(16.dp)
            DailyChart(focus, Modifier.fillMaxWidth().weight(1f, fill = false).height(170.dp))
            Gap(16.dp)
            Axis(focus)
        }
        is NewsFocus -> Column(Modifier.fillMaxWidth().lineAbove().padding(top = 17.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Label("News")
                Text(mixed(focus.age), style = Type.note)
            }
            Story(focus)
            Gap(12.dp)
            Source(focus)
        }
    }
}

@Composable
private fun WeatherTable(weather: WeatherFocus) = Column(Modifier.fillMaxWidth()) {
    Text(mixed(weather.basis), Modifier.padding(bottom = 10.dp), style = Type.note)
    weather.rows.forEach { (label, value) ->
        Row(Modifier.fillMaxWidth().lineAbove().heightIn(min = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = Type.body)
            Text(mixed(value), color = Tone.text, style = Type.strong)
        }
    }
}

@Composable
private fun Price(stock: StockFocus) = Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Text(stock.price, style = Type.price)
    Change(stock.change, Type.data)
}

@Composable
private fun Axis(stock: StockFocus) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Label(stock.from)
    Text(mixed(stock.basis), Modifier.weight(1f), textAlign = TextAlign.Center, style = Type.note, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Label(stock.to)
}

@Composable
private fun Story(news: NewsFocus) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    Text(news.title, style = Type.headline)
    Text(news.body, style = Type.body)
}

@Composable
private fun Source(news: NewsFocus) = Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text(news.source, style = Type.note)
    if (news.quote != null) QuoteInline(news.quote)
}

/** Daily candles, red for a day that closed higher than it opened and blue for a lower one, as Korean charts are. */
@Composable
private fun DailyChart(stock: StockFocus, modifier: Modifier) {
    if (stock.candles.isEmpty()) {
        Box(modifier, Alignment.Center) { Text("일봉을 가져오지 못했어요", style = Type.note) }
        return
    }
    Canvas(modifier.semantics { contentDescription = "${stock.name} 일봉 차트, ${stock.from}부터 ${stock.to}까지" }) {
        val low = stock.candles.minOf { it.low }
        val span = (stock.candles.maxOf { it.high } - low).coerceAtLeast(0.01f)
        val y = { price: Float -> size.height * (0.96f - 0.92f * (price - low) / span) }
        val cell = size.width / stock.candles.size
        val body = minOf(cell * 0.6f, 12.dp.toPx())
        stock.candles.forEachIndexed { index, day ->
            val x = cell * (index + 0.5f)
            val color = if (day.close > day.open) Tone.up else if (day.close < day.open) Tone.down else Tone.secondary
            drawLine(color, Offset(x, y(day.high)), Offset(x, y(day.low)), 1.dp.toPx())
            val top = y(maxOf(day.open, day.close))
            drawRect(color, Offset(x - body / 2, top), Size(body, (y(minOf(day.open, day.close)) - top).coerceAtLeast(1.dp.toPx())))
        }
    }
}
