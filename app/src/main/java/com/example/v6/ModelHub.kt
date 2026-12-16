package com.example.v6

import android.content.Context
import com.example.agent.AiProviders
import com.example.data.local.ApiKeys
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Registry and router for extra AI providers. Model IDs are never typed in by hand:
 * they are read from each provider's own model list.
 */
object ModelHub {
    /** [priceKnown] true means the list itself proves a model is free. */
    enum class Provider(val label: String, val baseUrl: String, val priceKnown: Boolean, val needsKey: Boolean) {
        OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", true, true),
        GROQ("Groq", "https://api.groq.com/openai/v1", false, true),
        MISTRAL("Mistral", "https://api.mistral.ai/v1", false, true),
        SAMBANOVA("SambaNova", "https://api.sambanova.ai/v1", false, true),
        NVIDIA("NVIDIA", "https://integrate.api.nvidia.com/v1", false, true),
        CEREBRAS("Cerebras", "https://api.cerebras.ai/v1", false, true),
        COHERE("Cohere", "https://api.cohere.ai/compatibility/v1", false, true),
        ZAI("Z.AI GLM", "https://api.z.ai/api/paas/v4", false, true),
        CLOUDFLARE("Cloudflare Workers AI", "https://api.cloudflare.com/client/v4/accounts/", false, true),
        OLLAMA("Ollama (your laptop)", "", true, false)
    }

    data class Model(
        val provider: Provider, val id: String, val free: Boolean,
        val context: Int = 0, val tools: Boolean = false, val vision: Boolean = false
    ) {
        val key get() = provider.name + "/" + id
        val tags get() = ModelRank.tags(id, tools, vision)
    }

    private const val PREFS = "ultron_models"
    private val breaker = Breaker()
    private val health = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun apiKey(c: Context, p: Provider) = SecureStore.get(c, "key_" + p.name)
    fun setApiKey(c: Context, p: Provider, key: String) = SecureStore.put(c, "key_" + p.name, key)

    /** The Boss confirms a key belongs to a free plan; until then it is never used. */
    fun freePlan(c: Context, p: Provider) = p.priceKnown || prefs(c).getBoolean("free_" + p.name, false)
    fun setFreePlan(c: Context, p: Provider, free: Boolean) = prefs(c).edit().putBoolean("free_" + p.name, free).apply()

    fun ollamaUrl(c: Context): String = prefs(c).getString("ollama", "").orEmpty()

    /** Only home-network addresses are accepted, so chats are never sent in the clear over the internet. */
    fun setOllamaUrl(c: Context, url: String): Boolean {
        val clean = url.trim().trimEnd('/')
        if (clean.isNotEmpty()) {
            val host = runCatching { URI(clean).host }.getOrNull() ?: return false
            if (!NetGuard.isPrivateHost(host)) return false
        }
        prefs(c).edit().putString("ollama", clean).apply()
        return true
    }

    fun cloudflareAccount(c: Context): String = prefs(c).getString("cf_account", "").orEmpty()
    fun setCloudflareAccount(c: Context, id: String) =
        prefs(c).edit().putString("cf_account", id.trim().filter { it.isLetterOrDigit() }).apply()

    private fun base(c: Context, p: Provider) = when (p) {
        Provider.OLLAMA -> ollamaUrl(c) + "/v1"
        Provider.CLOUDFLARE -> p.baseUrl + cloudflareAccount(c) + "/ai/v1"
        else -> p.baseUrl
    }

    fun configured(c: Context, p: Provider) = when (p) {
        Provider.OLLAMA -> ollamaUrl(c).isNotBlank()
        Provider.CLOUDFLARE -> apiKey(c, p).isNotBlank() && cloudflareAccount(c).isNotBlank()
        else -> apiKey(c, p).isNotBlank()
    }

