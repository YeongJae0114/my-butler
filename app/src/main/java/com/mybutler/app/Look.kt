package com.mybutler.app

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.ZonedDateTime

/** The colours of the Figma design. Light belongs to Alex and the wake-up screen only; everything else is black, white and grey. */
object Tone {
    val text = Color(0xFFF5F5F7)
    val secondary = Color(0xFF8E8E93)
    val muted = Color(0xFF52525B)
    val dim = Color(0xFF6E6E73)
    val line = Color(0x14FFFFFF)
    val lineStrong = Color(0x24FFFFFF)
    val surface = Color(0xFF0A0A0C)
    val elevated = Color(0xFF111114)
    val veil = Color(0x8C000000)
    val wake = Color(0xFFFF6B00)
    val signal = Color(0xFFFF4D00)
    val up = Color(0xFFFF3B30)
    val down = Color(0xFF0A84FF)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(font: Int, weight: Int) =
    Font(font, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

val ClockFont = FontFamily(variable(R.font.space_grotesk, 300), variable(R.font.space_grotesk, 400), variable(R.font.space_grotesk, 500))
val DataFont = FontFamily(Font(R.font.jetbrains_mono), Font(R.font.jetbrains_mono_medium, FontWeight.Medium))
private val BodyFont = FontFamily(variable(R.font.noto_sans_kr, 400), variable(R.font.noto_sans_kr, 500))

object Type {
    private fun style(font: FontFamily, size: TextUnit, line: Float, spacing: Float = 0f, weight: FontWeight = FontWeight.Normal, color: Color = Tone.text) =
        TextStyle(
            color = color, fontSize = size, fontWeight = weight, fontFamily = font, letterSpacing = spacing.em, lineHeight = line.em,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            // Korean must break between words, not inside them; Android needs to be told the language for that.
            localeList = LocaleList("ko"),
            lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase),
        )

    /** Small capitals for dates and labels; use [label] for the text. */
    val meta = style(DataFont, 11.sp, 1.45f, 0.08f, color = Tone.secondary)
    val ticker = style(DataFont, 12.sp, 1.45f)
    val data = style(DataFont, 16.sp, 1.4f)
    val price = style(DataFont, 28.sp, 1.2f, -0.02f, FontWeight.Medium)
    val title = style(BodyFont, 28.sp, 1.4f, -0.025f, FontWeight.Medium)
    val headline = style(BodyFont, 22.sp, 1.45f, -0.02f, FontWeight.Medium)
    val strong = style(BodyFont, 15.sp, 1.55f, -0.01f, FontWeight.Medium)
    val body = style(BodyFont, 15.sp, 1.55f, -0.01f, color = Tone.secondary)
    val note = style(BodyFont, 12.sp, 1.45f, color = Tone.secondary)
}

/** Sets the numbers inside a Korean sentence in the data font, as the design does. */
fun mixed(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    Regex("[0-9][0-9:.,]*").findAll(text).forEach {
        addStyle(SpanStyle(fontFamily = DataFont, fontWeight = FontWeight.Normal), it.range.first, it.range.last + 1)
    }
}

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Tone.secondary) = Text(text.uppercase(), modifier, color, style = Type.meta, maxLines = 1)

val wide: Boolean @Composable get() = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

/** Numerals measured by the height of the figures themselves, so they never follow the phone's font size and never shift. */
@Composable
fun Figures(text: String, height: Dp, modifier: Modifier = Modifier, color: Color = Tone.text, weight: FontWeight = FontWeight.Normal, spacing: Float = 0f) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Figures in Space Grotesk are 0.7 em high.
    val style = TextStyle(fontFamily = ClockFont, fontWeight = weight, fontSize = with(density) { (height / 0.7f).toSp() }, letterSpacing = spacing.em)
    val layout = remember(text, style, density) { measurer.measure(text, style) }
    Spacer(
        modifier.size(with(density) { layout.size.width.toDp() }, height)
            .drawBehind { drawText(layout, color, Offset(0f, size.height - layout.firstBaseline)) }
            .clearAndSetSemantics { contentDescription = text },
    )
}

