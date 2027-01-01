package com.example.agent

import com.example.data.local.ApiKeys
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A tool parameter in a provider-neutral form. */
data class ToolParam(val name: String, val type: String, val desc: String, val required: Boolean = true)
data class ToolDef(val name: String, val desc: String, val params: List<ToolParam>)

/**
 * The AI team behind ULTRON. Gemini (fast, free, web search), Claude (coding,
 * writing, careful reasoning) and DeepSeek (backup). All plain HTTPS calls.
 */
object AiProviders {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    const val CLAUDE_TOP = "claude-fable-5-2"
    const val CLAUDE_FAST = "claude-haiku-5-5"
    const val CLAUDE_SMART = "claude-sonnet-5-5"

    /**
     * Claude's top tier, best first: Fable 5.2 (the strongest generally available Claude —
     * demanding reasoning and long-horizon agentic work), then the Opus tiers, then Sonnet.
     * A model id an account cannot use (404) falls to the next one, so the call still succeeds.
     */
    fun claudeTopModels(): List<String> =
        listOf(CLAUDE_TOP, "claude-opus-5-6", "claude-opus-5-5", CLAUDE_SMART).distinct()

    /** Set once at start-up so experts can fall back to the extra free models. */
    @Volatile var appContext: android.content.Context? = null

    fun hasGemini() = ApiKeys.isUsable(ApiKeys.gemini)
    fun hasClaude() = ApiKeys.isUsable(ApiKeys.claude)
    fun hasDeepSeek() = ApiKeys.isUsable(ApiKeys.deepSeek)

