package com.example.agent

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import com.example.power.rememberEcoVisuals
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

object Holo {
    val Cyan = Color(0xFF00F0FF)
    val Ice = Color(0xFF9FF6FF)
    val Blue = Color(0xFF2B7BFF)
    val Violet = Color(0xFF8A5CFF)
    val Pink = Color(0xFFFF4FA3)
    val Void = Color(0xFF01060F)
}

/**
 * Holographic ULTRON core: layered rotating rings, tick marks, scan line,
 * flicker and a breathing core. [energy] 0..1 (mic level / speaking) makes it pulse.
 */
@Composable
private fun still(value: Float) = remember { mutableFloatStateOf(value) }

@Composable
fun HologramOrb(modifier: Modifier, energy: Float = 0f, thinking: Boolean = false) {
    val t = rememberInfiniteTransition(label = "holo")
    val eco = rememberEcoVisuals()
    val spin by if (eco) still(20f) else t.animateFloat(0f, 360f, infiniteRepeatable(tween(if (thinking) 2400 else 9000, easing = LinearEasing)), label = "spin")
    val spin2 by if (eco) still(200f) else t.animateFloat(360f, 0f, infiniteRepeatable(tween(if (thinking) 1600 else 6000, easing = LinearEasing)), label = "spin2")
    val breathe by if (eco) still(0.95f) else t.animateFloat(0.82f, 1f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val scan by if (eco) still(0f) else t.animateFloat(-1f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "scan")
    val flicker by if (eco) still(1f) else t.animateFloat(0.85f, 1f, infiniteRepeatable(tween(90, easing = LinearEasing), RepeatMode.Reverse), label = "flicker")

    Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2f
        val pulse = (breathe + energy * 0.35f).coerceAtMost(1.35f)
        val a = flicker

        // outer haze
        drawCircle(Brush.radialGradient(listOf(Holo.Cyan.copy(alpha = 0.22f * a), Holo.Violet.copy(alpha = 0.08f), Color.Transparent), c, r * 1.05f), r * 1.05f)

        // ring 1: dashed outer
        rotate(spin, c) {
            drawCircle(Holo.Cyan.copy(alpha = 0.55f * a), r * 0.95f, c,
                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))))
            arc(Holo.Cyan.copy(alpha = 0.9f * a), r * 0.88f, 20f, 70f, 4.dp.toPx())
            arc(Holo.Pink.copy(alpha = 0.8f * a), r * 0.88f, 140f, 35f, 4.dp.toPx())
            arc(Holo.Blue.copy(alpha = 0.9f * a), r * 0.88f, 230f, 95f, 4.dp.toPx())
        }
        // ticks
        rotate(spin2 * 0.5f, c) {
            for (i in 0 until 72) {
                val ang = Math.toRadians(i * 5.0)
                val len = if (i % 6 == 0) r * 0.08f else r * 0.035f
                val r1 = r * 0.78f
                drawLine(
                    Holo.Ice.copy(alpha = (if (i % 6 == 0) 0.8f else 0.35f) * a),
                    Offset(c.x + cos(ang).toFloat() * r1, c.y + sin(ang).toFloat() * r1),
                    Offset(c.x + cos(ang).toFloat() * (r1 - len), c.y + sin(ang).toFloat() * (r1 - len)),
                    strokeWidth = 1.2.dp.toPx()
                )
            }
        }
        // ring 2: counter-rotating segments
        rotate(spin2, c) {
            for (k in 0 until 3) arc(Holo.Violet.copy(alpha = 0.85f * a), r * 0.62f, k * 120f, 70f, 3.dp.toPx())
        }
        // ring 3: thin inner
        rotate(spin * 1.7f, c) {
            arc(Holo.Cyan.copy(alpha = 0.9f), r * 0.47f, 0f, 250f, 1.5.dp.toPx())
        }
        // core
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f), Holo.Cyan.copy(alpha = 0.85f), Holo.Blue.copy(alpha = 0.35f), Color.Transparent),
                c, r * 0.36f * pulse
            ), r * 0.36f * pulse, c
        )
        // triangle (arc-reactor style) inside core
        rotate(-spin, c) {
            val tr = r * 0.2f * pulse
            val path = androidx.compose.ui.graphics.Path().apply {
                for (i in 0..2) {
                    val ang = Math.toRadians(i * 120.0 - 90)
                    val x = c.x + cos(ang).toFloat() * tr; val y = c.y + sin(ang).toFloat() * tr
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(path, Color.White.copy(alpha = 0.7f), style = Stroke(1.5.dp.toPx()))
        }
        // scan line
        val sy = c.y + scan * r * 0.9f
        val half = kotlin.math.sqrt((r * 0.9f) * (r * 0.9f) - (sy - c.y) * (sy - c.y)).coerceAtLeast(0f)
        drawLine(
            Brush.horizontalGradient(listOf(Color.Transparent, Holo.Ice.copy(alpha = 0.6f), Color.Transparent), c.x - half, c.x + half),
            Offset(c.x - half, sy), Offset(c.x + half, sy), strokeWidth = 1.5.dp.toPx()
        )
        // horizontal hologram lines
        var y = c.y - r
        while (y < c.y + r) {
            drawLine(Holo.Cyan.copy(alpha = 0.04f), Offset(c.x - r, y), Offset(c.x + r, y), strokeWidth = 1f)
            y += 6f
        }
    }
}

private fun DrawScope.arc(color: Color, radius: Float, start: Float, sweep: Float, width: Float) {
    drawArc(
        color, start, sweep, false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width, cap = StrokeCap.Round)
    )
}

