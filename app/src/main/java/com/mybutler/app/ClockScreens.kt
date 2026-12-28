package com.mybutler.app

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** @property change today's change in percent; null when it is not known */
data class Quote(val name: String, val price: String, val change: Float?)

/**
 * What the clock knows about the markets.
 * @property state the short English label, empty when unknown
 * @property basis which moment the prices are from
 */
data class Market(val state: String, val basis: String, val quotes: List<Quote>, val weather: String? = null)

/** Until the server has answered there are no numbers to show. */
val NO_MARKET = Market("", "시황을 가져오지 못했어요", listOf("KOSPI", "NASDAQ", "USD/KRW", "NVDA").map { Quote(it, "—", null) })

/** The clock, day and night. At night tapping anywhere wakes the display; by day only explicit action buttons open listening or briefing. */
@Composable
fun IdleScreen(
    now: ZonedDateTime,
    next: ZonedDateTime?,
    night: Boolean,
    market: Market,
    problem: SetupCheck?,
    onPress: () -> Unit,
    onAlarms: () -> Unit,
    onFix: (SetupCheck) -> Unit,
    connected: Boolean = false,
    onBriefing: () -> Unit = {},
    onHistory: () -> Unit = {},
    onSettings: () -> Unit = {},
    onRefreshMarket: () -> Unit = {},
) {
    val (x, y) = pixelShift(now.hour * 60 + now.minute)
    val haptic = LocalHapticFeedback.current
    val figures by animateColorAsState(if (night) Tone.dim else Tone.text, tween(800), label = "figures")
    val details by animateFloatAsState(if (night) 0f else 1f, tween(800), label = "details")
    // At night the lines around the clock stay in place, only unseen, so that the figures do not move.
    val shown = Modifier.alpha(details).then(if (night) Modifier.clearAndSetSemantics {} else Modifier)
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .then(
                if (night) Modifier.clickable(interactionSource = null, indication = null, onClickLabel = "화면 밝히기", onClick = onPress)
                else Modifier,
            )
            .safeDrawingPadding().offset(x.dp, y.dp)
            .padding(start = 24.dp, end = 24.dp, top = if (wide) 8.dp else 16.dp, bottom = if (wide) 8.dp else 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(shown.weight(1f), Arrangement.spacedBy(2.dp)) {
                Row(Modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    val date = stampText(now.toLocalDate())
                    Label(if (wide && problem == null && market.state.isNotEmpty()) "$date · ${market.state}" else date)
                    if (wide && market.weather != null) {
                        Text(mixed(market.weather), style = Type.note, color = Tone.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (!wide && market.weather != null) {
                    Text(mixed(market.weather), style = Type.note, color = Tone.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (wide && problem == null) {
                    Text(mixed(market.basis), style = Type.note, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                if (!night && wide) {
                    ClockActionPill("묻기", onClick = onPress)
                    if (connected) ClockActionPill("브리핑", onClick = onBriefing)
                }
                if (!night && connected) {
                    ClockIconPill(R.drawable.ic_history, "브리핑·대화 기록", onClick = onHistory)
                }
                if (!night) {
                    ClockIconPill(R.drawable.ic_settings, "설정", onClick = onSettings)
                }
                AlarmBadge(next, now, if (night) Tone.dim else Tone.text, if (night) null else onAlarms)
            }
        }
        BigClock(now, Modifier.weight(1f).fillMaxWidth(), night, figures, if (night) FontWeight.Light else FontWeight.Normal)
        if (!wide) {
            Row(
                shown.fillMaxWidth().padding(bottom = 14.dp),
                Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                Alignment.CenterVertically,
            ) {
                if (connected) {
                    ClockPrimaryPill(label = "브리핑 듣기", enabled = !night, onClick = onBriefing)
                }
                AskAlexPill(enabled = !night, onClick = onPress)
            }
        }
        Box(
            shown.then(
                if (!night && problem == null && connected) {
                    Modifier.clickable(interactionSource = null, indication = null, onClickLabel = "시황 새로고침") {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRefreshMarket()
                    }
                } else {
                    Modifier
                },
            ),
        ) {
            when {
                problem != null -> Problem(problem, enabled = !night) { onFix(problem) }
                wide -> QuoteStrip(market.quotes)
                else -> QuoteTable(market)
            }
        }
    }
}

@Composable
private fun ClockPrimaryPill(label: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.heightIn(min = 42.dp)
            .background(Tone.surface, shape)
            .border(1.dp, Tone.lineStrong, shape)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Text(label, style = Type.strong, color = Tone.text, maxLines = 1)
    }
}

@Composable
private fun AskAlexPill(enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier.heightIn(min = 42.dp)
            .background(Tone.surface, shape)
            .border(1.dp, Tone.lineStrong, shape)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClickLabel = "Alex에게 묻기", onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_mic), null, Modifier.size(15.dp))
        Text("Alex에게 묻기", style = Type.strong, color = Tone.text, maxLines = 1)
    }
}

@Composable
private fun ClockActionPill(label: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        Box(
            Modifier.heightIn(min = 24.dp).border(1.dp, Tone.lineStrong, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp),
            Alignment.Center,
        ) {
            Text(label, color = Tone.text, style = Type.note, maxLines = 1)
        }
    }
}

@Composable
private fun ClockIconPill(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp, 48.dp).clickable(role = Role.Button, onClickLabel = label, onClick = onClick), Alignment.Center) {
        Box(
            Modifier.size(28.dp).border(1.dp, Tone.lineStrong, RoundedCornerShape(14.dp)),
            Alignment.Center,
        ) {
            Image(painterResource(icon), label, Modifier.size(14.dp))
        }
    }
}

