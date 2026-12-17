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

private const val PARTICLES = 420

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

private class Projected(val path: Path, val depth: Float, val light: Float, val part: Part, val center: Offset)

private fun DrawScope.draw(scene: Scene, state: MaskState, level: Float) {
    val t = scene.time
    val f = scene.form
    val unit = size.minDimension / 2.75f
    val main = when (state) {
        MaskState.ALERT, MaskState.ERROR -> Color(0xFFFF3B4E)
        else -> Color(0xFF27D8FF)
    }
    val deep = if (state == MaskState.ALERT || state == MaskState.ERROR) Color(0xFF5A0A14) else Color(0xFF08306B)
    val c = center

    val yaw = sin(t * .7f) * .55f + scene.drag
    val nod = sin(t * 1.1f) * .05f + if (state == MaskState.LISTENING) .07f else 0f
    fun turned(x: Float, y: Float, z: Float, a: Float, b: Float): V3 {
        val x1 = x * cos(a) + z * sin(a)
        val z1 = -x * sin(a) + z * cos(a)
        return V3(x1, y * cos(b) - z1 * sin(b), y * sin(b) + z1 * cos(b))
    }
    // Real perspective: nearer parts are drawn larger.
    fun screen(v: V3): Offset {
        val k = 3.2f / (3.2f - v.z)
        return Offset(c.x + v.x * unit * k, c.y + v.y * unit * k)
    }
    fun project(x: Float, y: Float, z: Float, a: Float, b: Float): Pair<Offset, Float> {
        val v = turned(x, y, z, a, b)
        return screen(v) to v.z
    }

    // dark smoke and bloom
    val glow = .16f + level * .22f
    drawCircle(
        Brush.radialGradient(listOf(main.copy(alpha = glow * (1f - f.dust)), deep.copy(alpha = .10f * (1f - f.dust)), Color.Transparent), c, size.minDimension / 2f),
        size.minDimension / 2f, c
    )

    // particles
    val spin = t * 1.6f
    val scatter = sqrt(f.dust.coerceIn(0f, 1f))
    val near = ArrayList<Offset>(PARTICLES)
    val far = ArrayList<Offset>(PARTICLES)
    for (i in 0 until PARTICLES) {
        val m = scene.face[i]; val g = scene.globe[i]; val k = scene.core[i]; val d = scene.dust[i]
        val gx = g.x * cos(spin) + g.z * sin(spin)
        val gz = -g.x * sin(spin) + g.z * cos(spin)
        val pulse = 1f + .08f * sin(t * 2f + i)
        val x = m.x * f.mask + gx * f.globe + k.x * pulse * f.core + d.x * f.dust
        val y = m.y * f.mask + g.y * f.globe + k.y * pulse * f.core + d.y * f.dust
        val z = m.z * f.mask + gz * f.globe + k.z * pulse * f.core
        val p = project(x, y, z, yaw * f.mask, nod * f.mask)
        if (p.second > 0f) near.add(p.first) else far.add(p.first)
    }
    val dot = (1.6f - .5f * f.mask).dp.toPx()
    val alpha = (1f - scatter * .95f) * (1f - .55f * f.mask)
    drawPoints(far, PointMode.Points, main.copy(alpha = .35f * alpha), dot, StrokeCap.Round)
    drawPoints(near, PointMode.Points, main.copy(alpha = .95f * alpha), dot * 1.25f, StrokeCap.Round)

    // globe wireframe
    if (f.globe > .02f) {
        for (ring in 0 until 6) {
            val path = Path()
            val turn = spin + ring * (PI.toFloat() / 6f)
            for (s in 0..48) {
                val a = s * 2f * PI.toFloat() / 48f
                val p = project(cos(a) * cos(turn) * 1.02f, sin(a) * 1.02f, cos(a) * sin(turn) * 1.02f, 0f, .35f).first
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

    // armour plates, far ones first
    val solid = ((f.mask - .35f) / .65f).coerceIn(0f, 1f)
    if (solid <= 0f) return
    val shapes = ArrayList<Projected>(MaskModel.faces.size)
    for (face in MaskModel.faces) {
        val world = face.points.map { v ->
            val drop = MaskModel.jawDrop(face.part, v) * scene.mouth
            turned(v.x, v.y + drop, v.z, yaw, nod)
        }
        // Newell's method gives a reliable normal even for thin or slightly bent faces.
        var nx = 0f; var ny = 0f; var nz = 0f
        for (i in world.indices) {
            val p = world[i]; val q = world[(i + 1) % world.size]
            nx += (p.y - q.y) * (p.z + q.z); ny += (p.z - q.z) * (p.x + q.x); nz += (p.x - q.x) * (p.y + q.y)
        }
        val mid = V3(
            world.map { it.x }.average().toFloat(), world.map { it.y }.average().toFloat(), world.map { it.z }.average().toFloat()
        )
        // Make the normal point away from the middle of the head.
        val core = turned(0f, 0f, -.25f, yaw, nod)
        if (nx * (mid.x - core.x) + ny * (mid.y - core.y) + nz * (mid.z - core.z) < 0f) { nx = -nx; ny = -ny; nz = -nz }
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        if (face.shell && nz / len < -.05f) continue
        val diffuse = ((nx * -.55f + ny * -.50f + nz * .67f) / len).coerceIn(0f, 1f)
        val pts = world.map { screen(it) }
        val path = Path().apply {
            pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            close()
        }
        val detail = face.part == Part.EYE || face.part == Part.MOUTH
        shapes.add(
            Projected(
                path, mid.z + if (detail) .08f else 0f, diffuse, face.part,
                Offset(pts.map { it.x }.average().toFloat(), pts.map { it.y }.average().toFloat())
            )
        )
    }
    shapes.sortBy { it.depth }

    val steel = Color(0xFF9FD8F5)
    val shadow = Color(0xFF04101F)
    val eyePower = when (state) {
        MaskState.LISTENING -> .80f + .20f * sin(t * 5f) + level * .2f
        MaskState.SPEAKING, MaskState.ALERT -> .70f + level * .5f
        else -> .85f
    }.coerceIn(0f, 1f)
    for (s in shapes) {
        when (s.part) {
            Part.EYE -> {
                val r = unit * (.30f + .08f * level)
                drawCircle(Brush.radialGradient(listOf(main.copy(alpha = .65f * eyePower * solid), Color.Transparent), s.center, r), r, s.center)
                drawPath(s.path, Color.White.copy(alpha = eyePower * solid))
                drawPath(s.path, main.copy(alpha = solid), style = Stroke(1.5.dp.toPx()))
            }
            Part.MOUTH -> drawPath(s.path, main.copy(alpha = (.30f + .70f * scene.mouth) * solid))
            else -> {
                val base = when (s.part) {
                    Part.DARK -> mix(shadow, deep, s.light * .5f)
                    Part.CREST -> mix(deep, steel, s.light * s.light)
                    else -> mix(mix(shadow, mix(deep, steel, .55f), s.light), Color.White, s.light * s.light * s.light * s.light * .55f)
                }
                drawPath(s.path, base.copy(alpha = .93f * solid))
                drawPath(s.path, main.copy(alpha = (.14f + .20f * level + .40f * (s.light * s.light * s.light)) * solid), style = Stroke(1.dp.toPx()))
            }
        }
    }

    // hologram scan line
    val sy = c.y + sin(t * 1.3f) * unit * 1.2f
    drawLine(
        Brush.horizontalGradient(listOf(Color.Transparent, main.copy(alpha = .5f * solid), Color.Transparent), c.x - unit, c.x + unit),
        Offset(c.x - unit, sy), Offset(c.x + unit, sy), 1.5.dp.toPx()
    )
}

private fun mix(a: Color, b: Color, t: Float): Color {
    val k = t.coerceIn(0f, 1f)
    return Color(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k)
}
