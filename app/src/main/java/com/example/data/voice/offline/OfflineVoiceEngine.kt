package com.example.data.voice.offline

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * The on-device neural voice (Supertonic 3 through sherpa-onnx). The model is loaded on first
 * use, reused, and released after five idle minutes or when Android asks for memory.
 */
object OfflineVoiceEngine {
    private const val TAG = "UltronVoice"
    /** Fewer refinement steps give the first sound sooner. */
    private const val STEPS = 5
    private const val IDLE_RELEASE_MS = 5 * 60_000L

    /** One thread owns the native model, so it is never used and freed at the same time. */
    private val model = Executors.newSingleThreadExecutor { Thread(it, "ultron-tts") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tts: OfflineTts? = null
    private var releaseJob: Job? = null
    private var current: Job? = null
    private var watching = false

    /** Real measurements from the last use, for diagnostics. */
    @Volatile var metrics = "Abhi tak koi measurement nahi"
        private set

    interface Listener {
        fun onStart()
        fun onDone()
        fun onError(message: String)
    }

    /** Speaks [text], replacing whatever was being spoken. Cancel the returned job to stop. */
    @Synchronized
    fun speak(
        context: Context, text: String, listener: Listener,
        mode: DeliveryMode = SpeechText.modeFor(text),
        usage: Int = AudioAttributes.USAGE_ASSISTANT
    ): Job {
        val app = context.applicationContext
        watchMemory(app)
        current?.cancel()
        releaseJob?.cancel()
        val previous = current
        val job = scope.launch {
            previous?.join()
            try {
                play(app, text, mode, usage, listener)
                listener.onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Offline voice failed", e)
                listener.onError(e.message ?: e.javaClass.simpleName)
            } finally {
                VoiceBus.quiet()
                scheduleRelease()
            }
        }
        // A replaced or stopped line also counts as finished, so no caller waits for it.
        job.invokeOnCompletion { cause -> if (cause is CancellationException) listener.onDone() }
        current = job
        return job
    }

    /** Loads the model ahead of the first answer, so that answer does not wait for it. */
    fun warmUp(context: Context) {
        val app = context.applicationContext
                watchMemory(app)
        scope.launch(model) {
            runCatching { OfflineVoiceModel.install(app); load(app) }.onFailure { Log.e(TAG, "Voice warm-up failed", it) }
            scheduleRelease()
        }
    }

    private fun load(c: Context): OfflineTts {
        tts?.let { return it }
        val started = SystemClock.elapsedRealtime()
        val d = OfflineVoiceModel.dir(c)
        fun p(name: String) = File(d, name).absolutePath
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                supertonic = OfflineTtsSupertonicModelConfig(
                    durationPredictor = p("duration_predictor.int8.onnx"),
                    textEncoder = p("text_encoder.int8.onnx"),
                    vectorEstimator = p("vector_estimator.int8.onnx"),
                    vocoder = p("vocoder.int8.onnx"),
                    ttsJson = p("tts.json"),
                    unicodeIndexer = p("unicode_indexer.bin"),
                    voiceStyle = p("voice.bin")
                ),
                numThreads = if (Runtime.getRuntime().availableProcessors() >= 8) 4 else 2
            )
        )
        return OfflineTts(assetManager = null, config = config).also {
            tts = it
            metrics = "Model load: ${SystemClock.elapsedRealtime() - started} ms"
        }
    }

    private class Piece(val pcm: ShortArray, val rate: Int)

    private suspend fun play(c: Context, text: String, mode: DeliveryMode, usage: Int, listener: Listener) = coroutineScope {
        val asked = SystemClock.elapsedRealtime()
        val pitch = UltronVoiceStyle.PITCH
        // Playing slower lowers the pitch, so the model speaks faster by the same amount first.
        val speed = UltronVoiceStyle.SPEED / pitch
        val pieces = Channel<Piece>(2)
        var synthMs = 0L
        var audioMs = 0L
        launch(model) {
            OfflineVoiceModel.install(c)
            val engine = load(c)
            val sid = UltronVoiceStyle.SPEAKER.coerceIn(0, maxOf(0, engine.numSpeakers() - 1))
            for (chunk in SpeechText.quickStart(SpeechText.chunks(text))) {
                ensureActive()
                val (spoken, lang) = SpeechText.prepare(chunk)
                val t0 = SystemClock.elapsedRealtime()
                // A real class, not a lambda: the native library calls invoke(FloatArray) by its exact signature.
                val job = coroutineContext
                val keepGoing = object : Function1<FloatArray, Int> {
                    override fun invoke(p1: FloatArray): Int = if (job.isActive) 1 else 0
                }
                VoiceBus.synthesizing = true
                val audio = try {
                    engine.generateWithConfigAndCallback(
                        spoken,
                        GenerationConfig(sid = sid, speed = speed, numSteps = STEPS, extra = mapOf("lang" to lang)),
                        keepGoing
                    )
                } finally {
                    VoiceBus.synthesizing = false
                }
                ensureActive()
                synthMs += SystemClock.elapsedRealtime() - t0
                val rate = (audio.sampleRate * pitch).toInt()
                val pcm = VoiceDsp.process(
                    audio.samples, audio.sampleRate, UltronVoiceStyle.BASS, UltronVoiceStyle.METAL,
                    if (mode == DeliveryMode.ALERT) 4f else 2f
                )
                audioMs += pcm.size * 1000L / rate
                pieces.send(Piece(pcm, rate))
            }
            pieces.close()
        }
        var first = true
        for (piece in pieces) {
            if (first) {
                first = false
                val latency = SystemClock.elapsedRealtime() - asked
                val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024
                metrics = "Pehli awaaz: $latency ms • App RAM: $memory MB"
                val waited = VoiceBus.takeWait()
                if (waited > 0) metrics = "Jawab ${"%.1f".format(waited / 1000f)} s mein • $metrics"
                VoiceBus.alert.value = mode == DeliveryMode.ALERT
                listener.onStart()
            }
            output(c, piece, usage)
            delay(if (mode == DeliveryMode.ALERT) 90 else 170)
        }
        if (audioMs > 0) metrics = metrics.substringBefore(" • Speed") +
            " • Speed: ${"%.2f".format(synthMs.toFloat() / audioMs)}x real-time"
        Log.i(TAG, metrics)
    }

    private suspend fun output(c: Context, piece: Piece, usage: Int) = withContext(Dispatchers.IO) {
        if (piece.pcm.isEmpty()) return@withContext
        val min = AudioTrack.getMinBufferSize(piece.rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(piece.rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            // Must be a whole number of 16-bit frames: half of 39690 Hz is odd and is rejected.
            .setBufferSizeInBytes((maxOf(min, piece.rate / 2) + 1) / 2 * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        try {
            val frame = piece.rate / 50
            val envelope = VoiceDsp.envelope(piece.pcm, frame)
            track.setVolume(com.example.v6.UiPrefs.volume(c))
            track.play()
            VoiceBus.speaking.value = true
            var written = 0
            var lastHead = -1
            var stuck = 0
            while (true) {
                ensureActive()
                if (written < piece.pcm.size) {
                    val n = track.write(piece.pcm, written, piece.pcm.size - written, AudioTrack.WRITE_NON_BLOCKING)
                    check(n >= 0) { "Audio output error $n" }
                    written += n
                    // Short clips must still start even if they do not fill the buffer.
                    if (written == piece.pcm.size) track.stop()
                }
                val head = track.playbackHeadPosition
                VoiceBus.level.value = envelope.getOrElse(head / frame) { 0f }
                if (written == piece.pcm.size) {
                    if (head >= piece.pcm.size) break
                    stuck = if (head == lastHead) stuck + 1 else 0
                    if (stuck > 40) break
                }
                lastHead = head
                delay(25)
            }
        } finally {
            VoiceBus.level.value = 0f
            runCatching { track.pause(); track.flush() }
            track.release()
        }
    }

    private fun scheduleRelease() {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(IDLE_RELEASE_MS)
            unload()
        }
    }

    private fun unload() {
        scope.launch(model) {
            if (current?.isActive != true) {
                tts?.release()
                tts = null
            }
        }
    }

    @Synchronized
    private fun watchMemory(app: Context) {
        if (watching) return
        watching = true
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW && level != ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) unload()
            }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = unload()
        })
    }
}