/** One thing to fix on the phone, in place of the prices. */
@Composable
private fun Problem(check: SetupCheck, enabled: Boolean, onFix: () -> Unit) {
    val press = { if (enabled) onFix() }
    if (wide) {
        Row(Modifier.fillMaxWidth().lineAbove(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(check.problem, style = Type.strong, maxLines = 1)
            Text(check.detail, Modifier.weight(1f), style = Type.note, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box(Modifier.clickable(role = Role.Button, onClick = press).heightIn(min = 48.dp).padding(start = 16.dp), Alignment.Center) {
                Text("설정 열기", style = Type.strong)
            }
        }
    } else {
        Column(Modifier.fillMaxWidth().lineAbove().padding(top = 17.dp, bottom = 4.dp)) {
            Text(check.problem, style = Type.strong)
            Text(check.detail, Modifier.padding(top = 4.dp, bottom = 16.dp), style = Type.body)
            PressButton("설정 열기", Modifier.fillMaxWidth(), primary = true, onClick = press)
        }
    }
}

@Composable
private fun QuoteStrip(quotes: List<Quote>) {
    BoxWithConstraints(Modifier.fillMaxWidth().lineAbove()) {
        // Four fit on the design's 732 dp; a narrower phone or a larger font gets three.
        val fit = if (maxWidth / LocalDensity.current.fontScale < 690.dp) 3 else 4
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            quotes.take(fit).forEachIndexed { index, quote ->
                if (index > 0) Spacer(Modifier.size(1.dp, 12.dp).background(Tone.lineStrong))
                QuoteInline(quote)
            }
        }
    }
}

@Composable
fun QuoteInline(quote: Quote) = Row(Modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
    Text(quote.name, color = Tone.secondary, style = Type.ticker, maxLines = 1)
    Text(quote.price, style = Type.ticker, maxLines = 1)
    if (quote.change != null) Change(quote.change, Type.ticker, 4.dp)
    // A price without today's change is an old one.
    else if (quote.price != "—") Text("—", color = Tone.secondary, style = Type.ticker)
}

/** The prices one below the other, with the moment they are from. */
@Composable
fun QuoteTable(market: Market) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val labelled = market.state.isNotEmpty()
            if (labelled) Label(market.state)
            Text(
                mixed(market.basis), Modifier.weight(1f), textAlign = if (labelled) TextAlign.End else TextAlign.Start,
                style = Type.note, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        market.quotes.forEach { quote ->
            Row(Modifier.fillMaxWidth().lineAbove().heightIn(min = 36.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Text(quote.name, Modifier.weight(1f), Tone.secondary, style = Type.ticker)
                Text(quote.price, style = Type.ticker)
                Row(Modifier.size(width = 56.dp * LocalDensity.current.fontScale, height = 20.dp), Arrangement.End, Alignment.CenterVertically) {
                    if (quote.change != null) Change(quote.change, Type.ticker, 4.dp) else if (quote.price != "—") Text("—", color = Tone.secondary, style = Type.ticker)
                }
            }
        }
    }
}

/** Red up, blue down, as Korean markets show it. The arrow says the same without colour. */
@Composable
fun Change(percent: Float, style: TextStyle, gap: Dp = 6.dp) {
    val (icon, color, word) = when {
        percent > 0 -> Triple(R.drawable.ic_up, Tone.up, "상승")
        percent < 0 -> Triple(R.drawable.ic_down, Tone.down, "하락")
        else -> Triple(R.drawable.ic_flat, Tone.dim, "보합")
    }
    val text = "%.1f%%".format(abs(percent))
    Row(Modifier.clearAndSetSemantics { contentDescription = "$text $word" }, Arrangement.spacedBy(gap), Alignment.CenterVertically) {
        Image(painterResource(icon), null)
        Text(text, color = color, style = style, maxLines = 1)
    }
}

/** The wake-up screen: within five seconds the light rises from below. */
@Composable
fun RingingScreen(
    now: ZonedDateTime,
    test: Boolean,
    onStop: () -> Unit,
    onSnooze: () -> Unit,
    label: String = "",
    snoozeMinutes: Int = 5,
) {
    val dawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { dawn.animateTo(1f, tween(5_000, easing = LinearOutSlowInEasing)) }
    val far = ImageBitmap.imageResource(if (wide) R.drawable.dawn_wide else R.drawable.dawn_wide_tall)
    val near = ImageBitmap.imageResource(if (wide) R.drawable.dawn_low else R.drawable.dawn_low_tall)
    val lying = wide
    val greeting = if (test) "이렇게 깨워드릴게요" else label.ifBlank { "좋은 아침입니다" }
    val snooze = @Composable { modifier: Modifier -> if (!test) PressButton("+$snoozeMinutes MIN", modifier, style = Type.data, fill = Tone.veil, onClick = onSnooze) }
    val slide = @Composable { modifier: Modifier -> SlideToStop(if (test) "밀어서 그만 듣기" else "밀어서 알람 끄기", modifier, Tone.veil, onStop) }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .drawBehind {
                // Sizes and distances from the bottom edge are the design's, for a screen 780 or 360 wide.
                if (lying) {
                    val unit = maxOf(size.width / 780, size.height / 360)
                    rise(far, 1400f, 700f, 340f, unit, dawn.value)
                    rise(near, 920f, 330f, 165f, unit, dawn.value)
                } else {
                    val unit = maxOf(size.width / 360, size.height / 780)
                    rise(far, 980f, 980f, 480f, unit, dawn.value)
                    rise(near, 620f, 400f, 200f, unit, dawn.value)
                }
            }
            .safeDrawingPadding().padding(start = 24.dp, end = 24.dp, top = if (wide) 8.dp else 16.dp, bottom = if (wide) 20.dp else 24.dp),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Label("${stampText(now.toLocalDate())} · ${if (test) "Preview" else "Alarm"}", color = Tone.text)
            if (wide) Text(greeting, style = Type.strong)
        }
        BigClock(now, Modifier.weight(1f).fillMaxWidth(), weight = FontWeight.Medium)
        if (wide) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(40.dp), Alignment.CenterVertically) {
                snooze(Modifier)
                slide(Modifier.weight(1f))
            }
        } else {
            Text(greeting, Modifier.fillMaxWidth().padding(bottom = 20.dp), textAlign = TextAlign.Center, style = Type.strong)
            snooze(Modifier.fillMaxWidth())
            Gap(40.dp)
            slide(Modifier.fillMaxWidth())
        }
    }
}

