package com.example.agent

import com.example.data.ai.KeylessAi
import com.example.data.local.ApiKeys
import org.json.JSONObject

/**
 * ClaudeCore — ULTRON's built-in Claude-Code-style agent harness.
 *
 * Anthropic's Claude itself is proprietary (its weights and code are not public and cannot be
 * copied into any app), so this is the honest equivalent: the same agentic working style
 * Claude Code uses — read the task, plan, act with real tools, observe, check, finish —
 * implemented on top of whatever brain ULTRON has. It prefers the Boss's own Claude key when
 * one is pasted in Connect, and otherwise runs on the built-in keyless free lane (KeylessAi).
 *
 * The loop is deliberately model-agnostic: instead of native function-calling (which many free
 * models do not support), it speaks a strict JSON protocol and parses leniently, so any decent
 * model can drive it.
 */
object ClaudeCore {
    /** The agent stops after this many real tool steps and then must give its final answer. */
    private const val MAX_STEPS = 8

    /** Tools the agent may run by itself. Nothing that reaches other people is on the list. */
    val TOOLS = setOf(
        "research", "weather", "news", "search_notes", "save_note", "grammar_check",
        "paper_search", "code_agent", "run_code", "run_ev_simulation", "vault_search", "chat_history"
    )

    private fun toolHelp(): String = """
        research(question) — look a fact up on the real web, returns only what sources say, with links
        weather(city) — live weather + today's forecast (free Open-Meteo)
        news(topic) — latest news headlines (Google News)
        search_notes(query) — search the Boss's saved notes (empty query = latest notes)
        save_note(title, content, tags) — save a note into the markdown vault
        grammar_check(text) — fix grammar/spelling with LanguageTool
        paper_search(query) — search real academic papers (Crossref)
        code_agent(task, filename) — write code for a task and save it as a file
        run_code(code) — run short JavaScript safely on the phone and get the output
        run_ev_simulation(vehicle, cycle, changes) — real EV math instead of guessing
        vault_search(query) — meaning-search the Boss's knowledge vault
        chat_history(query) — look back at earlier conversations
    """.trimIndent()

    private fun systemPrompt(task: String, kind: String): String = """
        You are ClaudeCore, ULTRON's built-in agentic deep-task engine: a Claude-Code-style
        plan → act → observe → check loop serving the Boss on Android. Task kind: $kind.

        THE TASK:
        $task

        HOW YOU WORK:
        1. Think about what the task really needs. If one tool call would help (a fact to verify,
           notes to check, code to write), do it BEFORE answering.
        2. Reply with EXACTLY ONE JSON object and nothing else — no markdown fences, no prose:
           to use a tool now: {"action":{"tool":"<name>","args":{...}},"thought":"one short line why"}
           to finish:         {"answer":"<the complete final answer for the Boss>"}
        3. You will see the tool's real output as an OBSERVATION in the next message. Work from
           observations, never from guesses. Never invent a tool result. Never cite a source you
           were not given. If a tool fails, adapt or say so plainly.
        4. You have at most $MAX_STEPS tool steps. Do not repeat a call that already failed the
           same way. Finish as soon as the task is genuinely done, not when the answer is long.

        TOOLS YOU MAY CALL (nothing else):
        $toolHelp()

        LANGUAGE: answer in the Boss's language (Hindi, Hinglish or English, matching the task).
        Be precise and complete: the direct answer first, then the details that matter.
    """.trimIndent()

    /** Takes the model's reply and returns (action JSON, answer); null action = pure answer/fallback. */
    private fun parse(reply: String): Pair<JSONObject?, String> {
        val cleaned = reply
            .replace(Regex("(?s)```[a-zA-Z]*"), "")
            .replace("```", "")
            .trim()
        val json = runCatching { extractObject(cleaned) }.getOrNull()
        if (json != null) {
            val answer = json.optString("answer", "").trim()
            if (answer.isNotBlank()) return null to answer
            val action = json.optJSONObject("action")
            if (action != null && action.optString("tool").isNotBlank()) return action to ""
        }
        return null to cleaned
    }

    /** First balanced {...} block in the text (lenient: models add prose around the JSON). */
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
                    if (depth == 0) return JSONObject(text.substring(start, i + 1))
                }
            }
        }
        return null
    }

    /** One brain call: the Boss's real Claude key when present (top-tier Fable), else the keyless free lane. */
    private suspend fun brain(prompt: String, system: String, kind: String): Pair<String, String> {
        if (ApiKeys.isUsable(ApiKeys.claude)) {
            val text = runCatching { AiProviders.claudeText(prompt, system, top = true) }.getOrNull()
            if (!text.isNullOrBlank()) return "Claude (${AiProviders.CLAUDE_TOP})" to text
        }
        val text = KeylessAi.ask(prompt, system, kind = kind)
        return "Free AI (${KeylessAi.lastModelUsed.ifBlank { "keyless" }})" to text
    }

    /**
     * Runs the full loop and returns the final answer. [tool] executes one ULTRON tool and
     * returns its real output (UltronAgent passes its own guarded executor).
     */
    suspend fun run(
        task: String,
        kind: String,
        tool: suspend (name: String, args: JSONObject) -> String
    ): String {
        if (task.isBlank()) return "Boss, task khali hai — deep agent ko bataiye kya karna hai."
        val system = systemPrompt(task, kind)
        var transcript = ""
        for (step in 1..MAX_STEPS) {
            val ask = buildString {
                append(system)
                if (transcript.isNotBlank()) append("\n\nOBSERVATIONS SO FAR (real tool outputs):\n").append(transcript)
                append(if (transcript.isBlank()) "\n\nBegin." else "\n\nNext JSON object, or the final answer when done.")
            }
            val (_, reply) = brain(ask, "", kind)
            if (reply.isBlank()) return "Boss, deep agent ka brain jawab nahi de paya. Dobara try kariye."
            val (action, answer) = parse(reply)
            if (action == null) return answer
            val name = action.optString("tool")
            if (name !in TOOLS) {
                transcript += "- step $step: \"$name\" is not an allowed tool. Allowed: ${TOOLS.joinToString()}\n"
                continue
            }
            val args = action.optJSONObject("args") ?: JSONObject()
            val observation = runCatching { tool(name, args) }
                .getOrElse { "ERROR: ${it.message?.take(160)}" }
                .take(4000)
            transcript += "- step $step: $name($args)\n  OBSERVATION: $observation\n"
        }
        // Step budget used up: demand the finished answer from what was learned.
        val final = brain(
            "$system\n\nOBSERVATIONS SO FAR (real tool outputs):\n$transcript\n\n" +
                "The step budget is over. Reply now with ONLY {\"answer\":\"…\"} — the complete result from these observations.",
            "", kind
        ).second
        return final.ifBlank { "Boss, deep agent ne kaam poora nahi kar paya. Jo mila uska saara data chat history mein hai." }
    }
}
