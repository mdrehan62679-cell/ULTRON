package com.example.v6

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.power.rememberEcoVisuals
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class CoreState { IDLE, LISTENING, THINKING, SPEAKING, ERROR, OFFLINE }

/**
 * The holographic core drawn everywhere in ULTRON. [level] is the real microphone or
 * playback loudness (0..1). Stands still in Ultra Eco or with reduced motion.
 */
@Composable
fun HoloCore(state: CoreState, level: Float, modifier: Modifier) {
    val context = LocalContext.current
    val still = rememberEcoVisuals() || UiPrefs.reducedMotion(context)
    val transition = rememberInfiniteTransition(label = "core")
    val time by if (still) remember { mutableFloatStateOf(0.12f) } else transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "time"
    )
    val loud by animateFloatAsState(level.coerceIn(0f, 1f), tween(90), label = "level")

    val main = when (state) {
        CoreState.IDLE -> Color(0xFF22E3FF)
        CoreState.LISTENING -> Color(0xFF35F2C0)
        CoreState.THINKING -> Color(0xFF9B7CFF)
        CoreState.SPEAKING -> Color(0xFF4FC3FF)
        CoreState.ERROR -> Color(0xFFFF5470)
        CoreState.OFFLINE -> Color(0xFF7D8AA0)
    }
    val accent = if (state == CoreState.ERROR) Color(0xFFFFB020) else Color(0xFF7A5CFF)

    Canvas(modifier) {
        val r = size.minDimension / 2f
        val turn = time * 360f
        val breathe = sin(time * 2 * PI.toFloat() * 3)
        // Speaking makes the whole orb bounce with the voice.
        val bounce = if (state == CoreState.SPEAKING) -loud * r * 0.09f else 0f
        val c = Offset(center.x, center.y + bounce)
        val scale = 1f + 0.03f * breathe + loud * 0.16f

        // bloom
        drawCircle(
            Brush.radialGradient(listOf(main.copy(alpha = 0.30f + loud * 0.2f), accent.copy(alpha = 0.10f), Color.Transparent), c, r),
            r, c
        )
        // floating particles on three depths
        for (i in 0 until 42) {
            val depth = 0.35f + (i % 3) * 0.3f
            val speed = 1 + i % 3
            val angle = ((i * 137.5f + turn * speed) * PI / 180).toFloat()
            val radius = r * (0.55f + 0.42f * ((i * 29) % 100) / 100f)
            drawCircle(main.copy(alpha = 0.2f + 0.5f * depth), (1f + depth * 2f).dp.toPx() * 0.7f,
                Offset(c.x + cos(angle) * radius, c.y + sin(angle) * radius * 0.92f))
        }
        // tilted orbits give the core depth
        for (k in 0 until 3) {
            rotate(turn * (if (k == 1) -2f else 1f) + k * 60f, c) {
                val w = r * 1.62f * scale
                val h = w * (0.30f + 0.08f * k)
                drawOval(main.copy(alpha = 0.30f), Offset(c.x - w / 2, c.y - h / 2), Size(w, h), style = Stroke(1.dp.toPx()))
                drawCircle(Color.White, 2.dp.toPx(), Offset(c.x + w / 2, c.y))
            }
        }
        // rings: they turn fast while thinking
        val spin = turn * if (state == CoreState.THINKING) 8f else 2f
        rotate(spin, c) {
            for (k in 0 until 3) arc(main, c, r * 0.70f * scale, k * 120f, 62f, 3.dp.toPx())
        }
        rotate(-spin * 0.6f, c) {
            for (k in 0 until 4) arc(accent.copy(alpha = 0.85f), c, r * 0.58f * scale, k * 90f + 20f, 44f, 2.dp.toPx())
        }
        // waveform ring, driven by the real audio level
        if (state == CoreState.LISTENING || state == CoreState.SPEAKING) {
            val bars = 64
            for (i in 0 until bars) {
                val angle = (i * 2 * PI / bars).toFloat()
                val wave = abs(sin(i * 0.7f + time * 2 * PI.toFloat() * 14))
                val from = r * 0.76f
                val to = from + r * (0.02f + 0.20f * loud * wave)
                drawLine(main.copy(alpha = 0.9f), Offset(c.x + cos(angle) * from, c.y + sin(angle) * from),
                    Offset(c.x + cos(angle) * to, c.y + sin(angle) * to), 2.dp.toPx(), StrokeCap.Round)
            }
        }
        // scanning beam while thinking
        if (state == CoreState.THINKING) {
            val y = c.y + sin(time * 2 * PI.toFloat() * 6) * r * 0.6f
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White, Color.Transparent), c.x - r * 0.7f, c.x + r * 0.7f),
                Offset(c.x - r * 0.7f, y), Offset(c.x + r * 0.7f, y), 2.dp.toPx())
        }
        // glass sphere
        val core = r * 0.40f * scale
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f), main.copy(alpha = 0.80f), accent.copy(alpha = 0.45f), Color(0x22040A18)),
                Offset(c.x - core * 0.3f, c.y - core * 0.35f), core * 1.5f
            ), core, c
        )
        drawCircle(main.copy(alpha = 0.9f), core, c, style = Stroke(1.5.dp.toPx()))
        drawArc(Color.White.copy(alpha = 0.55f), 200f, 70f, false, Offset(c.x - core * 0.8f, c.y - core * 0.8f),
            Size(core * 1.6f, core * 1.6f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        // emblem: the same U-blade as the app icon, or a warning mark
        if (state == CoreState.ERROR) {
            drawLine(Color.White, Offset(c.x, c.y - core * 0.45f), Offset(c.x, c.y + core * 0.1f), core * 0.14f, StrokeCap.Round)
            drawCircle(Color.White, core * 0.09f, Offset(c.x, c.y + core * 0.4f))
        } else {
            val u = Path().apply {
                moveTo(c.x - core * 0.38f, c.y - core * 0.42f)
                lineTo(c.x - core * 0.38f, c.y + core * 0.12f)
                lineTo(c.x, c.y + core * 0.46f)
                lineTo(c.x + core * 0.38f, c.y + core * 0.12f)
                lineTo(c.x + core * 0.38f, c.y - core * 0.42f)
            }
            drawPath(u, Color(0xFF06101F), style = Stroke(core * 0.13f, cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.arc(color: Color, c: Offset, radius: Float, start: Float, sweep: Float, width: Float) {
    drawArc(color, start, sweep, false, Offset(c.x - radius, c.y - radius), Size(radius * 2, radius * 2),
        style = Stroke(width, cap = StrokeCap.Round))
}