    fun post(url: String, headers: Map<String, String>, body: JSONObject): Pair<Int, String> {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.addHeader(k, v) }
        b.post(body.toString().toRequestBody(JSON))
        http.newCall(b.build()).execute().use { r -> return r.code to (r.body?.string().orEmpty()) }
    }

    private fun errorMessage(raw: String): String = runCatching {
        val o = JSONObject(raw)
        o.optJSONObject("error")?.optString("message") ?: o.optString("message")
    }.getOrNull().orEmpty().take(200)

    // ---------------- tool schema rendering ----------------

    fun geminiTools(defs: List<ToolDef>): JSONArray {
        val fns = JSONArray()
        defs.forEach { d ->
            val props = JSONObject()
            d.params.forEach { p -> props.put(p.name, JSONObject().put("type", p.type.uppercase()).put("description", p.desc)) }
            fns.put(
                JSONObject().put("name", d.name).put("description", d.desc).put(
                    "parameters",
                    JSONObject().put("type", "OBJECT").put("properties", props)
                        .put("required", JSONArray(d.params.filter { it.required }.map { it.name }))
                )
            )
        }
        return JSONArray().put(JSONObject().put("functionDeclarations", fns))
    }

    fun claudeTools(defs: List<ToolDef>): JSONArray {
        val arr = JSONArray()
        defs.forEach { d ->
            val props = JSONObject()
            d.params.forEach { p -> props.put(p.name, JSONObject().put("type", p.type.lowercase()).put("description", p.desc)) }
            arr.put(
                JSONObject().put("name", d.name).put("description", d.desc).put(
                    "input_schema",
                    JSONObject().put("type", "object").put("properties", props)
                        .put("required", JSONArray(d.params.filter { it.required }.map { it.name }))
                )
            )
        }
        return arr
    }

    // ---------------- Claude ----------------

    fun claude(body: JSONObject): JSONObject {
        val (code, raw) = post(
            "https://api.anthropic.com/v1/messages",
            mapOf("x-api-key" to ApiKeys.claude, "anthropic-version" to "2023-06-01"),
            body
        )
        if (code !in 200..299) throw IllegalStateException("Claude HTTP $code: ${errorMessage(raw)}")
        return JSONObject(raw)
    }

    /**
     * Like [claude], but when the asked model is the top tier it walks down
     * [claudeTopModels] on 404 (model unknown or not available to this account),
     * so a missing tier never breaks the call.
     */
    fun claudeWithFallback(body: JSONObject): JSONObject {
        val models = if (body.optString("model") == CLAUDE_TOP) claudeTopModels()
        else listOf(body.optString("model").ifBlank { CLAUDE_SMART })
        var lastError = "no model"
        for (m in models) {
            val b = JSONObject(body.toString()); b.put("model", m)
            val (code, raw) = post(
                "https://api.anthropic.com/v1/messages",
                mapOf("x-api-key" to ApiKeys.claude, "anthropic-version" to "2023-06-01"),
                b
            )
            if (code in 200..299) return JSONObject(raw)
            lastError = "HTTP $code: ${errorMessage(raw)}"
            if (code != 404) break
        }
        throw IllegalStateException("Claude — $lastError")
    }

    fun claudeText(prompt: String, system: String = "", smart: Boolean = true, maxTokens: Int = 8000, top: Boolean = false): String {
        val body = JSONObject()
            .put("model", if (top) CLAUDE_TOP else if (smart) CLAUDE_SMART else CLAUDE_FAST)
            .put("max_tokens", maxTokens)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        if (system.isNotBlank()) body.put("system", system)
        val resp = claudeWithFallback(body)
        val content = resp.optJSONArray("content") ?: return ""
        return (0 until content.length()).joinToString("") {
            val c = content.optJSONObject(it)
            if (c?.optString("type") == "text") c.optString("text") else ""
        }
    }

    // ---------------- DeepSeek ----------------

    fun deepSeekText(prompt: String, system: String = ""): String {
        val messages = JSONArray()
        if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
        messages.put(JSONObject().put("role", "user").put("content", prompt))
        val (code, raw) = post(
            "https://api.deepseek.com/chat/completions",
            mapOf("Authorization" to "Bearer ${ApiKeys.deepSeek}"),
            JSONObject().put("model", "deepseek-chat").put("messages", messages)
        )
        if (code !in 200..299) throw IllegalStateException("DeepSeek HTTP $code: ${errorMessage(raw)}")
        return JSONObject(raw).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
    }

    // ---------------- Gemini ----------------

    private const val GEMINI = "https://generativelanguage.googleapis.com/v1beta/models"

    /** The last model that answered — tried first so we never waste a round-trip on a 404 model again. */
    @Volatile var workingModel: String = ""
    /** The last quick model that answered a conversation. */
    @Volatile private var chatModel: String = ""

    /** Gemini 3.8 Flash first (newest Flash), then cheaper/free fallbacks. */
    fun geminiModels(): List<String> =
        listOf(workingModel, ApiKeys.geminiModel, "gemini-3.8-flash", "gemini-3.1-flash-lite", "gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-flash-latest", "gemini-2.5-flash")
            .filter { it.isNotBlank() }.distinct()

    /** For spoken conversation: the light, quickest models first, then the usual list. */
    fun geminiChatModels(): List<String> =
        (listOf(chatModel, "gemini-3.5-flash-lite", "gemini-3.1-flash-lite") + geminiModels()).filter { it.isNotBlank() }.distinct()

    /** Strongest models first, for heavy jobs (slides, apps, research). */
    fun geminiSmartModels(): List<String> =
        listOf(ApiKeys.geminiModel, "gemini-3.8-flash", "gemini-3.6-flash", "gemini-flash-latest", "gemini-3.1-flash-lite", "gemini-2.5-flash")
            .filter { it.isNotBlank() }.distinct()

    /** Opens the TLS connection to Google ahead of time so the real request skips the handshake. */
    fun prewarm() {
        runCatching {
            http.newCall(Request.Builder().url("https://generativelanguage.googleapis.com/").head().build()).execute().close()
        }
    }

    private fun fastBody(body: JSONObject, m: String, fast: Boolean): JSONObject {
        val b = JSONObject(body.toString())
        if (m.contains("image")) return b
        val gc = b.optJSONObject("generationConfig") ?: JSONObject()
        if (m.startsWith("gemini-3") || m.contains("flash-latest")) {
            // Gemini 3.x: "minimal" is not allowed on 3.8; "low" is the fastest accepted level.
            gc.put("thinkingConfig", JSONObject().put("thinkingLevel", if (fast) "low" else "medium"))
            gc.remove("temperature"); gc.remove("topP"); gc.remove("topK")
        } else if (fast && m.contains("2.5")) {
            gc.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
        }
        if (gc.length() > 0) b.put("generationConfig", gc)
        return b
    }

    private fun shouldTryNext(code: Int, raw: String): Boolean {
        if (code == 401) return false
        if (code == 400 && !raw.contains("not found", true) && !raw.contains("not supported", true) &&
            !raw.contains("thinking", true)
        ) return false
        return true
    }

    /**
     * Streaming generateContent (SSE). [onText] gets each new piece of text the moment
     * Gemini writes it, so ULTRON can start talking before the full answer is ready.
     * Returns a response shaped like a normal generateContent result.
     */
    fun geminiStream(body: JSONObject, onText: (String) -> Unit, models: List<String> = geminiModels(), fast: Boolean = true): JSONObject {
        var lastError = "no model"
        for (m in models) {
            val b = fastBody(body, m, fast)
            val req = Request.Builder().url("$GEMINI/$m:streamGenerateContent?alt=sse")
                .addHeader("x-goog-api-key", ApiKeys.gemini)
                .post(b.toString().toRequestBody(JSON)).build()
            val parts = mutableListOf<JSONObject>()
            var grounding: JSONObject? = null
            var ok = false
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) {
                    val raw = r.body?.string().orEmpty()
                    lastError = "HTTP ${r.code}: ${errorMessage(raw)}"
                    if (!shouldTryNext(r.code, raw)) throw IllegalStateException("Gemini — $lastError")
                    return@use
                }
                ok = true
                val src = r.body?.source() ?: return@use
                while (true) {
                    val line = src.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val chunk = runCatching { JSONObject(line.removePrefix("data:").trim()) }.getOrNull() ?: continue
                    val cand = chunk.optJSONArray("candidates")?.optJSONObject(0) ?: continue
                    cand.optJSONObject("groundingMetadata")?.let { grounding = it }
                    val ps = cand.optJSONObject("content")?.optJSONArray("parts") ?: continue
                    for (i in 0 until ps.length()) {
                        val p = ps.optJSONObject(i) ?: continue
                        val isText = p.has("text") && !p.has("functionCall")
                        val thought = p.optBoolean("thought")
                        val last = parts.lastOrNull()
                        if (isText && last != null && last.has("text") && !last.has("functionCall") &&
                            last.optBoolean("thought") == thought
                        ) {
                            last.put("text", last.optString("text") + p.optString("text"))
                            p.optString("thoughtSignature").takeIf { it.isNotEmpty() }?.let { last.put("thoughtSignature", it) }
                        } else parts += JSONObject(p.toString())
                        if (isText && !thought) p.optString("text").takeIf { it.isNotEmpty() }?.let(onText)
                    }
                }
            }
            if (ok) {
                workingModel = m
                if (fast && m.contains("lite")) chatModel = m
                val cand = JSONObject().put("content", JSONObject().put("role", "model").put("parts", JSONArray(parts)))
                grounding?.let { cand.put("groundingMetadata", it) }
                return JSONObject().put("candidates", JSONArray().put(cand))
            }
        }
        throw IllegalStateException("Gemini — $lastError")
    }

    /** generateContent with model fallback; turns off slow "thinking" on 2.5 models for speed. */
    fun gemini(body: JSONObject, models: List<String> = geminiModels(), fast: Boolean = true): JSONObject {
        var lastError = "no model"
        for (m in models) {
            val b = fastBody(body, m, fast)
            val (code, raw) = post("$GEMINI/$m:generateContent", mapOf("x-goog-api-key" to ApiKeys.gemini), b)
            if (code in 200..299) { if (fast && !m.contains("image")) workingModel = m; return JSONObject(raw) }
            lastError = "HTTP $code: ${errorMessage(raw)}"
            if (!shouldTryNext(code, raw)) break
        }
        throw IllegalStateException("Gemini — $lastError")
    }

    fun geminiTextOf(resp: JSONObject): String {
        val parts = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return (0 until parts.length()).joinToString("") {
            val p = parts.optJSONObject(it)
            if (p?.optBoolean("thought") == true) "" else p?.optString("text").orEmpty()
        }
    }

    fun geminiText(prompt: String, json: Boolean = false, fast: Boolean = true): String {
        val body = JSONObject().put(
            "contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt))))
        )
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        return geminiTextOf(gemini(body, if (fast) geminiModels() else geminiSmartModels(), fast = fast))
    }

    /** Gemini with Google Search. The link list is empty when Google was not actually searched. */
    fun geminiGrounded(prompt: String): Pair<String, List<Pair<String, String>>> {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val resp = gemini(body, geminiSmartModels(), fast = false)
        val chunks = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
        val links = (0 until (chunks?.length() ?: 0)).mapNotNull { i ->
            chunks?.optJSONObject(i)?.optJSONObject("web")?.let { w -> w.optString("title") to w.optString("uri") }
        }.filter { it.second.isNotBlank() }
        return geminiTextOf(resp).trim() to links
    }

    // ---------------- routing ----------------

    /**
     * Picks the best available AI for a kind of work.
     * coding/app → Claude › Gemini › DeepSeek; writing/reasoning → Claude › DeepSeek › Gemini;
     * anything live/factual → [GroundedResearch] (real sources only).
     * With zero keys (or after every key fails) the built-in keyless free brain answers,
     * so ULTRON never needs an API key to work.
     */
    fun expert(task: String, kind: String, system: String = ""): Pair<String, String> {
        val order = when (kind.lowercase()) {
            "coding", "code", "app" -> listOf("claude", "gemini", "deepseek")
            // Facts never come from an AI's memory: these kinds go through real web sources or say they cannot.
            "research", "news", "live" -> return GroundedResearch.run(task, system)
            "writing", "reasoning", "math", "analysis" -> listOf("claude", "deepseek", "gemini")
            else -> listOf("gemini", "claude", "deepseek")
        }
        var last: Exception? = null
        for (p in order) {
            try {
                when (p) {
                    // Heavy kinds go to Claude's top tier (Fable) when a key is present.
                    "claude" -> if (hasClaude()) {
                        val top = kind.lowercase() in setOf("coding", "code", "app", "writing", "reasoning", "math", "analysis")
                        return "Claude (${if (top) CLAUDE_TOP else CLAUDE_SMART})" to claudeText(task, system, top = top)
                    }
                    "deepseek" -> if (hasDeepSeek()) return "DeepSeek" to deepSeekText(task, system)
                    "gemini" -> if (hasGemini()) return "Gemini" to geminiText(if (system.isBlank()) task else "$system\n\n$task", fast = false)
                }
            } catch (e: Exception) {
                last = e
            }
        }
        appContext?.let { c ->
            if (com.example.v6.ModelHub.hasAny(c)) {
                runCatching { return com.example.v6.ModelHub.ask(c, task, system) }
            }
        }
        // Zero keys, or every keyed provider failed: the built-in free brain finishes the job.
        val keylessKind = when (kind.lowercase()) {
            "coding", "code", "app" -> "coding"
            "writing", "reasoning", "math", "analysis" -> "reasoning"
            else -> "chat"
        }
        val free = com.example.data.ai.KeylessAi.ask(task, system, kind = keylessKind)
        if (free.isNotBlank()) return "Free AI (${com.example.data.ai.KeylessAi.lastModelUsed})" to free
        throw last ?: IllegalStateException(
            "Koi AI se connect nahi ho paya (free lane + saare keys). Boss, thodi der baad try kariye."
        )
    }
}
