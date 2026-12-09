package com.example.data.voice

import android.util.Log
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Free, key-less online voices ULTRON falls back to when ElevenLabs is unavailable
 * (no key, quota finished, wrong voice, rate limit). Order tried by [synthesize]:
 *
 *  - English / Hinglish text: StreamElements "Brian" (deep British male, the closest free match to
 *    ULTRON's ElevenLabs Daniel/Adam voices), then "Matthew" (deep American male).
 *  - Hindi (Devanagari) text: Google Translate voice (Hindi).
 *
 * These are community endpoints, not contractual APIs, so every call is best-effort and the caller
 * still has the phone's own TTS as the last fallback. It cannot clone the ElevenLabs voice; it picks
 * the closest free one.
 */
class FreeVoiceSource {

    companion object {
        private const val TAG = "FreeVoiceSource"
        private const val UA = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36"
        private val ENGLISH_VOICES = listOf("Brian", "Matthew", "Joey")
        private val DEVANAGARI = Regex("[\\u0900-\\u097F]")

        fun isHindi(text: String): Boolean = DEVANAGARI.containsMatchIn(text)

        /** Splits at sentence ends so each request stays under the services' length limits. */
        fun chunk(text: String, maxLen: Int): List<String> {
            val sentences = text.split(Regex("(?<=[.!?।,;:])\\s+"))
            val out = mutableListOf<String>()
            val cur = StringBuilder()
            fun flush() { if (cur.isNotBlank()) out += cur.toString().trim(); cur.setLength(0) }
            for (s in sentences) {
                var piece = s.trim()
                if (piece.isEmpty()) continue
                while (piece.length > maxLen) {
                    val cut = piece.lastIndexOf(' ', maxLen).takeIf { it > maxLen / 2 } ?: maxLen
                    if (cur.length + cut + 1 > maxLen) flush()
                    out += piece.substring(0, cut).trim()
                    piece = piece.substring(cut).trim()
                }
                if (piece.isEmpty()) continue
                if (cur.length + piece.length + 1 > maxLen) flush()
                if (cur.isNotEmpty()) cur.append(' ')
                cur.append(piece)
            }
            flush()
            return out
        }
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Name of the voice that produced the last result, for the status line. */
    @Volatile var lastVoiceName: String = ""

    /** MP3 bytes of the text spoken by a free voice, or null if every free source failed. Blocking. */
    fun synthesize(text: String): ByteArray? {
        val hindi = isHindi(text)
        return try {
            if (hindi) google(text, "hi")?.also { lastVoiceName = "Google Hindi" }
            else english(text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "free voice failed", e)
            null
        }
    }

    private fun english(text: String): ByteArray? {
        for (voice in ENGLISH_VOICES) {
            val bytes = joinChunks(chunk(text, 280)) { streamElements(it, voice) }
            if (bytes != null) {
                lastVoiceName = "$voice (free)"
                return bytes
            }
        }
        return google(text, "en")?.also { lastVoiceName = "Google English" }
    }

    private fun google(text: String, lang: String): ByteArray? =
        joinChunks(chunk(text, 180)) { part ->
            val url = "https://translate.google.com/translate_tts?ie=UTF8&client=tw-ob&tl=$lang&q=" +
                URLEncoder.encode(part, "UTF-8")
            fetch(url)
        }

    private fun streamElements(part: String, voice: String): ByteArray? {
        val url = "https://api.streamelements.com/kappa/v2/speech?voice=$voice&text=" + URLEncoder.encode(part, "UTF-8")
        return fetch(url)
    }

    private fun fetch(url: String): ByteArray? {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                Log.w(TAG, "HTTP ${res.code} from ${req.url.host}")
                return null
            }
            val type = res.header("Content-Type").orEmpty()
            if (type.isNotEmpty() && !type.contains("audio") && !type.contains("octet")) return null
            val bytes = res.body?.bytes() ?: return null
            return bytes.takeIf { it.size > 800 }
        }
    }

    /** Plain MP3 files can simply be appended; a failed part fails the whole result so speech never has gaps. */
    private fun joinChunks(parts: List<String>, get: (String) -> ByteArray?): ByteArray? {
        if (parts.isEmpty()) return null
        val out = ByteArrayOutputStream()
        for (p in parts.take(12)) {
            out.write(get(p) ?: return null)
        }
        return out.toByteArray()
    }
}
