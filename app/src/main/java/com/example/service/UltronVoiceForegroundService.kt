package com.example.service

import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.agent.AssistantBus
import com.example.agent.AssistantPhase
import com.example.agent.AssistantState
import com.example.agent.Conversation
import com.example.power.BatteryBrain
import com.example.power.PowerProfile
import com.example.v6.VoiceSession
import com.example.agent.OverlayEvent
import com.example.agent.UltronAgent
import com.example.agent.UltronOverlayActivity
import com.example.data.local.ApiKeys
import com.example.data.local.SpeechLanguageMode
import com.example.data.local.UltronPreferencesRepository
import com.example.data.local.UltronSettings
import com.example.data.voice.ElevenLabsVoiceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.channels.Channel
import android.speech.tts.TextToSpeech
import java.util.Locale
import com.example.agent.AiProviders
import com.example.agent.IntentParser

private const val TAG = "UltronWake"

/**
 * Always-on ULTRON core. Listens in the background for the wake word "Ultron",
 * pops up the floating assistant, takes the command, runs the AI agent and
 * answers in voice — then goes back to listening.
 */
class UltronVoiceForegroundService : Service() {
    companion object {
        const val ACTION_START = "com.example.action.START_VOICE_SERVICE"
        const val ACTION_STOP = "com.example.action.STOP_VOICE_SERVICE"
        const val ACTION_ACTIVATE = "com.example.action.ACTIVATE_NOW"
        const val EXTRA_WAKE_WORD = "extra_wake_word"
        private const val NOTIFICATION_ID = 4100

        fun start(context: Context, wakeWord: String) {
            val intent = Intent(context, UltronVoiceForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_WAKE_WORD, wakeWord)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        /** Opens the assistant immediately (e.g. from a button), without the wake word. */
        fun activate(context: Context) {
            val intent = Intent(context, UltronVoiceForegroundService::class.java).apply { action = ACTION_ACTIVATE }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, UltronVoiceForegroundService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }

    private enum class Mode { OFF, WAKE, COMMAND, BUSY }

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var recognizer: SpeechRecognizer? = null
    private var mode = Mode.OFF
    private lateinit var agent: UltronAgent
    private lateinit var voice: ElevenLabsVoiceEngine
    private var settings = UltronSettings()
    private var agentJob: Job? = null
    private var lastAlternatives: List<String> = emptyList()
    private var hideJob: Job? = null
    private var started = false
    private var vosk: VoskWakeEngine? = null
    private var voskOk = false
    private var voskFailed = false
    // True while the wake-word microphone is actually open.
    private var wakeMicOn = false
    private var notificationLine = ""
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            BatteryBrain.refresh(context)
            // Battery events are frequent: touch the mic only when the decision changes.
            if (mode == Mode.WAKE && BatteryBrain.wakeMicAllowed(context) != wakeMicOn) listenForWake()
        }
    }
    // Pre-warmed device voice used only for the instant "Ji Boss" acknowledgement (no network, ~0.1 s).
    private var ackTts: TextToSpeech? = null
    @Volatile private var ackReady = false
    private val acks = listOf("Ji Boss.", "Ek second, Boss.", "Dekh raha hoon, Boss.", "Abhi karta hoon, Boss.", "Haan Boss.")
    private val tone by lazy { runCatching { android.media.ToneGenerator(AudioManager.STREAM_MUSIC, 55) }.getOrNull() }

