package com.example.v6.mask

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.power.rememberEcoVisuals
import com.example.v6.UiPrefs
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val PARTICLES = 1800

private class Scene {
    val face = MaskModel.surfacePoints(PARTICLES)
    val globe = MaskModel.spherePoints(PARTICLES, 1.02f)
    val core = MaskModel.spherePoints(PARTICLES, .30f)
    val dust = Random(3).let { r -> List(PARTICLES) { V3(r.nextFloat() * 3.6f - 1.8f, r.nextFloat() * 3.6f - 1.8f, r.nextFloat() * 2f - 1f) } }
    val form = Formation()
    var time = 0f
    var mouth = 0f
    var drag = 0f
}

/**
 * The 3D holographic mask. [level] is the real microphone or playback loudness. Frames are
 * only produced while the screen is visible; idle runs slowly and sleep stops completely.
 */
@Composable
fun IronMask(state: MaskState, level: Float, modifier: Modifier) {
    val context = LocalContext.current
    val still = rememberEcoVisuals() || UiPrefs.reducedMotion(context)
    val owner = LocalLifecycleOwner.current
    val scene = remember { Scene() }
    var frame by remember { mutableIntStateOf(0) }
    val loud by rememberUpdatedState(level.coerceIn(0f, 1f))

    LaunchedEffect(state, still) {
        if (still) {
            repeat(60) { scene.form.approach(state, .1f) }
            scene.mouth = 0f
            frame++
            return@LaunchedEffect
        }
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                val settled = scene.form.settled(state)
                if (settled && state == MaskState.SLEEP) break
                // Idle only breathes, so about 8 frames a second are enough.
                if (settled && state == MaskState.IDLE) delay(110)
                val now = withFrameNanos { it }
                if (last != 0L && now - last < 30_000_000L) continue
                val dt = if (last == 0L) .033f else ((now - last) / 1e9f).coerceAtMost(.12f)
                last = now
                scene.time += dt
                scene.drag *= 1f - (dt * .5f)
                scene.form.approach(state, dt)
                val want = if (state == MaskState.SPEAKING || state == MaskState.ALERT) loud else 0f
                scene.mouth += (want - scene.mouth) * (dt * 22f).coerceAtMost(1f)
                frame++
            }
        }
    }

    // A sideways swipe turns the head by hand.
    val turnable = modifier.pointerInput(Unit) {
        detectHorizontalDragGestures { change, amount ->
            change.consume()
            scene.drag = (scene.drag + amount / size.width * 3f).coerceIn(-1.4f, 1.4f)
            frame++
        }
    }
    Canvas(turnable) {
        frame.let { draw(scene, state, loud) }
    }
}

/** Line segments sorted by how near they are, so a whole group is drawn in one call. */
private class Layers {
    val groups = Array(LAYERS) { ArrayList<Offset>(2600) }
    fun add(a: Offset, b: Offset, depth: Float) {
        val i = ((depth / .8f * .5f + .5f) * LAYERS).toInt().coerceIn(0, LAYERS - 1)
        groups[i].add(a); groups[i].add(b)
    }

    companion object { const val LAYERS = 5 }
}

