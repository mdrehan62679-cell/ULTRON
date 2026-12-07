package com.example.agent

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Base64
import android.util.Log
import com.example.data.local.ApiKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val TAG = "UltronAgent"

/** [spoken] = the reply was already spoken sentence-by-sentence while streaming. */
data class AgentResult(val reply: String, val actions: List<String>, val brain: String = "", val spoken: Boolean = false)

/**
 * ULTRON's brain. One shared instance = one continuous conversation for the app
 * and the floating assistant.
 *  1. Instant path: common phone commands understood offline, no AI wait.
 *  2. Orchestrator: Gemini (or Claude if Gemini fails) decides which tools/agents to use.
 *  3. Experts: coding → Claude, live facts → Gemini+Google Search, backup → DeepSeek.
 */
class UltronAgent private constructor(private val context: Context) {

    companion object {
        @Volatile private var instance: UltronAgent? = null
        fun get(context: Context): UltronAgent =
            instance ?: synchronized(this) { instance ?: UltronAgent(context.applicationContext).also { instance = it } }
    }

    private val phone = PhoneActions(context)
    val memory = MemoryStore(context)
    private val turns: MutableList<Pair<String, String>> = memory.loadTurns()
    private val mutex = Mutex()

    // ---------------- public API ----------------

    suspend fun run(
        userText: String,
        alternatives: List<String> = emptyList(),
        onStatus: (String) -> Unit = {},
        onSpeak: ((String) -> Unit)? = null
    ): AgentResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val text = userText.trim()
            // 1) instant offline path
            val quick = IntentParser.parse(text) ?: alternatives.firstNotNullOfOrNull { IntentParser.parse(it) }
            if (quick != null) {
                val reply = runCatching { executeQuick(quick) }.getOrElse { "Boss, ye kaam nahi ho paya: ${it.message}" }
                remember(text, reply)
                return@withLock AgentResult(reply, listOf(quick.javaClass.simpleName + " → done"), "ULTRON Instant")
            }

            if (ApiKeys.offline || !online()) {
                val reply = "Boss, abhi main offline hoon. Phone ke kaam — call, apps kholna, gaana, alarm, timer, torch, volume — turant kar sakta hoon. Baaki ke liye internet chahiye."
                return@withLock AgentResult(reply, emptyList(), "ULTRON Offline")
            }
            if (!AiProviders.hasGemini() && !AiProviders.hasClaude() && !AiProviders.hasDeepSeek()) {
                return@withLock AgentResult(
                    "Boss, mera AI brain connected nahi hai. Connect mein Gemini key daal dijiye (free) — Claude key bhi daal sakte hain.",
                    emptyList()
                )
            }

            val heard = if (alternatives.size > 1)
                "$text\n(Speech-recognition alternatives, pick the one that makes sense: ${alternatives.joinToString(" | ")})"
            else text

