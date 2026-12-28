package com.example.ui.glass

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private fun smooth(a: Float, b: Float, v: Float): Float {
    val u = ((v - a) / (b - a)).coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

/** The planet's surface: a seamless rocky map, made once on the device from 3D noise. */
object PlanetTexture {
    const val W = 512
    const val H = 256

    val pixels: FloatArray by lazy { build() }

    private fun hash(x: Int, y: Int, z: Int, s: Int): Float {
        var n = x * 374761393 + y * 668265263 + z * 1442695041 + s * 1274126177
        n = (n xor (n ushr 13)) * 1103515245
        return ((n xor (n ushr 16)) and 0xffffff) / 16777215f
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun noise(x: Float, y: Float, z: Float, s: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val iz = floor(z).toInt()
        val fx = smooth(0f, 1f, x - ix)
        val fy = smooth(0f, 1f, y - iy)
        val fz = smooth(0f, 1f, z - iz)
        fun line(dy: Int, dz: Int) = mix(hash(ix, iy + dy, iz + dz, s), hash(ix + 1, iy + dy, iz + dz, s), fx)
        return mix(mix(line(0, 0), line(1, 0), fy), mix(line(0, 1), line(1, 1), fy), fz)
    }

    private fun fbm(x: Float, y: Float, z: Float, k: Float, seed: Int, octaves: Int): Float {
        var sum = 0f
        var weight = 1f
        var total = 0f
        var f = k
        for (i in 0 until octaves) {
            sum += noise(x * f + 7f, y * f + 13f, z * f + 29f, seed + i) * weight
            total += weight
            weight *= .5f
            f *= 2f
        }
        return sum / total
    }

    private fun build(): FloatArray {
        val out = FloatArray(W * H)
        for (row in 0 until H) {
            val lat = (((row + .5f) / H - .5f) * PI).toFloat()
            for (col in 0 until W) {
                val lon = ((col + .5f) / W * 2 * PI).toFloat()
                val x = cos(lat) * sin(lon)
                val y = sin(lat)
                val z = cos(lat) * cos(lon)
                val warp = (fbm(x, y, z, 5f, 20, 3) - .5f) * 1.1f
                val land = smooth(.38f, .68f, fbm(x, y, z, 2.6f, 30, 5))
                // Cellular "facets": the two nearest random points give flat rocks and lit cracks.
                val px = x * 5.5f + warp
                val py = y * 5.5f + warp
                val pz = z * 5.5f - warp
                val ix = floor(px).toInt()
                val iy = floor(py).toInt()
                val iz = floor(pz).toInt()
                var first = 9f
                var second = 9f
                var cell = 0f
                for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
                    val a = ix + dx
                    val b = iy + dy
                    val c = iz + dz
                    val ex = a + hash(a, b, c, 1) - px
                    val ey = b + hash(a, b, c, 2) - py
                    val ez = c + hash(a, b, c, 3) - pz
                    val d = ex * ex + ey * ey + ez * ez
                    if (d < first) {
                        second = first
                        first = d
                        cell = hash(a, b, c, 4)
                    } else if (d < second) second = d
                }
                val crack = 1f - smooth(0f, .14f, sqrt(second) - sqrt(first))
                val fine = fbm(x, y, z, 14f, 50, 3)
                out[row * W + col] = (land * (.40f + .45f * cell) * (.55f + .9f * fine) +
                    crack * (.04f + .16f * land) + .34f * smooth(.45f, .75f, fine)).coerceIn(0f, 1f)
            }
        }
        return out
    }
}

/**
 * Turns the map into a lit sphere of [size] pixels. Lighting is worked out once per pixel, so
 * each new rotation is only a table lookup.
 */
class Planet(val size: Int) {
    val argb = IntArray(size * size)
    private val count: Int
    private val at: IntArray
    private val row: IntArray
    private val lon: FloatArray
    private val base: FloatArray
    private val lit: FloatArray
    private val shine: FloatArray
    private val warm: FloatArray
    private val alpha: IntArray

    init {
        val n = size * size
        val at = IntArray(n)
        val row = IntArray(n)
        val lon = FloatArray(n)
        val base = FloatArray(n * 3)
        val lit = FloatArray(n)
        val shine = FloatArray(n)
        val warm = FloatArray(n)
        val alpha = IntArray(n)
        var k = 0
        val half = size / 2f
        for (py in 0 until size) for (px in 0 until size) {
            val nx = (px + .5f - half) / half
            val ny = (py + .5f - half) / half
            val d = sqrt(nx * nx + ny * ny)
            val cover = ((1f - d) * half + .5f).coerceIn(0f, 1f)
            if (cover <= 0f) continue
            val rr = min(d * d, 1f)
            val nz = sqrt(1f - rr)
            at[k] = py * size + px
            row[k] = ((asin(ny.coerceIn(-1f, 1f)) / PI.toFloat() + .5f) * PlanetTexture.H).toInt()
                .coerceIn(0, PlanetTexture.H - 1) * PlanetTexture.W
            lon[k] = atan2(nx, max(nz, 1e-4f)) / (2 * PI).toFloat() * PlanetTexture.W
            val light = (nx * .62f - ny * .62f + nz * .48f).coerceIn(0f, 1f)
            val fresnel = (1f - nz).pow(1.9f)
            val angle = atan2(ny, nx)
            fun lobe(degrees: Float, power: Float) = max(cos(angle - degrees * (PI / 180).toFloat()), 0f).pow(power)
            val cool = min(lobe(-30f, 1.3f) + lobe(55f, 2f), 1.15f)
            val low = lobe(130f, 1.5f)
            val violet = lobe(230f, 2f)
            val c = fresnel * (cool * 1.25f + .22f)
            val v = fresnel * (violet * .9f + .12f)
            val edge = smooth(.945f, .99f, d) * (.35f + cool * .8f + low * .4f).coerceIn(0f, 1f) * .62f
            val deep = rr * sqrt(rr)
            val glint = light * light * light * .6f
            base[k * 3] = 2f + 7f * deep + 40f * glint + 95f * c + 140f * v + 190f * edge
            base[k * 3 + 1] = 3f + 12f * deep + 75f * glint + 185f * c + 115f * v + 225f * edge
            base[k * 3 + 2] = 13f + 36f * deep + 170f * glint + 255f * c + 255f * v + 255f * edge
            lit[k] = .20f + 1.15f * light.pow(1.6f)
            shine[k] = light.pow(2.2f) * .9f
            warm[k] = fresnel * low * 1.35f
            alpha[k] = (cover * 255).toInt() shl 24
            k++
        }
        count = k
        this.at = at
        this.row = row
        this.lon = lon
        this.base = base
        this.lit = lit
        this.shine = shine
        this.warm = warm
        this.alpha = alpha
    }

    /** [turn] is the rotation in radians; the warm rim colour follows what ULTRON is doing. */
    fun render(turn: Float, warmR: Float, warmG: Float, warmB: Float) {
        val map = PlanetTexture.pixels
        val shift = turn / (2 * PI).toFloat() * PlanetTexture.W + PlanetTexture.W * 2
        val mask = PlanetTexture.W - 1
        for (k in 0 until count) {
            val u = lon[k] + shift
            val i = u.toInt()
            val f = u - i
            val line = row[k]
            val a = map[line + (i and mask)]
            val t = a + (map[line + ((i + 1) and mask)] - a) * f
            val surface = t * lit[k]
            val patch = smooth(.45f, .95f, t) * shine[k]
            val w = warm[k]
            val r = min((base[k * 3] + 66f * surface + 150f * patch + warmR * w).toInt(), 255)
            val g = min((base[k * 3 + 1] + 108f * surface + 200f * patch + warmG * w).toInt(), 255)
            val b = min((base[k * 3 + 2] + 205f * surface + 255f * patch + warmB * w).toInt(), 255)
            argb[at[k]] = alpha[k] or (r shl 16) or (g shl 8) or b
        }
    }
}
