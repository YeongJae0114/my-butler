package com.mybutler.app

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** What Alex is doing, shown instead of the clock's two dots. */
enum class Core { Waiting, Listening, Thinking, Speaking, Silent }

private val Cyan = Color(0xFF00D1FF)
private val Blue = Color(0xFF2563EB)

/** Seconds, updated about 12 times: smooth enough for slow light, without keeping an always-on phone warm. */
@Composable
private fun slowTime(): State<Float> = produceState(0f) {
    while (true) {
        value = SystemClock.uptimeMillis() % 1_000_000 / 1000f
        kotlinx.coroutines.delay(80)
    }
}

/** Draws one of the blurred lights exported from the design, [span] being its size there. */
private fun DrawScope.light(image: ImageBitmap, center: Offset, span: Size, alpha: Float = 1f) = drawImage(
    image,
    dstOffset = IntOffset((center.x - span.width / 2).roundToInt(), (center.y - span.height / 2).roundToInt()),
    dstSize = IntSize(span.width.roundToInt(), span.height.roundToInt()),
    alpha = alpha,
)

/** The clock's two dots. By day they breathe every four seconds; at night they are two still embers. */
@Composable
fun AlexDots(night: Boolean, flat: Boolean, scale: Float = 1f) {
    val light = ImageBitmap.imageResource(if (!night) R.drawable.light_idle else if (flat) R.drawable.light_night_flat else R.drawable.light_night)
    val time = if (night) null else slowTime()
    Canvas(Modifier.size((if (flat) 162 else 72).dp * scale, (if (flat) 72 else 162).dp * scale)) {
        val unit = scale.dp.toPx()
        val dots = listOf(46f, 116f).map { if (flat) Offset(it, 36f) * unit else Offset(36f, it) * unit }
        if (time == null) {
            light(light, center, (if (flat) Size(380f, 360f) else Size(360f, 380f)) * unit)
        } else {
            val breath = sin(time.value * PI.toFloat() / 2)
            dots.forEach { light(light, it, Size(84f, 84f) * unit * (1f + 0.05f * breath), 0.8f + 0.2f * breath) }
        }
        dots.forEach { drawCircle(if (night) Tone.wake.copy(alpha = 0.5f) else Tone.text, 9 * unit, it) }
    }
}

@Composable
fun AlexCore(core: Core, scale: Float = 1f, level: Float = 0f) = when (core) {
    Core.Waiting -> AlexDots(night = false, flat = !wide, scale)
    Core.Speaking -> Wave(scale)
    Core.Listening -> {
        val pulse by animateFloatAsState(1f + level.coerceIn(0f, 1f) * 0.16f, tween(110), label = "voiceLevel")
        Ring(R.drawable.alex_listen, R.drawable.light_listen, 520f * pulse, scale, zoom = { pulse })
    }
    Core.Thinking -> {
        val turn by rememberInfiniteTransition(label = "thinking")
            .animateFloat(0f, 360f, infiniteRepeatable(tween(1_600, easing = LinearEasing)), label = "turn")
        Ring(R.drawable.alex_think, R.drawable.light_think, 500f, scale) { turn }
    }
    Core.Silent -> Ring(R.drawable.alex_off, null, 0f, scale)
}

@Composable
private fun Ring(
    @DrawableRes ring: Int,
    @DrawableRes light: Int?,
    span: Float,
    scale: Float,
    zoom: () -> Float = { 1f },
    turn: () -> Float = { 0f },
) {
    val image = light?.let { ImageBitmap.imageResource(it) }
    Image(
        painterResource(ring), null,
        Modifier.size(240.dp * scale)
            .drawBehind { if (image != null) light(image, center, Size(span, span) * scale.dp.toPx()) }
            .graphicsLayer {
                val z = zoom()
                scaleX = z
                scaleY = z
                rotationZ = turn()
            },
    )
}

private val BARS = listOf(10, 18, 30, 24, 44, 60, 38, 80, 80, 46, 58, 34, 42, 22, 14, 8)

// ponytail: the wave moves on its own; drive it with the voice's loudness once speech is connected.
@Composable
private fun Wave(scale: Float) {
    val light = ImageBitmap.imageResource(R.drawable.light_speak)
    val time by slowTime()
    Canvas(Modifier.size(200.dp * scale, 96.dp * scale)) {
        val unit = scale.dp.toPx()
        light(light, center, Size(560f, 400f) * unit)
        BARS.forEachIndexed { index, full ->
            val half = full / 2f * (0.86f + 0.14f * sin(time * 5f + index * 1.9f)) * unit
            val x = (10f + 12f * index) * unit
            drawRect(
                Brush.verticalGradient(listOf(Cyan, Blue), center.y - half, center.y + half),
                Offset(x, center.y - half), Size(maxOf(unit, 1f), half * 2),
            )
            if (index == 7) drawCircle(Tone.text, 2.5f * unit, Offset(x + unit / 2, center.y - half))
            if (index == 8) drawCircle(Tone.text, 2.5f * unit, Offset(x + unit / 2, center.y + half))
        }
    }
}
