package com.mybutler.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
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
val MONTHLY_LIMIT = Talk(Core.Silent, "Budget 3,000 KRW", "이번 달 대화를\n모두 썼어요", "1월 1일부터 다시 답해 드릴게요.", CALM, code = true, buttons = listOf("시계로"))
val NO_MICROPHONE = Talk(Core.Silent, "Mic off", "마이크를 쓸 수 없어\n듣지 못해요", "허용해 주시면 말로 물어보실 수 있어요.", CALM, code = true, buttons = listOf("시계로", "허용하기"))

/** Not in the design: shown until conversation is connected, in the design's own notice layout. */
val NOT_YET = Talk(Core.Silent, "Not connected", "아직은\n대화할 수 없어요", "음성 대화는 준비하고 있어요.", CALM, code = true, buttons = listOf("서버 연결", "시계로"))

/** @param onButton called with the position of the pressed button; the last one is the main one */
@Composable
fun TalkScreen(talk: Talk, next: ZonedDateTime?, now: ZonedDateTime, onAlarms: () -> Unit, onButton: (Int) -> Unit) {
    val lying = wide
    val buttons = @Composable { modifier: Modifier ->
        talk.buttons.forEachIndexed { index, label ->
            PressButton(label, modifier, primary = talk.code && index == talk.buttons.lastIndex) { onButton(index) }
        }
    }
    TalkFrame(
        header = {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                if (talk.code) Label(talk.label) else Text(talk.label, color = Tone.secondary, style = Type.strong)
                AlarmBadge(next, now, onClick = onAlarms)
            }
        },
        core = { AlexCore(talk.core) },
        body = {
            Column(Modifier.fillMaxWidth().padding(bottom = if (lying) 0.dp else if (talk.seconds != null) 32.dp else 48.dp)) {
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
            if (lying) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { waiting(Modifier.weight(1f)); buttons(Modifier) }
            } else {
                if (talk.seconds != null) waiting(Modifier.padding(bottom = 16.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { buttons(Modifier.weight(1f)) }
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
sealed interface Focus

data class MarketFocus(val basis: String, val quotes: List<Quote>) : Focus

/** @property points prices through the day, oldest first */
data class StockFocus(
    val name: String, val price: String, val change: Float, val points: List<Float>, val previousClose: Float, val from: String, val to: String, val basis: String,
) : Focus

data class NewsFocus(val title: String, val body: String, val source: String, val age: String, val quote: Quote? = null) : Focus

/** One of the briefing's five parts, [step] counting from 0. */
@Composable
fun BriefingScreen(step: Int, time: String, caption: String, focus: Focus, onPause: () -> Unit, onSkip: () -> Unit, onStop: () -> Unit) {
    val progress = @Composable {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "브리핑 5개 중 ${step + 1}번째" }, Arrangement.spacedBy(4.dp)) {
            repeat(5) { Spacer(Modifier.weight(1f).height(2.dp).background(if (it < step) Tone.muted else if (it == step) Tone.text else Tone.lineStrong)) }
        }
    }
    val controls = @Composable {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            AlexCore(Core.Speaking, 0.7f)
            Spacer(Modifier.weight(1f))
            IconButton(R.drawable.ic_pause, "잠시 멈추기", onPause)
            IconButton(R.drawable.ic_skip, "다음으로", onSkip)
        }
    }
    val base = Modifier.fillMaxSize().background(Color.Black)
    if (wide) {
        Column(base.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp), Arrangement.spacedBy(18.dp)) {
            progress()
            Split(
                Modifier.weight(1f),
                left = { controls(); Text(caption, style = Type.title); SlideToStop("밀어서 끄기", Modifier.fillMaxWidth(), onStop = onStop) },
                right = { FocusWide(focus, time) },
            )
        }
    } else {
        Column(base.safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp)) {
            progress()
            Box(Modifier.padding(top = 20.dp, bottom = 20.dp).height(100.dp), Alignment.Center) { controls() }
            Label(time, color = Tone.text)
            Text(caption, Modifier.padding(top = 8.dp), style = Type.title)
            Box(Modifier.weight(1f), Alignment.Center) { FocusTall(focus) }
            SlideToStop("밀어서 끄기", Modifier.fillMaxWidth(), onStop = onStop)
        }
    }
}

@Composable
fun AnswerScreen(question: String, answer: String, focus: Focus, onQuiet: () -> Unit, onEnd: () -> Unit) {
    val words = @Composable {
        Column(Modifier.fillMaxWidth()) {
            Text("“$question”", style = Type.body)
            Text(answer, Modifier.padding(top = 8.dp), style = Type.title)
        }
    }
    val buttons = @Composable {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            PressButton("그만 듣기", Modifier.weight(1f), onClick = onQuiet)
            PressButton("끝내기", Modifier.weight(1f), onClick = onEnd)
        }
    }
    val base = Modifier.fillMaxSize().background(Color.Black)
    if (wide) {
        Split(
            base.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 20.dp),
            left = { AlexCore(Core.Speaking, 0.7f); words(); buttons() },
            right = { FocusWide(focus, null) },
        )
    } else {
        Column(base.safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                AlexCore(Core.Speaking, 0.7f)
                Text("말하고 있어요", color = Tone.secondary, style = Type.strong)
            }
            words()
            Box(Modifier.weight(1f), Alignment.Center) { FocusTall(focus) }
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
        is StockFocus -> {
            top(focus.name, null)
            Price(focus)
            DayChart(focus, Modifier.fillMaxWidth().height(150.dp))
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
        is StockFocus -> Column(Modifier.fillMaxWidth()) {
            Label(focus.name)
            Gap(6.dp)
            Price(focus)
            Gap(16.dp)
            DayChart(focus, Modifier.fillMaxWidth().weight(1f, fill = false).height(170.dp))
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

/** The day's price as one line against yesterday's close. */
@Composable
private fun DayChart(stock: StockFocus, modifier: Modifier) {
    val color = if (stock.change < 0) Tone.down else Tone.up
    val measurer = rememberTextMeasurer()
    val close = measurer.measure(mixed("전날 종가 %.2f".format(stock.previousClose)), Type.note)
    Canvas(modifier.semantics { contentDescription = "${stock.name} 하루 흐름, 지금 ${stock.price}" }) {
        val low = minOf(stock.points.min(), stock.previousClose)
        val span = (maxOf(stock.points.max(), stock.previousClose) - low).coerceAtLeast(0.01f)
        val y = { price: Float -> size.height * (0.87f - 0.74f * (price - low) / span) }
        val right = size.width - 12.dp.toPx()
        val line = Path()
        stock.points.forEachIndexed { index, price ->
            val x = right * index / (stock.points.size - 1).coerceAtLeast(1)
            if (index == 0) line.moveTo(x, y(price)) else line.lineTo(x, y(price))
        }
        val area = Path().apply { addPath(line); lineTo(right, size.height); lineTo(0f, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent), y(low + span), size.height))
        val base = y(stock.previousClose)
        drawLine(Tone.secondary, Offset(0f, base), Offset(size.width, base), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())))
        drawPath(line, color, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        val end = Offset(right, y(stock.points.last()))
        drawCircle(color.copy(alpha = 0.4f), 9.dp.toPx(), end, style = Stroke(1.dp.toPx()))
        drawCircle(color, 3.5.dp.toPx(), end)
        // On the side of the line the price is not on.
        val label = if (stock.change < 0) base - close.size.height - 4.dp.toPx() else base + 4.dp.toPx()
        drawText(close, topLeft = Offset(size.width - close.size.width, label))
    }
}
