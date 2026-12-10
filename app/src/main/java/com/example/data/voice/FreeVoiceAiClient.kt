package com.example.data.voice

import android.content.Context
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** One voice offered by the FreeVoice AI website. */
data class FreeVoiceAiVoice(val id: String, val name: String, val note: String)

/** Saved FreeVoice AI connection (Voice Studio → "FreeVoice AI"). */
object FreeVoiceAiPrefs {
    const val DEFAULT_BASE_URL = "https://free-voice-ai-2--0va4jnpn.preview.emergentagent.com"

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("freevoice_ai", Context.MODE_PRIVATE)

    fun baseUrl(c: Context): String = sp(c).getString("base", DEFAULT_BASE_URL)?.ifBlank { DEFAULT_BASE_URL } ?: DEFAULT_BASE_URL
    fun apiKey(c: Context): String = sp(c).getString("key", "") ?: ""
    fun voiceId(c: Context): String = sp(c).getString("voice", "") ?: ""
    /** Endpoint path that worked last time, so later calls go straight to it. */
    fun workingPath(c: Context): String = sp(c).getString("path", "") ?: ""

    fun isConfigured(c: Context): Boolean = apiKey(c).isNotBlank() && voiceId(c).isNotBlank()

    fun save(c: Context, baseUrl: String, key: String, voiceId: String) {
        val newBase = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_BASE_URL }
        val editor = sp(c).edit()
            .putString("base", newBase)
            .putString("key", key.trim())
            .putString("voice", voiceId.trim())
        if (newBase != baseUrl(c)) editor.remove("path")
        editor.apply()
    }

    fun saveWorkingPath(c: Context, path: String) {
        sp(c).edit().putString("path", path).apply()
    }
}

/**
 * Text-to-speech through the FreeVoice AI website (18 Hindi + English voices, free API key).
 *
 * The site's generate endpoint is not publicly documented, so this client tries the usual
 * paths once, remembers the one that answers, and accepts either raw audio or JSON that
 * carries base64 audio or an audio URL. If the user pastes a full endpoint URL (one that
 * already has a path after the domain), that URL is used as-is.
 */
class FreeVoiceAiClient(private val context: Context) {

