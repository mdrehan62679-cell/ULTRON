package com.example.agent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File

/**
 * Renders real MP4 videos on the phone with no API key: a sequence of images (generated
 * keylessly or taken from the Boss's photos) becomes an H.264 slideshow with captions,
 * crossfades and a title card, encoded by the phone's own hardware MediaCodec encoder.
 */
object VideoBuilder {

    const val WIDTH = 1280
    const val HEIGHT = 720
    private const val FPS = 30
    private const val BITRATE = 4_000_000

    /** One slide: a frame image, how long it stays, and an optional caption burned in. */
    data class Slide(val bitmap: Bitmap, val seconds: Float = 2.5f, val caption: String? = null)

    /** Decodes image bytes (JPEG/PNG from the keyless lane or the Boss's photos). */
    fun decode(bytes: ByteArray): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)

    /** A simple text title card (dark gradient background, cyan accent). */
    fun titleCard(title: String, subtitle: String = ""): Bitmap {
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                Color.rgb(2, 11, 24), Color.rgb(10, 32, 58), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bg)
        val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0, 229, 255); strokeWidth = 6f
            shader = LinearGradient(0f, 0f, WIDTH.toFloat(), 0f,
                Color.rgb(0, 229, 255), Color.rgb(120, 80, 255), Shader.TileMode.CLAMP)
        }
        c.drawRect(WIDTH * 0.28f, HEIGHT * 0.40f, WIDTH * 0.72f, HEIGHT * 0.40f + 6f, accent)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 64f; textAlign = Paint.Align.CENTER; isFakeBoldText = true
        }
        val lines = wrap(c, title, tp, (WIDTH * 0.82f).toInt())
        var y = HEIGHT * 0.5f - (lines.size - 1) * 40f
        for (l in lines) { c.drawText(l, WIDTH / 2f, y, tp); y += 84f }
        if (subtitle.isNotBlank()) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(140, 190, 230); textSize = 34f; textAlign = Paint.Align.CENTER
            }
            c.drawText(wrap(c, subtitle, sp, (WIDTH * 0.78f).toInt()).firstOrNull() ?: "", WIDTH / 2f, HEIGHT * 0.68f, sp)
        }
        return bmp
    }

    /** Photo scaled to fill 16:9 (center-crop). */
    fun fit(bitmap: Bitmap): Bitmap {
        if (bitmap.width == WIDTH && bitmap.height == HEIGHT) return bitmap
        val scale = maxOf(WIDTH.toFloat() / bitmap.width, HEIGHT.toFloat() / bitmap.height)
        val w = (bitmap.width * scale).toInt().coerceAtLeast(WIDTH)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(HEIGHT)
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        val x = (w - WIDTH) / 2
        val y = (h - HEIGHT) / 2
        return Bitmap.createBitmap(scaled, x.coerceAtLeast(0), y.coerceAtLeast(0), WIDTH, HEIGHT)
    }

    private fun wrap(c: Canvas, text: String, paint: Paint, maxWidthPx: Int): List<String> {
        val max = maxWidthPx.toFloat()
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        val lines = mutableListOf<String>()
        var cur = ""
        for (w in words) {
            val test = if (cur.isBlank()) w else "$cur $w"
            if (paint.measureText(test) > max && cur.isNotBlank()) { lines += cur; cur = w } else cur = test
        }
        if (cur.isNotBlank()) lines += cur
        return lines.take(3).ifEmpty { listOf("") }
    }

    private fun captionOverlay(canvas: Canvas, text: String) {
        if (text.isBlank()) return
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 42f; textAlign = Paint.Align.CENTER }
        val scrim = Paint().apply {
            shader = LinearGradient(0f, HEIGHT - 220f, 0f, HEIGHT.toFloat(),
                Color.TRANSPARENT, Color.argb(190, 0, 0, 0), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, HEIGHT - 220f, WIDTH.toFloat(), HEIGHT.toFloat(), scrim)
        val lines = wrap(canvas, text, p, (WIDTH * 0.9f).toInt())
        var y = HEIGHT - 150f - (lines.size - 1) * 52f
        for (l in lines) { canvas.drawText(l, WIDTH / 2f, y, p); y += 54f }
    }

    /**
     * Renders the slides into an MP4 file. Returns true on success.
     * Uses the hardware H.264 encoder via Image (YUV420Flexible) + MediaMuxer — no keys,
     * no cloud, everything on the phone.
     */
    fun render(slides: List<Slide>, out: File, onProgress: ((Int, Int) -> Unit)? = null): Boolean {
        if (slides.isEmpty()) return false
        val totalFrames = slides.sumOf { (it.seconds.coerceIn(1f, 5f) * FPS).toInt() }.coerceAtMost(900)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 5)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val frame = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frame)
        var track = -1
        var muxerStarted = false
        var frameIndex = 0
        var sawInputEos = false
        var sawOutputEos = false
        val bufferInfo = MediaCodec.BufferInfo()
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            fun writeFrame(bmp: Bitmap, seconds: Int) {
                var written = 0
                while (written < seconds) {
                    if (!sawInputEos) {
                        val idx = encoder.dequeueInputBuffer(10_000)
                        if (idx >= 0) {
                            val input = encoder.getInputImage(idx) ?: continue
                            fillYuv(input, bmp)
                            val pts = frameIndex * 1_000_000L / FPS
                            val eos = frameIndex >= totalFrames - 1
                            encoder.queueInputBuffer(idx, 0, WIDTH * HEIGHT * 3 / 2, pts,
                                if (eos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                            sawInputEos = eos
                            frameIndex++
                            written++
                            onProgress?.invoke(frameIndex, totalFrames)
                        }
                    }
                    if (drain(encoder, muxer, bufferInfo) { f, i, b, _ ->
                        if (f && track < 0 && !muxerStarted) {
                            track = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        } else if (i.size > 0 && track >= 0 && muxerStarted) {
                            muxer.writeSampleData(track, b, i)
                        }
                    }) sawOutputEos = true
                    if (sawOutputEos) return
                }
            }

            // Frame plan: each slide holds for its duration, with a short crossfade from the previous one.
            val fadeFrames = 8
            for (i in slides.indices) {
                val slide = slides[i]
                val hold = (slide.seconds.coerceIn(1f, 5f) * FPS).toInt()
                canvas.drawBitmap(slide.bitmap, 0f, 0f, null)
                slide.caption?.let { captionOverlay(canvas, it) }
                val base = Bitmap.createBitmap(frame)
                if (i > 0) {
                    // crossfade: first `fadeFrames` frames blend from the previous slide
                    val prev = Bitmap.createBitmap(slides[i - 1].bitmap)
                    var f = 0
                    while (f < fadeFrames && frameIndex < totalFrames) {
                        canvas.drawBitmap(prev, 0f, 0f, null)
                        val fade = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (255 * f / fadeFrames) }
                        canvas.drawBitmap(base, 0f, 0f, fade)
                        writeFrame(frame, 1)
                        f++
                    }
                    prev.recycle()
                }
                writeFrame(base, (hold - if (i > 0) fadeFrames else 0).coerceAtLeast(1))
                base.recycle()
            }
            // Drain the tail after EOS input.
            while (!sawOutputEos) {
                if (drain(encoder, muxer, bufferInfo) { f, i, b, _ ->
                    if (f && track < 0 && !muxerStarted) {
                        track = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    } else if (i.size > 0 && track >= 0 && muxerStarted) {
                        muxer.writeSampleData(track, b, i)
                    }
                }) sawOutputEos = true
            }
            return out.length() > 50_000 && muxerStarted
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            runCatching { if (muxerStarted) muxer.stop() }
            runCatching { muxer.release() }
            frame.recycle()
        }
    }

    /** Drains the encoder; returns true when the end-of-stream output has been seen. */
    private fun drain(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        onOutput: (formatChanged: Boolean, MediaCodec.BufferInfo, java.nio.ByteBuffer, Int) -> Unit
    ): Boolean {
        while (true) {
            val idx = encoder.dequeueOutputBuffer(info, 10_000)
            when {
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onOutput(true, info, java.nio.ByteBuffer.allocate(0), -1)
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> return false
                idx >= 0 -> {
                    val buffer = encoder.getOutputBuffer(idx) ?: return false
                    onOutput(false, info, buffer, idx)
                    encoder.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
                }
            }
        }
    }

    /** ARGB bitmap → YUV planes of the encoder Image (handles planar and semi-planar strides). */
    private fun fillYuv(image: android.media.Image, bmp: Bitmap) {
        val w = image.width
        val h = image.height
        val scaled = if (bmp.width != w || bmp.height != h) Bitmap.createScaledBitmap(bmp, w, h, true) else bmp
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]
        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        val yRow = yPlane.rowStride
        val yPix = yPlane.pixelStride
        val uRow = uPlane.rowStride
        val uPix = uPlane.pixelStride
        var pos = 0
        for (j in 0 until h) {
            var yOff = j * yRow
            var uvOff = (j / 2) * uRow
            for (i in 0 until w) {
                val px = pixels[pos++]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yBuf.put(yOff + i * yPix, y.coerceIn(0, 255).toByte())
                if (j % 2 == 0 && i % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    if (uPix == 2) {
                        uBuf.put(uvOff, u.coerceIn(0, 255).toByte())
                        vBuf.put(uvOff, v.coerceIn(0, 255).toByte())
                    } else {
                        uBuf.put(uvOff + (i / 2) * uPix, u.coerceIn(0, 255).toByte())
                        vBuf.put(uvOff + (i / 2) * uPix, v.coerceIn(0, 255).toByte())
                    }
                }
            }
        }
        if (scaled !== bmp) scaled.recycle()
    }
}
