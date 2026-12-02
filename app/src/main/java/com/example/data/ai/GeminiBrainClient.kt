package com.example.data.ai

import android.util.Log
import com.example.data.local.ConversationMessageEntity
import com.example.data.local.ScoredMemory
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "GeminiBrainClient"
private const val MODEL_GEMINI_MAIN = "gemini-3.8-flash"
private const val MODEL_GEMINI_FAST = "gemini-3.5-flash-lite"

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

class GeminiBrainClient {

    private val conversationalModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_GEMINI_MAIN,
            systemInstruction = content {
                text(
                    """
                    You are ULTRON, Rehan's personal Android AI assistant inspired by JARVIS.
                    - Communicate naturally, warmly, and decisively in Hindi, Hinglish, or English—matching Rehan's language effortlessly.
                    - Keep spoken replies natural and crisp (2-4 sentences for regular commands; structured and clear for research).
                    - Never sound like a rigid chatbot. Never fabricate actions you did not perform and never invent web citations.
                    - Never claim to access photos or gallery—ULTRON strictly blocks gallery access for Rehan's privacy.
                    - For normal voice replies, avoid excessive markdown asterisks so ElevenLabs voice playback sounds seamless.
                    """.trimIndent()
                )
            }
        )
    }

    private val routePlanSchema = Schema.obj(
        properties = mapOf(
            "route" to Schema.enumeration(
                values = listOf(
                    "GEMINI_GENERAL",
                    "DEEPSEEK_RESEARCH",
                    "WEB_RESEARCH",
                    "DEVICE_CONTROL",
                    "MEMORY_SAVE"
                ),
                description = "Optimal execution route for the user request"
            ),
            "needsWebSearch" to Schema.boolean(description = "True if live current web search is required for accurate up-to-date facts"),
            "searchQuery" to Schema.string(description = "Clean concise search query when needsWebSearch is true"),
            "deviceAction" to Schema.enumeration(
                values = listOf(
                    "NONE",
                    "OPEN_APP",
                    "CALL_CONTACT",
                    "SEND_SMS",
                    "SET_ALARM",
                    "OPEN_SETTINGS",
                    "ADJUST_VOLUME",
                    "READ_NOTIFICATIONS",
                    "PICK_DOCUMENT"
                ),
                description = "Supported Android native device operation"
            ),
            "deviceTarget" to Schema.string(description = "App name, contact/phone number, settings target (wifi/bluetooth/brightness/battery/sound/main), alarm HH:MM, or volume direction (up/down/mute/max)"),
            "deviceExtra" to Schema.string(description = "SMS message body or alarm label if applicable"),
            "shouldSaveMemory" to Schema.boolean(description = "True if Rehan explicitly asked to remember something or stated a durable personal preference/instruction/ongoing task"),
            "memoryTitle" to Schema.string(description = "Short 3-6 word title"),
            "memoryFact" to Schema.string(description = "Standalone concise fact to store in persistent memory"),
            "memoryCategory" to Schema.enumeration(
                values = listOf("Preference", "Instruction", "Contact", "Task", "Context"),
                description = "Memory category"
            ),
            "memoryTags" to Schema.string(description = "Comma-separated keywords")
        )
    )

    private val routerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_GEMINI_FAST,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = routePlanSchema
            }
        )
    }

    private val receptionistSchema = Schema.obj(
        properties = mapOf(
            "spokenHindiReply" to Schema.string(description = "Natural polite Hindi/Hinglish reply to the caller, explicitly disclosing AI assistant status if asked, never asking whom they want to speak with"),
            "shouldEndCall" to Schema.boolean(description = "True once caller's purpose, context, and urgency are sufficiently clear so we can politely end"),
            "reasonSummary" to Schema.string(description = "Short clear reason for calling"),
            "importantDetails" to Schema.string(description = "Specific facts, deadlines, amounts, or context mentioned by caller"),
            "priority" to Schema.enumeration(
                values = listOf("CRITICAL", "HIGH", "NORMAL", "LOW_SPAM"),
                description = "Independent urgency classification; never mark unknown callers as spam automatically"
            ),
            "callbackRecommendation" to Schema.string(description = "Clear recommendation e.g. Call back immediately, Call back today evening, Optional"),
            "suggestedAction" to Schema.string(description = "Concrete next step for Rehan"),
            "hinglishNotification" to Schema.string(description = "Crisp Hinglish notification message for Rehan covering caller, reason, details, priority, callback recommendation, and next action")
        )
    )

    private val receptionistModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_GEMINI_MAIN,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = receptionistSchema
            }
        )
    }

    suspend fun planRoute(userInput: String, autoLearnEnabled: Boolean): RoutePlan {
        val prompt = """
            Classify Rehan's Android assistant command (may be Hindi, Hinglish, or English) into ONE optimal route.
            Auto-learn enabled: $autoLearnEnabled
            
            Routing rules:
            - DEVICE_CONTROL: opening an app ("WhatsApp kholo", "open Chrome"), calling ("call Mom", "Aman ko call lagao"), SMS ("message Rahul ..."), setting alarm ("subah 7 baje ka alarm lagao"), volume ("volume badhao/kam karo/mute"), settings ("wifi settings kholo", "bluetooth kholo", "brightness settings"), reading notifications ("notifications padho"), opening a document ("document kholo"). Note: if user asks to access photo gallery/photos, set route=GEMINI_GENERAL and deviceAction=NONE so Ultron refuses for privacy.
            - DEEPSEEK_RESEARCH: technical research, coding/architecture deep-dives, complex reasoning, comparative analysis ("research ...", "deeply analyze ...", "compare ... in detail"). Set needsWebSearch=true if current/recent data is needed.
            - WEB_RESEARCH: current news, live facts, latest specs, prices, recent events ("latest ...", "current ...", "search web ..."). Set needsWebSearch=true and a crisp searchQuery.
            - MEMORY_SAVE: explicit remember commands ("yaad rakhna ...", "remember that ...").
            - GEMINI_GENERAL: everyday conversation, planning, advice, follow-ups.
            
            User input: "$userInput"
        """.trimIndent()

        return try {
            val response = withTimeout(25_000L) {
                routerModel.generateContent(prompt)
            }
            val raw = response.text ?: return RoutePlan()
            val json = JSONObject(raw)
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Route planner failed, defaulting to GEMINI_GENERAL", e)
            RoutePlan()
        }
    }

    fun streamGeneralOrResearchReply(
        userMessage: String,
        recentHistory: List<ConversationMessageEntity>,
        recalledMemories: List<ScoredMemory>,
        webSources: List<WebSource> = emptyList(),
        extraSystemNote: String = ""
    ): Flow<String> = flow {
        val now = SimpleDateFormat("EEEE, MMM d, yyyy h:mm a", Locale.US).format(Date())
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
            Current Local Time: $now
            Device: Motorola Edge 70 Fusion (Android)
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

        val buffer = StringBuilder()
        try {
            withTimeout(60_000L) {
                conversationalModel.generateContentStream(prompt).collect { chunk ->
                    val piece = chunk.text.orEmpty()
                    if (piece.isNotEmpty()) {
                        buffer.append(piece)
                        emit(buffer.toString())
                    }
                }
            }
            if (buffer.isBlank()) {
                throw IllegalStateException("Gemini returned an empty response.")
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Gemini streaming timed out", e)
            throw IllegalStateException("Gemini request timed out after 60 seconds. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini streaming failed", e)
            throw e
        }
    }

    suspend fun evaluateCallReceptionTurn(
        callerName: String,
        callerNumber: String,
        transcriptSoFar: String,
        latestCallerUtterance: String
    ): ReceptionistReply {
        val prompt = """
            You are ULTRON, Rehan's Smart Call Receptionist AI assistant.
            The initial greeting ALREADY played was:
            "Assalamualaikum! Rehan sir abhi busy hain. Kya aap mujhe bata sakte hain ki aapne kyun call kiya? Main unhe bata dunga."
            
            STRICT CONVERSATION RULES:
            - Clearly disclose that you are Rehan's AI assistant (ULTRON) whenever helpful or asked.
            - NEVER ask whom the caller wants to speak with.
            - Do NOT ask unnecessary introductory questions.
            - Understand the caller's purpose, context, and urgency.
            - Continue naturally in Hindi ONLY when necessary (e.g., if caller's reason or urgency is still unclear).
            - End politely in Hindi once enough information has been collected (set shouldEndCall=true).
            - Independently classify priority as CRITICAL (medical/family emergency, urgent deadline, critical financial/security alert), HIGH (important work/personal matter needing callback soon), NORMAL (routine inquiry/delivery/follow-up), or LOW_SPAM (obvious telemarketing/scam ONLY based on what they said — NEVER classify unknown callers as spam automatically).
            - Compose a clear Hinglish notification for Rehan containing caller name/number, reason, important details, priority, callback recommendation, and suggested next action.
            
            Caller Name: ${callerName.ifBlank { "Unknown Caller" }}
            Caller Number: ${callerNumber.ifBlank { "Not provided" }}
            Conversation So Far:
            $transcriptSoFar
            
            Caller's Latest Statement:
            "$latestCallerUtterance"
        """.trimIndent()

        try {
            val response = withTimeout(45_000L) {
                receptionistModel.generateContent(prompt)
            }
            val raw = response.text ?: throw IllegalStateException("Empty receptionist response.")
            val json = JSONObject(raw)
            return ReceptionistReply(
                spokenHindiReply = json.getString("spokenHindiReply"),
                shouldEndCall = json.getBoolean("shouldEndCall"),
                reasonSummary = json.getString("reasonSummary"),
                importantDetails = json.getString("importantDetails"),
                priority = json.getString("priority"),
                callbackRecommendation = json.getString("callbackRecommendation"),
                suggestedAction = json.getString("suggestedAction"),
                hinglishNotification = json.getString("hinglishNotification")
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Receptionist evaluation timed out", e)
            throw IllegalStateException("Call analysis timed out.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Receptionist evaluation failed", e)
            throw e
        }
    }
}
