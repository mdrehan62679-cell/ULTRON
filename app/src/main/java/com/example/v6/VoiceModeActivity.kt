package com.example.v6

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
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
import com.example.ui.theme.UltronTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hands-free conversation: listen, think, speak, listen again. Talking over ULTRON or
 * tapping the core stops it at once. Nothing listens after you leave this screen.
 */
class VoiceModeActivity : ComponentActivity() {
    companion object {
        fun open(c: Context) = c.startActivity(Intent(c, VoiceModeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private var state by mutableStateOf(VoiceState.IDLE)
    private var heard by mutableStateOf("")
    private var reply by mutableStateOf("")
    private var note by mutableStateOf("")
    private var understood by mutableStateOf("")
    private var micLevel by mutableFloatStateOf(0f)

    private var recognizer: SpeechRecognizer? = null
    private lateinit var voice: ElevenLabsVoiceEngine
    private var settings = UltronSettings()
    private var turn = 0
    private var speaker: Job? = null
    private var monitor: Job? = null
    private var lastSpeech = 0L
    private var focus: AudioFocusRequest? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) start() else note = "Microphone permission is needed for voice mode."
    }

    private fun move(event: VoiceEvent) {
        state = VoiceMachine.next(state, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        voice = ElevenLabsVoiceEngine(applicationContext)
        lifecycleScope.launch {
            UltronPreferencesRepository(applicationContext).settingsFlow.collect {
                settings = it
                ApiKeys.apply(it)
            }
        }
        setContent { UltronTheme { Screen() } }
    }

    override fun onStart() {
        super.onStart()
        VoiceSession.active.value = true
        if (state == VoiceState.ENDED) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else if (state == VoiceState.IDLE) start()
    }

    override fun onStop() {
        super.onStop()
        pause("Paused. Tap Resume to carry on.")
        VoiceSession.active.value = false
    }

    override fun onDestroy() {
        recognizer?.destroy()
        voice.release()
        super.onDestroy()
    }

    private fun start() {
        move(VoiceEvent.START)
        holdAudio(true)
        lifecycleScope.launch {
            delay(600) // lets the wake-word service release the microphone and settings load
            if (state == VoiceState.LISTENING) listen(resetSilence = true)
        }
    }

    private fun holdAudio(hold: Boolean) {
        if (Build.VERSION.SDK_INT < 26) return
        val audio = getSystemService(AudioManager::class.java)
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
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            note = "This phone has no speech recognizer installed."
            return
        }
        if (resetSilence) lastSpeech = System.currentTimeMillis()
        monitor?.cancel()
        recognizer?.destroy()
        val onDevice = UiPrefs.offlineSpeech(this) && Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        val r = if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        else SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(listener)
        val silence = 900L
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
        if (System.currentTimeMillis() - lastSpeech > UiPrefs.silenceSeconds(this) * 1000L) {
            move(VoiceEvent.SILENCE_LIMIT)
            note = "Paused after silence, to save battery. Tap Resume."
            holdAudio(false)
        } else lifecycleScope.launch {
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
        speaker = lifecycleScope.launch {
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
        lifecycleScope.launch {
            val history = UltronRepository(UltronDatabase.getInstance(applicationContext))
            history.addMessage(role = "user", content = text, providerUsed = "Voice")
            var streamed = false
            val result = runCatching {
                UltronAgent.get(applicationContext).run(text, alternatives, onStatus = { status ->
                    runOnUiThread { if (mine == turn && status.startsWith("Samjha: ")) understood = status }
                }, onSpeak = { sentence ->
                    runOnUiThread {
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
            window.decorView.post {
                if (mine == turn) {
                    reply = result.reply
                    if (!result.spoken && !streamed) sentences.trySend(result.reply)
                }
                sentences.close()
            }
        }
    }

    private suspend fun say(text: String) {
        voice.speak(
            text = text,
            voiceId = settings.selectedVoiceId,
            preferHindiLocale = settings.speechLanguage == SpeechLanguageMode.HINDI
        )
        withTimeoutOrNull(400) { while (!voice.outputState.value.isSpeaking && !voice.outputState.value.isSynthesizing) delay(20) }
        withTimeoutOrNull(90_000) {
            while (voice.outputState.value.isSpeaking || voice.outputState.value.isSynthesizing) delay(100)
        }
    }

    private fun watchForInterrupt(mine: Int) {
        monitor?.cancel()
        if (!UiPrefs.bargeIn(this) || BatteryBrain.refresh(this) == PowerProfile.ULTRA_ECO) return
        monitor = lifecycleScope.launch {
            if (BargeInMonitor.awaitInterrupt(UiPrefs.sensitivity(this@VoiceModeActivity)) && mine == turn) interrupt()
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
        val audio = getSystemService(AudioManager::class.java)
        return !audio.isMusicActive && audio.mode == AudioManager.MODE_NORMAL
    }

    private fun stopOutput() {
        turn++
        speaker?.cancel()
        monitor?.cancel()
        voice.interrupt()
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

    private fun end() {
        stopOutput()
        recognizer?.cancel()
        move(VoiceEvent.END)
        holdAudio(false)
        finish()
    }

    private fun online(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    @androidx.compose.runtime.Composable
    private fun Screen() {
        val out by voice.outputState.collectAsState()
        val playback by voice.speechLevel.collectAsState()
        val core = when {
            note.contains("permission") || note.contains("recognizer") -> CoreState.ERROR
            state == VoiceState.THINKING -> CoreState.THINKING
            state == VoiceState.SPEAKING -> CoreState.SPEAKING
            state == VoiceState.LISTENING -> CoreState.LISTENING
            !online() -> CoreState.OFFLINE
            else -> CoreState.IDLE
        }
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1020), Color(0xFF05070D))))
                .statusBarsPadding().navigationBarsPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                when (state) {
                    VoiceState.LISTENING -> "Listening…"
                    VoiceState.THINKING -> "Thinking…"
                    VoiceState.SPEAKING -> "Speaking… talk or tap to interrupt"
                    VoiceState.PAUSED -> "Paused"
                    else -> "Voice mode"
                },
                color = Color(0xFF22E3FF), fontSize = 15.sp, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(0.5f))
            HoloCore(
                core,
                if (state == VoiceState.SPEAKING && out.isSpeaking) playback else micLevel,
                Modifier.size(300.dp).clickable { if (state == VoiceState.PAUSED) resume() else interrupt() }
            )
            Column(
                Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (heard.isNotBlank()) Text("“$heard”", color = Color(0xFF9FB7D0), fontSize = 15.sp, textAlign = TextAlign.Center)
                if (understood.isNotBlank()) Text(understood, color = Color(0xFF7CFFB2), fontSize = 12.sp, textAlign = TextAlign.Center)
                if (reply.isNotBlank()) Text(reply, color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center)
                if (note.isNotBlank()) Text(note, color = Color(0xFFFFC46B), fontSize = 13.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.weight(0.5f))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (state == VoiceState.PAUSED) Button(onClick = { resume() }) { Text("Resume") }
                else Button(onClick = { pause("Paused.") }) { Text("Pause") }
                OutlinedButton(onClick = { end() }) { Text("End") }
            }
        }
    }
}
