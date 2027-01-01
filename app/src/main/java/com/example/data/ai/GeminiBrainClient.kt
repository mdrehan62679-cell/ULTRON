package com.example.data.ai

import com.example.data.local.ConversationMessageEntity
import com.example.data.local.ScoredMemory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.json.JSONObject

data class RoutePlan(
    val route: String = "GEMINI_GENERAL", // GEMINI_GENERAL, DEEPSEEK_RESEARCH, WEB_RESEARCH, DEVICE_CONTROL, MEMORY_SAVE
    val needsWebSearch: Boolean = false,
    val searchQuery: String = "",
    val deviceAction: String = "NONE", // NONE, OPEN_APP, CALL_CONTACT, SEND_SMS, SET_ALARM, OPEN_SETTINGS, ADJUST_VOLUME, READ_NOTIFICATIONS, PICK_DOCUMENT
    val deviceTarget: String = "",
    val deviceExtra: String = "",
    val shouldSaveMemory: Boolean = false,
    val memoryTitle: String = "",
    val memoryFact: String = "",
    val memoryCategory: String = "Context",
    val memoryTags: String = ""
)

data class ReceptionistReply(
    val spokenHindiReply: String,
    val shouldEndCall: Boolean,
    val reasonSummary: String,
    val importantDetails: String,
    val priority: String, // CRITICAL, HIGH, NORMAL, LOW_SPAM
    val callbackRecommendation: String,
    val suggestedAction: String,
    val hinglishNotification: String
)

/**
 * ULTRON's free brain client. No API key, no subscription: every call rides the built-in
 * keyless lane (KeylessAi). The old keyed Gemini client is gone — same public interface,
 * zero keys.
 */
class FreeBrainClient {

    private val conversationalSystemInstruction = """
                    You are ULTRON, the Boss's personal Android AI assistant inspired by JARVIS.
                    - Communicate naturally, warmly, and decisively in Hindi, Hinglish, or English—matching the Boss's language effortlessly.
                    - Keep spoken replies natural and crisp (2-4 sentences for regular commands; structured and clear for research).
                    - Never sound like a rigid chatbot. Never fabricate actions you did not perform and never invent web citations.
                    - Never claim to access photos or gallery—ULTRON strictly blocks gallery access for privacy.
                    - For normal voice replies, avoid excessive markdown asterisks so voice playback sounds seamless.
                    """.trimIndent()

