package com.example.v6

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/** Listens (locally, nothing is stored or sent) for the Boss talking over ULTRON. */
object BargeInMonitor {
    private const val RATE = 16000
    private const val FRAME = 480

    /** Returns true when the Boss interrupted; runs until then or until cancelled. */
    @SuppressLint("MissingPermission")
    suspend fun awaitInterrupt(sensitivity: Int): Boolean = withContext(Dispatchers.IO) {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return@withContext false
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 8)
            )
        }.getOrNull() ?: return@withContext false
        var echo: AcousticEchoCanceler? = null
        var noise: NoiseSuppressor? = null
        try {
            if (record.state != AudioRecord.STATE_INITIALIZED) return@withContext false
            // Without echo cancellation ULTRON would interrupt itself.
            if (!AcousticEchoCanceler.isAvailable()) return@withContext false
            echo = AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            if (NoiseSuppressor.isAvailable()) noise = NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            record.startRecording()
            val buffer = ShortArray(FRAME)
            val detector = BargeInDetector(sensitivity)
            var waited = 0
            var started = false
            while (currentCoroutineContext().isActive) {
                val n = record.read(buffer, 0, FRAME)
                if (n <= 0) break
                var sum = 0.0
                for (i in 0 until n) sum += buffer[i].toDouble() * buffer[i]
                // Calibrate against ULTRON's own audio, not the silence before it starts (waits at most 1.5 s).
                if (com.example.data.voice.offline.VoiceBus.speaking.value) started = true
                if (!started && waited++ < 50) continue
                if (detector.feed(sqrt(sum / n))) return@withContext true
            }
            false
        } finally {
            runCatching { record.stop() }
            record.release()
            echo?.release()
            noise?.release()
        }
    }
}
