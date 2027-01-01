package com.example.data.voice

import android.content.Context
import com.example.data.voice.offline.OfflineVoiceEngine
import com.example.data.voice.offline.VoiceBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class VoiceOutputState(
    val isSynthesizing: Boolean = false,
    val isSpeaking: Boolean = false,
    val statusMessage: String = ""
)

/** Everything ULTRON says goes through its one on-device voice. No online voice, no credits, no fallback. */
class UltronVoiceEngine(private val context: Context) {
    companion object {
        const val VOICE_NAME = "ULTRON Style 7"
        /** Why the last line could not be spoken ("" = it worked). */
        @Volatile var lastError: String = ""
    }

    private val _outputState = MutableStateFlow(VoiceOutputState())
    val outputState: StateFlow<VoiceOutputState> = _outputState.asStateFlow()
    private val _speechLevel = MutableStateFlow(0f)
    val speechLevel: StateFlow<Float> = _speechLevel.asStateFlow()

    private val meter = CoroutineScope(Dispatchers.Main)
    private var job: Job? = null
    private var turn = 0

    fun speak(text: String) {
        val clean = sanitize(text)
        if (clean.isBlank()) return
        interrupt()
        _outputState.value = VoiceOutputState(isSynthesizing = true)
        // Late callbacks of a replaced line must not touch the state of the new one.
        val mine = ++turn
        val started = OfflineVoiceEngine.speak(context, clean, object : OfflineVoiceEngine.Listener {
            override fun onStart() {
                if (mine != turn) return
                lastError = ""
                _outputState.value = VoiceOutputState(isSpeaking = true)
            }
            override fun onDone() {
                if (mine == turn) _outputState.value = VoiceOutputState()
            }
            override fun onError(message: String) {
                if (mine != turn) return
                lastError = "Voice error: ${message.take(80)}"
                _outputState.value = VoiceOutputState(statusMessage = lastError)
            }
        })
        job = started
        val collector = meter.launch { VoiceBus.level.collect { if (started.isActive) _speechLevel.value = it } }
        started.invokeOnCompletion { collector.cancel(); _speechLevel.value = 0f }
    }

    private fun sanitize(raw: String): String {
        return raw
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*#_`~\\[\\]]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Streaming-style speech: lambe jawab sentence-chunks mein bolte hain — pehla chunk
     * foran shuru, baaki line se. Lambe answers kabhi TTS ki limit se cut nahi hote.
     */
    fun speakProgressive(text: String) {
        val clean = sanitize(text)
        if (clean.isBlank()) return
        val chunks = splitForSpeech(clean)
        if (chunks.size <= 1) {
            speak(clean)
            return
        }
        interrupt()
        _outputState.value = VoiceOutputState(isSynthesizing = true)
        val mine = ++turn
        val started = meter.launch {
            for (chunk in chunks) {
                if (mine != turn) return@launch
                OfflineVoiceEngine.speak(context, chunk, object : OfflineVoiceEngine.Listener {
                    override fun onStart() {
                        if (mine == turn) {
                            lastError = ""
                            _outputState.value = VoiceOutputState(isSpeaking = true)
                        }
                    }

                    override fun onDone() {}

                    override fun onError(message: String) {
                        if (mine == turn) {
                            lastError = "Voice error: ${message.take(80)}"
                            _outputState.value = VoiceOutputState(statusMessage = lastError)
                        }
                    }
                }).join()
            }
            if (mine == turn) _outputState.value = VoiceOutputState()
        }
        job = started
        val collector = meter.launch { VoiceBus.level.collect { if (started.isActive) _speechLevel.value = it } }
        started.invokeOnCompletion { collector.cancel(); _speechLevel.value = 0f }
    }

    /** Reply ko bolne layak ~280-char chunks mein todta hai (Hindi danda samet). */
    private fun splitForSpeech(text: String): List<String> {
        val sentences = text.replace(Regex("(?<=[.!?।])\\s+"), "\n").split("\n")
        val out = mutableListOf<String>()
        var cur = StringBuilder()
        for (raw in sentences) {
            val t = raw.trim()
            if (t.isEmpty()) continue
            if (cur.isNotEmpty() && cur.length + t.length + 1 <= 280) {
                cur.append(' ').append(t)
            } else if (cur.isEmpty() && t.length <= 320) {
                cur = StringBuilder(t)
            } else {
                if (cur.isNotEmpty()) out.add(cur.toString())
                var rem = t
                while (rem.length > 320) {
                    var cut = rem.lastIndexOf(',', 320)
                    if (cut <= 200) cut = rem.indexOf(' ', 240)
                    if (cut <= 0) cut = 320
                    out.add(rem.take(cut).trim())
                    rem = rem.drop(cut).trim()
                }
                cur = StringBuilder(rem)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out.filter { it.isNotBlank() }
    }

    fun interrupt() {
        job?.cancel()
        job = null
        _outputState.value = VoiceOutputState()
    }

    fun release() = interrupt()
}
