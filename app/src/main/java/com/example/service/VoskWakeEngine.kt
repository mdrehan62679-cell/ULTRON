package com.example.service

import android.content.Context
import android.util.Log
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/**
 * Offline, always-on wake word detector (Vosk). Keeps ONE continuous microphone
 * stream open — no on/off toggling, no beeps, no internet, low battery.
 */
class VoskWakeEngine(private val context: Context, private val onWake: (String) -> Unit) {

    private var model: Model? = null
    private var service: SpeechService? = null
    @Volatile var ready = false
        private set
    @Volatile private var loading = false

    companion object {
        private const val TAG = "VoskWake"
        // Words the small English model knows that sound like "Ultron".
        private const val GRAMMAR =
            "[\"ultra on\", \"ultra\", \"ultron\", \"alter on\", \"all tron\", \"hey ultra\", \"ok ultra\", \"[unk]\"]"
        private val HIT = Regex("\\b(ultra|ultron|alter on|all tron)\\b")
    }

    fun load(onReady: (Boolean) -> Unit) {
        if (ready) { onReady(true); return }
        if (loading) return
        loading = true
        StorageService.unpack(context, "model-en-in", "model",
            { m ->
                model = m; ready = true; loading = false
                Log.i(TAG, "Vosk model ready")
                onReady(true)
            },
            { e ->
                loading = false
                Log.e(TAG, "Vosk model unavailable", e)
                onReady(false)
            }
        )
    }

    fun start(): Boolean {
        val m = model ?: return false
        stop()
        return try {
            val rec = Recognizer(m, 16000.0f, GRAMMAR)
            service = SpeechService(rec, 16000.0f).also { it.startListening(listener) }
            true
        } catch (e: Exception) {
            Log.e(TAG, "start failed", e)
            false
        }
    }

    fun stop() {
        runCatching { service?.stop() }
        runCatching { service?.shutdown() }
        service = null
    }

    fun release() {
        stop()
        runCatching { model?.close() }
        model = null
        ready = false
    }

    private fun check(json: String?, key: String) {
        val text = runCatching { JSONObject(json ?: "{}").optString(key) }.getOrDefault("").lowercase()
        if (text.isNotBlank() && HIT.containsMatchIn(text)) {
            stop()
            onWake(text)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) = check(hypothesis, "partial")
        override fun onResult(hypothesis: String?) = check(hypothesis, "text")
        override fun onFinalResult(hypothesis: String?) = check(hypothesis, "text")
        override fun onError(exception: Exception?) { Log.e(TAG, "error", exception) }
        override fun onTimeout() {}
    }
}
