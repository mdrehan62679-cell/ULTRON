package com.example.data.voice

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Saved connection to the Boss's own Voxa Voice Studio server (Voice Studio → "Voxa"). */
object VoxaPrefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("voxa", Context.MODE_PRIVATE)

    fun serverUrl(c: Context): String = sp(c).getString("url", "") ?: ""
    fun apiKey(c: Context): String = sp(c).getString("key", "") ?: ""
    fun voiceId(c: Context): String = sp(c).getString("voice", "") ?: ""

    /** The API key is optional: Voxa only demands it when the server sets REQUIRE_API_KEY. */
    fun isConfigured(c: Context): Boolean = serverUrl(c).isNotBlank() && voiceId(c).isNotBlank()

    fun save(c: Context, url: String, key: String, voiceId: String) {
        sp(c).edit()
            .putString("url", url.trim().trimEnd('/'))
            .putString("key", key.trim())
            .putString("voice", voiceId.trim())
            .apply()
    }
}

/** Text-to-speech through Voxa's ElevenLabs-compatible endpoint: POST /v1/text-to-speech/{voice_id}. */
class VoxaClient {
    companion object {
        /** Voice ID to label. Any other ID from GET /v1/voices can be typed by hand. */
        val VOICES = listOf(
            "ultron-prime" to "Ultron Prime",
            "ultron-menace" to "Ultron Menace",
            "ultron-hindi" to "Ultron Hindi",
            "ultron-hinglish" to "Ultron Hinglish",
            "jarvis-uk" to "Jarvis UK",
            "friday-ai" to "Friday",
            "ur-uzma" to "Uzma (Urdu female)",
            "ur-gul" to "Gul (Urdu female)",
            "ur-asad-deep" to "Asad deep (Urdu male)",
            "ur-salman-narrator" to "Salman (Urdu male)"
        )

        /** Why Voxa was not used last time ("" = it worked). */
        @Volatile var lastError: String = ""
    }

    // Free hosting sleeps when idle, so the read timeout is generous.
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** MP3 bytes, or null (see [lastError]). Blocking: call from Dispatchers.IO. */
    fun synthesize(text: String, url: String, key: String, voiceId: String): ByteArray? {
        val server = url.trim().trimEnd('/').toHttpUrlOrNull()
        if (server == null || voiceId.isBlank()) {
            lastError = "Voxa server URL (https://...) aur Voice ID dono chahiye"
            return null
        }
        val endpoint = server.newBuilder()
            .addPathSegments("v1/text-to-speech")
            .addPathSegment(voiceId.trim())
            .build()
        val body = JSONObject().put("text", text.take(2500)).toString()
        val req = Request.Builder()
            .url(endpoint)
            .addHeader("Accept", "audio/mpeg")
            .apply { if (key.isNotBlank()) addHeader("xi-api-key", key.trim()) }
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        return try {
            http.newCall(req).execute().use { res ->
                val type = res.header("Content-Type").orEmpty()
                val bytes = if (res.isSuccessful && type.startsWith("audio")) res.body?.bytes() else null
                lastError = when {
                    bytes != null -> ""
                    res.code == 401 -> "Voxa API key galat ya missing hai"
                    res.code == 404 -> "Voxa par ye Voice ID ya server nahi mila"
                    else -> "Voxa error HTTP ${res.code}"
                }
                bytes
            }
        } catch (e: IOException) {
            lastError = "Voxa server tak nahi pahuncha (so raha ho sakta hai)"
            null
        }
    }
}