    override fun onCreate() {
        super.onCreate()
        agent = UltronAgent.get(applicationContext)
        voice = ElevenLabsVoiceEngine(applicationContext)
        ackTts = TextToSpeech(applicationContext) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ackTts?.language = Locale("en", "IN")
                ackTts?.setPitch(0.8f)
                ackTts?.setSpeechRate(1.05f)
                ackReady = true
            }
        }
        ContextCompat.registerReceiver(this, powerReceiver, BatteryBrain.events(), ContextCompat.RECEIVER_NOT_EXPORTED)
        vosk = VoskWakeEngine(applicationContext) { heard ->
            main.post { if (mode == Mode.WAKE) onWake("") }
        }.also { engine ->
            engine.load { ok ->
                voskOk = ok
                voskFailed = !ok
                main.post { if (mode == Mode.WAKE) listenForWake() }
            }
        }
        scope.launch {
            UltronPreferencesRepository(applicationContext).settingsFlow.collect {
                settings = it
                ApiKeys.apply(it)
            }
        }
        scope.launch {
            VoiceSession.active.collect { busy ->
                if (!started) return@collect
                if (busy) {
                    mode = Mode.BUSY
                    agentJob?.cancel()
                    voice.interrupt()
                    runCatching { recognizer?.cancel() }
                    stopWakeMic()
                    hideOverlay()
                    showStatus("Voice mode open")
                } else if (mode == Mode.BUSY) listenForWake()
            }
        }
        scope.launch {
            AssistantBus.events.collect { ev ->
                when (ev) {
                    OverlayEvent.ListenAgain -> { voice.interrupt(); agentJob?.cancel(); listenForCommand() }
                    OverlayEvent.Dismiss -> { voice.interrupt(); agentJob?.cancel(); hideOverlay(); listenForWake() }
                    is OverlayEvent.Typed -> { voice.interrupt(); runCommand(ev.text, fromVoice = false) }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        if (!started) {
            val notification = UltronNotificationManager.buildVoiceServiceNotification(this, "Ultron")
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Cannot start foreground mic service", e)
                stopSelf()
                return START_NOT_STICKY
            }
            started = true
            UltronServiceBus.setForegroundVoiceActive(true)
            AssistantBus.setWakeActive(true)
        }
        if (intent?.action == ACTION_ACTIVATE) {
            main.post { onWake("") }
        } else if (mode == Mode.OFF) {
            main.post { listenForWake() }
        }
        return START_STICKY
    }

    private fun shutdown() {
        mode = Mode.OFF
        started = false
        stopWakeMic()
        destroyRecognizer()
        voice.interrupt()
        hideOverlay()
        UltronServiceBus.setForegroundVoiceActive(false)
        AssistantBus.setWakeActive(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mode = Mode.OFF
        runCatching { unregisterReceiver(powerReceiver) }
        destroyRecognizer()
        voice.release()
        vosk?.release()
        tone?.release()
        runCatching { ackTts?.shutdown() }
        scope.cancel()
        UltronServiceBus.setForegroundVoiceActive(false)
        AssistantBus.setWakeActive(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ---------------- speech recognition ----------------

    private fun localeTag(): String = settings.speechLanguage.localeTag

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (recognizer == null) {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                Log.e(TAG, "No speech recognizer on device")
                return null
            }
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(listener) }
        }
        return recognizer
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private fun startRecognizer() {
        val r = ensureRecognizer() ?: return listenForWake()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            if (ApiKeys.offline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { r.cancel() }
        runCatching { r.startListening(intent) }.onFailure {
            Log.e(TAG, "startListening failed", it)
            destroyRecognizer()
            listenForWake()
        }
    }

    /**
     * Waits for the wake word with the offline model only. There is deliberately no online
     * recognizer loop: it drained the battery and sent microphone audio off the phone.
     */
    private fun listenForWake() {
        if (!started) return
        mode = Mode.WAKE
        runCatching { recognizer?.cancel() }
        if (VoiceSession.active.value) {
            stopWakeMic()
            showStatus("Voice mode open")
            return
        }
        if (!BatteryBrain.wakeMicAllowed(this)) {
            stopWakeMic()
            showStatus("Ultra Eco: wake word paused until screen on or charging")
            return
        }
        wakeMicOn = voskOk && vosk?.start() == true
        showStatus(
            when {
                wakeMicOn -> "Listening ready • Say \"Ultron\""
                !voskOk && !voskFailed -> "Loading offline wake word…"
                else -> "Offline wake word unavailable • Open the app to talk"
            }
        )
    }

    private fun stopWakeMic() {
        vosk?.stop()
        wakeMicOn = false
    }

    private fun showStatus(line: String) {
        if (line == notificationLine) return
        notificationLine = line
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID, UltronNotificationManager.buildVoiceServiceNotification(this, "Ultron", line))
    }

    private fun listenForCommand() {
        stopWakeMic()
        mode = Mode.COMMAND
        hideJob?.cancel()
        AssistantBus.update { it.copy(phase = AssistantPhase.LISTENING, heard = "", status = "Boliye, Boss…") }
        startRecognizer()
    }

    /** Ends a voice session quietly and goes back to the wake word. */
    private fun endSession(status: String) {
        AssistantBus.update { it.copy(phase = AssistantPhase.DONE, status = status) }
        scheduleHide()
        listenForWake()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            if (mode == Mode.COMMAND) {
                val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                AssistantBus.update { it.copy(micLevel = level) }
            }
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (mode == Mode.COMMAND && text.isNotBlank()) {
                AssistantBus.update { it.copy(heard = text) }
            }
        }

        override fun onResults(results: Bundle?) {
            if (mode != Mode.COMMAND) return
            val all = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val text = all.firstOrNull().orEmpty()
            lastAlternatives = all.take(4)
            when {
                text.isBlank() -> endSession("Kuch suna nahi, Boss.")
                Conversation.isEndPhrase(text) -> endSession("Theek hai, Boss.")
                else -> runCommand(text)
            }
        }

        override fun onError(error: Int) {
            if (mode != Mode.COMMAND) return
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) destroyRecognizer()
            endSession("Kuch suna nahi, Boss. Mic dabaiye ya phir 'Ultron' boliye.")
        }
    }

    // ---------------- assistant flow ----------------

    private fun onWake(rest: String) {
        com.example.data.voice.offline.OfflineVoiceEngine.warmUp(this)
        mode = Mode.BUSY
        runCatching { recognizer?.cancel() }
        voice.interrupt()
        AssistantBus.set(AssistantState(phase = AssistantPhase.LISTENING, status = "Yes, Boss?"))
        showOverlay()
        // Open the connection to the AI while Boss is still speaking, so the answer starts sooner.
        if (!ApiKeys.offline && BatteryBrain.refresh(this) != PowerProfile.ULTRA_ECO) {
            scope.launch(Dispatchers.IO) { AiProviders.prewarm() }
        }
        if (rest.split(' ').count { it.isNotBlank() } >= 2) {
            runCommand(rest)
        } else {
            runCatching { tone?.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 120) }
            main.postDelayed({ listenForCommand() }, 180)
        }
    }

    private fun runCommand(text: String, fromVoice: Boolean = true) {
        mode = Mode.BUSY
        stopWakeMic()
        runCatching { recognizer?.cancel() }
        hideJob?.cancel()
        agentJob?.cancel()
        AssistantBus.update { it.copy(phase = AssistantPhase.THINKING, heard = text, reply = "", status = "Soch raha hoon…", actions = emptyList()) }
        showOverlay()
        val alts = lastAlternatives.also { lastAlternatives = emptyList() }
        val instant = IntentParser.parse(text) != null || alts.any { IntentParser.parse(it) != null }
        val aiAvailable = !ApiKeys.offline && (AiProviders.hasGemini() || AiProviders.hasClaude() || AiProviders.hasDeepSeek())
        // 1) Instant acknowledgement: speak within ~0.1 s while the AI works in the background.
        val offlineAck = !instant && aiAvailable && com.example.data.voice.offline.OfflineVoicePrefs.enabled(this) &&
            com.example.data.voice.offline.OfflineVoiceModel.isReady(this)
        if (!instant && aiAvailable && ackReady && !com.example.data.voice.offline.OfflineVoicePrefs.enabled(this)) {
            runCatching { ackTts?.speak(acks.random(), TextToSpeech.QUEUE_FLUSH, null, "ack") }
        }
        agentJob = scope.launch {
            // 2) Streaming: speak each sentence as soon as the AI finishes writing it.
            val queue = Channel<String>(Channel.UNLIMITED)
            val speaker = launch {
                waitForAck()
                if (offlineAck) speakAndWait(acks.random())
                for (first in queue) {
                    val chunk = StringBuilder(first)
                    while (true) { val more = queue.tryReceive().getOrNull() ?: break; chunk.append(' ').append(more) }
                    speakAndWait(chunk.toString())
                }
            }
            val result = runCatching {
                agent.run(
                    text, alts,
                    onStatus = { s -> AssistantBus.update { st -> st.copy(status = s) } },
                    onSpeak = { sentence ->
                        queue.trySend(sentence)
                        AssistantBus.update { st ->
                            st.copy(phase = AssistantPhase.SPEAKING, reply = (st.reply + " " + sentence).trim(), status = "")
                        }
                    }
                )
            }.getOrElse { e ->
                com.example.agent.AgentResult("Sorry Boss, problem aa gayi: ${e.message?.take(140)}", emptyList())
            }
            queue.close()
            AssistantBus.update {
                it.copy(phase = AssistantPhase.SPEAKING, reply = result.reply, actions = result.actions, status = "")
            }
            speaker.join()
            if (!result.spoken) {
                waitForAck()
                speakAndWait(result.reply)
            }
            if (fromVoice && settings.continuousListening) {
                // Conversation mode: listen again once ULTRON has stopped speaking. Silence ends it.
                delay(700) // lets an app that was just opened start its audio
                if (Conversation.canReopenMic(applicationContext)) listenForCommand() else endSession("")
            } else {
                endSession("")
            }
        }
    }

    private suspend fun waitForAck() {
        withTimeoutOrNull(2_500) { while (ackTts?.isSpeaking == true) delay(40) }
    }

    private var lastToast = ""

    private suspend fun speakAndWait(text: String) {
        if (text.isBlank()) return
        voice.speak(
            text = text,
            voiceId = settings.selectedVoiceId,
            preferHindiLocale = settings.speechLanguage == SpeechLanguageMode.HINDI
        )
        val err = ElevenLabsVoiceEngine.lastError
        if (err.isNotBlank() && err != lastToast) {
            lastToast = err
            main.post { android.widget.Toast.makeText(applicationContext, "Awaaz: $err", android.widget.Toast.LENGTH_LONG).show() }
        }
        withTimeoutOrNull(400) { while (!voice.outputState.value.isSpeaking && !voice.outputState.value.isSynthesizing) delay(20) }
        withTimeoutOrNull(90_000) {
            while (voice.outputState.value.isSpeaking || voice.outputState.value.isSynthesizing) delay(150)
        }
    }

    private fun scheduleHide() {
        hideJob?.cancel()
        hideJob = scope.launch {
            delay(9000)
            if (AssistantBus.state.value.phase == AssistantPhase.DONE ||
                AssistantBus.state.value.phase == AssistantPhase.LISTENING && mode == Mode.WAKE
            ) hideOverlay()
        }
    }

    private fun showOverlay() {
        val canDraw = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this)
        if (!canDraw && !UltronOverlayActivity.isVisible) {
            Log.w(TAG, "Overlay permission missing — assistant works by voice only")
        }
        if (UltronOverlayActivity.isVisible) return
        runCatching {
            startActivity(
                Intent(this, UltronOverlayActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        }.onFailure { Log.e(TAG, "Overlay launch blocked", it) }
    }

    private fun hideOverlay() {
        AssistantBus.update { it.copy(phase = AssistantPhase.HIDDEN) }
    }
}