    companion object {
        private const val TAG = "FreeVoiceAiClient"

        private val CANDIDATE_PATHS = listOf(
            "/api/v1/tts",
            "/api/tts",
            "/api/v1/text-to-speech",
            "/api/text-to-speech",
            "/api/v1/generate",
            "/api/generate",
            "/api/v1/speech",
            "/api/speak"
        )

        val VOICES = listOf(
            FreeVoiceAiVoice("hi_male_deep_aarav", "Aarav", "Hindi • male • deep, authoritative"),
            FreeVoiceAiVoice("hi_female_calm_ananya", "Ananya", "Hindi • female • calm"),
            FreeVoiceAiVoice("hi_male_energetic_kabir", "Kabir", "Hindi • male • energetic"),
            FreeVoiceAiVoice("hi_female_story_diya", "Diya", "Hindi • female • storyteller"),
            FreeVoiceAiVoice("hi_male_warm_rohit", "Rohit", "Hindi • male • warm"),
            FreeVoiceAiVoice("hi_female_news_meera", "Meera", "Hindi • female • news anchor"),
            FreeVoiceAiVoice("hi_male_radio_vikram", "Vikram", "Hindi • male • deep RJ"),
            FreeVoiceAiVoice("hi_female_youth_priya", "Priya", "Hindi • female • upbeat"),
            FreeVoiceAiVoice("hi_male_elder_shastri", "Pandit Shastri", "Hindi • male • traditional"),
            FreeVoiceAiVoice("en_male_deep_marcus", "Marcus Sterling", "English • male • deep cinematic"),
            FreeVoiceAiVoice("en_female_studio_elena", "Elena Vance", "English • female • studio"),
            FreeVoiceAiVoice("en_male_warm_liam", "Liam Bennett", "English • male • warm"),
            FreeVoiceAiVoice("en_female_calm_charlotte", "Charlotte Rose", "English • female • calm"),
            FreeVoiceAiVoice("en_male_tech_dev", "Devin Miller", "English • male • Indian accent"),
            FreeVoiceAiVoice("en_female_ind_tanya", "Tanya Kapoor", "English • female • Indian accent"),
            FreeVoiceAiVoice("en_male_dynamic_jake", "Jake Wilder", "English • male • energetic"),
            FreeVoiceAiVoice("en_female_character_luna", "Luna Starlight", "English • female • playful"),
            FreeVoiceAiVoice("en_male_vintage_arthur", "Arthur Pendelton", "English • male • British, refined")
        )

        fun nameOf(id: String): String = VOICES.firstOrNull { it.id == id }?.name ?: id

        /** Why FreeVoice AI was not used last time ("" = it worked). */
        @Volatile var lastError: String = ""
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private class AuthError(msg: String) : Exception(msg)

    /** MP3/WAV bytes, or null (see [lastError]). Blocking — call from Dispatchers.IO. */
    fun synthesize(
        text: String,
        key: String = FreeVoiceAiPrefs.apiKey(context),
        voiceId: String = FreeVoiceAiPrefs.voiceId(context),
        base: String = FreeVoiceAiPrefs.baseUrl(context)
    ): ByteArray? {
        if (key.isBlank() || voiceId.isBlank()) {
            lastError = "FreeVoice AI key ya Voice ID khaali hai"
            return null
        }
        val root = base.trim().trimEnd('/')
        val hasOwnPath = Regex("^https?://[^/]+/.+").matches(root)

        val urls: List<Pair<String, String>> = if (hasOwnPath) {
            listOf(root to "")
        } else {
            val saved = FreeVoiceAiPrefs.workingPath(context)
            (listOfNotNull(saved.takeIf { it.isNotBlank() }) + CANDIDATE_PATHS).distinct().map { "$root$it" to it }
        }

        return try {
            for ((url, path) in urls) {
                val bytes = tryEndpoint(url, text.take(2500), key.trim(), voiceId.trim())
                if (bytes != null) {
                    if (path.isNotBlank()) FreeVoiceAiPrefs.saveWorkingPath(context, path)
                    lastError = ""
                    return bytes
                }
            }
            if (lastError.isBlank()) lastError = "FreeVoice AI ka TTS endpoint nahi mila — website se full endpoint URL daaliye"
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthError) {
            lastError = e.message ?: "FreeVoice AI key galat hai"
            null
        } catch (e: Exception) {
            Log.w(TAG, "FreeVoice AI failed", e)
            lastError = "FreeVoice AI tak internet nahi pahuncha (website so rahi ho sakti hai)"
            null
        }
    }

    /** Returns audio, null to try the next path, or throws [AuthError] when the key is refused. */
    private fun tryEndpoint(url: String, text: String, key: String, voiceId: String): ByteArray? {
        val body = JSONObject()
            .put("text", text)
            .put("voice_id", voiceId)
            .put("voice", voiceId)
            .put("format", "mp3")
            .toString()
        val req = Request.Builder()
            .url(url)
            .addHeader("X-API-Key", key)
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Accept", "audio/mpeg, application/json")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        http.newCall(req).execute().use { res ->
            when {
                res.code == 401 || res.code == 403 ->
                    throw AuthError("FreeVoice AI key galat hai (HTTP ${res.code})")
                res.code == 404 || res.code == 405 -> return null
                res.code == 422 -> {
                    lastError = "FreeVoice AI ne request reject ki (422) — Voice ID check kijiye"
                    return null
                }
                res.code == 429 -> {
                    lastError = "FreeVoice AI limit khatam (429)"
                    return null
                }
                !res.isSuccessful -> {
                    lastError = "FreeVoice AI error HTTP ${res.code}"
                    return null
                }
            }
            val type = res.header("Content-Type").orEmpty().lowercase()
            val raw = res.body?.bytes() ?: return null
            if (type.contains("audio") || type.contains("octet-stream")) {
                return raw.takeIf { it.size > 500 }
            }
            if (type.contains("html")) return null   // the website's page, not the API
            return audioFromJson(String(raw, Charsets.UTF_8), url)
        }
    }

    private fun audioFromJson(text: String, requestUrl: String): ByteArray? {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val holder = json.optJSONObject("data") ?: json
        for (k in listOf("audio_base64", "audio", "audioContent", "audio_content", "audio_data", "base64")) {
            val v = holder.optString(k, "")
            if (v.length > 200) {
                val b64 = v.substringAfter("base64,", v)
                runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()?.let { if (it.size > 500) return it }
            }
        }
        for (k in listOf("audio_url", "url", "file_url", "download_url")) {
            val v = holder.optString(k, "")
            if (v.isNotBlank()) {
                val abs = if (v.startsWith("http")) v else requestUrl.substringBefore("/api") + "/" + v.trimStart('/')
                http.newCall(Request.Builder().url(abs).build()).execute().use { r ->
                    if (r.isSuccessful) return r.body?.bytes()?.takeIf { it.size > 500 }
                }
            }
        }
        return null
    }
}
