package com.example.ui.glass

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.data.voice.offline.VoiceBus
import com.example.power.rememberEcoVisuals
import com.example.v6.UiPrefs
import com.example.v6.mask.MaskState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAU = (2 * PI).toFloat()
private val Cool = Color(0xFF5FB9FF)
private val Violet = Color(0xFF8A78FF)

/**
 * The glowing planet: a rotating rocky surface, neon rim and bloom. An orbit ring circles it at
 * rest and while working; sound arcs ripple beside it while listening and speaking. It keeps
 * moving while the screen is visible, and stays still only in eco mode or with Reduce Motion.
 */
@Composable
fun GlobeCore(state: MaskState, level: Float, modifier: Modifier) {
    val still = rememberEcoVisuals() || UiPrefs.reducedMotion(LocalContext.current)
    val owner = LocalLifecycleOwner.current
    var turn by remember { mutableFloatStateOf(1.1f) }
    var time by remember { mutableFloatStateOf(1.6f) }
    val speed by rememberUpdatedState(
        when (state) {
            MaskState.THINKING -> 1.3f
            MaskState.LISTENING -> .6f
            MaskState.SPEAKING, MaskState.ALERT -> .5f
            else -> .24f
        }
    )
    LaunchedEffect(still) {
        if (!still) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                // Fewer frames at rest, and fewer still while the voice is being made.
                val pause = when {
                    VoiceBus.synthesizing -> 125L
                    speed < .3f -> 66L
                    else -> 40L
                }
                delay(pause)
                turn = (turn + speed * pause / 1000f) % TAU
                time = (time + pause / 1000f) % 3600f
            }
        }
    }
    val warm by animateColorAsState(
        when (state) {
            MaskState.SPEAKING -> Color(0xFFFFA470)
            MaskState.ALERT, MaskState.ERROR -> Color(0xFFFFB020)
            MaskState.THINKING -> Color(0xFFE872E0)
            else -> Color(0xFFCD55FF)
        }, tween(500), label = "warm"
    )
    val loud = level.coerceIn(0f, 1f)
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) { PlanetTexture.pixels }
        ready = true
    }

    // Kept across state and level changes: it is rebuilt only if the globe's size changes.
    val holder = remember { PlanetHolder() }

    // Its own layer, so a new frame of the globe does not redraw the backdrop behind it.
    Canvas(modifier.graphicsLayer()) {
        val breathe = .5f + .5f * sin(time * 1.7f)
        val r = size.minDimension * .30f * (1f + loud * .06f + breathe * .008f)
        val c = center
        val glow = .82f + .18f * breathe + loud * .35f
        val sounding = state == MaskState.LISTENING || state == MaskState.SPEAKING || state == MaskState.ALERT

        halo(c, r, Offset.Zero, Color(0xFF556EFF), .34f * glow, 1.75f)
        halo(c, r, Offset(r * .07f, -r * .06f), Cool, .40f * glow, 1.46f)
        halo(c, r, Offset(-r * .08f, r * .08f), warm, .44f * glow, 1.46f)
        if (sounding) arcs(c, r, time, loud, if (state == MaskState.LISTENING) Violet else warm)
        if (!sounding) ring(c, r, time, state == MaskState.THINKING, front = false)

        if (ready) {
            // Computed at no more than 320 px and scaled, which keeps each frame cheap.
            val pixels = (size.minDimension * .63f).roundToInt().coerceIn(24, 320)
            val (planet, bitmap) = holder.get(pixels)
            planet.render(turn, warm.red * 255, warm.green * 255, warm.blue * 255)
            bitmap.setPixels(planet.argb, 0, pixels, 0, 0, pixels, pixels)
            drawImage(
                bitmap.asImageBitmap(),
                dstOffset = IntOffset((c.x - r).roundToInt(), (c.y - r).roundToInt()),
                dstSize = IntSize((r * 2).roundToInt(), (r * 2).roundToInt()),
                filterQuality = FilterQuality.Medium
            )
        } else {
            drawCircle(Color(0xFF070B24), r, c)
        }

        // Neon rim: a wide soft stroke, a tighter one, then the bright line itself.
        val rim = Brush.sweepGradient(
            0f to Cool, .16f to Cool, .36f to warm, .50f to warm.copy(alpha = .75f),
            .64f to Violet.copy(alpha = .85f), .84f to Color(0xFFA9DCFF), 1f to Cool,
            center = c
        )
        drawCircle(rim, r, c, alpha = .10f * glow, style = Stroke(r * .20f), blendMode = BlendMode.Plus)
        drawCircle(rim, r, c, alpha = .20f * glow, style = Stroke(r * .09f), blendMode = BlendMode.Plus)
        drawCircle(rim, r, c, alpha = .30f, style = Stroke(r * .045f), blendMode = BlendMode.Plus)
        drawCircle(rim, r, c, alpha = .85f, style = Stroke(r * .018f))

        if (!sounding) ring(c, r, time, state == MaskState.THINKING, front = true)
    }
}

