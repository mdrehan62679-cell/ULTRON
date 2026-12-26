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
import kotlin.random.Random

private const val SHELL = 1500
private const val CORE = 420
private const val SPARKS = 220
private const val BANDS = 4
private const val TAU = (2.0 * PI).toFloat()

private class Spark(val angle: Float, val height: Float, val distance: Float, val speed: Float)

private class Field {
    val shell = ParticleShapes.sphere(SHELL)
    val core = ParticleShapes.sphere(CORE)
    val dust = Random(3).let { r -> List(SHELL) { V3(r.nextFloat() * 3.4f - 1.7f, r.nextFloat() * 3.4f - 1.7f, r.nextFloat() * 2f - 1f) } }
    val sparks = Random(9).let { r ->
        List(SPARKS) { Spark(r.nextFloat() * TAU, r.nextFloat() * 2f - 1f, 1.05f + r.nextFloat() * .4f, .1f + r.nextFloat() * .6f) }
    }
    val motion = Motion()
    var time = 0f
    var turn = 0f
    var voice = 0f
    var drag = 0f
    /** Age of each shock wave in seconds; negative means unused. */
    val waves = FloatArray(4) { -1f }
    var lastWave = 0f
    private var nextWave = 0

    fun wave() {
        waves[nextWave] = 0f
        nextWave = (nextWave + 1) % waves.size
        lastWave = time
    }

    fun advance(state: MaskState, loud: Float, dt: Float) {
        time += dt
        motion.approach(state, dt)
        turn += dt * motion.swirl
        drag *= 1f - dt * .5f
        val heard = if (state == MaskState.SPEAKING || state == MaskState.ALERT || state == MaskState.LISTENING) loud else 0f
        // Rises at once with the sound and falls away gently.
        voice += (heard - voice) * (dt * if (heard > voice) 28f else 8f).coerceAtMost(1f)
        for (i in waves.indices) if (waves[i] >= 0f) waves[i] = if (waves[i] > 1.1f) -1f else waves[i] + dt
        val gap = time - lastWave
        when {
            (state == MaskState.SPEAKING || state == MaskState.ALERT) && voice > .42f && gap > .28f -> wave()
            state == MaskState.LISTENING && gap > 1.4f -> wave()
        }
    }
}

/**
 * A 3D holographic particle cloud: it glows, shakes and ripples with the real microphone or
 * playback loudness. Frames are only produced while visible; idle runs slowly and sleep stops.
 */
@Composable
fun ParticleHologram(state: MaskState, level: Float, modifier: Modifier) {
    val context = LocalContext.current
    val still = rememberEcoVisuals() || UiPrefs.reducedMotion(context)
    val owner = LocalLifecycleOwner.current
    val field = remember { Field() }
    var frame by remember { mutableIntStateOf(0) }
    val loud by rememberUpdatedState(level.coerceIn(0f, 1f))

    LaunchedEffect(state, still) {
        if (still) {
            repeat(60) { field.motion.approach(state, .1f) }
            frame++
            return@LaunchedEffect
        }
        // A burst marks every change of state.
        if (state != MaskState.SLEEP && state != MaskState.IDLE) field.wave()
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                if (state == MaskState.SLEEP && field.motion.asleep()) break
                // Idle only drifts, so about 10 frames a second are enough.
                if (state == MaskState.IDLE && field.motion.radius < .57f) delay(80)
                val now = withFrameNanos { it }
                if (last != 0L && now - last < 30_000_000L) continue
                val dt = if (last == 0L) .033f else ((now - last) / 1e9f).coerceAtMost(.12f)
                last = now
                field.advance(state, loud, dt)
                frame++
            }
        }
    }

    // A sideways swipe turns the cloud by hand.
    val turnable = modifier.pointerInput(Unit) {
        detectHorizontalDragGestures { change, amount ->
            change.consume()
            field.drag = (field.drag + amount / size.width * 3f).coerceIn(-2.5f, 2.5f)
            frame++
        }
    }
    Canvas(turnable) { frame.let { draw(field, state) } }
}

