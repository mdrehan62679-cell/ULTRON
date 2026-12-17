package com.example.v6.mask

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class V3(val x: Float, val y: Float, val z: Float)

enum class Part { PLATE, DARK, CREST, EYE, MOUTH, JAW }

class Plate(val points: List<V3>, val part: Part)

/** One flat face of the finished solid. [shell] faces (sides and back) are hidden when turned away. */
class Face(val points: List<V3>, val part: Part, val shell: Boolean)

/**
 * ULTRON's own robot face, built from flat armour plates. x is right, y is down and z points
 * at the viewer. Only the right half is written out; the left is its mirror image.
 */
object MaskModel {
    private fun p(vararg v: Float) = List(v.size / 3) { V3(v[it * 3], v[it * 3 + 1], v[it * 3 + 2]) }

    private val half: List<Plate> = listOf(
        // crown and forehead
        Plate(p(0f, -1.22f, .25f, .42f, -1.12f, .10f, .30f, -.78f, .42f, .07f, -.66f, .58f), Part.PLATE),
        Plate(p(.42f, -1.12f, .10f, .74f, -.82f, -.14f, .66f, -.52f, .20f, .30f, -.78f, .42f), Part.PLATE),
        Plate(p(0f, -1.22f, .27f, .07f, -.66f, .60f, 0f, -.36f, .72f), Part.CREST),
        Plate(p(.07f, -.66f, .58f, .30f, -.78f, .42f, .66f, -.52f, .20f, .50f, -.40f, .46f, .12f, -.32f, .66f), Part.PLATE),
        // brow ridge
        Plate(p(.12f, -.32f, .70f, .50f, -.40f, .54f, .72f, -.34f, .26f, .62f, -.25f, .42f, .16f, -.20f, .66f), Part.CREST),
        // temple and ear housing
        Plate(p(.66f, -.52f, .20f, .74f, -.82f, -.14f, .90f, -.38f, -.30f, .72f, -.34f, .24f), Part.DARK),
        Plate(p(.72f, -.34f, .22f, .90f, -.38f, -.30f, .94f, .14f, -.34f, .76f, .20f, .12f), Part.PLATE),
        Plate(p(.86f, -.20f, -.12f, .99f, -.12f, -.30f, .99f, .08f, -.30f, .86f, .14f, -.10f), Part.CREST),
        // eye socket and eye
        Plate(p(.16f, -.20f, .56f, .62f, -.25f, .36f, .72f, -.34f, .22f, .76f, .06f, .18f, .46f, .08f, .42f, .16f, -.02f, .52f), Part.DARK),
        Plate(p(.19f, -.13f, .63f, .58f, -.21f, .50f, .53f, -.08f, .52f, .27f, -.04f, .62f), Part.EYE),
        // nose
        Plate(p(0f, -.36f, .74f, .12f, -.32f, .68f, .16f, -.02f, .66f, 0f, .02f, .82f), Part.PLATE),
        Plate(p(0f, .02f, .84f, .16f, -.02f, .66f, .20f, .30f, .64f, 0f, .36f, .80f), Part.PLATE),
        // cheek armour
        Plate(p(.16f, -.02f, .60f, .46f, .08f, .52f, .40f, .34f, .54f, .20f, .30f, .62f), Part.PLATE),
        Plate(p(.46f, .08f, .50f, .76f, .06f, .18f, .76f, .20f, .12f, .62f, .46f, .26f, .40f, .34f, .54f), Part.CREST),
        Plate(p(.76f, .20f, .12f, .94f, .14f, -.34f, .72f, .56f, -.20f, .62f, .46f, .24f), Part.DARK),
        Plate(p(.20f, .30f, .62f, .40f, .34f, .52f, .62f, .46f, .26f, .42f, .50f, .46f, .30f, .48f, .56f), Part.PLATE),
        // upper lip
        Plate(p(0f, .36f, .78f, .20f, .30f, .66f, .30f, .48f, .58f, 0f, .50f, .70f), Part.PLATE)
    )

    /** Mouth cavity and the four bars of light; their lower edge drops with the voice. */
    private val mouth: List<Plate> = listOf(
        Plate(p(0f, .50f, .56f, .30f, .48f, .50f, .36f, .66f, .44f, 0f, .70f, .54f), Part.DARK),
        Plate(p(.02f, .53f, .62f, .07f, .53f, .62f, .07f, .62f, .60f, .02f, .62f, .60f), Part.MOUTH),
        Plate(p(.10f, .53f, .61f, .15f, .53f, .60f, .15f, .61f, .58f, .10f, .62f, .59f), Part.MOUTH),
        Plate(p(.18f, .52f, .58f, .23f, .52f, .56f, .23f, .59f, .55f, .18f, .60f, .57f), Part.MOUTH),
        Plate(p(.26f, .51f, .55f, .30f, .51f, .53f, .31f, .57f, .52f, .26f, .58f, .54f), Part.MOUTH)
    )

