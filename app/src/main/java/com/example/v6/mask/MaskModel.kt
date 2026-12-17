package com.example.v6.mask

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class V3(val x: Float, val y: Float, val z: Float)

/** Point sets for the particle hologram. */
object ParticleShapes {
    /** [count] points spread evenly over a ball of radius 1. */
    fun sphere(count: Int): List<V3> = List(count) { i ->
        val y = 1f - 2f * (i + .5f) / count
        val r = sqrt(1f - y * y)
        val a = i * (PI * (3 - sqrt(5.0))).toFloat()
        V3(cos(a) * r, y, sin(a) * r)
    }
}

/** What the hologram is doing; chosen from the real voice state. */
enum class MaskState { IDLE, LISTENING, THINKING, SPEAKING, ALERT, ERROR, SLEEP }

/** The hologram's shape, eased smoothly from one state to the next. It starts as scattered dust. */
class Motion {
    var radius = .3f
        private set
    var swirl = .2f
        private set
    var twist = 0f
        private set
    var rings = 0f
        private set
    var bright = .5f
        private set
    var scatter = 1f
        private set

    fun approach(state: MaskState, dt: Float) {
        val k = (dt * if (state == MaskState.SLEEP) 1.8f else 3.5f).coerceIn(0f, 1f)
        fun step(from: Float, to: Float) = from + (to - from) * k
        radius = step(radius, target(state)[0])
        swirl = step(swirl, target(state)[1])
        twist = step(twist, target(state)[2])
        rings = step(rings, target(state)[3])
        bright = step(bright, target(state)[4])
        scatter = step(scatter, if (state == MaskState.SLEEP) 1f else 0f)
    }

    /** radius, swirl speed, vortex twist, ring strength, brightness */
    private fun target(state: MaskState): FloatArray = when (state) {
        MaskState.IDLE -> floatArrayOf(.55f, .25f, 0f, .25f, .55f)
        MaskState.LISTENING -> floatArrayOf(.88f, .55f, 0f, .75f, .90f)
        MaskState.THINKING -> floatArrayOf(.80f, 2.6f, 2.2f, 1f, 1f)
        MaskState.SPEAKING -> floatArrayOf(.90f, .80f, .3f, .9f, 1f)
        MaskState.ALERT -> floatArrayOf(.92f, 1.8f, .5f, 1f, 1f)
        MaskState.ERROR -> floatArrayOf(.75f, .2f, 0f, .4f, .7f)
        MaskState.SLEEP -> floatArrayOf(1.2f, .1f, 0f, 0f, 0f)
    }

    fun asleep() = scatter > .99f && bright < .02f
}
