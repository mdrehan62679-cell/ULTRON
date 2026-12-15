package com.example.data.voice

import android.util.Base64
import com.example.agent.AiProviders
import com.example.data.local.ApiKeys
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

/** ULTRON's heavy voice from Gemini text-to-speech, used when ElevenLabs cannot speak. */
class GeminiVoice {
    companion object {
        /** "Algenib" is Gemini's gravelly voice: the heaviest of the built-in ones. */
        const val VOICE = "Algenib"
        private val MODELS = listOf("gemini-3.8-flash-lite-tts", "gemini-2.5-flash-preview-tts")

        fun request(model: String, text: String): JSONObject {
            val part = JSONObject().put("text", text)
            val voice = if (model.startsWith("gemini-3.8")) {
                part.put("speech_metadata", JSONObject().put("style", "deep, heavy, calm and confident, at a brisk pace"))
                JSONObject().put("voice", VOICE)
            } else {
                JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", VOICE))
            }
            return JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(part))))
                .put(
                    "generationConfig",
                    JSONObject().put("responseModalities", JSONArray().put("AUDIO"))
                        .put("speechConfig", JSONObject().put("voiceConfig", voice))
                )
        }

        /** Some models send a WAV file, others bare 24 kHz mono 16-bit PCM which needs a header. */
        fun asWav(audio: ByteArray): ByteArray {
            if (audio.size > 12 && String(audio, 0, 4, Charsets.US_ASCII) == "RIFF") return audio
            val rate = 24000
            return ByteBuffer.allocate(44 + audio.size).order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".toByteArray()).putInt(36 + audio.size).put("WAVEfmt ".toByteArray())
                .putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
                .put("data".toByteArray()).putInt(audio.size).put(audio)
                .array()
        }
    }

    private val http = AiProviders.http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()

    /** After a "limit reached" answer, don't waste time asking again for a minute. */
    @Volatile private var blockedUntil = 0L

    /** WAV bytes, or null if Gemini cannot speak right now. Blocking: call from Dispatchers.IO. */
    fun synthesize(text: String): ByteArray? {
        if (!AiProviders.hasGemini() || System.currentTimeMillis() < blockedUntil) return null
        for (model in MODELS) {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                .addHeader("x-goog-api-key", ApiKeys.gemini)
                .post(request(model, text.take(1800)).toString().toRequestBody("application/json".toMediaType()))
                .build()
            val result = runCatching {
                http.newCall(req).execute().use { res ->
                    if (res.code == 429) blockedUntil = System.currentTimeMillis() + 60_000
                    if (!res.isSuccessful) return@use null
                    val data = JSONObject(res.body?.string().orEmpty())
                        .getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0)
                        .getJSONObject("inlineData").getString("data")
                    asWav(Base64.decode(data, Base64.DEFAULT))
                }
            }.getOrNull()
            if (result != null) {
                blockedUntil = 0L
                return result
            }
        }
        return null
    }
}
