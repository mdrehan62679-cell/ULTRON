package com.example.v6

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.agent.ChatSession
import com.example.agent.Conversation
import com.example.agent.UltronAgent
import com.example.data.local.ApiKeys
import com.example.data.local.SpeechLanguageMode
import com.example.data.local.UltronDatabase
import com.example.data.local.UltronPreferencesRepository
import com.example.data.local.UltronRepository
import com.example.data.local.UltronSettings
import com.example.data.voice.ElevenLabsVoiceEngine
import com.example.power.BatteryBrain
import com.example.power.PowerProfile
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hands-free conversation inside the main window: listen, think, speak, listen again.
 * Talking over ULTRON or tapping the globe stops it at once.
 */
class VoiceController(private val host: ComponentActivity) {
    private val context = host.applicationContext
    private val scope = host.lifecycleScope

    var state by mutableStateOf(VoiceState.IDLE)
        private set
    var heard by mutableStateOf("")
        private set
    var reply by mutableStateOf("")
        private set
    var note by mutableStateOf("")
        private set
    var understood by mutableStateOf("")
        private set
    var micLevel by mutableFloatStateOf(0f)
        private set
    var active by mutableStateOf(false)
        private set
    private var settingsJob: Job? = null

    private var recognizer: SpeechRecognizer? = null
    private var voice: ElevenLabsVoiceEngine? = null
    private var settings = UltronSettings()
    private var turn = 0
    private var speaker: Job? = null
    private var monitor: Job? = null
    private var lastSpeech = 0L
    private var focus: AudioFocusRequest? = null

    private fun move(event: VoiceEvent) {
        state = VoiceMachine.next(state, event)
    }

    /** Start (or restart) a hands-free conversation in the current window. */
    fun begin() {
        if (active) return
        ChatSession.onVoiceStart(context)
        voice = voice ?: ElevenLabsVoiceEngine(context)
        if (settingsJob == null) settingsJob = scope.launch {
            UltronPreferencesRepository(context).settingsFlow.collect {
                settings = it
                ApiKeys.apply(it)
            }
        }
        state = VoiceState.IDLE
        heard = ""; reply = ""; note = ""; understood = ""
        active = true
        VoiceSession.active.value = true
        host.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        com.example.data.voice.offline.OfflineVoiceEngine.warmUp(context)
        start()
    }

    /** Emulator screenshots only. */
    fun demo(name: String) {
        active = true
        state = VoiceState.valueOf(name)
        if (state == VoiceState.SPEAKING) reply = "Here's what I found..."
    }

    fun toggleCore() { if (state == VoiceState.PAUSED) resume() else interrupt() }
    fun togglePause() { if (state == VoiceState.PAUSED) resume() else pause("Paused.") }
    fun background() = pause("Paused. Tap Resume to carry on.")

    fun release() {
        stopOutput()
        recognizer?.destroy()
        recognizer = null
        voice?.release()
        voice = null
        VoiceSession.active.value = false
    }

    private fun start() {
        move(VoiceEvent.START)
        holdAudio(true)
        scope.launch {
            delay(600) // lets the wake-word service release the microphone and settings load
            if (state == VoiceState.LISTENING) listen(resetSilence = true)
        }
    }

