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

    private fun sanitize(input: String): String {
        return raw
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[*#_`~\\[\\]]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun interrupt() {
        job?.cancel()
        job = null
        _outputState.value = VoiceOutputState()
    }

    fun release() = interrupt()
}