            val actions = mutableListOf<String>()
            val result = try {
                if (AiProviders.hasGemini()) geminiLoop(heard, actions, onStatus, onSpeak)
                else if (AiProviders.hasClaude()) claudeLoop(heard, actions, onStatus)
                else AgentResult(AiProviders.deepSeekText(conversationAsText(heard), systemPrompt()), actions, "DeepSeek")
            } catch (e: Exception) {
                Log.w(TAG, "primary brain failed", e)
                if (AiProviders.hasClaude() && AiProviders.hasGemini()) {
                    onStatus("Backup AI (Claude) se kar raha hoon…")
                    runCatching { claudeLoop(heard, actions, onStatus) }.getOrElse { err(it) }
                } else if (AiProviders.hasDeepSeek()) {
                    runCatching { AgentResult(AiProviders.deepSeekText(conversationAsText(heard), systemPrompt()), actions, "DeepSeek") }
                        .getOrElse { err(it) }
                } else err(e)
            }
            remember(text, result.reply)
            result
        }
    }

    fun newConversation() {
        synchronized(turns) { turns.clear() }
        memory.clearConversation()
    }

    private fun err(e: Throwable) = AgentResult("Sorry Boss, AI se connect nahi ho paya: ${e.message?.take(160)}", emptyList())

    private fun remember(user: String, reply: String) {
        synchronized(turns) {
            turns += "user" to user
            turns += "assistant" to reply
            while (turns.size > 60) turns.removeAt(0)
            memory.saveTurns(turns)
        }
    }

    private fun online(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // ---------------- prompt ----------------

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        val facts = memory.facts()
        val factBlock = if (facts.isEmpty()) "" else "\nWhat you know about the Boss (long-term memory):\n- " + facts.takeLast(60).joinToString("\n- ")
        return """
            You are ULTRON — the Boss's personal AI, living on their Android phone. Calm, sharp, witty and loyal,
            like a premium British AI butler. ALWAYS call the user "Boss".
            LANGUAGE: reply in the Boss's language. For Hindi/Hinglish write natural, grammatically correct Hinglish
            in Latin script (e.g. "Ho gaya Boss, YouTube khul gaya."). Never mix Devanagari and Latin in one reply.
            Spoken replies: 1–2 short sentences unless the Boss asks for detail. No markdown, no emojis, no lists in speech.
            Current time: $now.$factBlock

            HOW TO WORK:
            - Act, don't explain: use tools to actually do things. Chain tools when needed.
            - You lead a team of AI agents: ask_expert routes to Claude (coding/writing/reasoning),
              Gemini+Google Search (live facts) or DeepSeek (backup). Use research for anything current.
            - create_presentation, generate_image, build_app are full pipelines — call them once with rich details.
            - When the Boss shares a lasting personal fact or preference, call remember_fact.
            - read_notifications reads recent Gmail/WhatsApp/SMS notifications; read_whatsapp summarizes WhatsApp group chats; read_gmail reads the real inbox.
            - Free tools you have: weather, news, grammar_check (LanguageTool), save_note/search_notes (Obsidian vault),
              n8n_trigger, run_skill (20 skills), morning_digest, meeting_notes, design_ui (Open Design), code_agent (Open Code/Cline),
              generate_image (Nano Banana), open_free_tool (Hedra, Hailuo, MiniMax, Vista, Ideogram — web-only tools: write the best prompt and open them).
            - Report exactly what tools returned; never invent results. If Android blocks something
              (e.g. silently sending email), do the closest thing and say so in one line.
        """.trimIndent()
    }

    private fun recentTurns(): List<Pair<String, String>> = synchronized(turns) { turns.takeLast(16).toList() }

    private fun conversationAsText(current: String): String =
        recentTurns().joinToString("\n") { (r, t) -> (if (r == "user") "Boss: " else "ULTRON: ") + t } + "\nBoss: $current"

    // ---------------- tools ----------------

    private fun p(n: String, d: String, req: Boolean = true) = ToolParam(n, "string", d, req)
    private fun pi(n: String, d: String, req: Boolean = true) = ToolParam(n, "integer", d, req)
    private fun pb(n: String, d: String, req: Boolean = true) = ToolParam(n, "boolean", d, req)

    private val toolDefs: List<ToolDef> = listOf(
        ToolDef("open_app", "Open any installed app by name.", listOf(p("name", "App name"))),
        ToolDef("make_call", "Phone call a contact or number.", listOf(p("target", "Contact name or number"))),
        ToolDef("send_sms", "Prepare an SMS.", listOf(p("target", "Contact or number"), p("message", "Text"))),
        ToolDef("send_whatsapp", "Open WhatsApp chat with a prepared message.", listOf(p("target", "Contact or number", false), p("message", "Text"))),
        ToolDef("compose_email", "Prepare an email in Gmail.", listOf(p("to", "Address(es)"), p("subject", "Subject"), p("body", "Full email body"))),
        ToolDef("read_notifications", "Read recent notifications (emails, messages) captured on the phone.", listOf(p("app", "gmail | whatsapp | sms | all"))),
        ToolDef("play_youtube", "Search/play on YouTube.", listOf(p("query", "What to play"))),
        ToolDef("play_music", "Play a song/artist/playlist on Spotify.", listOf(p("query", "Song/artist/playlist"))),
        ToolDef("media_control", "Control current music.", listOf(p("command", "play | pause | next | previous"))),
        ToolDef("navigate", "Start Google Maps navigation.", listOf(p("place", "Destination"))),
        ToolDef("open_website", "Open a URL.", listOf(p("url", "URL or domain"))),
        ToolDef("set_alarm", "Set an alarm.", listOf(pi("hour", "0-23"), pi("minute", "0-59"), p("label", "Label", false))),
        ToolDef("set_timer", "Start a timer.", listOf(pi("seconds", "Duration in seconds"), p("label", "Label", false))),
        ToolDef("flashlight", "Torch on/off.", listOf(pb("on", "true = on"))),
        ToolDef("volume", "Change volume.", listOf(p("direction", "up | down | mute | max"))),
        ToolDef("open_settings", "Open a settings page.", listOf(p("target", "wifi, bluetooth, display, battery…"))),
        ToolDef("research", "Live web research with Google Search. Returns facts with sources.", listOf(p("question", "What to research"))),
        ToolDef("ask_expert", "Delegate a hard task to the best AI agent (Claude for code/writing/reasoning, Gemini+Web for live info, DeepSeek backup). Returns the expert's full answer.",
            listOf(p("task", "Complete task description with all context"), p("kind", "coding | writing | reasoning | research | general"))),
        ToolDef("create_presentation", "Research, design and open an animated PowerPoint (.pptx).",
            listOf(p("topic", "Topic, audience, details"), pi("slides", "Content slides (default 8)", false),
                p("style", "futuristic | corporate | vibrant | nature | minimal", false), pb("cover_image", "AI cover image", false))),
        ToolDef("generate_image", "Generate an AI image and save it to the gallery.", listOf(p("prompt", "Detailed description"))),
        ToolDef("build_app", "Write a complete working mini app/game/tool and launch it on the phone.", listOf(p("idea", "What the app should do"))),
        ToolDef("remember_fact", "Save a lasting fact/preference about the Boss to long-term memory.", listOf(p("fact", "The fact, short"))),
        ToolDef("forget_fact", "Delete memories containing a keyword.", listOf(p("keyword", "Keyword"))),
        ToolDef("weather", "Live weather and today's forecast for a city (free Open-Meteo).", listOf(p("city", "City name; empty = Boss's default city", false))),
        ToolDef("news", "Latest news headlines on a topic (Google News).", listOf(p("topic", "Topic, e.g. cricket, AI, India"))),
        ToolDef("read_gmail", "Read the Boss's real Gmail inbox (needs Gmail App Password in Hub). Use for 'mere emails padho'.",
            listOf(pb("unread_only", "true = only unread", false), pi("limit", "How many emails, default 5", false), p("query", "Optional sender/subject filter", false))),
        ToolDef("grammar_check", "Check and fix grammar/spelling with LanguageTool (free). Returns corrected text.", listOf(p("text", "Text to check"))),
        ToolDef("save_note", "Save a note into the Obsidian-style markdown vault.", listOf(p("title", "Title"), p("content", "Note body"), p("tags", "Comma separated tags", false))),
        ToolDef("search_notes", "Search saved Obsidian notes.", listOf(p("query", "Search text; empty = latest notes", false))),
        ToolDef("n8n_trigger", "Trigger the Boss's n8n automation workflow via webhook.", listOf(p("payload", "Message or JSON to send"))),
        ToolDef("open_free_tool", "Open a free AI tool (Hedra, Hailuo, MiniMax, Vista, Ideogram, Open Code, Cline, Aider, goose, Codex CLI, ComfyUI, Zed, Slidev, Presenton, Obsidian, Google Meet, n8n, Gemini). If a prompt is given it is copied to clipboard.",
            listOf(p("name", "Tool name"), p("prompt", "Ready-to-paste prompt for that tool", false))),
        ToolDef("run_skill", "Run a built-in skill: ${com.example.jarvis.FreeTools.SKILLS.keys.joinToString()}.", listOf(p("name", "Skill name"), p("input", "Input text/context"))),
        ToolDef("create_document", "Create a Word (.docx), PDF or Excel (.xlsx) file and open it. Use for reports, assignments, letters, resumes, project reports, tables, budgets, marksheets.",
            listOf(p("request", "Exactly what the document/sheet should contain"), p("kind", "word, pdf or excel"), pb("research", "true if live web facts are needed", false))),
        ToolDef("design_poster", "Canva-like: design a poster/Instagram post/thumbnail/banner/logo and open it in the Design Studio editor so Boss can edit and export PNG.",
            listOf(p("idea", "What to design, with the text to show"), p("size", "instagram, story, thumbnail, poster, banner or logo", false))),
        ToolDef("open_design_studio", "Open the blank Design Studio (Canva-like editor).", emptyList()),
        ToolDef("open_eee_lab", "Open the EEE Lab: ready simulations (Ohm/series-parallel, RC/RL transient, RLC resonance, AC phasors, 3-phase, rectifier, transformer, DC motor, PID).", emptyList()),
        ToolDef("simulate_eee", "Build a custom interactive EEE/electronics/physics simulation (sliders + live graphs) for a project, e.g. buck converter, solar panel I-V curve, BJT amplifier, induction motor.", listOf(p("topic", "What to simulate, with parameters"))),
        ToolDef("build_website", "Build a complete responsive multi-section website and open it (also saved to Downloads).", listOf(p("brief", "Business/topic and what the site needs"))),
        ToolDef("read_whatsapp", "Read/summarize WhatsApp group chats and messages captured from notifications. With no group name: lists active groups. Use for 'group mein kya baat hui', 'WhatsApp group summary'.",
            listOf(p("group", "Group or contact name (part of name ok); empty = list all active chats", false), pi("hours", "How far back, default 24", false), pb("summarize", "true = give a Hinglish summary with action items", false))),
        ToolDef("free_tools_guide", "Explain which free AI tool/feature to use for which job (coding agents, slides, video, voice, notes).", emptyList()),
        ToolDef("morning_digest", "Boss's spoken briefing: weather + news + unread email.", emptyList()),
        ToolDef("meeting_notes", "Turn a meeting transcript/notes into structured minutes and save to Obsidian.", listOf(p("transcript", "Transcript or raw notes"))),
        ToolDef("design_ui", "Open Design: design a beautiful UI/website/poster prototype and open it as an app.", listOf(p("idea", "What to design"))),
        ToolDef("code_agent", "Open Code / Cline style coding agent: write code for a task and save it as a file in Downloads/ULTRON.",
            listOf(p("task", "Complete coding task"), p("filename", "File name with extension, e.g. app.py")))
    )

    private fun statusFor(tool: String) = when (tool) {
        "create_presentation" -> "Presentation design kar raha hoon…"
        "generate_image" -> "Image bana raha hoon…"
        "research" -> "Web par research kar raha hoon…"
        "build_app" -> "App code kar raha hoon…"
        "ask_expert" -> "Expert AI agent se kaam karwa raha hoon…"
        else -> "Kaam kar raha hoon…"
    }

    private suspend fun execute(name: String, a: JSONObject): String = when (name) {
        "open_app" -> phone.openApp(a.optString("name"))
        "make_call" -> phone.call(a.optString("target"))
        "send_sms" -> phone.sms(a.optString("target"), a.optString("message"))
        "send_whatsapp" -> phone.whatsapp(a.optString("target"), a.optString("message"))
        "compose_email" -> phone.email(a.optString("to"), a.optString("subject"), a.optString("body"))
        "read_notifications" -> notificationsText(a.optString("app", "all"))
        "play_youtube" -> phone.youtube(a.optString("query"))
        "play_music" -> phone.spotify(a.optString("query"))
        "media_control" -> phone.media(a.optString("command"))
        "navigate" -> phone.navigate(a.optString("place"))
        "open_website" -> phone.openUrl(a.optString("url"))
        "set_alarm" -> phone.setAlarm(a.optInt("hour"), a.optInt("minute"), a.optString("label", "ULTRON"))
        "set_timer" -> phone.setTimer(a.optInt("seconds", 60), a.optString("label", "ULTRON"))
        "flashlight" -> phone.flashlight(a.optBoolean("on", true))
        "volume" -> phone.volume(a.optString("direction", "up"))
        "open_settings" -> phone.settings(a.optString("target"))
        "research" -> research(a.optString("question"))
        "ask_expert" -> AiProviders.expert(a.optString("task"), a.optString("kind", "general")).let { (who, ans) -> "[$who] $ans" }
        "create_presentation" -> createPresentation(
            a.optString("topic"), a.optInt("slides", 8).coerceIn(3, 15),
            a.optString("style", "futuristic").ifBlank { "futuristic" }, a.optBoolean("cover_image", true)
        )
        "generate_image" -> generateImage(a.optString("prompt"))
        "build_app" -> buildApp(a.optString("idea"))
        "remember_fact" -> memory.addFact(a.optString("fact"))
        "forget_fact" -> memory.forget(a.optString("keyword"))
        "weather" -> com.example.jarvis.FreeTools.weather(a.optString("city").ifBlank { com.example.jarvis.JarvisPrefs(context).city })
        "news" -> com.example.jarvis.FreeTools.news(a.optString("topic"))
        "read_gmail" -> com.example.jarvis.FreeTools.gmail(context, a.optBoolean("unread_only", true), a.optInt("limit", 5), a.optString("query"))
        "grammar_check" -> com.example.jarvis.FreeTools.grammar(a.optString("text"))
        "save_note" -> com.example.jarvis.FreeTools.saveNote(context, a.optString("title"), a.optString("content"), a.optString("tags"))
        "search_notes" -> com.example.jarvis.FreeTools.searchNotes(context, a.optString("query"))
        "n8n_trigger" -> com.example.jarvis.FreeTools.n8n(context, a.optString("payload"))
        "open_free_tool" -> com.example.jarvis.FreeTools.openWebTool(context, a.optString("name"), a.optString("prompt"))
        "run_skill" -> com.example.jarvis.FreeTools.runSkill(a.optString("name"), a.optString("input"))
        "create_document" -> createDocument(a.optString("request"), a.optString("kind", "word"), a.optBoolean("research", false))
        "design_poster" -> designPoster(a.optString("idea"), a.optString("size", "instagram"))
        "open_design_studio" -> openAsset("design_editor.html", "Design_Studio", null)
        "open_eee_lab" -> openAsset("eee_lab.html", "EEE_Lab", null)
        "simulate_eee" -> buildApp("An interactive ELECTRICAL/ELECTRONICS SIMULATION for a student project: " + a.optString("topic") +
            ". Use <canvas> live graphs and range sliders for every parameter, show computed values (voltage, current, power, efficiency, etc.) with correct physics formulas and units, " +
            "recompute on every slider change, plus a short 'theory' panel with the equations used.")
        "build_website" -> buildApp("A complete, professional, responsive multi-section WEBSITE (sticky nav, hero, features, about, gallery/cards, pricing or testimonials, contact form, footer, smooth scroll, animations) for: " + a.optString("brief"))
        "read_whatsapp" -> readWhatsApp(a.optString("group"), a.optInt("hours", 24).coerceIn(1, 720), a.optBoolean("summarize", true))
        "free_tools_guide" -> com.example.jarvis.FreeTools.GUIDE
        "morning_digest" -> com.example.jarvis.FreeTools.digest(context)
        "meeting_notes" -> com.example.jarvis.FreeTools.meetingNotes(context, a.optString("transcript"))
        "design_ui" -> buildApp("A stunning, polished UI design prototype (Open Design style, interactive): " + a.optString("idea"))
        "code_agent" -> codeAgent(a.optString("task"), a.optString("filename", "code.txt").ifBlank { "code.txt" })
        else -> "Unknown tool $name"
    }

    private suspend fun runTool(name: String, args: JSONObject, actions: MutableList<String>, onStatus: (String) -> Unit): String {
        onStatus(statusFor(name))
        val result = try { execute(name, args) } catch (e: Exception) {
            Log.e(TAG, "tool $name failed", e); "ERROR: ${e.message}"
        }
        actions += "$name → ${result.take(110)}"
        return result.take(12000)
    }

    // ---------------- Gemini orchestrator ----------------

    /** Cuts streamed text into whole sentences and hands each one out as soon as it is complete. */
    private class SentenceSplitter(private val emit: (String) -> Unit) {
        private val buf = StringBuilder()
        val all = StringBuilder()
        fun add(piece: String) {
            buf.append(piece)
            while (true) {
                val idx = (0 until buf.length - 1).firstOrNull { i ->
                    val c = buf[i]
                    c == '\n' || ((c == '.' || c == '!' || c == '?' || c == '।') && buf[i + 1].isWhitespace() &&
                        !(c == '.' && i > 0 && buf[i - 1].isDigit()))
                } ?: break
                val sentence = buf.substring(0, idx + 1).trim()
                buf.delete(0, idx + 1)
                if (sentence.isNotEmpty()) { all.append(sentence).append(' '); emit(sentence) }
            }
        }
        fun flush() {
            val rest = buf.toString().trim()
            buf.clear()
            if (rest.isNotEmpty()) { all.append(rest).append(' '); emit(rest) }
        }
    }

    private suspend fun geminiLoop(
        heard: String, actions: MutableList<String>, onStatus: (String) -> Unit, onSpeak: ((String) -> Unit)? = null
    ): AgentResult {
        val splitter = onSpeak?.let { SentenceSplitter(it) }
        val contents = JSONArray()
        recentTurns().forEach { (r, t) ->
            contents.put(JSONObject().put("role", if (r == "user") "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", t))))
        }
        contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", heard))))
        val tools = AiProviders.geminiTools(toolDefs)
        repeat(7) {
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
                .put("contents", contents)
                .put("tools", tools)
            val resp = if (splitter != null) AiProviders.geminiStream(body, onText = { splitter.add(it) }).also { splitter.flush() }
            else AiProviders.gemini(body)
            val content = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                ?: throw IllegalStateException("empty Gemini response")
            if (!content.has("role")) content.put("role", "model")
            contents.put(content)
            val parts = content.optJSONArray("parts") ?: JSONArray()
            val calls = (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optJSONObject("functionCall") }
            if (calls.isEmpty()) {
                val text = AiProviders.geminiTextOf(resp).trim()
                val spokenText = splitter?.all?.toString()?.trim().orEmpty()
                if (spokenText.isNotEmpty()) return AgentResult(spokenText, actions, "Gemini ⚡", spoken = true)
                return AgentResult(text.ifBlank { "Ho gaya, Boss." }, actions, "Gemini")
            }
            val responses = JSONArray()
            for (call in calls) {
                val name = call.optString("name")
                val result = runTool(name, call.optJSONObject("args") ?: JSONObject(), actions, onStatus)
                val fr = JSONObject().put("name", name).put("response", JSONObject().put("result", result))
                call.optString("id").takeIf { it.isNotEmpty() }?.let { fr.put("id", it) }  // Gemini 3.x needs the call id echoed back
                responses.put(JSONObject().put("functionResponse", fr))
            }
            contents.put(JSONObject().put("role", "user").put("parts", responses))
            onStatus("Soch raha hoon…")
        }
        val spokenText = splitter?.all?.toString()?.trim().orEmpty()
        return if (spokenText.isNotEmpty()) AgentResult(spokenText, actions, "Gemini ⚡", spoken = true)
        else AgentResult("Ho gaya, Boss.", actions, "Gemini")
    }

    // ---------------- Claude orchestrator ----------------

    private suspend fun claudeLoop(heard: String, actions: MutableList<String>, onStatus: (String) -> Unit): AgentResult {
        val messages = JSONArray()
        var lastRole = ""
        recentTurns().forEach { (r, t) ->
            val role = if (r == "user") "user" else "assistant"
            if (messages.length() == 0 && role != "user") return@forEach
            if (role == lastRole) return@forEach
            messages.put(JSONObject().put("role", role).put("content", t)); lastRole = role
        }
        if (lastRole == "user") messages.put(JSONObject().put("role", "assistant").put("content", "Ji Boss."))
        messages.put(JSONObject().put("role", "user").put("content", heard))
        val tools = AiProviders.claudeTools(toolDefs)
        repeat(7) {
            val resp = AiProviders.claude(
                JSONObject().put("model", AiProviders.CLAUDE_FAST).put("max_tokens", 2048)
                    .put("system", systemPrompt()).put("tools", tools).put("messages", messages)
            )
            val content = resp.optJSONArray("content") ?: JSONArray()
            messages.put(JSONObject().put("role", "assistant").put("content", content))
            val uses = (0 until content.length()).mapNotNull { content.optJSONObject(it) }.filter { it.optString("type") == "tool_use" }
            if (uses.isEmpty()) {
                val text = (0 until content.length()).joinToString("") {
                    val c = content.optJSONObject(it); if (c?.optString("type") == "text") c.optString("text") else ""
                }.trim()
                return AgentResult(text.ifBlank { "Ho gaya, Boss." }, actions, "Claude")
            }
            val results = JSONArray()
            for (u in uses) {
                val r = runTool(u.optString("name"), u.optJSONObject("input") ?: JSONObject(), actions, onStatus)
                results.put(JSONObject().put("type", "tool_result").put("tool_use_id", u.optString("id")).put("content", r))
            }
            messages.put(JSONObject().put("role", "user").put("content", results))
            onStatus("Soch raha hoon…")
        }
        return AgentResult("Ho gaya, Boss.", actions, "Claude")
    }

    // ---------------- instant commands ----------------

    private suspend fun executeQuick(q: QuickIntent): String = when (q) {
        is QuickIntent.OpenApp -> phone.openApp(q.app)
        is QuickIntent.Call -> phone.call(q.target)
        is QuickIntent.YouTube -> phone.youtube(q.query)
        is QuickIntent.Music -> phone.spotify(q.query)
        is QuickIntent.Media -> phone.media(q.command)
        is QuickIntent.Torch -> phone.flashlight(q.on)
        is QuickIntent.Volume -> phone.volume(q.direction)
        is QuickIntent.Alarm -> phone.setAlarm(q.hour, q.minute, "ULTRON")
        is QuickIntent.Timer -> phone.setTimer(q.seconds, "ULTRON")
        is QuickIntent.Navigate -> phone.navigate(q.place)
        is QuickIntent.Search -> phone.googleSearch(q.query)
        QuickIntent.Time -> "Boss, abhi " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date()) + " baj rahe hain."
        QuickIntent.Date -> "Boss, aaj " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Calendar.getInstance().time) + " hai."
        is QuickIntent.ReadNotifications -> notificationsSpoken(q.app)
    }

    private fun notificationsText(app: String): String {
        val items = NotificationStore.recent(context, app)
        if (items.isEmpty()) return "No recent ${if (app == "all") "notifications" else app} captured. (Notification access must be ON for ULTRON.)"
        return items.joinToString("\n") {
            val ago = ((System.currentTimeMillis() - it.time) / 60000).coerceAtLeast(0)
            "[${it.app.substringAfterLast('.')}, ${ago}m ago] ${it.title}: ${it.text}"
        }
    }

    private fun notificationsSpoken(app: String): String {
        val items = NotificationStore.recent(context, app, 5)
        if (items.isEmpty()) return "Boss, koi naya ${if (app == "gmail") "mail" else "message"} nahi mila. Agar aaya hai toh ULTRON ko Notification access dena hoga."
        val label = if (app == "gmail") "mails" else "messages"
        return "Boss, aapke latest $label: " + items.joinToString(". ") { "${it.title} — ${it.text.take(140)}" } + "."
    }

    // ---------------- pipelines ----------------

    private fun research(question: String): String =
        AiProviders.expert(
            "Research this thoroughly using up-to-date web information and give a clear, factual summary with key numbers and dates:\n$question",
            "research"
        ).second.ifBlank { "No research result." }

    private fun createPresentation(topic: String, count: Int, style: String, coverImage: Boolean): String {
        val facts = runCatching { research("Key facts, latest data and examples for a presentation about: $topic") }.getOrDefault("")
        val prompt = """
            Design a professional presentation about: $topic
            Use these researched facts where useful:
            $facts

            Return ONLY JSON: {"title": string, "subtitle": string, "slides": [{"title": string, "bullets": [string, ...]}]}
            Exactly $count content slides. 3-5 bullets each, max 14 words per bullet, specific (numbers, examples),
            correct grammar. Use the language the topic is written in (English by default).
        """.trimIndent()
        val raw = if (AiProviders.hasGemini()) AiProviders.geminiText(prompt, json = true)
        else AiProviders.expert(prompt, "writing").second
        val json = JSONObject(cleanJson(raw))
        val arr = json.optJSONArray("slides") ?: JSONArray()
        val slides = (0 until arr.length()).map { idx ->
            val o = arr.getJSONObject(idx)
            val bl = o.optJSONArray("bullets") ?: JSONArray()
            SlideSpec(o.optString("title"), (0 until bl.length()).map { bl.getString(it) })
        }
        if (slides.isEmpty()) return "ERROR: could not design slides"
        val title = json.optString("title", topic)
        val cover = if (coverImage && AiProviders.hasGemini()) runCatching {
            imageBytes("Cinematic, high-quality cover artwork for a presentation titled '$title'. No text, no letters. $style style, dramatic lighting.")
        }.getOrNull() else null
        val bytes = PptxBuilder.build(
            DeckSpec(title, json.optString("subtitle"), slides, style, cover?.first, cover?.second?.contains("png") ?: true)
        )
        val fileName = safeName(title) + ".pptx"
        val mime = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        val uri = phone.saveFile(bytes, fileName, mime)
        val opened = phone.openFile(uri, mime)
        return "Saved ${slides.size + 2} animated slides as Downloads/ULTRON/$fileName" +
            (if (cover != null) " with AI cover image" else "") +
            (if (opened) ", opened it." else ". Install PowerPoint or Google Slides to open it.")
    }

    private fun imageBytes(prompt: String): Pair<ByteArray, String> {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
        val resp = AiProviders.gemini(body, listOf("gemini-3.1-flash-image", "gemini-3.1-flash-lite-image", "gemini-2.5-flash-image"), fast = false)
        val parts = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException("no image returned")
        for (k in 0 until parts.length()) {
            val part = parts.optJSONObject(k) ?: continue
            val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data") ?: continue
            val data = inline.optString("data")
            if (data.isNotBlank()) {
                val mime = inline.optString("mimeType", inline.optString("mime_type", "image/png"))
                return Base64.decode(data, Base64.DEFAULT) to mime
            }
        }
        throw IllegalStateException("model returned no image (image generation may need billing on the Gemini key)")
    }

    private fun generateImage(prompt: String): String {
        val (bytes, mime) = imageBytes(prompt)
        val ext = if (mime.contains("png")) "png" else "jpg"
        val name = "ULTRON_${System.currentTimeMillis()}.$ext"
        val uri = phone.saveFile(bytes, name, mime, pictures = true)
        phone.openFile(uri, mime)
        return "Image saved to Pictures/ULTRON/$name and opened."
    }

    private fun buildApp(idea: String): String {
        val prompt = """
            Build this as ONE complete, self-contained HTML file with inline CSS and JavaScript
            (no external libraries, no network): $idea
            Requirements: mobile-first, touch friendly, beautiful modern dark futuristic UI, fully working logic,
            no placeholders, save data in localStorage if useful. Output ONLY the HTML, starting with <!DOCTYPE html>.
        """.trimIndent()
        val (who, raw) = AiProviders.expert(prompt, "coding", "You are a world-class senior front-end engineer.")
        var html = raw.trim()
        val start = html.indexOf("<!DOCTYPE", ignoreCase = true).takeIf { it >= 0 } ?: html.indexOf("<html", ignoreCase = true)
        if (start > 0) html = html.substring(start)
        html = html.substringBeforeLast("```").trim()
        if (!html.contains("<html", true)) return "ERROR: app code generation failed"
        val name = safeName(idea.take(40))
        MiniAppStore.save(context, name, html)
        context.startActivity(
            android.content.Intent(context, MiniAppActivity::class.java)
                .putExtra(MiniAppActivity.EXTRA_NAME, name)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        runCatching { phone.saveFile(html.toByteArray(), "$name.html", "text/html") }
        return "Built by $who and launched app '$name'. Saved in ULTRON > Apps and Downloads/ULTRON/$name.html."
    }

    private fun readWhatsApp(group: String, hours: Int, summarize: Boolean): String {
        val since = System.currentTimeMillis() - hours * 3_600_000L
        if (group.isBlank()) return com.example.jarvis.WhatsAppStore.groupsSummary(context, since)
        val tr = com.example.jarvis.WhatsAppStore.transcript(context, group, since, 120)
        if (tr.isBlank()) return "'$group' ke koi message pichhle $hours ghante mein capture nahi hue. Boss, ULTRON sirf wahi messages padh sakta hai jo notification mein aaye (group mute ho to nahi aate)."
        if (!summarize) return tr
        val (_, out) = AiProviders.expert(
            "Summarize this WhatsApp chat for Boss in natural Hinglish (Latin script). Give: 1) 3-6 key points of what was discussed, 2) any decisions or announcements, " +
                "3) tasks/questions directed at Boss or needing a reply, with who asked. Be concise, no markdown.\n\n$tr", "writing", "You summarize chats accurately; never invent messages."
        )
        return out
    }

    private fun launchMini(name: String) = context.startActivity(
        android.content.Intent(context, MiniAppActivity::class.java).putExtra(MiniAppActivity.EXTRA_NAME, name).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    /** Copies a bundled page into My Apps (optionally with a design injected) and opens it. */
    private fun openAsset(asset: String, name: String, design: String?): String {
        var html = context.assets.open(asset).bufferedReader().use { it.readText() }
        if (design != null) html = html.replaceFirst("<script>\n(function(){", "<script>window.__DESIGN__=$design;</script>\n<script>\n(function(){")
        MiniAppStore.save(context, name, html)
        launchMini(name)
        return "Opened '$name' (saved in ULTRON > Apps)."
    }

    private fun designPoster(idea: String, size: String): String {
        val dim = when (size.lowercase()) {
            "story", "reel" -> 1080 to 1920; "thumbnail", "youtube" -> 1280 to 720; "poster", "a4" -> 794 to 1123
            "banner" -> 1200 to 628; "logo" -> 500 to 500; else -> 1080 to 1080
        }
        val prompt = """
            Design a visually striking ${dim.first}x${dim.second} px graphic for: $idea
            Return ONLY JSON: {"w":${dim.first},"h":${dim.second},"bg":"#hex","bg2":"#hex or null","els":[...]}
            Each element: text -> {"type":"text","text":string,"x":n,"y":n,"w":n (box width),"size":n (font px),"font":"sans-serif|serif|monospace|Impact|cursive","color":"#hex","bold":bool,"italic":bool,"align":"left|center|right"}
            shapes -> {"type":"rect|circle|star","x":n,"y":n,"w":n,"h":n,"fill":"#hex","fill2":"#hex or omit","radius":n,"op":10-100}
            Use 6-10 elements: big bold headline, supporting line, call-to-action button (rect + text), decorative translucent circles. Keep all text inside the canvas, strong contrast, large type.
            Use the language of the request. Elements are drawn in order (first = back).
        """.trimIndent()
        val raw = if (AiProviders.hasGemini()) AiProviders.geminiText(prompt, json = true) else AiProviders.expert(prompt, "general").second
        val json = cleanJson(raw)
        JSONObject(json)  // validate
        return openAsset("design_editor.html", "Design_" + safeName(idea.take(24)), json.replace("</", "<\\/")) + " Edit karke ⬇ Save PNG dabaiye (Pictures/ULTRON)."
    }

    private fun createDocument(request: String, kind: String, research: Boolean): String {
        val k = kind.lowercase()
        if (k.startsWith("ex") || k.contains("sheet")) {
            val prompt = """
                Create the spreadsheet content for: $request
                Return ONLY JSON: {"title": string, "sheets": [{"name": string, "rows": [[string|number, ...], ...]}]}
                First row of each sheet = column headers. Use real formulas as strings starting with "=" (e.g. "=B2*C2", "=SUM(D2:D10)") for totals.
                Realistic, complete data (at least 8 rows unless asked otherwise).
            """.trimIndent()
            val raw = if (AiProviders.hasGemini()) AiProviders.geminiText(prompt, json = true) else AiProviders.expert(prompt, "general").second
            val j = JSONObject(cleanJson(raw))
            val arr = j.optJSONArray("sheets") ?: JSONArray()
            val sheets = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i); val rows = o.optJSONArray("rows") ?: JSONArray()
                OfficeBuilder.Sheet(o.optString("name", "Sheet${i + 1}"), (0 until rows.length()).map { r ->
                    val row = rows.optJSONArray(r) ?: JSONArray()
                    (0 until row.length()).map { c -> row.opt(c)?.toString().orEmpty().let { if (it == "null") "" else it } }
                })
            }
            if (sheets.isEmpty()) return "ERROR: could not build the sheet"
            val name = safeName(j.optString("title", request.take(30))) + ".xlsx"
            return saveAndOpen(OfficeBuilder.buildXlsx(sheets), name, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel sheet (${sheets.size} sheet)")
        }
        val facts = if (research) runCatching { research("Facts, data and examples for: $request") }.getOrDefault("") else ""
        val factsBlock = if (facts.isNotBlank()) "Use these researched facts:\n" + facts else ""
        val prompt = """
            Write a complete, professional document for: $request
            $factsBlock
            Format in simple Markdown ONLY: first line "# Title", then "## Section" headings, normal paragraphs, "- " bullets, "1. " numbered steps,
            and tables as | a | b | rows with a |---|---| separator when useful. Be thorough, specific and well-structured, correct grammar,
            in the language of the request (English by default). No code fences.
        """.trimIndent()
        val md = (if (AiProviders.hasGemini()) AiProviders.geminiText(prompt, fast = false) else AiProviders.expert(prompt, "writing").second)
            .trim().removePrefix("```markdown").removePrefix("```").removeSuffix("```").trim()
        val title = md.lineSequence().firstOrNull { it.startsWith("# ") }?.removePrefix("# ")?.trim() ?: request.take(40)
        val all = OfficeBuilder.parseMarkdown(md)
        val blocks = if ((all.firstOrNull() as? Block.Heading)?.level == 1) all.drop(1) else all
        val name = safeName(title)
        return if (k.contains("pdf"))
            saveAndOpen(PdfBuilder.build(title, blocks), "$name.pdf", "application/pdf", "PDF")
        else saveAndOpen(OfficeBuilder.buildDocx(title, blocks), "$name.docx",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Word document")
    }

    private fun saveAndOpen(bytes: ByteArray, name: String, mime: String, label: String): String {
        val uri = phone.saveFile(bytes, name, mime)
        val opened = phone.openFile(uri, mime)
        return "$label bana diya: Downloads/ULTRON/$name" + (if (opened) " (khol diya)." else ". Ise kholne ke liye Word/Excel/PDF viewer app chahiye.")
    }

    private fun codeAgent(task: String, filename: String): String {
        val (who, raw) = AiProviders.expert(
            "$task\nOutput ONLY the complete code for the file '$filename', no explanation.", "coding",
            "You are an expert software engineer (Open Code / Cline style)."
        )
        val t0 = raw.trim()
        val code = (if (t0.startsWith("```")) t0.substringAfter("\n", t0).substringBeforeLast("```") else t0).trim().ifBlank { t0 }
        val name = safeName(filename.substringBeforeLast('.')) + "." + filename.substringAfterLast('.', "txt").take(6)
        runCatching { phone.saveFile(code.toByteArray(), name, "application/octet-stream") }
        return "Code likha ($who) aur Downloads/ULTRON/$name mein save kiya. Shuruaat:\n" + code.take(500)
    }

    private fun cleanJson(raw: String): String {
        val t = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val s = t.indexOf('{'); val e = t.lastIndexOf('}')
        return if (s >= 0 && e > s) t.substring(s, e + 1) else t
    }

    private fun safeName(s: String): String =
        s.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(Regex("\\s+"), "_").take(50)
            .ifBlank { "ULTRON_${System.currentTimeMillis()}" }
}
