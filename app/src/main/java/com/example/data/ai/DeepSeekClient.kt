package com.example.data.ai

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "DeepSeekClient"

class DeepSeekClient {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    val isConfigured: Boolean
        get() {
            val key = BuildConfig.DEEPSEEK_API_KEY
            return key.isNotBlank() &&
                key != "YOUR_DEEPSEEK_API_KEY" &&
                !key.startsWith("MY_")
        }

    suspend fun generateTechnicalResearch(
        userPrompt: String,
        systemContext: String,
        webSources: List<WebSource>
    ): String? = withContext(Dispatchers.IO) {
        if (!isConfigured) return@withContext null

        val sourceBlock = if (webSources.isEmpty()) {
            "No live web sources retrieved. Be explicit about knowledge cutoff and do not invent URLs."
        } else {
            webSources.mapIndexed { idx, s ->
                "[${idx + 1}] ${s.title} (${s.url})\nSnippet: ${s.snippet}"
            }.joinToString("\n\n")
        }

        val fullUserPrompt = """
            $systemContext
            
            LIVE VERIFIED WEB SOURCES:
            $sourceBlock
            
            USER REQUEST:
            $userPrompt
            
            INSTRUCTIONS:
            - Deliver structured, accurate technical reasoning and cross-checked findings.
            - If the user spoke Hindi or Hinglish, explain naturally in clear Hinglish.
            - Cite source numbers like [1], [2] ONLY from the live web sources above. Never fabricate citations.
            - Keep formatting clean and readable for voice + mobile HUD.
        """.trimIndent()

        try {
            withTimeout(50_000L) {
                val body = JSONObject().apply {
                    put("model", "deepseek-chat")
                    put("temperature", 0.3)
                    put(
                        "messages",
                        JSONArray().apply {
                            put(
                                JSONObject().apply {
                                    put("role", "system")
                                    put(
                                        "content",
                                        "You are ULTRON's DeepSeek technical research and complex reasoning module serving Rehan on Android. Be rigorous, accurate, never fabricate sources, and match Hindi/Hinglish/English naturally."
                                    )
                                }
                            )
                            put(
                                JSONObject().apply {
                                    put("role", "user")
                                    put("content", fullUserPrompt)
                                }
                            )
                        }
                    )
                }.toString()

                val req = Request.Builder()
                    .url("https://api.deepseek.com/chat/completions")
                    .addHeader("Authorization", "Bearer ${BuildConfig.DEEPSEEK_API_KEY}")
                    .addHeader("Content-Type", "application/json")
                    .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                httpClient.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        Log.e(TAG, "DeepSeek HTTP ${res.code}: ${res.message}")
                        return@withTimeout null
                    }
                    val raw = res.body?.string().orEmpty()
                    val root = JSONObject(raw)
                    val choices = root.optJSONArray("choices") ?: return@withTimeout null
                    if (choices.length() == 0) return@withTimeout null
                    choices.getJSONObject(0)
                        .optJSONObject("message")
                        ?.optString("content")
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "DeepSeek request failed", e)
            null
        }
    }
}
