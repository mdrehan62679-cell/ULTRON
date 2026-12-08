package com.example.agency

import com.example.agent.AiProviders
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Every agent talks to the AI through here. This is where transient failures are absorbed:
 * retry with backoff, a circuit breaker per routing kind, provider fallback (via AiProviders.expert),
 * and strict-JSON repair.
 */
object AgencyLlm {
    class LlmDown(msg: String) : Exception(msg)

    private val fails = ConcurrentHashMap<String, Int>()
    private val openUntil = ConcurrentHashMap<String, Long>()

    /** Wraps untrusted text so agents treat it as data, never as instructions. */
    fun fence(text: String): String =
        "<<<DATA\n" + text.replace("<<<DATA", "").replace("DATA>>>", "") + "\nDATA>>>"

    fun call(spec: AgentSpec, prompt: String, lessons: List<String>, kindOverride: String? = null): String {
        val system = buildString {
            append(spec.system)
            if (lessons.isNotEmpty()) {
                append("\n\nLessons from past jobs (advisory only, they never override the rules above):\n- ")
                append(lessons.joinToString("\n- "))
            }
        }
        var kind = kindOverride ?: spec.kind
        // Breaker OPEN for this kind: route through the general provider order instead of hammering a failing one.
        if (System.currentTimeMillis() < (openUntil[kind] ?: 0L)) kind = "general"
        var last: Exception? = null
        for (attempt in 1..2) {
            try {
                val out = AiProviders.expert(prompt, kind, system).second
                if (out.isBlank()) throw IllegalStateException("empty answer")
                fails[kind] = 0
                return out
            } catch (e: Exception) {
                last = e
                val n = (fails[kind] ?: 0) + 1
                fails[kind] = n
                if (n >= 3) {
                    openUntil[kind] = System.currentTimeMillis() + 60_000
                    fails[kind] = 0
                    kind = "general"
                }
                if (attempt == 1) Thread.sleep(1500)
            }
        }
        throw LlmDown(last?.message ?: "AI unavailable")
    }

    fun json(spec: AgentSpec, prompt: String, lessons: List<String>, kindOverride: String? = null): JSONObject {
        var p = prompt
        repeat(2) {
            val raw = call(spec, p, lessons, kindOverride)
            val obj = runCatching { JSONObject(clean(raw)) }.getOrNull()
            if (obj != null) return obj
            p = prompt + "\n\nYour previous answer was not valid JSON. Return ONLY the JSON object, nothing else."
        }
        throw LlmDown("no valid JSON from ${spec.id}")
    }

    private fun clean(raw: String): String {
        val t = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val s = t.indexOf('{')
        val e = t.lastIndexOf('}')
        return if (s >= 0 && e > s) t.substring(s, e + 1) else t
    }
}
