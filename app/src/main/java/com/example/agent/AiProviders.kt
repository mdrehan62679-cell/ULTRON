package com.example.agent

import com.example.data.local.BrainMode
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A tool parameter in a provider-neutral form. */
data class ToolParam(val name: String, val type: String, val desc: String, val required: Boolean = true)
data class ToolDef(val name: String, val desc: String, val params: List<ToolParam>)

/**
 * ULTRON's shared AI plumbing — with ZERO API keys.
 * There are no provider keys, no subscriptions and no key entry anywhere: every brain call
 * rides the built-in keyless free lane ([com.example.data.ai.KeylessAi]) or, for facts,
 * the real-source research pipeline ([GroundedResearch]). The Boss can still point the
 * optional Models hub at their own local Ollama / free-plan providers as an extra.
 */
object AiProviders {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    /** Set once at start-up so experts can fall back to the optional extra model hub. */
    @Volatile var appContext: android.content.Context? = null

    fun post(url: String, headers: Map<String, String>, body: JSONObject): Pair<Int, String> {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.addHeader(k, v) }
        b.post(body.toString().toRequestBody(JSON))
        http.newCall(b.build()).execute().use { r -> return r.code to (r.body?.string().orEmpty()) }
    }

    // ---------------- routing ----------------

    /**
     * Picks the best free brain for a kind of work.
     * Anything live/factual → [GroundedResearch] (real sources only, never an AI's memory);
     * everything else → the built-in keyless free lane, then the optional model hub.
     */
    fun expert(task: String, kind: String, system: String = ""): Pair<String, String> {
        // Facts never come from an AI's memory: these kinds go through real web sources or say they cannot.
        if (kind.lowercase() in setOf("research", "news", "live")) return GroundedResearch.run(task, system)

        val keylessKind = when (kind.lowercase()) {
            "coding", "code", "app" -> "coding"
            "writing", "reasoning", "math", "analysis" -> "reasoning"
            else -> "chat"
        }
        val free = runCatching {
            com.example.data.ai.KeylessAi.ask(task, system, kind = keylessKind)
        }.getOrElse { "" }
        if (free.isNotBlank()) {
            return "Free AI (${com.example.data.ai.KeylessAi.lastModelUsed.ifBlank { "keyless" }})" to free
        }

        appContext?.let { c ->
            if (com.example.v6.ModelHub.hasAny(c)) {
                runCatching { return com.example.v6.ModelHub.ask(c, task, system) }
            }
        }
        throw IllegalStateException(
            "Koi free AI se connect nahi ho paya. Boss, internet check kariye aur thodi der baad try kariye."
        )
    }

    /** True when the phone-only mode is off and the free brain may use the internet. */
    fun brainOnline(): Boolean = !BrainMode.offline
}
