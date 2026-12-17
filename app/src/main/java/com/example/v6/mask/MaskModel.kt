package com.example.v6.mask

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class V3(val x: Float, val y: Float, val z: Float)

/**
 * ULTRON's own holographic head: a smooth 3D surface with brow, eye sockets, nose, cheeks and
 * chin, drawn as contour lines, particles and glowing seams. x is right, y is down, z is front.
 */
object MaskModel {
    private val levels = floatArrayOf(-1.22f, -1.15f, -1.0f, -.75f, -.45f, -.15f, .15f, .42f, .66f, .86f, 1.00f, 1.08f)
    private val widths = floatArrayOf(.05f, .34f, .58f, .76f, .83f, .82f, .78f, .68f, .56f, .42f, .27f, .10f)
    private val depths = floatArrayOf(.02f, .30f, .52f, .68f, .76f, .76f, .76f, .72f, .66f, .58f, .46f, .30f)

    private fun profile(values: FloatArray, y: Float): Float {
        if (y <= levels.first()) return values.first()
        for (i in 1 until levels.size) if (y <= levels[i]) {
            val k = (y - levels[i - 1]) / (levels[i] - levels[i - 1])
            return values[i - 1] + (values[i] - values[i - 1]) * k
        }
        return values.last()
    }

    private fun g(a: Float, c: Float, s: Float) = exp(-((a - c) / s) * ((a - c) / s))

    /** A point of the head at angle [t] (0 = front) and height [y]. */
    fun surface(t: Float, y: Float): V3 {
        val c = cos(t)
        val s = sin(t)
        val x = profile(widths, y) * sign(s) * abs(s).pow(.86f)
        var z = profile(depths, y) * sign(c) * abs(c).pow(.86f)
        if (c > 0f) {
            val ax = abs(x)
            val relief = .11f * g(y, -.30f, .09f) * g(ax, .36f, .34f) -        // brow
                .17f * g(y, -.11f, .12f) * g(ax, .37f, .19f) +                 // eye sockets
                .17f * g(ax, 0f, .085f) * g(y, .08f, .24f) * (if (y < .30f) 1f else g(y, .30f, .06f)) + // nose
                .09f * g(y, .16f, .17f) * g(ax, .54f, .17f) -                  // cheek bones
                .07f * g(y, .38f, .2f) * g(ax, .44f, .14f) -
                .06f * g(y, .56f, .07f) * g(ax, 0f, .30f) +                    // mouth
                .10f * g(y, .86f, .12f) * g(ax, 0f, .26f)                      // chin
            z += minOf(1f, c * 2.2f) * relief
        }
        return V3(x, y, z)
    }

    private fun onFace(x: Float, y: Float): V3 {
        val s = (abs(x) / profile(widths, y)).coerceIn(0f, .999f).pow(1f / .86f)
        val p = surface(asin(s) * sign(x), y)
        return V3(p.x, p.y, p.z + .012f)
    }

    /** A line lying on the face, through the given (x, y) corners. */
    private fun trace(vararg xy: Float): List<V3> {
        val out = ArrayList<V3>()
        var i = 0
        while (i + 3 < xy.size) {
            for (k in 0 until 8) {
                val u = k / 8f
                out.add(onFace(xy[i] + (xy[i + 2] - xy[i]) * u, xy[i + 1] + (xy[i + 3] - xy[i + 1]) * u))
            }
            i += 2
        }
        out.add(onFace(xy[xy.size - 2], xy[xy.size - 1]))
        return out
    }

    private fun both(vararg xy: Float): List<List<V3>> {
        val mirrored = FloatArray(xy.size) { if (it % 2 == 0) -xy[it] else xy[it] }
        return listOf(trace(*xy), trace(*mirrored))
    }

    val contours: List<List<V3>> = List(28) { r ->
        val y = -1.14f + r * (2.16f / 27f)
        List(73) { surface(-PI.toFloat() + it * (2f * PI.toFloat() / 72f), y) }
    }

    val meridians: List<List<V3>> = List(24) { m ->
        val t = -PI.toFloat() + m * (2f * PI.toFloat() / 24f)
        List(44) { surface(t, -1.2f + it * (2.27f / 43f)) }
    }

    val eyes: List<List<V3>> = both(.15f, -.085f, .27f, -.15f, .57f, -.20f, .52f, -.07f, .29f, -.035f, .15f, -.085f)

    val seams: List<List<V3>> = listOf(
        both(0f, -1.2f, .10f, -.80f, 0f, -.42f),
        both(.09f, -.36f, .30f, -.34f, .62f, -.30f, .76f, -.40f),
        both(.12f, -.02f, .34f, .06f, .60f, .02f, .70f, -.14f),
        both(.62f, .06f, .50f, .36f, .34f, .48f, .36f, .66f, .20f, .90f, 0f, .93f),
        both(.62f, .34f, .46f, .62f, .30f, .78f),
        both(.10f, .02f, .17f, .30f, 0f, .36f),
        both(.22f, -.95f, .52f, -.70f, .62f, -.45f),
        both(0f, .74f, .14f, .76f, .10f, .90f)
    ).flatten()

    val mouth: List<List<V3>> = listOf(
        both(0f, .50f, .20f, .50f, .31f, .47f),
        both(0f, .62f, .20f, .62f, .31f, .55f, .31f, .47f),
        both(.06f, .50f, .06f, .62f),
        both(.13f, .50f, .13f, .62f),
        both(.20f, .50f, .20f, .62f)
    ).flatten()

    /** How far a point drops when the mouth is fully open. */
    fun jawDrop(v: V3): Float = if (v.y > .555f && v.z > 0f) .10f * maxOf(0f, 1f - abs(v.x) / .7f) else 0f

    /** [count] points on the head; the particles that build the mask. */
    fun surfacePoints(count: Int, random: Random = Random(5)): List<V3> = List(count) {
        surface((random.nextFloat() * 2f - 1f) * PI.toFloat(), -1.18f + random.nextFloat() * 2.24f)
    }

    /** Evenly spread points on a ball (the thinking globe and the idle core). */
    fun spherePoints(count: Int, radius: Float): List<V3> = List(count) { i ->
        val y = 1f - 2f * (i + .5f) / count
        val r = sqrt(1f - y * y)
        val a = i * (PI * (3 - sqrt(5.0))).toFloat()
        V3(cos(a) * r * radius, y * radius, sin(a) * r * radius)
    }
}

/** What the mask is doing; chosen from the real voice state. */
enum class MaskState { IDLE, LISTENING, THINKING, SPEAKING, ALERT, ERROR, SLEEP }

/** How much of each shape the particles form. The four weights always add up to 1. */
class Formation(var mask: Float = 0f, var globe: Float = 0f, var core: Float = 0f, var dust: Float = 1f) {
    fun approach(target: MaskState, dt: Float) {
        val k = (dt * if (target == MaskState.SLEEP) 2.2f else 4.5f).coerceIn(0f, 1f)
        fun step(from: Float, on: Boolean) = from + ((if (on) 1f else 0f) - from) * k
        mask = step(mask, target == MaskState.LISTENING || target == MaskState.SPEAKING || target == MaskState.ALERT || target == MaskState.ERROR)
        globe = step(globe, target == MaskState.THINKING)
        core = step(core, target == MaskState.IDLE)
        dust = step(dust, target == MaskState.SLEEP)
    }

    fun settled(target: MaskState): Boolean = when (target) {
        MaskState.IDLE -> core > .995f
        MaskState.THINKING -> globe > .995f
        MaskState.SLEEP -> dust > .995f
        else -> mask > .995f
    }
}
