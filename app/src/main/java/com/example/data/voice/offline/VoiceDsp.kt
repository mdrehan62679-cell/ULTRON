package com.example.data.voice.offline

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Bass, clarity and a light metallic edge for the offline voice. Pure maths, no Android. */
object VoiceDsp {
    private class Biquad(
        private val b0: Double, private val b1: Double, private val b2: Double,
        private val a1: Double, private val a2: Double
    ) {
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0
        fun next(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    private fun shelf(rate: Int, freq: Double, db: Double, low: Boolean): Biquad {
        val a = 10.0.pow(db / 40.0)
        val w = 2 * PI * freq / rate
        val cs = cos(w)
        val beta = 2 * sqrt(a) * (sin(w) / 2 * sqrt(2.0))
        val s = if (low) 1.0 else -1.0
        val a0 = (a + 1) + s * (a - 1) * cs + beta
        return Biquad(
            a * ((a + 1) - s * (a - 1) * cs + beta) / a0,
            s * 2 * a * ((a - 1) - s * (a + 1) * cs) / a0,
            a * ((a + 1) - s * (a - 1) * cs - beta) / a0,
            s * -2 * ((a - 1) + s * (a + 1) * cs) / a0,
            ((a + 1) + s * (a - 1) * cs - beta) / a0
        )
    }

    /** [bass] and [metal] are 0..1. Returns 16-bit samples that never clip. */
    fun process(input: FloatArray, rate: Int, bass: Float, metal: Float, presenceDb: Float = 2f): ShortArray {
        if (input.isEmpty()) return ShortArray(0)
        val low = shelf(rate, 180.0, 9.0 * bass, true)
        val high = shelf(rate, 3200.0, presenceDb.toDouble(), false)
        val delay = (rate * 0.0065).toInt().coerceAtLeast(1)
        val line = DoubleArray(delay)
        val mix = 0.28 * metal
        val out = DoubleArray(input.size)
        var peak = 0.0
        for (i in input.indices) {
            var x = high.next(low.next(input[i].toDouble()))
            val d = line[i % delay]
            line[i % delay] = x + d * 0.25 * metal
            x = x * (1 - mix) + d * mix
            out[i] = x
            peak = maxOf(peak, abs(x))
        }
        val gain = if (peak > 0.95) 0.95 / peak else 1.0
        return ShortArray(out.size) { (out[it] * gain * 32767).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** Loudness 0..1 for every [frame] samples; this drives the mask's mouth. */
    fun envelope(samples: ShortArray, frame: Int): FloatArray {
        if (samples.isEmpty() || frame <= 0) return FloatArray(0)
        return FloatArray((samples.size + frame - 1) / frame) { f ->
            val from = f * frame
            val to = minOf(from + frame, samples.size)
            var sum = 0.0
            for (i in from until to) { val s = samples[i] / 32768.0; sum += s * s }
            (sqrt(sum / (to - from)) * 4.0).toFloat().coerceIn(0f, 1f)
        }
    }
}
