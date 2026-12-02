package com.example.data.ai

import com.example.data.local.ConversationMessageEntity
import com.example.data.local.ScoredMemory
import com.example.data.local.UltronSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

data class RoutedResponseChunk(
    val text: String,
    val providerLabel: String,
    val webSources: List<WebSource> = emptyList(),
    val plan: RoutePlan,
    val isComplete: Boolean = false
)

/**
 * Central Multi-AI Router & Task Orchestrator.
 * Selects the optimal provider (Gemini, DeepSeek, Live Web Research, or Native Android Control)
 * per task with automatic graceful fallback and zero fabricated citations.
 */
class UltronAiRouter(
    val gemini: GeminiBrainClient,
    val deepSeek: DeepSeekClient,
    val webResearch: WebResearchEngine
) {
    fun routeAndExecute(
        userMessage: String,
        recentHistory: List<ConversationMessageEntity>,
        recalledMemories: List<ScoredMemory>,
        settings: UltronSettings,
        deviceControlSummary: String? = null
    ): Flow<RoutedResponseChunk> = flow {
        // Privacy guard: hard-refuse gallery requests before any provider executes
        if (isGalleryRequest(userMessage)) {
            emit(
                RoutedResponseChunk(
                    text = "Rehan sir, privacy policy ke hisaab se ULTRON aapki photo gallery ya camera roll access nahi karta. Agar aap koi specific PDF ya document share karna chahein, toh Control tab se document picker use kar sakte hain.",
                    providerLabel = "Privacy Guard",
                    plan = RoutePlan(route = "GEMINI_GENERAL"),
                    isComplete = true
                )
            )
            return@flow
        }

        val plan = gemini.planRoute(userMessage, settings.autoLearnMemories)

        // If a native Android device action was requested, return the plan immediately
        // so the ViewModel executes the real Android API or requests explicit confirmation.
        if (plan.route == "DEVICE_CONTROL" && plan.deviceAction != "NONE" && deviceControlSummary == null) {
            emit(
                RoutedResponseChunk(
                    text = "",
                    providerLabel = "Android Device Control",
                    plan = plan,
                    isComplete = false
                )
            )
            return@flow
        }

        val shouldSearchWeb = settings.enableWebSearch &&
            (plan.needsWebSearch || plan.route == "WEB_RESEARCH")

        val sources = if (shouldSearchWeb) {
            val q = plan.searchQuery.ifBlank { userMessage }
            webResearch.searchLiveWeb(q, maxResults = 5)
        } else {
            emptyList()
        }

        val useDeepSeek = settings.preferDeepSeekForResearch &&
            (plan.route == "DEEPSEEK_RESEARCH" || (plan.route == "WEB_RESEARCH" && deepSeek.isConfigured))

        if (useDeepSeek && deepSeek.isConfigured) {
            val memContext = if (recalledMemories.isEmpty()) {
                "No matched personal memories."
            } else {
                "Relevant Personal Memories:\n" + recalledMemories.joinToString("\n") {
                    "- [${it.memory.category}] ${it.memory.title}: ${it.memory.content}"
                }
            }
            val deepSeekReply = deepSeek.generateTechnicalResearch(
                userPrompt = userMessage,
                systemContext = memContext,
                webSources = sources
            )
            if (!deepSeekReply.isNullOrBlank()) {
                val label = if (sources.isNotEmpty()) "DeepSeek + Live Web" else "DeepSeek"
                emit(
                    RoutedResponseChunk(
                        text = deepSeekReply,
                        providerLabel = label,
                        webSources = sources,
                        plan = plan,
                        isComplete = true
                    )
                )
                return@flow
            }
        }

        // Default or fallback path: Google Gemini via Firebase AI Logic
        val providerLabel = when {
            useDeepSeek && !deepSeek.isConfigured && sources.isNotEmpty() ->
                "Gemini + Live Web (DeepSeek Fallback)"
            useDeepSeek && !deepSeek.isConfigured ->
                "Gemini (DeepSeek Fallback)"
            sources.isNotEmpty() ->
                "Gemini + Live Web"
            else ->
                "Google Gemini"
        }

        val extraNote = buildString {
            if (deviceControlSummary != null) {
                append("Device operation result: ").append(deviceControlSummary).append(". ")
            }
            if (useDeepSeek && !deepSeek.isConfigured) {
                append("Acting as DeepSeek research fallback because DEEPSEEK_API_KEY is not configured yet. Provide structured, cross-checked research clarity.")
            }
            if (shouldSearchWeb && sources.isEmpty()) {
                append("Live web search returned no accessible sources right now—be honest about that and do not invent citations.")
            }
        }

        var latest = ""
        gemini.streamGeneralOrResearchReply(
            userMessage = userMessage,
            recentHistory = recentHistory,
            recalledMemories = recalledMemories,
            webSources = sources,
            extraSystemNote = extraNote
        ).collect { partial ->
            latest = partial
            emit(
                RoutedResponseChunk(
                    text = partial,
                    providerLabel = providerLabel,
                    webSources = sources,
                    plan = plan,
                    isComplete = false
                )
            )
        }

        emit(
            RoutedResponseChunk(
                text = latest,
                providerLabel = providerLabel,
                webSources = sources,
                plan = plan,
                isComplete = true
            )
        )
    }

    private fun isGalleryRequest(text: String): Boolean {
        val lower = text.lowercase()
        val galleryKeywords = listOf(
            "gallery", "camera roll", "my photos", "photo library", "meri photos",
            "meri photo", "scan photos", "open gallery", "gallery kholo", "pictures folder"
        )
        return galleryKeywords.any { lower.contains(it) }
    }
}