    private val jaw: List<Plate> = listOf(
        Plate(p(.30f, .48f, .56f, .42f, .50f, .44f, .62f, .46f, .24f, .52f, .80f, .24f, .36f, .66f, .50f), Part.JAW),
        Plate(p(.62f, .46f, .22f, .72f, .56f, -.20f, .52f, .80f, .20f), Part.JAW),
        Plate(p(0f, .66f, .66f, .36f, .66f, .50f, .52f, .80f, .26f, .30f, 1.02f, .36f, 0f, 1.08f, .48f), Part.JAW),
        Plate(p(0f, .76f, .70f, .14f, .78f, .65f, .10f, .98f, .50f, 0f, 1.00f, .54f), Part.CREST)
    )

    private fun mirror(plate: Plate) = Plate(plate.points.map { V3(-it.x, it.y, it.z) }.reversed(), plate.part)

    val plates: List<Plate> = (half + mouth + jaw).flatMap { listOf(it, mirror(it)) }

    /** Bends the flat drawing round a head: the further from the middle, the further back. */
    fun curve(v: V3) = V3(v.x, v.y, v.z - .42f * v.x * v.x - .10f * v.y * v.y + .12f)

    private const val THICK = .11f

    private fun move(v: V3, dz: Float) = V3(v.x, v.y, v.z + dz)

    /** Armour with real thickness: a raised top, sloped edges and side walls. */
    private fun solid(plate: Plate): List<Face> {
        val base = plate.points.map(::curve)
        if (plate.part == Part.EYE || plate.part == Part.MOUTH) return listOf(Face(base.map { move(it, .05f) }, plate.part, false))
        val cx = base.map { it.x }.average().toFloat()
        val cy = base.map { it.y }.average().toFloat()
        val lift = if (plate.part == Part.DARK) -.04f else .07f
        val top = base.map { V3(it.x + (cx - it.x) * .16f, it.y + (cy - it.y) * .16f, it.z + lift) }
        val out = mutableListOf(Face(top, plate.part, false))
        for (i in base.indices) {
            val j = (i + 1) % base.size
            out += Face(listOf(base[i], base[j], top[j], top[i]), plate.part, false)
            out += Face(listOf(move(base[i], -THICK), move(base[j], -THICK), base[j], base[i]), Part.DARK, true)
        }
        return out
    }

    /** The back of the head, so turning the mask shows a whole skull and not an empty sheet. */
    private fun skull(): List<Face> {
        val around = 16
        val down = 8
        fun at(a: Int, b: Int): V3 {
            val lat = (b.toFloat() / down - .5f) * PI.toFloat() * .96f
            val lon = PI.toFloat() * (.5f + a.toFloat() / around)
            return V3(sin(lon) * cos(lat) * .86f, sin(lat) * 1.10f - .10f, cos(lon) * cos(lat) * .80f - .18f)
        }
        return (0 until around).flatMap { a ->
            (0 until down).map { b ->
                Face(listOf(at(a, b), at(a + 1, b), at(a + 1, b + 1), at(a, b + 1)), if ((a + b) % 5 == 0) Part.DARK else Part.PLATE, true)
            }
        }
    }

    val faces: List<Face> = plates.flatMap(::solid) + skull()

    /** How far a vertex drops when the mouth is fully open. */
    fun jawDrop(part: Part, v: V3): Float = when {
        part == Part.JAW -> if (v.y > .52f) .17f else 0f
        part == Part.MOUTH || part == Part.DARK -> if (v.y in .55f..0.75f) .15f else 0f
        else -> 0f
    }

    /** [count] points on the plate surfaces; the particles that build the mask. */
    fun surfacePoints(count: Int, random: Random = Random(7)): List<V3> = List(count) { i ->
        val plate = plates[i % plates.size].points
        val t = 1 + random.nextInt(plate.size - 2)
        var u = random.nextFloat()
        var v = random.nextFloat()
        if (u + v > 1f) { u = 1f - u; v = 1f - v }
        val a = curve(plate[0]); val b = curve(plate[t]); val c = curve(plate[t + 1])
        V3(a.x + (b.x - a.x) * u + (c.x - a.x) * v, a.y + (b.y - a.y) * u + (c.y - a.y) * v, a.z + (b.z - a.z) * u + (c.z - a.z) * v)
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
