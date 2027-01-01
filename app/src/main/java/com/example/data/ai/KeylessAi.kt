package com.example.data.ai

import android.util.Log
import com.example.data.local.ApiKeys
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "KeylessAi"

/**
 * ULTRON's built-in FREE brain. It talks to public OpenAI-compatible lanes that need
 * no API key at all (the text.pollinations.ai anonymous lane today), so ULTRON answers,
 * researches and runs tools with zero keys and zero rupees.
 *
 * How it stays alive when one lane is slow or rate-limited:
 *  1. The lane's own /models list decides which keyless models exist right now.
 *  2. Calls go through every candidate model, POST first, plain GET as a backup path.
 *  3. A model that answers 402/429 (anonymous quota) is put on cooldown for a minute.
 *  4. Everything degrades gracefully: callers treat blank/throw as "try the next brain".
 *
 * API keys the Boss CAN paste (Gemini / Claude / DeepSeek / OpenRouter…) always win
 * when present — this object is the zero-config default, not a replacement.
 */
object KeylessAi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val HOST = "https://text.pollinations.ai"
    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** Last model that actually answered — shown in the UI so the Boss knows which brain spoke. */
    @Volatile
    var lastModelUsed: String = ""
        private set

    /** Models that hit their anonymous limit or failed; skipped for a while. */
    private val cooldown = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun onCooldown(id: String) = (cooldown[id] ?: 0L) > System.currentTimeMillis()

    private fun cool(id: String, ms: Long) {
        cooldown[id] = System.currentTimeMillis() + ms
    }

    // ---------------- model discovery ----------------

    @Volatile private var cachedModels: List<String> = emptyList()
    @Volatile private var fetchedAt: Long = 0L

    /** Safe keyless model ids used when the live list cannot be read right now. */
    private val FALLBACK_MODELS = listOf("openai-fast", "openai", "gpt-oss-20b", "mistral", "qwen-coder", "deepseek")

    /** Keyless text models straight from the lane, refreshed every 30 minutes. */
    fun models(): List<String> {
        if (cachedModels.isNotEmpty() && System.currentTimeMillis() - fetchedAt < 30 * 60_000L) return cachedModels
        val list = try {
            val req = Request.Builder().url("$HOST/models").header("Accept", "application/json").build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) emptyList()
                else {
                    val raw = r.body?.string().orEmpty().trim()
                    val arr = when {
                        raw.startsWith("[") -> JSONArray(raw)
                        raw.startsWith("{") -> JSONObject(raw).optJSONArray("data") ?: JSONArray()
                        else -> JSONArray()
                    }
                    (0 until arr.length()).mapNotNull { i ->
                        val o = arr.opt(i)
                        when (o) {
                            is String -> o
                            is JSONObject -> {
                                // Only tiers that really work without a key.
                                val tier = o.optString("tier", "anonymous")
                                if (tier.isNotBlank() && tier != "anonymous") null
                                else o.optString("name").ifBlank { o.optString("id") }.takeIf { it.isNotBlank() }
                            }
                            else -> null
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "keyless model list unavailable: ${e.message}")
            emptyList()
        }
        if (list.isNotEmpty()) {
            cachedModels = list
            fetchedAt = System.currentTimeMillis()
        }
        return if (list.isNotEmpty()) list else FALLBACK_MODELS
    }

    /** Best keyless models for a kind of work, worst-case fallbacks always at the end. */
    fun candidates(kind: String): List<String> {
        val pool = models().filter { !onCooldown(it) }.ifEmpty { models() }
        fun score(id: String, words: List<String>) = words.count { id.lowercase().contains(it) }
        val ranked = when (kind.lowercase()) {
            "reasoning", "research", "analysis" -> pool.sortedByDescending {
                score(it, listOf("deepseek", "r1", "reason", "think", "large", "pro", "70b", "120b"))
            }
            "coding", "code", "app" -> pool.sortedByDescending {
                score(it, listOf("coder", "codestral", "code", "devstral", "deepseek", "qwen", "large"))
            }
            else -> pool.sortedByDescending { score(it, listOf("openai", "gpt", "llama", "qwen", "mistral", "phi")) }
        }
        return (ranked + FALLBACK_MODELS).distinct().take(8)
    }

    // ---------------- calls ----------------

    private fun postLane(path: String, body: JSONObject): Pair<Int, String> {
        val req = Request.Builder().url(HOST + path)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON))
            .build()
        http.newCall(req).execute().use { r -> return r.code to (r.body?.string().orEmpty()) }
    }

    private fun messageOf(raw: String): JSONObject? = runCatching {
        val choices = JSONObject(raw).optJSONArray("choices") ?: return@runCatching null
        choices.optJSONObject(0)?.optJSONObject("message")?.let { m ->
            val content = if (m.isNull("content")) "" else m.optString("content")
            JSONObject().put("role", "assistant").put("content", content)
                .put("tool_calls", m.optJSONArray("tool_calls") ?: JSONArray())
        }
    }.getOrNull()

    /**
     * One OpenAI-style call to the free lane. Returns the assistant message
     * (same shape as ModelHub.complete, so tool loops treat both alike).
     * Throws when every keyless lane failed; callers fall back.
     */
    fun complete(messages: JSONArray, tools: JSONArray? = null, kind: String = "chat"): JSONObject {
        check(!ApiKeys.offline) { "Offline mode is on" }
        var lastError = "no keyless model answered"
        for (model in candidates(kind)) {
            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)
                .put("referrer", "ultron-android")
            if (tools != null && tools.length() > 0) body.put("tools", tools)
            for (path in listOf("/openai/chat/completions", "/openai")) {
                val (code, raw) = postLane(path, body)
                if (code in 200..299) {
                    val message = messageOf(raw)
                    if (message != null) {
                        val hasText = message.optString("content").isNotBlank()
                        val hasCalls = (message.optJSONArray("tool_calls")?.length() ?: 0) > 0
                        if (hasText || hasCalls) {
                            lastModelUsed = model
                            return message
                        }
                    }
                    lastError = "empty reply from $model"
                    break
                }
                when {
                    code == 402 || code == 429 -> {
                        // Anonymous quota used up: back off and try the next model.
                        cool(model, 60_000)
                        lastError = "HTTP $code (free lane quota) on $model"
                        break
                    }
                    code in 400..499 && tools != null && tools.length() > 0 && path == "/openai/chat/completions" -> {
                        // This model may not accept tool definitions: retry once in words only.
                        val bare = JSONObject(body.toString())
                        bare.remove("tools")
                        val (code2, raw2) = postLane(path, bare)
                        if (code2 in 200..299) {
                            val message = messageOf(raw2)
                            if (message != null) {
                                lastModelUsed = model
                                return message
                            }
                        }
                        lastError = "HTTP $code/$code2 on $model"
                        break
                    }
                    else -> {
                        lastError = "HTTP $code on $model"
                        break
                    }
                }
            }
        }
        throw IllegalStateException("No keyless lane answered ($lastError)")
    }

    /** Strips reasoning traces so the Boss only sees the answer. */
    fun textOf(message: JSONObject): String =
        (if (message.isNull("content")) "" else message.optString("content"))
            .replace(Regex("(?s)<think>.*?</think>"), "").trim()

    /** One free answer; blank when nothing keyless could be reached (never throws). */
    fun ask(prompt: String, system: String = "", kind: String = "chat"): String = try {
        if (ApiKeys.offline) "" else {
            val messages = JSONArray()
            if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
            messages.put(JSONObject().put("role", "user").put("content", prompt))
            textOf(complete(messages, null, kind)).ifBlank { getText(prompt, system).orEmpty() }
        }
    } catch (e: Exception) {
        Log.w(TAG, "keyless ask failed: ${e.message}")
        if (ApiKeys.offline) "" else getText(prompt, system).orEmpty()
    }

    /** Plain-GET backup path of the same lane (works even when the POST endpoint is throttled). */
    private fun getText(prompt: String, system: String): String? = runCatching {
        val url = StringBuilder(HOST).append("/").append(URLEncoder.encode(prompt.take(2500), "UTF-8"))
            .append("?model=").append(URLEncoder.encode(FALLBACK_MODELS.first(), "UTF-8"))
            .append("&referrer=ultron-android")
        if (system.isNotBlank()) url.append("&system=").append(URLEncoder.encode(system.take(900), "UTF-8"))
        val req = Request.Builder().url(url.toString()).header("Accept", "text/plain").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return@runCatching null
            val text = r.body?.string().orEmpty().trim()
            if (text.isBlank() || text.startsWith("{\"error")) null else {
                lastModelUsed = FALLBACK_MODELS.first()
                text.replace(Regex("(?s)<think>.*?</think>"), "").trim()
            }
        }
    }.getOrNull()

    /**
     * ULTRON's free "Deep Analysis" module: DeepSeek-style rigorous reasoning over the
     * verified live sources the research pipeline really fetched. Runs on the keyless lane;
     * the real DeepSeek API takes over automatically when the Boss pastes a key.
     */
    fun deepResearch(userPrompt: String, systemContext: String, webSources: List<WebSource>): String? {
        val sourceBlock = if (webSources.isEmpty()) {
            "No live web sources retrieved. Be explicit about knowledge cutoff and do not invent URLs."
        } else {
            webSources.mapIndexed { idx, s ->
                "[${idx + 1}] ${s.title} (${s.url})\nSnippet: ${s.snippet}"
            }.joinToString("\n\n")
        }
        val full = """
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
        val system = "You are ULTRON's free deep-analysis and research module on Android. Be rigorous, accurate, " +
            "never fabricate sources, and match Hindi/Hinglish/English naturally."
        return ask(full, system, kind = "reasoning").ifBlank { null }
    }
}
