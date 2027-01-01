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
 * Central Multi-AI Router & Task Orchestrator — fully keyless.
 * Selects the optimal free brain per task (KeylessAi chat, free deep research, live web
 * research, or native Android control) with automatic graceful fallback and zero
 * fabricated citations. No API keys exist anywhere in ULTRON.
 */
class UltronAiRouter(
    val webResearch: WebResearchEngine
) {
    fun routeAndExecute(
        userMessage: String,
        recentHistory: List<ConversationMessageEntity>,
        recalledMemories: List<ScoredMemory>,
        settings: UltronSettings,
        deviceControlSummary: String? = null
    ): Flow<RoutedResponseChunk> = flow {
        // Privacy guard: hard-refuse gallery requests before any brain executes
        if (isGalleryRequest(userMessage)) {
            emit(
                RoutedResponseChunk(
                    text = "Boss, privacy policy ke hisaab se ULTRON aapki photo gallery ya camera roll access nahi karta. Agar aap koi specific PDF ya document share karna chahein, toh Control tab se document picker use kar sakte hain.",
                    providerLabel = "Privacy Guard",
                    plan = RoutePlan(route = "GEMINI_GENERAL"),
                    isComplete = true
                )
            )
            return@flow
        }

        val plan = try {
            FreeBrainClient().planRoute(userMessage, settings.autoLearnMemories)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Planner failed (offline/quota): code decides the route. There is always a plan.
            ruleBasedPlan(userMessage)
        }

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

        val memContext = if (recalledMemories.isEmpty()) {
            "No matched personal memories."
        } else {
            "Relevant Personal Memories:\n" + recalledMemories.joinToString("\n") {
                "- [${it.memory.category}] ${it.memory.title}: ${it.memory.content}"
            }
        }

        // Deep-research route: the built-in free deep-analysis module (no key, no subscription).
        if (plan.route == "DEEPSEEK_RESEARCH") {
            val freeDeep = KeylessAi.deepResearch(userMessage, memContext, sources)
            if (!freeDeep.isNullOrBlank()) {
                val label = if (sources.isNotEmpty()) "Deep Research + Live Web (free)" else "Deep Research (free)"
                emit(
                    RoutedResponseChunk(
                        text = freeDeep,
                        providerLabel = label,
                        webSources = sources,
                        plan = plan,
                        isComplete = true
                    )
                )
                return@flow
            }
        }

        val providerLabel = when {
            plan.route == "MEMORY_SAVE" -> "Memory (free)"
            sources.isNotEmpty() -> "Free AI + Live Web (no key needed)"
            else -> "Free AI (no key needed)"
        }

        val extraNote = buildString {
            if (deviceControlSummary != null) {
                append("Device operation result: ").append(deviceControlSummary).append(". ")
            }
            if (shouldSearchWeb && sources.isEmpty()) {
                append("Live web search returned no accessible sources right now—be honest about that and do not invent citations.")
            }
        }

        val reply = KeylessAi.ask(
            freeGeneralPrompt(userMessage, recentHistory, recalledMemories, sources, extraNote, deviceControlSummary),
            freeGeneralSystem(),
            kind = if (plan.route == "DEEPSEEK_RESEARCH") "reasoning" else "chat"
        )
        if (reply.isNotBlank()) {
            emit(
                RoutedResponseChunk(
                    text = reply,
                    providerLabel = providerLabel,
                    webSources = sources,
                    plan = plan,
                    isComplete = false
                )
            )
            emit(
                RoutedResponseChunk(
                    text = reply,
                    providerLabel = providerLabel,
                    webSources = sources,
                    plan = plan,
                    isComplete = true
                )
            )
            return@flow
        }
        throw IllegalStateException("Free AI lane unreachable right now. Internet check kariye aur thodi der baad try kariye.")
    }

    private fun isGalleryRequest(text: String): Boolean {
        val lower = text.lowercase()
        val galleryKeywords = listOf(
            "gallery", "camera roll", "my photos", "photo library", "meri photos",
            "meri photo", "scan photos", "open gallery", "gallery kholo", "pictures folder"
        )
        return galleryKeywords.any { lower.contains(it) }
    }

    /**
     * Code-only route plan used when the AI planner is unavailable (offline, or it failed).
     * Deliberately never returns DEVICE_CONTROL: instant device commands are already handled
     * offline by the intent parser, and a guessed device action would fire on the wrong words.
     */
    private fun ruleBasedPlan(text: String): RoutePlan {
        val t = text.lowercase()
        val research = Regex("(research|deeply analyz|deep analysis|in depth|vistar|compar|tulan|pros and cons|architecture|algorithm|why does|kaise kaam)").containsMatchIn(t)
        val news = Regex("(latest|current|today|aaj|abhi|news|price|score|result|kaun jeeta|stock|weather|mausam|202\\d)").containsMatchIn(t)
        val remember = Regex("(yaad rakh|remember that|note it down|likh lo)").containsMatchIn(t)
        return when {
            remember -> RoutePlan(
                route = "MEMORY_SAVE", shouldSaveMemory = true,
                memoryTitle = text.take(40).trim(), memoryFact = text.trim()
            )
            research -> RoutePlan(route = "DEEPSEEK_RESEARCH", needsWebSearch = news, searchQuery = text.take(80))
            news -> RoutePlan(route = "WEB_RESEARCH", needsWebSearch = true, searchQuery = text.take(80))
            else -> RoutePlan(route = "GEMINI_GENERAL")
        }
    }

    private fun freeGeneralSystem(): String = """
        You are ULTRON, the Boss's personal Android AI assistant (free, built-in brain).
        - Reply in the Boss's language: Hindi, Hinglish or English, matching what they wrote.
        - Crisp and warm: the answer first, then only what matters. Spoken-style replies stay short (2-4 sentences).
        - Never fabricate actions, web citations or sources. Cite only the numbered live web sources when they are given.
        - Never claim access to photos or the gallery.
    """.trimIndent()

    private fun freeGeneralPrompt(
        userMessage: String,
        recentHistory: List<ConversationMessageEntity>,
        recalledMemories: List<ScoredMemory>,
        sources: List<WebSource>,
        extraNote: String,
        deviceControlSummary: String?
    ): String = buildString {
        append("[RECENT CONVERSATION]\n")
        append(recentHistory.takeLast(6).joinToString("\n") {
            (if (it.role == "user") "REHAN: " else "ULTRON: ") + it.content
        }.ifBlank { "New session." })
        append("\n\n[WHAT YOU KNOW ABOUT THE BOSS]\n")
        append(if (recalledMemories.isEmpty()) "Nothing matched."
            else recalledMemories.joinToString("\n") { "- [${it.memory.category}] ${it.memory.title}: ${it.memory.content}" })
        if (deviceControlSummary != null) append("\n\n[DEVICE OPERATION RESULT]\n").append(deviceControlSummary)
        if (extraNote.isNotBlank()) append("\n\n[NOTE]\n").append(extraNote)
        if (sources.isNotEmpty()) {
            append("\n\n[LIVE VERIFIED WEB SOURCES — CITE ONLY THESE, NEVER FABRICATE]\n")
            append(sources.mapIndexed { idx, s -> "[${idx + 1}] ${s.title} (${s.url}) — ${s.snippet}" }.joinToString("\n"))
        }
        append("\n\n[REHAN'S COMMAND]\n").append(userMessage)
    }
}
