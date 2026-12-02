package com.example.data.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
        val AVAILABLE_VOICES = listOf(
            VoiceOption("pNInz6obpgDQGcFmaJgB", "Adam", "Deep Baritone • Multilingual"),
            VoiceOption("nPczCjzI2devNBz1zQrb", "Brian", "Calm Executive • Multilingual"),
            VoiceOption("ErXwobaYiN019PkySvjV", "Antoni", "Crisp Precision • Multilingual"),
            VoiceOption("onwK4e9ZLuTAKqWW03F9", "Daniel", "Authoritative • Multilingual"),
            VoiceOption("21m00Tcm4TlvDq8ikWAM", "Rachel", "Clear Analytical • Multilingual"),
            VoiceOption("9BWtsMINqrJLrRacOk9x", "Aria", "Natural Conversational")
        )
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    val isElevenLabsConfigured: Boolean
        get() {
            val key = BuildConfig.ELEVENLABS_API_KEY
            return key.isNotBlank() &&
                key != "YOUR_ELEVENLABS_API_KEY" &&
                !key.startsWith("MY_")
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
                tts?.setPitch(0.92f)
                tts?.setSpeechRate(1.02f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _outputState.value = _outputState.value.copy(
                            isSpeaking = true,
                            isSynthesizing = false
                        )
                    }

                    override fun onDone(utteranceId: String?) {
                        _outputState.value = _outputState.value.copy(
                            isSpeaking = false,
                            isSynthesizing = false
                        )
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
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
        val clean = sanitize(text)
        if (clean.isBlank()) return
        interrupt()

        if (isElevenLabsConfigured) {
            _outputState.value = VoiceOutputState(
                isSynthesizing = true,
                isSpeaking = false,
                engineKind = SpeechEngineKind.ELEVENLABS,
                statusMessage = "Synthesizing ElevenLabs voice…"
            )
            val mp3 = synthesizeElevenLabs(clean, voiceId)
            if (mp3 != null) {
                playFile(mp3)
                return
            }
            speakDeviceTts(clean, preferHindiLocale, "ElevenLabs unavailable — using Device TTS")
        } else {
            speakDeviceTts(clean, preferHindiLocale, "Device TTS active (add ELEVENLABS_API_KEY in Secrets)")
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
                            put("stability", 0.45)
                            put("similarity_boost", 0.78)
                            put("use_speaker_boost", true)
                        }
                    )
                }.toString()

                val req = Request.Builder()
                    .url("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128")
                    .addHeader("xi-api-key", BuildConfig.ELEVENLABS_API_KEY)
                    .addHeader("Accept", "audio/mpeg")
                    .addHeader("Content-Type", "application/json")
                    .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        Log.e(TAG, "ElevenLabs error HTTP ${res.code}")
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
                null
            }
        }

    private suspend fun playFile(file: File) = withContext(Dispatchers.Main) {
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
                        engineKind = SpeechEngineKind.ELEVENLABS,
                        statusMessage = "ElevenLabs Speaking"
                    )
                    mp.start()
                }
                setOnCompletionListener {
                    _outputState.value = _outputState.value.copy(
                        isSpeaking = false,
                        isSynthesizing = false,
                        statusMessage = "ElevenLabs Multilingual Ready"
                    )
                    file.delete()
                }
                setOnErrorListener { _, _, _ ->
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
        _outputState.value = VoiceOutputState(
            isSynthesizing = false,
            isSpeaking = true,
            engineKind = SpeechEngineKind.DEVICE_TTS,
            statusMessage = note
        )
        tts?.speak(text.take(1800), TextToSpeech.QUEUE_FLUSH, Bundle(), UUID.randomUUID().toString())
    }

    fun interrupt() {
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

    private fun releasePlayer() {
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