private fun DrawScope.draw(field: Field, state: MaskState) {
    val m = field.motion
    val t = field.time
    val v = field.voice
    val unit = size.minDimension / 2.9f
    val alarm = state == MaskState.ALERT || state == MaskState.ERROR
    val thinking = state == MaskState.THINKING
    // Red while ULTRON's voice is really playing.
    val red = alarm || state == MaskState.SPEAKING
    val main = when {
        red -> Color(0xFFFF3348)
        thinking -> Color(0xFF6E8BFF)
        else -> Color(0xFF1FD6FF)
    }
    val hot = if (red) Color(0xFFFFC2C8) else Color(0xFFD6F8FF)
    val accent = if (red) Color(0xFFFF8A3D) else Color(0xFF9B6BFF)

    // The whole cloud trembles with the voice.
    val shake = v * unit * .055f
    val c = center + Offset(sin(t * 61f) * shake, cos(t * 47f) * shake)
    val visible = (1f - m.scatter).coerceIn(0f, 1f)

    drawCircle(
        Brush.radialGradient(
            listOf(main.copy(alpha = (.20f + .30f * v) * m.bright), accent.copy(alpha = .07f * m.bright), Color.Transparent),
            c, size.minDimension / 2f
        ),
        size.minDimension / 2f, c
    )

    val yaw = field.turn + field.drag
    val tilt = .35f + sin(t * .4f) * .18f
    fun place(x: Float, y: Float, z: Float, spin: Float): V3 {
        val x1 = x * cos(spin) + z * sin(spin)
        val z1 = -x * sin(spin) + z * cos(spin)
        return V3(x1, y * cos(tilt) - z1 * sin(tilt), y * sin(tilt) + z1 * cos(tilt))
    }
    fun screen(p: V3): Offset {
        val k = 3.4f / (3.4f - p.z)
        return Offset(c.x + p.x * unit * k, c.y + p.y * unit * k)
    }
    fun band(z: Float, reach: Float) = ((z / reach * .5f + .5f) * BANDS).toInt().coerceIn(0, BANDS - 1)
    fun paint(groups: Array<ArrayList<Offset>>, color: Color, strength: Float, dot: Float, glow: Boolean) {
        groups.forEachIndexed { i, points ->
            if (points.isEmpty()) return@forEachIndexed
            val near = (i + 1f) / BANDS
            val a = (strength * (.18f + .82f * near * near)).coerceIn(0f, 1f)
            val width = dot * (.7f + .8f * near)
            if (glow && i >= BANDS - 2) {
                drawPoints(points, PointMode.Points, color.copy(alpha = a * .16f), width * 4.5f, StrokeCap.Round, blendMode = BlendMode.Plus)
            }
            drawPoints(points, PointMode.Points, color.copy(alpha = a), width, StrokeCap.Round, blendMode = BlendMode.Plus)
        }
    }
    fun groups() = Array(BANDS) { ArrayList<Offset>(700) }

    // outer shell: flowing waves on the surface, pushed out by the voice
    val shell = groups()
    val crests = groups()
    for (i in 0 until SHELL) {
        val s = field.shell[i]
        val flow = sin(s.x * 3.1f + t * 2.2f) * sin(s.y * 3.7f - t * 1.7f) * sin(s.z * 2.9f + t * 1.3f)
        val spike = if (i % 7 == 0) v * .38f * (.5f + .5f * sin(i + t * 23f)) else 0f
        val r = m.radius * (1f + flow * (.10f + .34f * v) + spike + .02f * sin(t * 2f))
        val d = field.dust[i]
        val p = place(s.x * r, s.y * r, s.z * r, yaw + m.twist * s.y * sin(t * .9f))
        val w = V3(p.x + (d.x - p.x) * m.scatter, p.y + (d.y - p.y) * m.scatter, p.z + (d.z - p.z) * m.scatter)
        (if (flow > .28f || spike > .12f) crests else shell)[band(w.z, 1.2f)].add(screen(w))
    }
    paint(shell, main, .80f * m.bright, 1.7.dp.toPx(), false)
    paint(crests, hot, .95f * m.bright, 2.0.dp.toPx(), true)

    // inner core, turning the other way
    val core = groups()
    val heart = m.radius * (.42f + .16f * v + .03f * sin(t * 4f))
    for (i in 0 until CORE) {
        val s = field.core[i]
        val r = heart * (1f + .18f * sin(i * 1.7f + t * 5f))
        core[band(s.z, 1f)].add(screen(place(s.x * r, s.y * r, s.z * r, -yaw * 1.7f)))
    }
    paint(core, accent, .85f * m.bright * visible, 1.8.dp.toPx(), true)

    val r = unit * heart * (1.5f + v)
    if (r > 1f) drawCircle(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = .85f * m.bright * visible), main.copy(alpha = .35f * m.bright * visible), Color.Transparent), c, r
        ),
        r, c, blendMode = BlendMode.Plus
    )

    // three tilted rings with bright comets running round them
    if (m.rings > .02f) {
        val orbit = groups()
        val comets = groups()
        for (ring in 0 until 3) {
            val radius = m.radius * (1.22f + ring * .12f) * (1f + v * .06f)
            val lean = .5f + ring * 1.05f
            val run = t * (.7f + ring * .35f) * (if (ring == 1) -1f else 1f) * (1f + m.twist)
            for (k in 0 until 110) {
                val a = k * TAU / 110f
                val x = cos(a) * radius
                val y = sin(a) * radius * cos(lean)
                val z = sin(a) * radius * sin(lean)
                val p = place(x, y, z, yaw * .4f + ring * 2.1f)
                // distance behind the comet head, 0..1
                val trail = (((run - a) / TAU * 2f) % 1f + 1f) % 1f
                (if (trail < .16f) comets else orbit)[band(p.z, 1.5f)].add(screen(p))
            }
        }
        paint(orbit, main, .38f * m.rings * visible, 1.1.dp.toPx(), false)
        paint(comets, hot, m.rings * visible, 2.4.dp.toPx(), true)
    }

    // drifting sparks
    val sparks = groups()
    for (s in field.sparks) {
        val a = s.angle + t * s.speed * (1f + m.twist)
        val rise = ((s.height + t * s.speed * .25f + 1f) % 2f + 2f) % 2f - 1f
        val d = s.distance * (1f + v * .12f)
        val p = place(cos(a) * d * m.radius, rise * 1.15f, sin(a) * d * m.radius, 0f)
        sparks[band(p.z, 1.6f)].add(screen(p))
    }
    paint(sparks, hot, .55f * m.bright * visible, 1.2.dp.toPx(), false)

    // voice ring: bars that jump with the sound
    if (v > .02f) {
        val bars = ArrayList<Offset>(144)
        for (k in 0 until 72) {
            val a = k * TAU / 72f + t * .3f
            val from = unit * m.radius * 1.34f
            val to = from + unit * v * .30f * (.25f + .75f * kotlin.math.abs(sin(k * 2.3f + t * 17f)))
            bars.add(Offset(c.x + cos(a) * from, c.y + sin(a) * from))
            bars.add(Offset(c.x + cos(a) * to, c.y + sin(a) * to))
        }
        drawPoints(bars, PointMode.Lines, main.copy(alpha = .75f * visible), 2.dp.toPx(), StrokeCap.Round, blendMode = BlendMode.Plus)
    }

    // shock waves: outwards while speaking, inwards while listening
    for (age in field.waves) {
        if (age < 0f) continue
        val p = (age / 1.1f).coerceIn(0f, 1f)
        val along = if (state == MaskState.LISTENING) 1f - p else p
        drawCircle(
            main.copy(alpha = (1f - p) * .55f * visible), unit * (m.radius * .5f + along * .95f), c,
            style = Stroke((1f + 3f * (1f - p)).dp.toPx()), blendMode = BlendMode.Plus
        )
    }
}