private fun DrawScope.rise(light: ImageBitmap, width: Float, height: Float, aboveBottom: Float, unit: Float, progress: Float) {
    val top = size.height - aboveBottom * unit + (1f - progress) * height * 0.4f * unit
    drawImage(
        light, dstOffset = IntOffset(((size.width - width * unit) / 2).roundToInt(), top.roundToInt()),
        dstSize = IntSize((width * unit).roundToInt(), (height * unit).roundToInt()), alpha = progress,
    )
}

/** Has to be slid all the way, because a sleepy hand can tap a button without waking up. Screen readers get a plain button. */
@Composable
fun SlideToStop(label: String, modifier: Modifier = Modifier, fill: Color = Color.Transparent, onStop: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(8.dp)
    BoxWithConstraints(
        modifier.height(58.dp).background(fill, shape).border(1.dp, Tone.lineStrong, shape).padding(5.dp)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { onStop(); true }
            },
        Alignment.CenterStart,
    ) {
        val end = with(LocalDensity.current) { (maxWidth - 72.dp).toPx() }
        val at = remember { Animatable(0f) }
        Row(Modifier.padding(start = 72.dp, end = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label, Modifier.weight(1f).graphicsLayer { alpha = 1f - (at.value / end * 2f).coerceAtMost(1f) },
                textAlign = TextAlign.Center, style = Type.strong, maxLines = 1,
            )
            Canvas(Modifier.size(80.dp, 24.dp)) {
                // The further the knob, the more marks light up, starting at the far end.
                val lit = at.value / end * 10
                repeat(10) { mark ->
                    val alpha = (0.10f + 0.07f * mark).let { it + (1f - it) * (lit - (9 - mark)).coerceIn(0f, 1f) }
                    val x = (1 + 8 * mark).dp.toPx()
                    drawLine(Color.White.copy(alpha = alpha), Offset(x, 6.dp.toPx()), Offset(x, 18.dp.toPx()), 1.dp.toPx())
                }
            }
        }
        Image(
            painterResource(R.drawable.knob), null,
            Modifier.offset { IntOffset(at.value.roundToInt(), 0) }.size(72.dp, 48.dp)
                .background(Tone.elevated, RoundedCornerShape(4.dp)).border(1.dp, Tone.lineStrong, RoundedCornerShape(4.dp))
                .draggable(
                    rememberDraggableState { delta -> scope.launch { at.snapTo((at.value + delta).coerceIn(0f, end)) } },
                    Orientation.Horizontal,
                    onDragStopped = {
                        if (at.value > end * 0.92f) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStop()
                        } else {
                            at.animateTo(0f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
                        }
                    },
                ),
        )
    }
}