    fun models(c: Context): List<Model> = runCatching {
        val a = JSONArray(prefs(c).getString("models", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Model(Provider.valueOf(o.getString("p")), o.getString("id"), o.getBoolean("f"),
                o.optInt("c"), o.optBoolean("t"), o.optBoolean("v"))
        }
    }.getOrDefault(emptyList())

    fun usable(c: Context): List<Model> =
        models(c).filter { it.free && ModelRank.isChatModel(it.id) && configured(c, it.provider) && freePlan(c, it.provider) }

    fun hasAny(c: Context) = usable(c).isNotEmpty()

    private fun request(c: Context, p: Provider, path: String): Request.Builder {
        val b = Request.Builder().url(base(c, p) + path)
        val key = apiKey(c, p)
        if (key.isNotBlank()) b.header("Authorization", "Bearer $key")
        return b
    }

    private fun isZero(price: String) = price.toDoubleOrNull() == 0.0

    /** Downloads every configured provider's model list. Returns one status line per provider. */
    fun refresh(c: Context): List<String> {
        val found = models(c).toMutableList()
        val report = mutableListOf<String>()
        // OpenRouter publishes its list without a key, so the registry can be filled right away.
        Provider.entries.filter { configured(c, it) || it == Provider.OPENROUTER }.forEach { p ->
            runCatching {
                val listRequest = if (p == Provider.CLOUDFLARE) {
                    Request.Builder().url(p.baseUrl + cloudflareAccount(c) + "/ai/models/search?per_page=200&task=Text+Generation")
                        .header("Authorization", "Bearer " + apiKey(c, p))
                } else request(c, p, "/models")
                AiProviders.http.newCall(listRequest.build()).execute().use { r ->
                    check(r.isSuccessful) { "HTTP ${r.code}" }
                    val raw = r.body?.string().orEmpty()
                    val list = if (raw.trimStart().startsWith("[")) JSONArray(raw) else JSONObject(raw).let {
                        it.optJSONArray("data") ?: it.getJSONArray("result")
                    }
                    val fresh = (0 until list.length()).mapNotNull { i ->
                        val o = list.getJSONObject(i)
                        val id = if (p == Provider.CLOUDFLARE) o.optString("name") else o.optString("id")
                        if (id.isBlank()) return@mapNotNull null
                        val free = if (p == Provider.OPENROUTER) {
                            val price = o.optJSONObject("pricing")
                            price != null && isZero(price.optString("prompt")) && isZero(price.optString("completion"))
                        } else true
                        val supported = o.optJSONArray("supported_parameters")?.toString().orEmpty()
                        val inputs = o.optJSONObject("architecture")?.optJSONArray("input_modalities")?.toString().orEmpty()
                        Model(p, id, free, o.optInt("context_length", o.optInt("context_window", o.optInt("max_context_length"))),
                            supported.contains("\"tools\""), inputs.contains("image"))
                    }
                    found.removeAll { it.provider == p }
                    found.addAll(fresh)
                    health[p.name] = "OK"
                    report += "${p.label}: ${fresh.size} models, ${fresh.count { it.free }} usable without paying by the list"
                }
            }.onFailure {
                health[p.name] = it.message.orEmpty().take(80)
                report += "${p.label}: ${it.message?.take(80)}"
            }
        }
        val a = JSONArray()
        found.forEach {
            a.put(JSONObject().put("p", it.provider.name).put("id", it.id).put("f", it.free)
                .put("c", it.context).put("t", it.tools).put("v", it.vision))
        }
        prefs(c).edit().putString("models", a.toString()).apply()
        return report.ifEmpty { listOf("No provider configured yet.") }
    }

    fun chat(c: Context, m: Model, prompt: String, system: String = ""): String {
        val messages = JSONArray()
        if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
        messages.put(JSONObject().put("role", "user").put("content", prompt))
        val body = JSONObject().put("model", m.id).put("messages", messages)
        val headers = apiKey(c, m.provider).let { if (it.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $it") }
        val (code, raw) = AiProviders.post(base(c, m.provider) + "/chat/completions", headers, body)
        check(code in 200..299) { "HTTP $code" }
        count(c, m.provider)
        return JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content")
            .replace(Regex("(?s)<think>.*?</think>"), "").trim()
    }

    /** Providers the Boss wants tried first, in order. */
    fun priority(c: Context): List<String> = prefs(c).getString("order", "").orEmpty().split(",").filter { it.isNotBlank() }

    fun prefer(c: Context, p: Provider) =
        prefs(c).edit().putString("order", (listOf(p.name) + priority(c).filter { it != p.name }).joinToString(",")).apply()

    fun clearPriority(c: Context) = prefs(c).edit().remove("order").apply()

    /** What really happened the last time this model was called. */
    fun result(c: Context, m: Model): String = prefs(c).getString("st_" + m.key, "").orEmpty()

    private fun note(c: Context, m: Model, text: String) = prefs(c).edit().putString("st_" + m.key, text).apply()

    fun testedOk(c: Context) = models(c).count { result(c, it).startsWith("OK") }

    /** Best free models for the task, those still allowed by the circuit breaker. */
    fun candidates(c: Context, kind: String): List<Model> {
        val order = priority(c)
        return usable(c).filter { breaker.allows(it.key) }.sortedWith(
            compareBy<Model> { order.indexOf(it.provider.name).let { i -> if (i < 0) order.size else i } }
                .thenBy { if (result(c, it).startsWith("Failed")) 1 else 0 }
                .thenByDescending { ModelRank.score(it.id, kind) }
        )
    }

    /** One OpenAI-style call. Returns the reply message, which may ask for tools. */
    fun complete(c: Context, m: Model, messages: JSONArray, tools: JSONArray? = null): JSONObject {
        check(!ApiKeys.offline) { "Offline mode is on" }
        val body = JSONObject().put("model", m.id).put("messages", messages)
        if (tools != null && tools.length() > 0) body.put("tools", tools)
        val headers = apiKey(c, m.provider).let { if (it.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $it") }
        val start = System.nanoTime()
        try {
            val (code, raw) = AiProviders.post(base(c, m.provider) + "/chat/completions", headers, body)
            check(code in 200..299) { "HTTP $code" }
            val message = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message")
            count(c, m.provider)
            breaker.success(m.key)
            note(c, m, "OK ${TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)} ms")
            return message
        } catch (e: Exception) {
            note(c, m, "Failed: ${e.message?.take(60)}")
            breaker.failure(m.key, rateLimited = e.message?.contains("429") == true)
            throw e
        }
    }

    fun textOf(message: JSONObject): String =
        (if (message.isNull("content")) "" else message.optString("content")).replace(Regex("(?s)<think>.*?</think>"), "").trim()

    fun chat(c: Context, m: Model, prompt: String, system: String = ""): String {
        val messages = JSONArray()
        if (system.isNotBlank()) messages.put(JSONObject().put("role", "system").put("content", system))
        messages.put(JSONObject().put("role", "user").put("content", prompt))
        return textOf(complete(c, m, messages))
    }

    /** Picks the best free model for the task and moves on when one fails. */
    fun ask(c: Context, prompt: String, system: String = ""): Pair<String, String> {
        check(!ApiKeys.offline) { "Offline mode is on" }
        var last = "no free model is set up"
        for (m in candidates(c, ModelRank.kindOf(prompt.takeLast(400))).take(5)) {
            try {
                val answer = chat(c, m, prompt, system)
                check(answer.isNotBlank()) { "empty answer" }
                return "${m.provider.label} ${m.id}" to answer
            } catch (e: Exception) {
                last = "${m.id}: ${e.message?.take(80)}"
            }
        }
        throw IllegalStateException("No free model answered ($last)")
    }

    /** For the model list screen. */
    fun search(c: Context, text: String, tag: String, limit: Int = 30): Pair<Int, List<Model>> {
        val hits = models(c).filter {
            (tag == "all" || tag in it.tags) && (text.isBlank() || it.key.contains(text.trim(), true))
        }
        return hits.size to hits.sortedByDescending { if (result(c, it).startsWith("OK")) 1 else 0 }.take(limit)
    }

    private fun count(c: Context, p: Provider) {
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        val key = "use_${p.name}_$day"
        prefs(c).edit().putInt(key, prefs(c).getInt(key, 0) + 1).apply()
    }

    fun usedToday(c: Context, p: Provider): Int {
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        return prefs(c).getInt("use_${p.name}_$day", 0)
    }

    /** Benchmark: times a tiny prompt on the top few models. */
    fun benchmark(c: Context, howMany: Int = 3): String {
        val picks = usable(c).sortedByDescending { ModelRank.score(it.id, "chat") }.distinctBy { it.provider }.take(howMany)
        if (picks.isEmpty()) return "No free model is set up to test."
        return picks.joinToString("\n") { m ->
            val start = System.nanoTime()
            runCatching { chat(c, m, "Reply with the single word: ready") }.fold(
                { "${m.provider.label} ${m.id}: ${TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)} ms, replied \"${it.take(20)}\"" },
                { "${m.provider.label} ${m.id}: failed (${it.message?.take(60)})" }
            )
        }
    }

    fun status(c: Context): String {
        val all = models(c)
        val lines = Provider.entries.map { p ->
            val state = when {
                !configured(c, p) -> "not set up"
                !freePlan(c, p) -> "key saved, not used until you confirm it is a free plan"
                else -> health[p.name] ?: "set up"
            }
            "${p.label}: $state • ${all.count { it.provider == p }} listed • ${usedToday(c, p)} calls today"
        }
        return "Listed models: ${all.size}, usable for free chat: ${usable(c).size}. Listed does not mean tested.\n" +
            lines.joinToString("\n")
    }
}