    private fun holdAudio(hold: Boolean) {
        if (Build.VERSION.SDK_INT < 26) return
        val audio = context.getSystemService(AudioManager::class.java)
        if (hold) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                ).build()
            audio.requestAudioFocus(request)
            focus = request
        } else {
            focus?.let { audio.abandonAudioFocusRequest(it) }
            focus = null
        }
    }

    private fun listen(resetSilence: Boolean) {
        if (state != VoiceState.LISTENING) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            note = "This phone has no speech recognizer installed."
            return
        }
        if (resetSilence) lastSpeech = System.currentTimeMillis()
        heard = ""
        monitor?.cancel()
        recognizer?.destroy()
        val onDevice = UiPrefs.offlineSpeech(context) && Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val r = if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        else SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(listener)
        val silence = 600L
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, settings.speechLanguage.localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silence)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silence)
            if (ApiKeys.offline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        })
    }

    private fun silenceOrRetry() {
        if (state != VoiceState.LISTENING) return
        micLevel = 0f
        if (System.currentTimeMillis() - lastSpeech > UiPrefs.silenceSeconds(context) * 1000L) {
            move(VoiceEvent.SILENCE_LIMIT)
            note = "Paused after silence, to save battery. Tap Resume."
            holdAudio(false)
        } else scope.launch {
            delay(350)
            listen(resetSilence = false)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { note = "" }
        override fun onBeginningOfSpeech() { lastSpeech = System.currentTimeMillis() }
        override fun onRmsChanged(rmsdB: Float) { micLevel = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() { micLevel = 0f }
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let { heard = it; reply = "" }
        }
        override fun onResults(results: Bundle?) {
            val all = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val text = all.firstOrNull().orEmpty()
            when {
                text.isBlank() -> silenceOrRetry()
                Conversation.isEndPhrase(text) -> end()
                else -> answer(text, all.take(4))
            }
        }
        override fun onError(error: Int) {
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) note = "Microphone permission is needed."
            else silenceOrRetry()
        }
    }

    private fun answer(text: String, alternatives: List<String>) {
        if (state != VoiceState.LISTENING) return
        move(VoiceEvent.HEARD)
        micLevel = 0f
        heard = text
        reply = ""
        understood = ""
        val mine = ++turn
        val sentences = Channel<String>(Channel.UNLIMITED)
        speaker?.cancel()
        speaker = scope.launch {
            var spoke = false
            for (sentence in sentences) {
                if (mine != turn) break
                if (!spoke) {
                    spoke = true
                    move(VoiceEvent.REPLY_STARTED)
                    watchForInterrupt(mine)
                }
                say(sentence)
            }
            if (mine == turn) finishTurn()
        }
        scope.launch {
            val history = UltronRepository(UltronDatabase.getInstance(context))
            history.addMessage(role = "user", content = text, providerUsed = "Voice")
            var streamed = false
            val result = runCatching {
                UltronAgent.get(context).run(text, alternatives, onStatus = { status ->
                    host.runOnUiThread { if (mine == turn && status.startsWith("Samjha: ")) understood = status }
                }, onSpeak = { sentence ->
                    host.runOnUiThread {
                        if (mine == turn) {
                            streamed = true
                            reply = (reply + " " + sentence).trim()
                            sentences.trySend(sentence)
                        }
                    }
                })
            }.getOrElse { com.example.agent.AgentResult("Sorry Boss, problem aa gayi: ${it.message?.take(120)}", emptyList()) }
            history.addMessage(role = "ultron", content = result.reply, providerUsed = result.brain.ifBlank { "ULTRON" })
            // Posted after any sentence callbacks that are still queued on the main thread.
            host.window.decorView.post {
                if (mine == turn) {
                    reply = result.reply
                    if (!result.spoken && !streamed) sentences.trySend(result.reply)
                }
                sentences.close()
            }
        }
    }

    private suspend fun say(text: String) {
        voice?.speak(
            text = text,
            voiceId = settings.selectedVoiceId,
            preferHindiLocale = settings.speechLanguage == SpeechLanguageMode.HINDI
        )
        withTimeoutOrNull(400) { while (voice?.outputState?.value?.let { !it.isSpeaking && !it.isSynthesizing } == true) delay(20) }
        withTimeoutOrNull(90_000) {
            while (voice?.outputState?.value?.let { it.isSpeaking || it.isSynthesizing } == true) delay(100)
        }
    }

    private fun watchForInterrupt(mine: Int) {
        monitor?.cancel()
        if (!UiPrefs.bargeIn(context) || BatteryBrain.refresh(context) == PowerProfile.ULTRA_ECO) return
        monitor = scope.launch {
            if (BargeInMonitor.awaitInterrupt(UiPrefs.sensitivity(context)) && mine == turn) interrupt()
        }
    }

    private suspend fun finishTurn() {
        monitor?.cancel()
        delay(350) // let the speaker go quiet so ULTRON does not hear itself
        if (state == VoiceState.THINKING || state == VoiceState.SPEAKING) {
            move(VoiceEvent.REPLY_FINISHED)
            // Music or a call started by the command must not be taken as speech. ULTRON's own
            // voice can still count as playing for a moment, so wait briefly before deciding.
            withTimeoutOrNull(2500) { while (!otherAudioQuiet()) delay(150) }
            if (state != VoiceState.THINKING && state != VoiceState.SPEAKING) return
            if (otherAudioQuiet()) listen(resetSilence = true)
            else pause("Paused while other audio is playing. Tap Resume.")
        }
    }

    private fun otherAudioQuiet(): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        return !audio.isMusicActive && audio.mode == AudioManager.MODE_NORMAL
    }

    private fun stopOutput() {
        turn++
        speaker?.cancel()
        monitor?.cancel()
        voice?.interrupt()
    }

    private fun interrupt() {
        if (state != VoiceState.SPEAKING && state != VoiceState.THINKING) return
        stopOutput()
        move(VoiceEvent.INTERRUPT)
        listen(resetSilence = true)
    }

    private fun pause(why: String) {
        if (state == VoiceState.ENDED || state == VoiceState.IDLE) return
        stopOutput()
        recognizer?.cancel()
        micLevel = 0f
        move(VoiceEvent.PAUSE)
        note = why
        holdAudio(false)
    }

    private fun resume() {
        note = ""
        holdAudio(true)
        move(VoiceEvent.RESUME)
        listen(resetSilence = true)
    }

    /** "Voice off": the next time voice is opened it starts a new chat. */
    fun end() {
        stopOutput()
        recognizer?.cancel()
        move(VoiceEvent.END)
        holdAudio(false)
        micLevel = 0f
        active = false
        VoiceSession.active.value = false
        host.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ChatSession.onVoiceEnd()
    }

    private fun online(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }
}
