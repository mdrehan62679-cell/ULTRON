package com.example.v6

import android.content.Context
import com.example.agent.AiProviders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/** Which words are worth turning into a detailed prompt. No Android imports, so it is unit tested. */
object PromptRules {
    private val hinglish = Regex(
        "(?i)\\b(karo|kar|karna|do|banao|bana|batao|likho|likh|samjhao|dikhao|nikalo|dhundo|chahiye|mujhe|mera|meri|mere|kya|kaise|kyun|liye|wala|wali|hai|hain)\\b"
    )
    private val making = Regex(
        "(?i)\\b(banao|bana|banado|banana|banwa|likho|likh|taiyar|research|report|ppt|presentation|notes|resume|design|document|pdf|email|assignment)\\b|बना|लिख|तैयार"
    )
    private val chatter = Regex(
        "(?i)^(ultron |boss )?(hi|hello|hey|salam|assalamualaikum|thanks|thank you|shukriya|ok|okay|theek hai|thik hai|accha|acha|haan|han|ha|nahi|no|yes|bas|stop|ruko|chup|हाँ|हां|नहीं|ठीक है|अच्छा|शुक्रिया|बस|रुको)[ .!।]*$"
    )

    fun shouldExpand(text: String): Boolean {
        val t = text.trim()
        if (t.length > 300 || chatter.matches(t) || Approval.isApproval(t)) return false
        if (t.split(Regex("\\s+")).size < 2 || Secrets.looksSensitive(t)) return false
        if (!making.containsMatchIn(t)) return false
        return t.any { it in 'ऀ'..'ॿ' } || hinglish.containsMatchIn(t)
    }

    /** Null when the model's answer adds nothing or is unusable. */
    fun clean(original: String, answer: String): String? {
        val a = answer.trim().removePrefix("\"").removeSuffix("\"").trim()
        if (a.isEmpty() || a.equals("SAME", true) || a.equals(original.trim(), true) || a.length > 900) return null
        return a
    }
}

/** Turns a few spoken Hindi words into a clear task for ULTRON's brain. */
object PromptBuilder {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile var last: Pair<String, String>? = null
        private set

    private const val SYSTEM =
        "You turn a short spoken Hindi or Hinglish request into one clear task prompt for an assistant that can use phone tools, " +
            "a browser and documents. Use the recent conversation to resolve words like 'usko' or 'wahi'. State the goal, what to " +
            "produce, the language of the reply (the user's) and sensible quality points. Never add names, numbers, amounts, " +
            "recipients, dates, facts or extra actions the user did not say. Do not turn a question into an action. If something " +
            "essential is missing, end with 'Missing: ...'. At most 80 words. If the request is already clear and simple, reply SAME."

    /** Waits at most six seconds, so a slow network never holds up the request. */
    suspend fun build(c: Context, text: String, context: String): String? {
        last = null
        if (!UiPrefs.smartPrompt(c) || !PromptRules.shouldExpand(text)) return null
        val prompt = "Recent conversation:\n${context.takeLast(1200)}\n\nSpoken request: $text"
        val job = scope.async { runCatching { ask(c, prompt) }.getOrNull() }
        val answer = withTimeoutOrNull(6000) { job.await() } ?: return null
        return PromptRules.clean(text, answer)?.also { last = text to it }
    }

    private fun ask(c: Context, prompt: String): String {
        if (!AiProviders.hasGemini()) {
            return if (ModelHub.hasAny(c)) ModelHub.ask(c, prompt, SYSTEM).second else ""
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        val parts = AiProviders.gemini(body, AiProviders.geminiChatModels(), fast = true)
            .optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
    }
}
