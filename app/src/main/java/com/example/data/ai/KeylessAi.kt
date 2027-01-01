package com.example.data.ai

import android.util.Log
import com.example.data.local.BrainMode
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
 * ULTRON's built-in FREE brain — real open-weight models, zero API keys, zero subscriptions.
 *
 * It talks to public OpenAI-compatible lanes that serve an anonymous (keyless) tier. Today:
 *  • text.pollinations.ai — GPT-OSS-20B / GPT-6-Luna class open models (POST + plain GET)
 *  • api.llm7.io          — gpt-oss:20b, Codestral, Mistral-Nemo (≈1M tokens/day per IP)
 *
 * Resilience: model lists are read live from each lane, calls walk every candidate model
 * on every lane, a lane/model that answers 402/429/5xx goes on cooldown, and the plain-GET
 * path of Pollinations is the last resort. The brain that answered is recorded in
 * [lastModelUsed] so the UI can show it honestly.
 */
object KeylessAi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** One keyless lane: an OpenAI-compatible host that answers without a key. */
    private class Lane(val name: String, val base: String, val postPaths: List<String>, val getLane: Boolean) {
        // These lanes accept any bearer for the anonymous tier; we never send a real key.
        val KEY: String = "unused"
    }

    private val LANES = listOf(
        Lane("Pollinations", "https://text.pollinations.ai", listOf("/openai/chat/completions", "/openai"), getLane = true),
        Lane("LLM7", "https://api.llm7.io/v1", listOf("/chat/completions"), getLane = false)
    )

    /** Safe model ids per lane, used when the live list cannot be read right now. */
    private val FALLBACK_MODELS = mapOf(
        "Pollinations" to listOf("openai-fast", "openai", "gpt-oss-20b", "mistral", "qwen-coder", "deepseek"),
        "LLM7" to listOf("gpt-oss:20b", "codestral-latest", "mistral-nemo-instruct-2407", "gpt-5-nano", "gemini-2.0-flash")
    )

    /** Last "<lane>/<model>" that actually answered — shown in the UI. */
    @Volatile
    var lastModelUsed: String = ""
        private set

    /** Models that hit their anonymous limit or failed; skipped for a while (key = lane/model). */
    private val cooldown = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun onCooldown(id: String) = (cooldown[id] ?: 0L) > System.currentTimeMillis()

    private fun cool(id: String, ms: Long) {
        cooldown[id] = System.currentTimeMillis() + ms
    }

    // ---------------- model discovery ----------------

    private data class Pool(val lane: Lane, val models: List<String>)

    @Volatile private var cachedPools: List<Pool> = emptyList()
    @Volatile private var fetchedAt: Long = 0L

    /** Keyless text models straight from each lane, refreshed every 30 minutes. */
    private fun pools(): List<Pool> {
        if (cachedPools.isNotEmpty() && System.currentTimeMillis() - fetchedAt < 30 * 60_000L) return cachedPools
        val found = mutableListOf<Pool>()
        for (lane in LANES) {
            val list = try {
                val req = Request.Builder().url(lane.base + "/models").header("Accept", "application/json")
                    .header("Authorization", "Bearer ${lane.KEY}").build()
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
                                    val tier = o.optString("tier", "anonymous")
                                    if (tier.isNotBlank() && tier != "anonymous" && tier != "unregistered" && tier != "free") null
                                    else o.optString("name").ifBlank { o.optString("id") }.takeIf { it.isNotBlank() }
                                }
                                else -> null
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "${lane.name} model list unavailable: ${e.message}")
                emptyList()
            }
            found += Pool(lane, list.ifEmpty { FALLBACK_MODELS[lane.name].orEmpty() })
        }
        if (found.any { it.models.isNotEmpty() }) {
            cachedPools = found
            fetchedAt = System.currentTimeMillis()
        }
        return cachedPools.ifEmpty { LANES.map { Pool(it, FALLBACK_MODELS[it.name].orEmpty()) } }
    }

    /** Best keyless models across all lanes for a kind of work. */
    private fun candidates(kind: String): List<Pool> = pools().map { p ->
        val pool = p.models.filter { !onCooldown("${p.lane.name}/${it}") }.ifEmpty { p.models }
        fun score(id: String, words: List<String>) = words.count { id.lowercase().contains(it) }
        val ranked = when (kind.lowercase()) {
            "reasoning", "research", "analysis" -> pool.sortedByDescending {
                score(it, listOf("deepseek", "r1", "reason", "think", "large", "pro", "70b", "120b", "gpt-5", "gemini"))
            }
            "coding", "code", "app" -> pool.sortedByDescending {
                score(it, listOf("codestral", "coder", "code", "devstral", "deepseek", "qwen", "large"))
            }
            else -> pool.sortedByDescending { score(it, listOf("openai", "gpt", "llama", "qwen", "mistral", "gemini", "nemo")) }
        }
        Pool(p.lane, ranked.take(5))
    }

    // ---------------- calls ----------------

    private fun postLane(lane: Lane, path: String, body: JSONObject): Pair<Int, String> {
        val req = Request.Builder().url(lane.base + path)
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${lane.KEY}")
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

    private fun usable(message: JSONObject?): Boolean {
        if (message == null) return false
        val hasText = message.optString("content").isNotBlank()
        val hasCalls = (message.optJSONArray("tool_calls")?.length() ?: 0) > 0
        return hasText || hasCalls
    }

    /**
     * One OpenAI-style call across all keyless lanes. Returns the assistant message
     * (same shape as ModelHub.complete, so tool loops treat both alike).
     * Throws when every lane failed; callers fall back.
     */
    fun complete(messages: JSONArray, tools: JSONArray? = null, kind: String = "chat"): JSONObject {
        check(!BrainMode.offline) { "Offline mode is on" }
        var lastError = "no keyless model answered"
        for (pool in candidates(kind)) {
            val lane = pool.lane
            for (model in pool.models) {
                val body = JSONObject()
                    .put("model", model)
                    .put("messages", messages)
                    .put("referrer", "ultron-android")
                if (tools != null && tools.length() > 0) body.put("tools", tools)
                for (path in lane.postPaths) {
                    val (code, raw) = postLane(lane, path, body)
                    if (code in 200..299) {
                        val message = messageOf(raw)
                        if (message != null && usable(message)) {
                            lastModelUsed = "${lane.name}/$model"
                            return message
                        }
                        lastError = "empty reply from ${lane.name}/$model"
                        break
                    }
                    when {
                        code == 402 || code == 429 -> {
                            // Anonymous quota used up: back off and try the next model / lane.
                            cool("${lane.name}/$model", 90_000)
                            lastError = "HTTP $code (free lane quota) on ${lane.name}/$model"
                            break
                        }
                        code in 400..499 && tools != null && tools.length() > 0 && path == lane.postPaths.first() -> {
                            // This model may not accept tool definitions: retry once in words only.
                            val bare = JSONObject(body.toString())
                            bare.remove("tools")
                            val (code2, raw2) = postLane(lane, path, bare)
                            if (code2 in 200..299) {
                                val message = messageOf(raw2)
                                if (message != null && usable(message)) {
                                    lastModelUsed = "${lane.name}/$model"
                                    return message
                                }
                            }
                            lastError = "HTTP $code/$code2 on ${lane.name}/$model"
                            break
                        }
                        else -> {
                            if (code >= 500) cool("${lane.name}/$model", 60_000)
                            lastError = "HTTP $code on ${lane.name}/$model"
                            break
                        }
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
        if (BrainMode.offline) "" else {
            val messages = JSONArray()
            if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
            messages.put(JSONObject().put("role", "user").put("content", prompt))
            textOf(complete(messages, null, kind)).ifBlank { getText(prompt, system).orEmpty() }
        }
    } catch (e: Exception) {
        Log.w(TAG, "keyless ask failed: ${e.message}")
        if (BrainMode.offline) "" else getText(prompt, system).orEmpty()
    }

    /** Plain-GET backup path of the Pollinations lane (works when the POST endpoints are throttled). */
    private fun getText(prompt: String, system: String): String? = runCatching {
        val url = StringBuilder("https://text.pollinations.ai")
            .append("/").append(URLEncoder.encode(prompt.take(2500), "UTF-8"))
            .append("?model=").append(URLEncoder.encode(FALLBACK_MODELS["Pollinations"]!!.first(), "UTF-8"))
            .append("&referrer=ultron-android")
        if (system.isNotBlank()) url.append("&system=").append(URLEncoder.encode(system.take(900), "UTF-8"))
        val req = Request.Builder().url(url.toString()).header("Accept", "text/plain").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return@runCatching null
            val text = r.body?.string().orEmpty().trim()
            if (text.isBlank() || text.startsWith("{\"error")) null else {
                lastModelUsed = "Pollinations/GET"
                text.replace(Regex("(?s)<think>.*?</think>"), "").trim()
            }
        }
    }.getOrNull()

    /**
     * ULTRON's free "Deep Analysis" module: DeepSeek-style rigorous reasoning over the
     * verified live sources the research pipeline really fetched. Runs on the keyless lanes.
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

    /** Keyless image generation on the image lane (flux). Returns (bytes, mime). */
    fun imageBytes(prompt: String, width: Int = 1024, height: Int = 1024): Pair<ByteArray, String> {
        val url = "https://image.pollinations.ai/prompt/" +
            URLEncoder.encode(prompt.take(900), "UTF-8") +
            "?width=$width&height=$height&nologo=true&model=flux&referrer=ultron-android"
        val req = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) ULTRON")
            .build()
        http.newCall(req).execute().use { r ->
            check(r.isSuccessful) { "image lane HTTP ${r.code}" }
            val bytes = r.body?.bytes() ?: throw IllegalStateException("empty image response")
            check(bytes.size > 1000) { "image lane returned no picture" }
            val head = bytes.take(4).map { it.toInt() and 0xFF }
            val mime = when {
                head.take(3) == listOf(0x89, 0x50, 0x4E) -> "image/png"
                head.take(2) == listOf(0xFF, 0xD8) -> "image/jpeg"
                else -> "image/jpeg"
            }
            return bytes to mime
        }
    }
}
