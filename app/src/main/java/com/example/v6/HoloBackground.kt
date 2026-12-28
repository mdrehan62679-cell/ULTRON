package com.example.v6

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Backdrop colours. "Auto" is violet in the evening and at night, ocean by day. */
object GlassTheme {
    val names = listOf("Auto", "Midnight", "Violet", "Ocean")
    var name by mutableStateOf("Auto")
        private set

    private fun prefs(c: android.content.Context) = c.getSharedPreferences("ultron_v6_ui", android.content.Context.MODE_PRIVATE)
    fun load(c: android.content.Context) { name = prefs(c).getString("theme", "Auto") ?: "Auto" }
    fun choose(c: android.content.Context, v: String) { prefs(c).edit().putString("theme", v).apply(); name = v }

    /** The two main glows: left side and top right. "Auto" is the violet and blue of the design. */
    fun lights(): Pair<Color, Color> = when (name) {
        "Ocean" -> Color(0xFF2E7DC8) to Color(0xFF3FC4E0)
        "Midnight" -> Color(0xFF4A4A86) to Color(0xFF3D5C96)
        else -> Color(0xFF7346CD) to Color(0xFF3C5FD7)
    }
}

/**
 * The glowing midnight backdrop: coloured light in the corners and silky ribbons with lit crests.
 * It is painted once into a small bitmap (soft light loses nothing by scaling) and then reused,
 * so it costs nothing while idle.
 */
fun Modifier.holoBackground(): Modifier = drawWithCache {
    val (left, top) = GlassTheme.lights()
    val w = (size.width / 4f).roundToInt().coerceAtLeast(1)
    val h = (size.height / 4f).roundToInt().coerceAtLeast(1)
    val backdrop = paintBackdrop(w, h, left.toArgb(), top.toArgb()).asImageBitmap()
    val full = IntSize(size.width.roundToInt(), size.height.roundToInt())
    onDrawBehind { drawImage(backdrop, dstSize = full, filterQuality = FilterQuality.Low) }
}

private fun paintBackdrop(w: Int, h: Int, left: Int, top: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
    val navy = 0xFF050612.toInt()
    canvas.drawPaint(Paint().apply {
        shader = LinearGradient(0f, 0f, 0f, h.toFloat(), intArrayOf(navy, 0xFF0B091C.toInt(), navy), null, Shader.TileMode.CLAMP)
    })
    fun tint(color: Int, alpha: Float) = (color and 0x00FFFFFF) or ((alpha * 255).toInt().coerceIn(0, 255) shl 24)
    fun light(x: Float, y: Float, radius: Float, color: Int, alpha: Float) {
        canvas.drawPaint(Paint().apply {
            isDither = true
            xfermode = add
            shader = RadialGradient(
                x * w, y * h, radius * w,
                intArrayOf(tint(color, alpha), tint(color, alpha * .63f), tint(color, alpha * .33f), tint(color, alpha * .11f), tint(color, 0f)),
                floatArrayOf(0f, .25f, .5f, .75f, 1f), Shader.TileMode.CLAMP
            )
        })
    }
    light(1.05f, .10f, 1.0f, top, .50f)
    light(-.05f, .50f, .95f, left, .30f)
    light(-.02f, .93f, .85f, 0xFFF09169.toInt(), .50f)
    light(1.05f, .84f, .95f, 0xFF7D78EB.toInt(), .44f)

    fun brush(color: Int, alpha: Float, blur: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = add
        this.color = tint(color, alpha)
        maskFilter = BlurMaskFilter((blur * w).coerceAtLeast(.8f), BlurMaskFilter.Blur.NORMAL)
    }
    /** One ribbon: a cubic crest (x, y pairs as fractions of the screen) with light falling below it. */
    fun ribbon(p: FloatArray, color: Int, depth: Float, body: Float, halo: Float, edge: Float) {
        val crest = android.graphics.Path().apply {
            moveTo(p[0] * w, p[1] * h)
            cubicTo(p[2] * w, p[3] * h, p[4] * w, p[5] * h, p[6] * w, p[7] * h)
        }
        val under = android.graphics.Path(crest).apply {
            lineTo(p[6] * w, (p[7] + depth) * h)
            cubicTo(p[4] * w, (p[5] + depth) * h, p[2] * w, (p[3] + depth) * h, p[0] * w, (p[1] + depth) * h)
            close()
        }
        canvas.drawPath(under, brush(color, body, .09f))
        canvas.drawPath(crest, brush(color, halo, .070f).apply { style = Paint.Style.STROKE; strokeWidth = w * .07f })
        canvas.drawPath(crest, brush(0xFFE1DCFF.toInt(), edge, .008f).apply { style = Paint.Style.STROKE; strokeWidth = w * .007f })
    }
    ribbon(floatArrayOf(-.1f, .72f, .28f, .64f, .52f, .90f, 1.1f, .64f), 0xFF9687E6.toInt(), .11f, .16f, .24f, .20f)
    ribbon(floatArrayOf(-.1f, .92f, .30f, .78f, .68f, 1.04f, 1.1f, .80f), 0xFF7896FF.toInt(), .14f, .19f, .32f, .32f)
    ribbon(floatArrayOf(-.1f, .99f, .35f, .90f, .62f, .86f, 1.1f, .97f), 0xFFFFAA87.toInt(), .07f, .18f, .25f, .12f)
    ribbon(floatArrayOf(.42f, -.03f, .66f, .13f, .86f, .14f, 1.12f, .33f), 0xFF6478EB.toInt(), .06f, .11f, .20f, .13f)
    return bitmap
}
