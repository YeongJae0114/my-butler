package com.mybutler.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZonedDateTime

private val NightText = Color(0xFF7A4028)

/** Sky colours through the day: hour, top, bottom. Kept dark so the clock stays easy on eyes and screen. */
private val SKY = listOf(
    Triple(0f, Color(0xFF0B0F1E), Color(0xFF131A2E)),
    Triple(6f, Color(0xFF2A2238), Color(0xFF6B3F3A)),
    Triple(9f, Color(0xFF1E3347), Color(0xFF35566B)),
    Triple(15f, Color(0xFF1F3A4D), Color(0xFF3A5C68)),
    Triple(18.5f, Color(0xFF2D2440), Color(0xFF7A4536)),
    Triple(21f, Color(0xFF10142A), Color(0xFF1C2140)),
    Triple(24f, Color(0xFF0B0F1E), Color(0xFF131A2E)),
)

private fun sky(now: ZonedDateTime): Brush {
    val hour = now.hour + now.minute / 60f
    val after = SKY.first { it.first > hour }
    val before = SKY.last { it.first <= hour }
    val part = (hour - before.first) / (after.first - before.first)
    return Brush.verticalGradient(listOf(lerp(before.second, after.second, part), lerp(before.third, after.third, part)))
}

@Composable
fun DayClock(now: ZonedDateTime, next: ZonedDateTime?, issueCount: Int, onAlarms: () -> Unit) {
    Box(Modifier.fillMaxSize().background(sky(now)).safeDrawingPadding()) {
        Shifted(now) {
            Text(
                dateText(now.toLocalDate()), Modifier.align(Alignment.TopStart).heightIn(min = 48.dp).padding(top = 10.dp),
                color = Cream, fontSize = 22.sp,
            )
            Row(
                Modifier.align(Alignment.TopEnd).clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.22f))
                    .clickable(onClickLabel = "알람 설정 열기", onClick = onAlarms).heightIn(min = 48.dp).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(next?.let { "다음 알람  ${whenText(it, now)}" } ?: "알람 추가", color = Apricot, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
            Digits(now, Cream, Modifier.align(Alignment.Center))
            if (issueCount > 0) {
                Text(
                    "알람이 울리지 않을 수 있어요. 확인할 설정 ${issueCount}개",
                    Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(24.dp))
                        .clickable(onClickLabel = "확인할 설정 열기", onClick = onAlarms).heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 12.dp),
                    color = Cream, fontSize = 16.sp,
                )
            }
        }
    }
}

@Composable
fun NightClock(now: ZonedDateTime, next: ZonedDateTime?, onWake: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = null, indication = null, onClickLabel = "화면 밝히기", onClick = onWake),
    ) {
        Shifted(now) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Digits(now, NightText, scale = 0.7f)
                if (next != null) Text("알람 ${whenText(next, now)}", color = NightText, fontSize = 20.sp)
            }
        }
    }
}

@Composable
fun RingingScreen(now: ZonedDateTime, test: Boolean, onStop: () -> Unit) {
    // Sunrise: the screen brightens over the first half minute, along with the sound.
    val dawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { dawn.animateTo(1f, tween(30_000, easing = LinearEasing)) }
    val top = lerp(Color(0xFF2A2238), Color(0xFFE9A06B), dawn.value)
    val bottom = lerp(Color(0xFF6B3F3A), Color(0xFFFBE3B8), dawn.value)
    val text = lerp(Cream, Ink, ((dawn.value - 0.35f) * 5).coerceIn(0f, 1f))
    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom))).safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(if (test) "미리듣기" else "좋은 아침이에요. ${dateText(now.toLocalDate())}", color = text, fontSize = 22.sp)
        Digits(now, text, Modifier.weight(1f), scale = 0.85f)
        // Dark, because the background turns as bright as the usual button colour.
        Button(
            onClick = onStop,
            modifier = Modifier.widthIn(min = 360.dp).heightIn(min = 80.dp),
            shape = RoundedCornerShape(40.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Cream),
        ) {
            Text(if (test) "그만 듣기" else "알람 끄기", fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Shifted(now: ZonedDateTime, content: @Composable BoxScope.() -> Unit) {
    val (x, y) = pixelShift(now.hour * 60 + now.minute)
    Box(Modifier.fillMaxSize().offset(x.dp, y.dp).padding(horizontal = 32.dp, vertical = 20.dp), content = content)
}

/** The time, as large as the space allows. */
@Composable
private fun Digits(now: ZonedDateTime, color: Color, modifier: Modifier = Modifier, scale: Float = 1f) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val size = minOf(maxWidth * 0.30f, maxHeight * 0.72f) * scale
        Text(
            clockText(now.hour, now.minute),
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                color = color,
                // Sized from the screen, so the phone's font scale must not push it out of view.
                fontSize = with(LocalDensity.current) { size.toSp() },
                fontWeight = FontWeight.Light,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}