private fun DrawScope.draw(scene: Scene, state: MaskState, level: Float) {
    val t = scene.time
    val f = scene.form
    val unit = size.minDimension / 2.75f
    val alarm = state == MaskState.ALERT || state == MaskState.ERROR
    val main = if (alarm) Color(0xFFFF3C50) else Color(0xFF28D2FF)
    val ice = if (alarm) Color(0xFFFFD0D4) else Color(0xFFC4F2FF)
    val deep = if (alarm) Color(0xFF5A0A14) else Color(0xFF08306B)
    val c = center

    val yaw = sin(t * .6f) * .50f + scene.drag
    val nod = sin(t * 1.1f) * .05f + .05f + if (state == MaskState.LISTENING) .07f else 0f
    fun turned(x: Float, y: Float, z: Float, a: Float, b: Float): V3 {
        val x1 = x * cos(a) + z * sin(a)
        val z1 = -x * sin(a) + z * cos(a)
        return V3(x1, y * cos(b) - z1 * sin(b), y * sin(b) + z1 * cos(b))
    }
    // Real perspective: nearer parts are drawn larger.
    fun screen(v: V3): Offset {
        val k = 3.6f / (3.6f - v.z)
        return Offset(c.x + v.x * unit * k, c.y + v.y * unit * k)
    }

    // dark smoke and bloom
    val glow = .14f + level * .18f
    drawCircle(
        Brush.radialGradient(listOf(main.copy(alpha = glow * (1f - f.dust)), deep.copy(alpha = .12f * (1f - f.dust)), Color.Transparent), c, size.minDimension / 2f),
        size.minDimension / 2f, c
    )

    // particles
    val spin = t * 1.6f
    val scatter = sqrt(f.dust.coerceIn(0f, 1f))
    val near = ArrayList<Offset>(PARTICLES)
    val middle = ArrayList<Offset>(PARTICLES)
    val far = ArrayList<Offset>(PARTICLES)
    for (i in 0 until PARTICLES) {
        val m = scene.face[i]; val g = scene.globe[i]; val k = scene.core[i]; val d = scene.dust[i]
        val gx = g.x * cos(spin) + g.z * sin(spin)
        val gz = -g.x * sin(spin) + g.z * cos(spin)
        val pulse = 1f + .08f * sin(t * 2f + i)
        val x = m.x * f.mask + gx * f.globe + k.x * pulse * f.core + d.x * f.dust
        val y = (m.y + MaskModel.jawDrop(m) * scene.mouth) * f.mask + g.y * f.globe + k.y * pulse * f.core + d.y * f.dust
        val z = m.z * f.mask + gz * f.globe + k.z * pulse * f.core
        val v = turned(x, y, z, yaw * f.mask, nod * f.mask)
        (if (v.z > .35f) near else if (v.z > -.1f) middle else far).add(screen(v))
    }
    val alpha = 1f - scatter * .95f
    val dot = 1.3.dp.toPx()
    drawPoints(far, PointMode.Points, main.copy(alpha = .20f * alpha), dot, StrokeCap.Round, blendMode = BlendMode.Plus)
    drawPoints(middle, PointMode.Points, main.copy(alpha = .45f * alpha), dot * 1.2f, StrokeCap.Round, blendMode = BlendMode.Plus)
    drawPoints(near, PointMode.Points, main.copy(alpha = .85f * alpha), dot * 1.5f, StrokeCap.Round, blendMode = BlendMode.Plus)

    // globe wireframe
    if (f.globe > .02f) {
        for (ring in 0 until 6) {
            val path = Path()
            val turn = spin + ring * (PI.toFloat() / 6f)
            for (s in 0..48) {
                val a = s * 2f * PI.toFloat() / 48f
                val p = screen(turned(cos(a) * cos(turn) * 1.02f, sin(a) * 1.02f, cos(a) * sin(turn) * 1.02f, 0f, .35f))
                if (s == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, main.copy(alpha = .28f * f.globe), style = Stroke(1.dp.toPx()))
        }
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = .8f * f.globe), main.copy(alpha = .4f * f.globe), Color.Transparent), c, unit * .45f),
            unit * .45f, c
        )
    }

    // idle core
    if (f.core > .02f) {
        val r = unit * (.22f + .02f * sin(t * 2f))
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .9f * f.core), main.copy(alpha = .5f * f.core), Color.Transparent), c, r), r, c)
    }

    val solid = ((f.mask - .35f) / .65f).coerceIn(0f, 1f)
    if (solid <= 0f) return

    fun layers(lines: List<List<V3>>): Layers {
        val out = Layers()
        for (line in lines) {
            var last: Offset? = null
            var lastZ = 0f
            for (v in line) {
                val w = turned(v.x, v.y + MaskModel.jawDrop(v) * scene.mouth, v.z, yaw, nod)
                val p = screen(w)
                last?.let { out.add(it, p, (w.z + lastZ) / 2f) }
                last = p
                lastZ = w.z
            }
        }
        return out
    }
    /** Far lines are faint and near lines bright; a wide soft pass gives the glow. */
    fun paint(lines: Layers, color: Color, strength: Float, width: Float, bloom: Boolean) {
        lines.groups.forEachIndexed { i, points ->
            if (points.isEmpty()) return@forEachIndexed
            val k = (i + .5f) / Layers.LAYERS
            val a = (strength * (.12f + .88f * k * k) * solid).coerceIn(0f, 1f)
            if (bloom && k > .4f) {
                drawPoints(points, PointMode.Lines, color.copy(alpha = a * .22f), width * 5f, StrokeCap.Round, blendMode = BlendMode.Plus)
            }
            drawPoints(points, PointMode.Lines, color.copy(alpha = a), width, StrokeCap.Round, blendMode = BlendMode.Plus)
        }
    }

    paint(layers(MaskModel.contours), main, .42f, .8.dp.toPx(), false)
    paint(layers(MaskModel.meridians), main, .26f, .8.dp.toPx(), false)
    paint(layers(MaskModel.seams), ice, .95f, 1.3.dp.toPx(), true)
    paint(layers(MaskModel.mouth), ice, .55f + .45f * scene.mouth, 1.3.dp.toPx(), true)

    // eyes
    val eyePower = when (state) {
        MaskState.LISTENING -> .80f + .20f * sin(t * 5f) + level * .2f
        MaskState.SPEAKING, MaskState.ALERT -> .75f + level * .5f
        else -> .85f
    }.coerceIn(0f, 1f) * solid
    for (eye in MaskModel.eyes) {
        val points = eye.map { turned(it.x, it.y, it.z, yaw, nod) }
        if (points.map { it.z }.average() < .12) continue
        val flat = points.map { screen(it) }
        val mid = Offset(flat.map { it.x }.average().toFloat(), flat.map { it.y }.average().toFloat())
        val r = unit * (.34f + .10f * level)
        drawCircle(
            Brush.radialGradient(listOf(main.copy(alpha = .75f * eyePower), Color.Transparent), mid, r), r, mid,
            blendMode = BlendMode.Plus
        )
        val path = Path().apply {
            flat.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }
        drawPath(path, ice.copy(alpha = eyePower))
        drawPath(path, main.copy(alpha = solid), style = Stroke(1.5.dp.toPx()))
    }

    // two thin orbit rings
    for ((index, ring) in listOf(Triple(1.30f, 1.32f, .55f), Triple(1.22f, 1.85f, .32f)).withIndex()) {
        val (radius, tilt, strength) = ring
        val turn = t * (if (index == 0) .5f else -.35f)
        val out = Layers()
        var last: Offset? = null
        var lastZ = 0f
        for (s in 0..96) {
            val u = s * 2f * PI.toFloat() / 96f
            val w = turned(cos(u) * radius, sin(u) * radius * cos(tilt) + .05f, sin(u) * radius * sin(tilt), 0f, 0f)
            val p = screen(w)
            // Every fourth piece is left out so the ring is seen to turn.
            val dash = ((s + (turn * 15f).toInt()) % 12 + 12) % 12 < 9
            if (dash) last?.let { out.add(it, p, (w.z + lastZ) / 2f) }
            last = p
            lastZ = w.z
        }
        paint(out, main, strength, 1.dp.toPx(), false)
    }

    // hologram scan line
    val sy = c.y + sin(t * 1.3f) * unit * 1.2f
    drawLine(
        Brush.horizontalGradient(listOf(Color.Transparent, main.copy(alpha = .5f * solid), Color.Transparent), c.x - unit, c.x + unit),
        Offset(c.x - unit, sy), Offset(c.x + unit, sy), 1.5.dp.toPx()
    )
}