private class PlanetHolder {
    private var made: Planet? = null
    private var picture: Bitmap? = null

    fun get(pixels: Int): Pair<Planet, Bitmap> {
        val planet = made?.takeIf { it.size == pixels } ?: Planet(pixels).also {
            made = it
            picture = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
        }
        return planet to picture!!
    }
}

private fun DrawScope.halo(c: Offset, r: Float, shift: Offset, color: Color, alpha: Float, reach: Float) {
    val at = c + shift
    val a = alpha.coerceIn(0f, 1f)
    drawCircle(
        Brush.radialGradient(
            0f to Color.Transparent, .80f / reach to Color.Transparent, 1f / reach to color.copy(alpha = a),
            1.18f / reach to color.copy(alpha = a * .36f), 1f to Color.Transparent,
            center = at, radius = r * reach
        ), r * reach, at
    )
}

/** The tilted orbit ring, drawn as a far half and a near half, with a spark travelling round it. */
private fun DrawScope.ring(c: Offset, r: Float, time: Float, bright: Boolean, front: Boolean) {
    val tilt = (if (bright) -6f else -17f) + 1.6f * sin(time * .5f)
    val ringSize = Size(r * 3.24f, r * 1.04f)
    val corner = Offset(c.x - ringSize.width / 2, c.y - ringSize.height / 2)
    val brush = Brush.horizontalGradient(
        if (bright) listOf(Cool, Color(0xFF8FA0FF), Color(0xFFFF8AD8))
        else listOf(Color(0xFFBEA5FF), Color(0xFFA5D7FF)),
        startX = corner.x, endX = corner.x + ringSize.width
    )
    val from = if (front) 0f else 180f
    rotate(tilt, c) {
        fun half(width: Float, alpha: Float) = drawArc(
            brush, from, 180f, false, corner, ringSize, alpha = alpha,
            style = Stroke(r * width), blendMode = BlendMode.Plus
        )
        half(if (bright) .16f else .075f, if (bright) .20f else .13f)
        if (bright) half(.07f, .34f)
        half(if (bright) .030f else .013f, if (bright) 1f else .80f)

        val angle = (time * if (bright) 2.6f else .8f) % TAU
        if ((sin(angle) >= 0f) == front) {
            val spark = Offset(c.x + ringSize.width / 2 * cos(angle), c.y + ringSize.height / 2 * sin(angle))
            drawCircle(
                Brush.radialGradient(listOf(Color.White, Color(0x668FB8FF), Color.Transparent), spark, r * .14f),
                r * .14f, spark, blendMode = BlendMode.Plus
            )
        }
    }
}

/** Sound arcs on both sides, rippling outwards. */
private fun DrawScope.arcs(c: Offset, r: Float, time: Float, loud: Float, color: Color) {
    for (i in 0 until 3) {
        val wave = .5f + .5f * sin(time * 5f - i * 1.3f)
        val reach = r * (1.30f + i * .27f + wave * .04f + loud * .08f)
        val alpha = ((.62f - i * .17f) * (.6f + .4f * wave) + loud * .25f).coerceIn(0f, 1f)
        val box = Size(reach * 2, reach * 2)
        val corner = Offset(c.x - reach, c.y - reach)
        for (start in floatArrayOf(-30f, 150f)) {
            drawArc(color, start, 60f, false, corner, box, alpha = alpha * .25f,
                style = Stroke(r * .09f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
            drawArc(color, start, 60f, false, corner, box, alpha = alpha,
                style = Stroke(r * .022f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        }
    }
}