    /** First balanced {...} block in the text (models add prose around the JSON). */
    private fun extractObject(text: String): JSONObject? {
        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (escaped) { escaped = false; continue }
            when {
                c == '\\' && inString -> escaped = true
                c == '"' -> inString = !inString
                !inString && c == '{' -> depth++
                !inString && c == '}' -> {
                    depth--
                    if (depth == 0) return runCatching { JSONObject(text.substring(start, i + 1)) }.getOrNull()
                }
            }
        }
        return null
    }

    /** Every brain call runs on the IO dispatcher: the keyless lane is blocking HTTPS. */
    private suspend fun askFree(prompt: String, system: String, kind: String = "chat"): String =
        withContext(Dispatchers.IO) { KeylessAi.ask(prompt, system, kind = kind) }

    suspend fun planRoute(userInput: String, autoLearnEnabled: Boolean): RoutePlan = withContext(Dispatchers.IO) {
        val prompt = """
            Classify this Android assistant command (may be Hindi, Hinglish, or English) into ONE optimal route.
            Auto-learn enabled: $autoLearnEnabled

            Routing rules:
            - DEVICE_CONTROL: opening an app ("WhatsApp kholo", "open Chrome"), calling ("call Mom"), SMS ("message Rahul ..."), setting alarm ("subah 7 baje ka alarm lagao"), volume ("volume badhao/kam karo/mute"), settings ("wifi settings kholo"), reading notifications ("notifications padho"), opening a document ("document kholo"). If the user asks to access photo gallery/photos, use GEMINI_GENERAL instead (privacy).
            - DEEPSEEK_RESEARCH: technical research, coding/architecture deep-dives, complex reasoning, comparative analysis ("research ...", "deeply analyze ...", "compare ... in detail"). Set needsWebSearch=true if current/recent data is needed.
            - WEB_RESEARCH: current news, live facts, latest specs, prices, recent events ("latest ...", "current ...", "search web ..."). Set needsWebSearch=true and a crisp searchQuery.
            - MEMORY_SAVE: explicit remember commands ("yaad rakhna ...", "remember that ...").
            - GEMINI_GENERAL: everyday conversation, planning, advice, follow-ups.

            Reply with ONLY a JSON object, no prose:
            {"route":"...","needsWebSearch":true|false,"searchQuery":"...","deviceAction":"NONE","deviceTarget":"","deviceExtra":"","shouldSaveMemory":false,"memoryTitle":"","memoryFact":"","memoryCategory":"Context","memoryTags":""}

            User input: "$userInput"
        """.trimIndent()

        val raw = askFree(prompt, "You are ULTRON's route planner. Reply with ONLY the JSON object.", kind = "chat")
        val json = extractObject(raw) ?: throw IllegalStateException("planner reply was not JSON")
        RoutePlan(
            route = json.optString("route", "GEMINI_GENERAL"),
            needsWebSearch = json.optBoolean("needsWebSearch", false),
            searchQuery = json.optString("searchQuery", ""),
            deviceAction = json.optString("deviceAction", "NONE"),
            deviceTarget = json.optString("deviceTarget", ""),
            deviceExtra = json.optString("deviceExtra", ""),
            shouldSaveMemory = json.optBoolean("shouldSaveMemory", false),
            memoryTitle = json.optString("memoryTitle", ""),
            memoryFact = json.optString("memoryFact", ""),
            memoryCategory = json.optString("memoryCategory", "Context"),
            memoryTags = json.optString("memoryTags", "")
        )
    }

    fun streamGeneralOrResearchReply(
        userMessage: String,
        recentHistory: List<ConversationMessageEntity>,
        recalledMemories: List<ScoredMemory>,
        webSources: List<WebSource> = emptyList(),
        extraSystemNote: String = ""
    ): Flow<String> = flow {
        val memoryText = if (recalledMemories.isEmpty()) {
            "None matched."
        } else {
            recalledMemories.joinToString("\n") {
                "- [${it.memory.category}] ${it.memory.title}: ${it.memory.content}"
            }
        }
        val historyText = recentHistory.takeLast(6).joinToString("\n") {
            "${if (it.role == "user") "REHAN" else "ULTRON"}: ${it.content}"
        }
        val sourceText = if (webSources.isEmpty()) {
            ""
        } else {
            "\n[LIVE VERIFIED WEB SOURCES — CITE ONLY THESE, NEVER FABRICATE]\n" +
                webSources.mapIndexed { idx, s ->
                    "[${idx + 1}] ${s.title} (${s.url}) — ${s.snippet}"
                }.joinToString("\n")
        }

        val prompt = """
            [SYSTEM CONTEXT]
            Privacy Policy: Gallery access is strictly prohibited and never used.
            ${if (extraSystemNote.isNotBlank()) "Note: $extraSystemNote" else ""}

            [RECALLED PERSONAL MEMORIES]
            $memoryText
            $sourceText

            [RECENT CONVERSATION]
            ${historyText.ifBlank { "New session." }}

            [REHAN'S COMMAND]
            $userMessage
        """.trimIndent()

        val reply = askFree(prompt, conversationalSystemInstruction)
        if (reply.isBlank()) throw IllegalStateException("Free AI lane returned an empty response.")
        emit(reply)
    }

    suspend fun evaluateCallReceptionTurn(
        callerName: String,
        callerNumber: String,
        transcriptSoFar: String,
        latestCallerUtterance: String
    ): ReceptionistReply {
        val prompt = """
            You are ULTRON, the Boss's personal human-like call assistant — jaise ek senior
            executive assistant phone uthati hai. Warm, polite, confident, natural Hinglish;
            short spoken sentences, no robotic phrasing, never disclose internal details.
            The initial greeting ALREADY played was:
            "${com.example.agent.Conversation.RECEPTIONIST_GREETING}"

            STRICT CONVERSATION RULES:
            - Sound like a warm human assistant. If asked directly, disclose that you are the Boss's
              AI assistant (ULTRON) taking the call for them.
            - NEVER ask whom the caller wants to speak with.
            - Do NOT ask unnecessary introductory questions.
            - Understand the caller's purpose, context, and urgency.
            - Continue naturally in Hindi ONLY when necessary (e.g., if caller's reason or urgency is still unclear).
            - End politely in Hindi once enough information has been collected (set shouldEndCall=true).
            - Independently classify priority as CRITICAL (medical/family emergency, urgent deadline, critical financial/security alert), HIGH (important work/personal matter needing callback soon), NORMAL (routine inquiry/delivery/follow-up), or LOW_SPAM (obvious telemarketing/scam ONLY based on what they said — NEVER classify unknown callers as spam automatically).
            - Compose a clear Hinglish notification for the Boss containing caller name/number, reason, important details, priority, callback recommendation, and suggested next action.

            Reply with ONLY a JSON object, no prose, with exactly these keys:
            {"spokenHindiReply":"...","shouldEndCall":true|false,"reasonSummary":"...","importantDetails":"...","priority":"CRITICAL|HIGH|NORMAL|LOW_SPAM","callbackRecommendation":"...","suggestedAction":"...","hinglishNotification":"..."}

            Caller Name: ${callerName.ifBlank { "Unknown Caller" }}
            Caller Number: ${callerNumber.ifBlank { "Not provided" }}
            Conversation So Far:
            $transcriptSoFar

            Caller's Latest Statement:
            "$latestCallerUtterance"
        """.trimIndent()

        val raw = askFree(
            prompt,
            "You are ULTRON's call receptionist brain. Reply with ONLY the JSON object.",
            kind = "reasoning"
        )
        val json = extractObject(raw) ?: throw IllegalStateException("receptionist reply was not JSON")
        return ReceptionistReply(
            spokenHindiReply = json.optString("spokenHindiReply", "Ji, main Boss ka AI assistant hoon. Batayiye main unhe kya message doon?"),
            shouldEndCall = json.optBoolean("shouldEndCall", false),
            reasonSummary = json.optString("reasonSummary", "Not stated"),
            importantDetails = json.optString("importantDetails", ""),
            priority = json.optString("priority", "NORMAL"),
            callbackRecommendation = json.optString("callbackRecommendation", "As needed"),
            suggestedAction = json.optString("suggestedAction", "Note the message"),
            hinglishNotification = json.optString("hinglishNotification", json.optString("reasonSummary", "Call aaya tha."))
        )
    }
}
