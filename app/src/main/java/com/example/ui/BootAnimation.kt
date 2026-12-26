package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.power.rememberEcoVisuals
import com.example.v6.UiPrefs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val LENGTH = 5.4f
private val Blue = Color(0xFF1FA8FF)
private val Ice = Color(0xFFD6F4FF)
private val Night = Color(0xFF01050D)

/** 0 outside [from, to], fading in and out at the ends. */
private fun window(t: Float, from: Float, to: Float, fade: Float = .3f): Float =
    min((t - from) / fade, (to - t) / fade).coerceIn(0f, 1f)

/**
 * ULTRON's opening animation: rings lock on, a warp burst, an energy globe, a spinning coil,
 * then the core with its side panels. Skipped in Ultra Eco or with reduced motion.
 */
@Composable
fun BootAnimation(onDone: () -> Unit) {
    val context = LocalContext.current
    val skip = rememberEcoVisuals() || UiPrefs.reducedMotion(context)
    val done by rememberUpdatedState(onDone)
    var t by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(skip) {
        if (skip) { done(); return@LaunchedEffect }
        var last = withFrameNanos { it }
        while (t < LENGTH) {
            val now = withFrameNanos { it }
            t += ((now - last) / 1e9f).coerceAtMost(.1f)
            last = now
        }
        done()
    }
    if (skip) return

    Box(
        Modifier.fillMaxSize().alpha(((LENGTH - t) / .4f).coerceIn(0f, 1f)).background(Night)
            .clickable(remember { MutableInteractionSource() }, null) { done() },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            stars(t)
            rings(t, window(t, 0f, 1.7f))
            warp(t, window(t, 1.0f, 2.3f))
            globe(t, window(t, 1.9f, 3.2f))
            coil(t, window(t, 2.9f, 4.1f))
            core(t, window(t, 3.8f, LENGTH + 1f))
        }
        Text(
            "U L T R O N", color = Ice, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace, modifier = Modifier.alpha(window(t, 4.1f, LENGTH + 1f))
        )
    }
}

private val DrawScope.unit get() = size.minDimension / 2f

private fun DrawScope.arc(color: Color, radius: Float, start: Float, sweep: Float, width: Float, at: Offset = center) =
    drawArc(color, start, sweep, false, Offset(at.x - radius, at.y - radius), Size(radius * 2, radius * 2),
        style = Stroke(width, cap = StrokeCap.Butt), blendMode = BlendMode.Plus)

private fun DrawScope.glow(radius: Float, a: Float, at: Offset = center) {
    if (radius < 1f || a <= 0f) return
    drawCircle(Brush.radialGradient(listOf(Blue.copy(alpha = a), Color.Transparent), at, radius), radius, at, blendMode = BlendMode.Plus)
}

private fun DrawScope.stars(t: Float) {
    for (i in 0 until 90) {
        val x = ((i * 97) % 101) / 101f * size.width
        val y = (((i * 57) % 89) / 89f * size.height + t * (4 + i % 5) * 3f) % size.height
        drawCircle(Blue.copy(alpha = .15f + .25f * ((i % 4) / 3f)), 1.dp.toPx(), Offset(x, y))
    }
}

private fun DrawScope.rings(t: Float, a: Float) {
    if (a <= 0f) return
    val grow = (t / .8f).coerceIn(0f, 1f).let { 1f - (1f - it) * (1f - it) }
    glow(unit * .5f, .35f * a)
    for (k in 0 until 4) {
        val r = unit * (.16f + k * .14f) * (.4f + .6f * grow)
        val turn = t * (90f + k * 40f) * (if (k % 2 == 0) 1f else -1f)
        for (s in 0 until 3) arc(Blue.copy(alpha = a * (1f - k * .15f)), r, turn + s * 120f, 40f + 25f * k, (6 - k).dp.toPx())
    }
    for (i in 0 until 60) {
        val angle = i * 6f * PI.toFloat() / 180f
        val from = unit * .74f
        val to = from + unit * (if (i % 5 == 0) .09f else .04f) * grow
        drawLine(Ice.copy(alpha = .5f * a), center + Offset(cos(angle) * from, sin(angle) * from),
            center + Offset(cos(angle) * to, sin(angle) * to), 1.dp.toPx())
    }
}

