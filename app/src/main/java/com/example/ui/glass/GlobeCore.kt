package com.example.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.power.rememberEcoVisuals
import com.example.v6.UiPrefs
import com.example.v6.mask.MaskState
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Patches of surface "continents": longitude, latitude, size, brightness. */
private val Patches = Random(11).let { r ->
    List(90) {
        floatArrayOf(r.nextFloat() * 6.283f, (r.nextFloat() - .5f) * 2.6f, .05f + r.nextFloat() * .17f, .04f + r.nextFloat() * .13f)
    }
}

/**
 * The dark glass planet with a lit rim and one orbit ring. It moves only while ULTRON is
 * listening, working or speaking, and stays still when idle to save battery.
 */
@Composable
fun GlobeCore(state: MaskState, level: Float, modifier: Modifier) {
    val still = rememberEcoVisuals() || UiPrefs.reducedMotion(LocalContext.current)
    val active = state == MaskState.LISTENING || state == MaskState.THINKING || state == MaskState.SPEAKING || state == MaskState.ALERT
    val owner = LocalLifecycleOwner.current
    var turn by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active, still) {
        if (active && !still) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(33)
                turn = (turn + if (state == MaskState.THINKING) .045f else .016f) % 6.283f
            }
        }
    }
    val warm by animateColorAsState(
        when (state) {
            MaskState.SPEAKING -> Color(0xFFFFB98A)
            MaskState.ALERT, MaskState.ERROR -> Color(0xFFFFB020)
            MaskState.THINKING -> Color(0xFFE08CE8)
            else -> Color(0xFFC86BFF)
        }, tween(500), label = "warm"
    )
    val loud = level.coerceIn(0f, 1f)

    Canvas(modifier) {
        val r = size.minDimension * .30f * (1f + loud * .05f)
        val c = center
        val cool = Color(0xFF7CC4FF)
        val box = Rect(c.x - r, c.y - r, c.x + r, c.y + r)

        // Halo
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent, .62f to Color(0xFF5B6CFF).copy(alpha = .28f + loud * .2f), 1f to Color.Transparent,
                center = c, radius = r * 1.55f
            ), r * 1.55f, c
        )

        val ringSize = Size(r * 3.15f, r * 1.02f)
        val ringAt = Offset(c.x - ringSize.width / 2, c.y - ringSize.height / 2)
        val bright = state == MaskState.THINKING
        val ring = Brush.horizontalGradient(
            if (bright) listOf(cool, Color(0xFF8FA0FF), Color(0xFFFF8AD8))
            else listOf(Color(0x99B7B2E8), Color(0x66B7B2E8), Color(0xCCBFD6FF)),
            startX = ringAt.x, endX = ringAt.x + ringSize.width
        )
        fun halfRing(front: Boolean) = rotate(-17f, c) {
            val from = if (front) 0f else 180f
            if (bright) drawArc(ring, from, 180f, false, ringAt, ringSize, alpha = .3f, style = Stroke(r * .09f))
            drawArc(ring, from, 180f, false, ringAt, ringSize, style = Stroke(r * if (bright) .035f else .014f))
        }
        halfRing(front = false)

        // Body
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF02030E), Color(0xFF070B24), Color(0xFF18234F)),
                center = Offset(c.x - r * .12f, c.y - r * .05f), radius = r * 1.12f
            ), r, c
        )
        clipPath(Path().apply { addOval(box) }) {
            for (p in Patches) {
                val lon = p[0] + turn
                val depth = cos(lon) * cos(p[1])
                if (depth <= 0f) continue
                val at = Offset(c.x + r * sin(lon) * cos(p[1]), c.y + r * sin(p[1]))
                val s = r * p[2] * (.45f + .55f * sqrt(depth))
                // Rocky facets: an irregular polygon, flattened towards the edge of the sphere.
                val facet = Path()
                for (k in 0 until 7) {
                    val angle = k * .8976f + p[0]
                    val reach = s * (1.1f + .55f * sin(k * 2.7f + p[1] * 9f))
                    val x = at.x + cos(angle) * reach * (.35f + .65f * depth)
                    val y = at.y + sin(angle) * reach
                    if (k == 0) facet.moveTo(x, y) else facet.lineTo(x, y)
                }
                facet.close()
                drawPath(facet, Color(0xFF5F7FD6).copy(alpha = p[3] * 1.5f * depth))
            }
            // Lit edges: ice from the upper right, violet or warm from below. The middle stays dark.
            drawCircle(
                Brush.radialGradient(0f to Color.Transparent, .68f to Color.Transparent, 1f to cool.copy(alpha = .85f),
                    center = Offset(c.x - r * .2f, c.y + r * .14f), radius = r * 1.26f), r, c
            )
            drawCircle(
                Brush.radialGradient(0f to Color.Transparent, .68f to Color.Transparent, 1f to warm.copy(alpha = .9f),
                    center = Offset(c.x + r * .12f, c.y - r * .24f), radius = r * 1.28f), r, c
            )
            // Glass reflection
            drawOval(
                Brush.verticalGradient(listOf(Color(0x1CFFFFFF), Color.Transparent), box.top, c.y - r * .35f),
                Offset(c.x - r * .55f, box.top + r * .06f), Size(r * 1.1f, r * .55f)
            )
        }
        drawCircle(
            Brush.linearGradient(listOf(warm, Color(0xFF5A6CD8), cool), Offset(box.left, box.bottom), Offset(box.right, box.top)),
            r, c, style = Stroke(r * .022f)
        )
        halfRing(front = true)
    }
}
