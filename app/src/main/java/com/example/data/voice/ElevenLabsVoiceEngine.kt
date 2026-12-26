package com.example.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.voice.offline.OfflineVoiceEngine
import com.example.data.voice.offline.OfflineVoiceModel
import com.example.data.voice.offline.OfflineVoicePrefs
import com.example.data.voice.offline.VoiceBus
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "ElevenLabsVoiceEngine"

data class VoiceOption(
    val id: String,
    val displayName: String,
    val description: String
)

enum class SpeechEngineKind {
    ELEVENLABS,
    FREE_ONLINE,
    OFFLINE_NEURAL,
    DEVICE_TTS
}

data class VoiceOutputState(
    val isSynthesizing: Boolean = false,
    val isSpeaking: Boolean = false,
    val engineKind: SpeechEngineKind = SpeechEngineKind.DEVICE_TTS,
    val statusMessage: String = ""
)

class ElevenLabsVoiceEngine(
    private val context: Context
) {
    companion object {
        /** Why ElevenLabs is not being used right now ("" = it is working). */
        @Volatile var lastError: String = ""
        val AVAILABLE_VOICES = listOf(
            VoiceOption("pNInz6obpgDQGcFmaJgB", "Adam (ULTRON default)", "Deep baritone • calm • multilingual"),
            VoiceOption("onwK4e9ZLuTAKqWW03F9", "Daniel", "British AI butler • calm, deep, JARVIS-style"),
            VoiceOption("JBFqnCBsd6RMkjVDRZzb", "George", "Warm British narrator"),
            VoiceOption("nPczCjzI2devNBz1zQrb", "Brian", "Calm Executive • Multilingual"),
            VoiceOption("ErXwobaYiN019PkySvjV", "Antoni", "Crisp Precision • Multilingual"),
            VoiceOption("21m00Tcm4TlvDq8ikWAM", "Rachel", "Clear Analytical • Multilingual"),
            VoiceOption("9BWtsMINqrJLrRacOk9x", "Aria", "Natural Conversational")
        )
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val freeVoice = FreeVoiceSource()
    private val freeVoiceAi = FreeVoiceAiClient(context)
    private val voxa = VoxaClient()
    private val geminiVoice = GeminiVoice()
    /** Key + voice that ElevenLabs refused (credits over, bad key), skipped for a while to answer faster. */
    private var elevenBlocked = ""
    private var elevenBlockedUntil = 0L
    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var offlineJob: kotlinx.coroutines.Job? = null
    @Volatile private var offlineTurn = 0

    val isElevenLabsConfigured: Boolean
        get() {
            val key = com.example.data.local.ApiKeys.elevenLabs
            return key.isNotBlank()
        }

    private val _outputState = MutableStateFlow(
        VoiceOutputState(
            engineKind = if (isElevenLabsConfigured) SpeechEngineKind.ELEVENLABS else SpeechEngineKind.DEVICE_TTS,
            statusMessage = if (isElevenLabsConfigured) {
                "ElevenLabs Multilingual Ready"
            } else {
                "Using Device TTS fallback — set ELEVENLABS_API_KEY in AI Studio Secrets"
            }
        )
    )
    val outputState: StateFlow<VoiceOutputState> = _outputState.asStateFlow()

    /** Loudness (0..1) of what ULTRON is playing right now, for the orb. */
    private val _speechLevel = MutableStateFlow(0f)
    val speechLevel: StateFlow<Float> = _speechLevel.asStateFlow()
    private var meter: android.media.audiofx.Visualizer? = null

    private fun startMeter(session: Int) {
        stopMeter()
        meter = runCatching {
            android.media.audiofx.Visualizer(session).apply {
                captureSize = android.media.audiofx.Visualizer.getCaptureSizeRange()[0]
                setDataCaptureListener(object : android.media.audiofx.Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: android.media.audiofx.Visualizer?, wave: ByteArray?, rate: Int) {
                        if (wave == null || wave.isEmpty()) return
                        var sum = 0.0
                        for (b in wave) { val s = (b.toInt() and 0xFF) - 128; sum += (s * s).toDouble() }
                        _speechLevel.value = (kotlin.math.sqrt(sum / wave.size) / 48.0).toFloat().coerceIn(0f, 1f)
                        VoiceBus.level.value = _speechLevel.value
                    }
                    override fun onFftDataCapture(v: android.media.audiofx.Visualizer?, fft: ByteArray?, rate: Int) = Unit
                }, android.media.audiofx.Visualizer.getMaxCaptureRate() / 2, true, false)
                enabled = true
            }
        }.getOrNull()
    }

    private fun stopMeter() {
        runCatching { meter?.release() }
        meter = null
        _speechLevel.value = 0f
    }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val hindiIn = Locale("hi", "IN")
                val enIn = Locale("en", "IN")
                val preferred = if (tts?.isLanguageAvailable(enIn) ?: -1 >= TextToSpeech.LANG_AVAILABLE) {
                    enIn
                } else {
                    Locale.US
                }
                tts?.language = preferred
                tts?.setPitch(0.8f)
                tts?.setSpeechRate(0.98f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        VoiceBus.speaking.value = true
                        _outputState.value = _outputState.value.copy(
                            isSpeaking = true,
                            isSynthesizing = false
                        )
                    }

                    override fun onDone(utteranceId: String?) {
                        VoiceBus.quiet()
                        _outputState.value = _outputState.value.copy(
                            isSpeaking = false,
                            isSynthesizing = false
                        )
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        VoiceBus.quiet()
                        _outputState.value = _outputState.value.copy(
                            isSpeaking = false,
                            isSynthesizing = false
                        )
                    }
                })
                ttsReady = true
                Log.d(TAG, "Device TTS initialized with ${preferred.displayName} (hi-IN check: ${tts?.isLanguageAvailable(hindiIn)})")
            }
        }
    }

    suspend fun speak(text: String, voiceId: String, preferHindiLocale: Boolean = false) {
        if (com.example.data.local.ApiKeys.studioEleven.isBlank())
            com.example.data.local.ApiKeys.studioEleven = com.example.jarvis.VoiceStudioPrefs.elevenKey(context)
        val studioVoice = com.example.jarvis.VoiceStudioPrefs.voiceId(context).ifBlank {
            if (voiceId.isBlank() || voiceId == "onwK4e9ZLuTAKqWW03F9") "pNInz6obpgDQGcFmaJgB" else voiceId  // Adam: deep baritone
        }
        val clean = sanitize(text)
        if (clean.isBlank()) return
        interrupt()

        // Primary: the neural voice on this phone. No internet, no credits.
        if (OfflineVoicePrefs.enabled(context)) {
            if (OfflineVoiceModel.isReady(context)) {
                speakOffline(clean, studioVoice, preferHindiLocale)
                return
            }
            _outputState.value = _outputState.value.copy(statusMessage = "Offline voice abhi download nahi hui")
        }
        speakOnline(clean, studioVoice, preferHindiLocale)
    }

    private fun speakOffline(clean: String, studioVoice: String, preferHindiLocale: Boolean) {
        _outputState.value = VoiceOutputState(
            isSynthesizing = true, engineKind = SpeechEngineKind.OFFLINE_NEURAL, statusMessage = "Offline voice…"
        )
        // Late callbacks of a replaced line must not touch the state of the new one.
        val mine = ++offlineTurn
        offlineJob = OfflineVoiceEngine.speak(context, clean, object : OfflineVoiceEngine.Listener {
            override fun onStart() {
                if (mine != offlineTurn) return
                lastError = ""
                _outputState.value = VoiceOutputState(
                    isSpeaking = true, engineKind = SpeechEngineKind.OFFLINE_NEURAL, statusMessage = "Offline neural voice"
                )
            }
            override fun onDone() {
                if (mine != offlineTurn) return
                _outputState.value = _outputState.value.copy(isSpeaking = false, isSynthesizing = false)
            }
            override fun onError(message: String) {
                if (mine != offlineTurn) return
                lastError = "Offline voice error: ${message.take(80)}"
                _outputState.value = _outputState.value.copy(isSynthesizing = true, isSpeaking = false, statusMessage = lastError)
                meterScope.launch {
                    if (mine != offlineTurn) return@launch
                    speakOnline(clean, studioVoice, preferHindiLocale)
                    lastError = "Offline voice error: ${message.take(80)}"
                }
            }
        })
        // Mirror the real playback loudness for screens that watch this engine.
        val job = offlineJob
        meterScope.launch {
            VoiceBus.level.collect { if (job?.isActive == true) _speechLevel.value = it }
        }.also { collector -> job?.invokeOnCompletion { collector.cancel(); _speechLevel.value = 0f } }
    }

    private val meterScope = kotlinx.coroutines.CoroutineScope(Dispatchers.Main)

    /** The online voices the Boss configured; used only when the offline voice is off or not yet downloaded. */
    private suspend fun speakOnline(clean: String, studioVoice: String, preferHindiLocale: Boolean) {
        // First choice: the Boss's own Voxa server, when its URL + voice ID are saved.
        if (VoxaPrefs.isConfigured(context) && speakVoxa(clean)) return

        // Next: FreeVoice AI website voice, when its API key + voice ID are saved.
        if (FreeVoiceAiPrefs.isConfigured(context) && speakFreeVoiceAi(clean)) return

        val elevenId = com.example.data.local.ApiKeys.elevenLabs + "|" + studioVoice
        val elevenSkipped = elevenId == elevenBlocked && System.currentTimeMillis() < elevenBlockedUntil
        if (isElevenLabsConfigured && !elevenSkipped) {
            _outputState.value = VoiceOutputState(
                isSynthesizing = true,
                isSpeaking = false,
                engineKind = SpeechEngineKind.ELEVENLABS,
                statusMessage = "Synthesizing ElevenLabs voice…"
            )
            val mp3 = synthesizeElevenLabs(clean, studioVoice)
            if (mp3 != null) {
                lastError = ""
                playFile(mp3)
                return
            }
            if (speakGemini(clean)) return
            if (speakFree(clean, "ElevenLabs unavailable")) return
            speakDeviceTts(clean, preferHindiLocale, "ElevenLabs unavailable — using Device TTS")
        } else {
            if (speakGemini(clean)) return
            if (!elevenSkipped) lastError = "ElevenLabs API key daali nahi gayi — Connect screen mein key daaliye"
            if (speakFree(clean, "ElevenLabs not available")) return
            speakDeviceTts(clean, preferHindiLocale, "Device TTS active (ElevenLabs not available)")
        }
    }

    /** Speaks in Gemini's heavy voice. False = fall through to the free / device voice. */
    private suspend fun speakGemini(text: String): Boolean {
        _outputState.value = VoiceOutputState(
            isSynthesizing = true,
            isSpeaking = false,
            engineKind = SpeechEngineKind.FREE_ONLINE,
            statusMessage = "Gemini voice synthesizing…"
        )
        val bytes = withContext(Dispatchers.IO) { geminiVoice.synthesize(text) } ?: return false
        val file = File(context.cacheDir, "ultron_gemini_${System.currentTimeMillis()}.wav")
        return try {
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            lastError = ""
            playFile(file, SpeechEngineKind.FREE_ONLINE, "Gemini voice: ${GeminiVoice.VOICE}")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            file.delete()
            false
        }
    }

    /** Speaks through the Voxa server. False = fall through to the other voices. */
    private suspend fun speakVoxa(text: String): Boolean {
        _outputState.value = VoiceOutputState(
            isSynthesizing = true,
            isSpeaking = false,
            engineKind = SpeechEngineKind.FREE_ONLINE,
            statusMessage = "Voxa synthesizing…"
        )
        val id = VoxaPrefs.voiceId(context)
        val bytes = withContext(Dispatchers.IO) {
            voxa.synthesize(text, VoxaPrefs.serverUrl(context), VoxaPrefs.apiKey(context), id)
        } ?: return false
        val file = File(context.cacheDir, "ultron_voxa_${System.currentTimeMillis()}.mp3")
        return try {
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            playFile(file, SpeechEngineKind.FREE_ONLINE, "Voxa: $id")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            file.delete()
            false
        }
    }

    /** Speaks through the FreeVoice AI website. False = fall through to ElevenLabs / free / device voice. */
    private suspend fun speakFreeVoiceAi(text: String): Boolean {
        _outputState.value = VoiceOutputState(
            isSynthesizing = true,
            isSpeaking = false,
            engineKind = SpeechEngineKind.FREE_ONLINE,
            statusMessage = "FreeVoice AI synthesizing…"
        )
        val bytes = withContext(Dispatchers.IO) { freeVoiceAi.synthesize(text) } ?: return false
        val file = File(context.cacheDir, "ultron_fvai_${System.currentTimeMillis()}.mp3")
        return try {
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            val name = FreeVoiceAiClient.nameOf(FreeVoiceAiPrefs.voiceId(context))
            playFile(file, SpeechEngineKind.FREE_ONLINE, "FreeVoice AI: $name")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            file.delete()
            false
        }
    }

    /** Second choice: a free online voice (deep male for English, Hindi voice for Devanagari). */
    private suspend fun speakFree(text: String, reason: String): Boolean {
        _outputState.value = VoiceOutputState(
            isSynthesizing = true,
            isSpeaking = false,
            engineKind = SpeechEngineKind.FREE_ONLINE,
            statusMessage = "$reason — free voice synthesizing…"
        )
        val bytes = withContext(Dispatchers.IO) { freeVoice.synthesize(text.take(1800)) } ?: return false
        val file = File(context.cacheDir, "ultron_free_${System.currentTimeMillis()}.mp3")
        return try {
            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
            playFile(file, SpeechEngineKind.FREE_ONLINE, "Free voice: ${freeVoice.lastVoiceName}")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            file.delete()
            false
        }
    }

    private suspend fun synthesizeElevenLabs(text: String, voiceId: String): File? =
        withContext(Dispatchers.IO) {
            try {
                val bodyJson = JSONObject().apply {
                    put("text", text.take(1800))
                    put("model_id", "eleven_multilingual_v2")
                    put(
                        "voice_settings",
                        JSONObject().apply {
                            put("stability", 0.55)
                            put("similarity_boost", 0.78)
                            put("use_speaker_boost", true)
                        }
                    )
                }.toString()

                val req = Request.Builder()
                    .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128")
                    .addHeader("xi-api-key", com.example.data.local.ApiKeys.elevenLabs)
                    .addHeader("Accept", "audio/mpeg")
                    .addHeader("Content-Type", "application/json")
                    .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        Log.e(TAG, "ElevenLabs error HTTP ${res.code}")
                        // Credits over arrives as 401 "quota_exceeded" or as 429.
                        val noCredits = res.body?.string().orEmpty().contains("quota_exceeded")
                        if (noCredits || res.code in 401..404) {
                            elevenBlocked = com.example.data.local.ApiKeys.elevenLabs + "|" + voiceId
                            elevenBlockedUntil = System.currentTimeMillis() + 30 * 60_000
                        }
                        lastError = if (noCredits) "ElevenLabs free credits khatam" else when (res.code) {
                            401 -> "ElevenLabs key galat hai (401)"
                            402, 403 -> "Ye voice aapke ElevenLabs plan mein allowed nahi (${res.code})"
                            404 -> "Voice ID nahi mila (404)"
                            429 -> "ElevenLabs free limit khatam (429)"
                            else -> "ElevenLabs error HTTP ${res.code}"
                        }
                        return@withContext null
                    }
                    val bytes = res.body?.bytes() ?: return@withContext null
                    if (bytes.isEmpty()) return@withContext null
                    val file = File(context.cacheDir, "ultron_speech_${System.currentTimeMillis()}.mp3")
                    file.writeBytes(bytes)
                    file
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "ElevenLabs synthesis exception", e)
                lastError = "ElevenLabs tak internet nahi pahuncha"
                null
            }
        }

    private suspend fun playFile(
        file: File,
        kind: SpeechEngineKind = SpeechEngineKind.ELEVENLABS,
        speakingLabel: String = "ElevenLabs Speaking"
    ) = withContext(Dispatchers.Main) {
        try {
            releasePlayer()
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnPreparedListener { mp ->
                    _outputState.value = VoiceOutputState(
                        isSynthesizing = false,
                        isSpeaking = true,
                        engineKind = kind,
                        statusMessage = speakingLabel
                    )
                    val volume = com.example.v6.UiPrefs.volume(context)
                    mp.setVolume(volume, volume)
                    startMeter(mp.audioSessionId)
                    mp.start()
                    VoiceBus.speaking.value = true
                    val rate = com.example.v6.UiPrefs.speechRate(context)
                    if (rate != 1f) runCatching { mp.playbackParams = mp.playbackParams.setSpeed(rate) }
                }
                setOnCompletionListener {
                    stopMeter()
                    VoiceBus.quiet()
                    _outputState.value = _outputState.value.copy(
                        isSpeaking = false,
                        isSynthesizing = false,
                        statusMessage = if (kind == SpeechEngineKind.ELEVENLABS) "ElevenLabs Multilingual Ready" else "Free voice ready"
                    )
                    file.delete()
                }
                setOnErrorListener { _, _, _ ->
                    VoiceBus.quiet()
                    _outputState.value = _outputState.value.copy(
                        isSpeaking = false,
                        isSynthesizing = false
                    )
                    file.delete()
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            Log.e(TAG, "MediaPlayer failure", e)
            file.delete()
            _outputState.value = _outputState.value.copy(isSpeaking = false, isSynthesizing = false)
        }
    }

    private fun speakDeviceTts(text: String, preferHindi: Boolean, note: String) {
        if (OfflineVoicePrefs.enabled(context)) {
            _outputState.value = VoiceOutputState(statusMessage = "Offline voice download karein (Voice Studio)")
            return
        }
        if (!ttsReady) {
            _outputState.value = _outputState.value.copy(
                isSynthesizing = false,
                isSpeaking = false,
                engineKind = SpeechEngineKind.DEVICE_TTS,
                statusMessage = "Device TTS warming up…"
            )
            return
        }
        val targetLocale = if (preferHindi) Locale("hi", "IN") else Locale("en", "IN")
        if ((tts?.isLanguageAvailable(targetLocale) ?: -1) >= TextToSpeech.LANG_AVAILABLE) {
            tts?.language = targetLocale
        }
        tts?.let { com.example.jarvis.VoiceStudioPrefs.apply(context, it) }
        _outputState.value = VoiceOutputState(
            isSynthesizing = false,
            isSpeaking = true,
            engineKind = SpeechEngineKind.DEVICE_TTS,
            statusMessage = note
        )
        tts?.setSpeechRate(com.example.jarvis.VoiceStudioPrefs.rate(context) * com.example.v6.UiPrefs.speechRate(context))
        val options = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, com.example.v6.UiPrefs.volume(context)) }
        tts?.speak(text.take(1800), TextToSpeech.QUEUE_FLUSH, options, UUID.randomUUID().toString())
    }

    fun interrupt() {
        offlineJob?.cancel()
        offlineJob = null
        if (mediaPlayer != null || tts?.isSpeaking == true) VoiceBus.quiet()
        releasePlayer()
        tts?.stop()
        _outputState.value = _outputState.value.copy(
            isSynthesizing = false,
            isSpeaking = false
        )
    }

    fun release() {
        interrupt()
        tts?.shutdown()
        tts = null
    }

    /** Returns null when the key and voice ID work, otherwise a readable error. */
    suspend fun testConnection(apiKey: String, voiceId: String): String? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext "ElevenLabs API key is empty."
        if (voiceId.isBlank()) return@withContext "Voice ID is empty."
        try {
            val body = JSONObject().apply {
                put("text", "Hello")
                put("model_id", "eleven_multilingual_v2")
            }.toString()
            val req = Request.Builder()
                .url("https://api.elevenlabs.io/v1/text-to-speech/${voiceId.trim()}?output_format=mp3_22050_32")
                .addHeader("xi-api-key", apiKey.trim())
                .addHeader("Accept", "audio/mpeg")
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.isSuccessful) return@withContext null
                val raw = res.body?.string().orEmpty()
                val detail = try {
                    val d = JSONObject(raw).opt("detail")
                    if (d is JSONObject) d.optString("message", raw) else d?.toString() ?: raw
                } catch (parseError: Exception) {
                    raw
                }
                "HTTP ${res.code}: ${detail.take(200)}"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.message ?: e.toString()
        }
    }

    private fun releasePlayer() {
        stopMeter()
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    private fun sanitize(raw: String): String {
        return raw
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*#_`~\\[\\]]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