private fun DrawScope.warp(t: Float, a: Float) {
    if (a <= 0f) return
    val speed = (t - 1f).coerceAtLeast(0f)
    for (i in 0 until 130) {
        val angle = i * 2.399963f
        val p = ((i * 37 % 100) / 100f + speed * speed * 1.1f) % 1f
        val from = unit * (.12f + p * 2.2f)
        val to = from + unit * (.05f + p * .5f)
        drawLine(Blue.copy(alpha = a * (.25f + .75f * p)), center + Offset(cos(angle) * from, sin(angle) * from),
            center + Offset(cos(angle) * to, sin(angle) * to), (1f + 2f * p).dp.toPx(), StrokeCap.Round, blendMode = BlendMode.Plus)
    }
    glow(unit * (.3f + speed * .4f), .8f * a)
}

private fun DrawScope.globe(t: Float, a: Float) {
    if (a <= 0f) return
    val r = unit * .46f
    glow(r * 1.9f, .55f * a)
    drawCircle(Brush.radialGradient(listOf(Ice.copy(alpha = a), Blue.copy(alpha = .8f * a), Blue.copy(alpha = .15f * a)), center, r), r, center)
    for (k in 0 until 7) {
        val w = r * kotlin.math.abs(cos(t * 2.2f + k * PI.toFloat() / 7f))
        drawOval(Ice.copy(alpha = .45f * a), Offset(center.x - w, center.y - r), Size(w * 2, r * 2), style = Stroke(1.dp.toPx()))
    }
    for (k in -2..2) {
        val y = center.y + r * k / 3f
        val w = r * kotlin.math.sqrt(1f - (k / 3f) * (k / 3f))
        drawLine(Ice.copy(alpha = .3f * a), Offset(center.x - w, y), Offset(center.x + w, y), 1.dp.toPx())
    }
    // the bright crescent sweeping round the globe
    arc(Ice.copy(alpha = a), r * 1.12f, t * 330f, 150f, 9.dp.toPx())
    arc(Blue.copy(alpha = .7f * a), r * 1.25f, -t * 210f, 100f, 4.dp.toPx())
}

private fun DrawScope.coil(t: Float, a: Float) {
    if (a <= 0f) return
    // turns from a side view (coil) to facing the camera
    val face = ((t - 3.45f) / .5f).coerceIn(0f, 1f)
    val h = unit * .34f
    val w = h * (.4f + .6f * face)
    for (i in 0 until 9) {
        val x = center.x + (i - 4) * unit * .15f * (1f - face)
        val at = Offset(x, center.y)
        drawOval(Blue.copy(alpha = .35f * a), Offset(x - w, center.y - h), Size(w * 2, h * 2),
            style = Stroke(9.dp.toPx()), blendMode = BlendMode.Plus)
        drawArc(Ice.copy(alpha = a), t * 420f + i * 40f, 110f, false, Offset(x - w, center.y - h), Size(w * 2, h * 2),
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        glow(w, .2f * a, at)
    }
}

private fun DrawScope.core(t: Float, a: Float) {
    if (a <= 0f) return
    val open = ((t - 4f) / .6f).coerceIn(0f, 1f)
    glow(unit * .9f, .4f * a)
    val r = unit * .36f
    arc(Blue.copy(alpha = a), r, 0f, 360f, 10.dp.toPx())
    arc(Ice.copy(alpha = a), r, t * 250f, 90f, 10.dp.toPx())
    arc(Blue.copy(alpha = .7f * a), r * .78f, -t * 180f, 250f, 3.dp.toPx())
    // side panels unfolding left and right, with their reflection underneath
    for (side in listOf(-1f, 1f)) {
        for (k in 0 until 4) {
            val x = center.x + side * (r * 1.25f + k * unit * .13f * open)
            val half = r * (.55f - k * .07f)
            val left = x - unit * .045f
            val panel = Size(unit * .09f, half * 2)
            drawRect(Blue.copy(alpha = a * open * (.55f - k * .1f)), Offset(left, center.y - half), panel, style = Stroke(2.dp.toPx()))
            drawRect(Blue.copy(alpha = a * open * .12f), Offset(left, center.y - half), panel)
            drawRect(Blue.copy(alpha = a * open * .08f), Offset(left, center.y + r * 1.45f), Size(panel.width, half))
        }
    }
    for (k in 0 until 3) {
        val w = r * (1.2f + k * .45f)
        drawOval(Blue.copy(alpha = a * (.4f - k * .1f)), Offset(center.x - w, center.y + r * 1.35f - w * .14f),
            Size(w * 2, w * .28f), style = Stroke(1.5.dp.toPx()))
    }
}
