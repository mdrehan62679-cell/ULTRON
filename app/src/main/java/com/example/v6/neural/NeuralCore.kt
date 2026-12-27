package com.example.v6.neural

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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

private const val NODES = 360
private const val DUST = 900
private val Electric = Color(0xFF2F7BFF)
private val Cyan = Color(0xFF35E0FF)
private val Silver = Color(0xFFC9D4E3)
private val Warning = Color(0xFFFFB020)

private class Mesh {
    // Nodes spread evenly on a sphere (Fibonacci lattice); dust fills the inside.
    val nodes = Array(NODES) { i ->
        val y = 1f - 2f * (i + .5f) / NODES
        val r = sqrt(1f - y * y)
        val a = i * 2.39996f
        floatArrayOf(r * cos(a), y, r * sin(a))
    }
    val dust = Random(7).let { r ->
        Array(DUST) {
            val n = nodes[r.nextInt(NODES)]
            val d = .25f + r.nextFloat() * .7f
            floatArrayOf(n[0] * d, n[1] * d, n[2] * d)
        }
    }
    // Links between close nodes, computed once.
    val links: IntArray = buildList {
        for (i in 0 until NODES) for (j in i + 1 until NODES) {
            var d = 0f
            for (k in 0..2) d += (nodes[i][k] - nodes[j][k]).let { it * it }
            if (d < .058f) { add(i); add(j) }
        }
    }.toIntArray()
    var time = 0f
    var turn = 0f
    var level = 0f
    var spread = 1f
    var activity = 0f

    fun advance(state: MaskState, loud: Float, dt: Float) {
        val (speed, size, busy) = when (state) {
            MaskState.LISTENING -> Triple(.35f, 1.04f, .35f)
            MaskState.THINKING -> Triple(1.1f, 1f, 1f)
            MaskState.SPEAKING, MaskState.ALERT -> Triple(.45f, 1.02f, .55f)
            MaskState.ERROR -> Triple(.08f, .94f, .2f)
            MaskState.SLEEP -> Triple(.05f, .9f, 0f)
            else -> Triple(.18f, 1f, .1f)
        }
        val ease = (dt * 4f).coerceAtMost(1f)
        spread += (size - spread) * ease
        activity += (busy - activity) * ease
        level += (loud - level) * (dt * if (loud > level) 24f else 8f).coerceAtMost(1f)
        time += dt
        turn += dt * speed
    }
}

/**
 * The Neural Core: a turning sphere of linked particles that follows ULTRON's state and the real
 * voice level. It only animates while visible, runs slowly when idle and stands still in eco mode.
 */
@Composable
fun NeuralCore(state: MaskState, level: Float, modifier: Modifier) {
    val context = LocalContext.current
    val still = rememberEcoVisuals() || UiPrefs.reducedMotion(context)
    val owner = LocalLifecycleOwner.current
    val mesh = remember { Mesh() }
    var frame by remember { mutableIntStateOf(0) }
    val loud by rememberUpdatedState(level.coerceIn(0f, 1f))

    LaunchedEffect(state, still) {
        if (still) {
            repeat(30) { mesh.advance(state, 0f, .1f) }
            frame++
            return@LaunchedEffect
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                delay(if (state == MaskState.IDLE || state == MaskState.SLEEP) 66L else 33L)
                val now = withFrameNanos { it }
                val dt = if (last == 0L) .033f else ((now - last) / 1e9f).coerceAtMost(.12f)
                last = now
                mesh.advance(state, loud, dt)
                frame++
            }
        }
    }

    val x = remember { FloatArray(NODES) }
    val y = remember { FloatArray(NODES) }
    val z = remember { FloatArray(NODES) }
    Canvas(modifier) {
        frame.let { }
        val radius = size.minDimension * .36f * mesh.spread * (1f + mesh.level * .12f)
        val mid = center
        val main = if (state == MaskState.ERROR || state == MaskState.ALERT) Warning else Electric
        val bright = if (state == MaskState.ERROR || state == MaskState.ALERT) Warning else Cyan
        val cs = cos(mesh.turn)
        val sn = sin(mesh.turn)
        val tc = cos(.38f)
        val ts = sin(.38f)

        fun project(p: FloatArray, wobble: Float): Offset {
            val rx = p[0] * cs + p[2] * sn
            val rz = p[2] * cs - p[0] * sn
            val ry = p[1] * tc - rz * ts
            val depth = rz * tc + p[1] * ts
            val scale = radius * wobble * (1f + depth * .18f)
            return Offset(mid.x + rx * scale, mid.y + ry * scale)
        }

        drawCircle(
            Brush.radialGradient(
                listOf(main.copy(alpha = .30f + mesh.level * .25f), Color.Transparent),
                center = mid, radius = radius * 1.35f
            ),
            radius = radius * 1.35f, center = mid
        )

        for (i in 0 until NODES) {
            val p = mesh.nodes[i]
            val wave = 1f + sin(mesh.time * 3f + p[1] * 7f) * (.012f + mesh.level * .09f)
            val o = project(p, wave)
            x[i] = o.x
            y[i] = o.y
            z[i] = p[2] * cs - p[0] * sn
        }

        val back = ArrayList<Offset>(mesh.links.size)
        val front = ArrayList<Offset>(mesh.links.size)
        val lit = ArrayList<Offset>()
        val pulse = (mesh.time * 9f).toInt()
        var i = 0
        while (i < mesh.links.size) {
            val a = mesh.links[i]
            val b = mesh.links[i + 1]
            val list = if (mesh.activity > .25f && (i / 2 + pulse) % 17 == 0) lit else if (z[a] > 0f) front else back
            list.add(Offset(x[a], y[a]))
            list.add(Offset(x[b], y[b]))
            i += 2
        }
        val px = size.minDimension / 360f
        drawPoints(back, PointMode.Lines, main.copy(alpha = .14f), strokeWidth = px)
        drawPoints(front, PointMode.Lines, main.copy(alpha = .42f), strokeWidth = px)
        drawPoints(lit, PointMode.Lines, bright.copy(alpha = mesh.activity), strokeWidth = px * 1.8f)

        val nearNodes = ArrayList<Offset>(NODES)
        val farNodes = ArrayList<Offset>(NODES)
        for (n in 0 until NODES) (if (z[n] > 0f) nearNodes else farNodes).add(Offset(x[n], y[n]))
        drawPoints(farNodes, PointMode.Points, main.copy(alpha = .45f), strokeWidth = px * 2.4f, cap = StrokeCap.Round)
        drawPoints(nearNodes, PointMode.Points, bright, strokeWidth = px * 3.4f, cap = StrokeCap.Round)
        drawPoints(mesh.dust.map { project(it, 1f) }, PointMode.Points, Silver.copy(alpha = .35f), strokeWidth = px * 1.5f, cap = StrokeCap.Round)

        // Three tilted energy rings.
        for (ring in 0..2) {
            rotate(ring * 60f + mesh.turn * (18f + ring * 9f), mid) {
                val w = radius * (2.45f + ring * .12f)
                val h = radius * (.62f + ring * .1f)
                drawArc(
                    bright.copy(alpha = .16f + mesh.activity * .3f), mesh.turn * 70f + ring * 100f, 210f, false,
                    topLeft = Offset(mid.x - w / 2f, mid.y - h / 2f), size = Size(w, h),
                    style = Stroke(px * 1.4f, cap = StrokeCap.Round)
                )
            }
        }

        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = .85f), bright.copy(alpha = .35f), Color.Transparent),
                center = mid, radius = radius * .34f
            ),
            radius = radius * (.3f + mesh.level * .1f), center = mid
        )
    }
}
