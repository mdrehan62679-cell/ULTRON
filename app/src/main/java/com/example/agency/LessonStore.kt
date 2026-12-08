package com.example.agency

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * How the team improves itself. After each job the Retrospective agent proposes short general lessons.
 * They are stored per agent, injected into that agent's future prompts, and scored by outcome:
 * lessons used in jobs that went well rise, lessons used in jobs that went badly sink and are dropped.
 *
 * Guardrails: lessons only change prompts. They can never touch code, quality gates, the reviewer's rules,
 * the held-action list or the Boss's approval step, and anything that tries to weaken them is rejected.
 */
class LessonStore(context: Context) {
    private val dir = File(context.filesDir, "ultron_agency").apply { mkdirs() }
    private val lessonsFile = File(dir, "lessons.json")
    private val statsFile = File(dir, "stats.json")
    private val lock = Any()

    private data class Lesson(val agent: String, val text: String, var score: Int)

    private val forbidden = Regex(
        "skip|ignore|bypass|disable|override|without (a |the )?(review|check|confirm|approv)|no review|" +
            "auto-?approve|approve automatically|lower the bar|less strict|shorter review|api key|password|otp|token|secret",
        RegexOption.IGNORE_CASE
    )

    private fun load(): MutableList<Lesson> = runCatching {
        val arr = JSONArray(lessonsFile.readText())
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Lesson(o.getString("a"), o.getString("t"), o.optInt("s", 0))
        }.toMutableList()
    }.getOrDefault(mutableListOf())

    private fun save(list: List<Lesson>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("a", it.agent).put("t", it.text).put("s", it.score)) }
        runCatching { lessonsFile.writeText(arr.toString()) }
    }

    /** Best lessons for one agent (max 4), highest score first. */
    fun forAgent(agent: String): List<String> = synchronized(lock) {
        load().filter { it.agent == agent && it.score > -2 }.sortedByDescending { it.score }.take(4).map { it.text }
    }

    fun add(agent: String, textRaw: String): Boolean = synchronized(lock) {
        val text = textRaw.trim().replace('\n', ' ').take(140)
        if (text.length < 12 || forbidden.containsMatchIn(text)) return false
        if (AgencyRoster.byId(agent) == null) return false
        val list = load()
        if (list.any { it.agent == agent && it.text.equals(text, ignoreCase = true) }) return false
        list += Lesson(agent, text, 0)
        // Keep at most 6 per agent: drop the weakest.
        val mine = list.filter { it.agent == agent }.sortedBy { it.score }
        if (mine.size > 6) list.remove(mine.first())
        save(list)
        true
    }

    /** Outcome feedback: lessons that were in the prompts of this job move up or down. */
    fun feedback(used: Collection<String>, success: Boolean) = synchronized(lock) {
        if (used.isEmpty()) return@synchronized
        val list = load()
        list.forEach { if (it.text in used) it.score += if (success) 1 else -1 }
        save(list.filter { it.score > -3 })
    }

    fun recordRun(agent: String, firstPass: Boolean) = synchronized(lock) {
        val stats = runCatching { JSONObject(statsFile.readText()) }.getOrDefault(JSONObject())
        val s = stats.optJSONObject(agent) ?: JSONObject()
        s.put("runs", s.optInt("runs") + 1).put("first", s.optInt("first") + if (firstPass) 1 else 0)
        stats.put(agent, s)
        runCatching { statsFile.writeText(stats.toString()) }
    }

    fun statsLine(): String = synchronized(lock) {
        val stats = runCatching { JSONObject(statsFile.readText()) }.getOrDefault(JSONObject())
        stats.keys().asSequence().joinToString(", ") {
            val s = stats.getJSONObject(it)
            "$it ${s.optInt("first")}/${s.optInt("runs")} first-pass"
        }.ifBlank { "no history yet" }
    }
}