/** Two digits in cells of equal width: a 1 takes as much room as an 8, so nothing jumps when the minute changes. */
@Composable
fun TwoDigits(value: Int, height: Dp, cell: Dp, modifier: Modifier = Modifier, color: Color = Tone.text, weight: FontWeight = FontWeight.Normal) {
    Row(modifier) {
        "%02d".format(value).forEach { digit ->
            Box(Modifier.width(cell), Alignment.Center) { Figures(digit.toString(), height, color = color, weight = weight) }
        }
    }
}

/** The clock, as large as the space allows. The dots between hours and minutes are Alex. */
@Composable
fun BigClock(now: ZonedDateTime, modifier: Modifier, night: Boolean = false, color: Color = Tone.text, weight: FontWeight = FontWeight.Normal) {
    val stacked = !wide
    BoxWithConstraints(modifier, Alignment.Center) {
        // The design's size plus the room it needs to wander against burn-in.
        val scale = (if (stacked) minOf(maxWidth / 312.dp, maxHeight / 428.dp) else minOf(maxWidth / 732.dp, maxHeight / 200.dp)).coerceAtMost(1.8f)
        val figures = @Composable { value: Int -> TwoDigits(value, 162.dp * scale, 143.dp * scale, color = color, weight = weight) }
        val time = Modifier.clearAndSetSemantics { contentDescription = clockText(now.hour, now.minute) }
        if (stacked) {
            Column(time, Arrangement.spacedBy(8.dp * scale), Alignment.CenterHorizontally) {
                figures(now.hour)
                AlexDots(night, flat = true, scale)
                figures(now.minute)
            }
        } else {
            Row(time, verticalAlignment = Alignment.CenterVertically) {
                figures(now.hour)
                AlexDots(night, flat = false, scale)
                figures(now.minute)
            }
        }
    }
}

@Composable
fun PressButton(
    label: String, modifier: Modifier = Modifier, primary: Boolean = false, style: TextStyle = Type.strong, fill: Color = Color.Transparent, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier.clip(shape)
            .then(if (primary) Modifier.background(Tone.text) else Modifier.background(fill).border(1.dp, Tone.lineStrong, shape))
            .clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 4.dp),
        Alignment.Center,
    ) { Text(label, color = if (primary) Color.Black else Tone.text, style = style, maxLines = 1) }
}

@Composable
fun IconButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(Modifier.size(48.dp).clip(shape).border(1.dp, Tone.lineStrong, shape).clickable(role = Role.Button, onClick = onClick), Alignment.Center) {
        Image(painterResource(icon), label)
    }
}

/** The next alarm. Looks 24 high, but can be pressed over 48. */
@Composable
fun AlarmBadge(next: ZonedDateTime?, now: ZonedDateTime, color: Color = Tone.text, onClick: (() -> Unit)?) {
    Box(
        Modifier.heightIn(min = 48.dp).then(if (onClick != null) Modifier.clickable(onClickLabel = "알람 열기", role = Role.Button, onClick = onClick) else Modifier),
        Alignment.Center,
    ) {
        Row(
            Modifier.heightIn(min = 24.dp).border(1.dp, Tone.lineStrong, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            if (next != null) Dot(Tone.wake.copy(alpha = if (color == Tone.text) 1f else 0.5f))
            Text(mixed(badgeText(next, now)), color = if (next == null) Tone.secondary else color, style = Type.note, maxLines = 1)
        }
    }
}

@Composable
private fun Dot(color: Color) = Canvas(Modifier.size(6.dp)) { drawCircle(color) }

fun Modifier.lineAbove(color: Color = Tone.line) = drawBehind { drawLine(color, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }

fun Modifier.lineBelow(color: Color = Tone.line) = drawBehind { drawLine(color, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }

/** The landscape layout: 45% for Alex and the controls, 55% for one thing to look at. */
@Composable
fun Split(modifier: Modifier, divider: Boolean = true, left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    Row(modifier) {
        Column(Modifier.weight(0.45f).fillMaxHeight().padding(end = 24.dp), Arrangement.SpaceBetween, content = left)
        Column(
            Modifier.weight(0.55f).fillMaxHeight()
                .drawBehind { if (divider) drawLine(Tone.line, Offset.Zero, Offset(0f, size.height), 1.dp.toPx()) }
                .padding(start = 24.dp),
            Arrangement.SpaceBetween, content = right,
        )
    }
}

@Composable
fun Gap(height: Dp) = Spacer(Modifier.height(height))
