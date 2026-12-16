package com.example.v6

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Step(val tool: String, val args: String, val done: Boolean, val result: String)

/** Duplicate protection for resumed tasks. No Android imports, so it is unit tested. */
object ResumeRules {
    private val readOnly = setOf(
        "research", "weather", "news", "search_notes", "read_gmail", "load_capsule", "list_reminders", "notification_summary",
        "self_check", "model_status", "browser_open", "vault_search", "chat_history", "resume_task", "paper_search",
        "read_image_text", "agency_status", "morning_digest", "free_tools_guide", "grammar_check", "run_code"
    )

    fun sameArgs(a: String, b: String) = a.filterNot { it.isWhitespace() }.lowercase() == b.filterNot { it.isWhitespace() }.lowercase()

    /** The earlier step that makes this call a repeat, or null when it is safe to run. */
    fun repeatOf(previous: List<Step>, tool: String, args: String): Step? =
        if (tool in readOnly) null else previous.firstOrNull { it.tool == tool && sameArgs(it.args, args) }
}

/**
 * Writes down each action before and after it runs. If Android kills ULTRON half way,
 * the finished steps are known and are not done twice.
 */
object TaskJournal {
    private fun prefs(c: Context) = c.getSharedPreferences("ultron_v6_journal", Context.MODE_PRIVATE)

    @Volatile private var guard: List<Step> = emptyList()

    private fun read(c: Context, key: String): JSONObject? = runCatching { JSONObject(prefs(c).getString(key, null)!!) }.getOrNull()

    private fun steps(o: JSONObject?): List<Step> {
        val a = o?.optJSONArray("steps") ?: return emptyList()
        return (0 until a.length()).map {
            val s = a.getJSONObject(it)
            Step(s.getString("tool"), s.getString("args"), s.getBoolean("done"), s.optString("result"))
        }
    }

    /** Called when a new request starts. A leftover current task was cut off, so keep it. */
    @Synchronized fun begin(c: Context, request: String) {
        guard = emptyList()
        val left = read(c, "current")
        val edit = prefs(c).edit()
        if (steps(left).isNotEmpty()) edit.putString("interrupted", left.toString())
        if (PrivateMode.isOn(c)) edit.remove("current")
        else edit.putString("current", JSONObject().put("request", request.take(500)).put("steps", JSONArray()).toString())
        edit.commit()
    }

    /** Returns the step number, or -1 when not recording. */
    @Synchronized fun starting(c: Context, tool: String, args: String): Int {
        val current = read(c, "current") ?: return -1
        val a = current.getJSONArray("steps")
        a.put(JSONObject().put("tool", tool).put("args", args.take(600)).put("done", false))
        prefs(c).edit().putString("current", current.toString()).commit()
        return a.length() - 1
    }

    @Synchronized fun finished(c: Context, index: Int, result: String) {
        val current = read(c, "current") ?: return
        val step = current.getJSONArray("steps").optJSONObject(index) ?: return
        step.put("done", true).put("result", result.take(400))
        prefs(c).edit().putString("current", current.toString()).commit()
    }

    /** The request ended normally. */
    @Synchronized fun end(c: Context) {
        val edit = prefs(c).edit().remove("current")
        if (guard.isNotEmpty()) edit.remove("interrupted")
        guard = emptyList()
        edit.apply()
    }

    fun blocked(tool: String, args: String): String? = ResumeRules.repeatOf(guard, tool, args.take(600))?.let {
        if (it.done) "Already done before the interruption, not repeated. Result then: ${it.result}"
        else "This was started before the interruption and may have happened. Not repeated: ask the Boss to check first."
    }

    fun interrupted(c: Context): String? {
        val o = read(c, "interrupted") ?: return null
        return "Unfinished task: \"${o.optString("request")}\"\n" + steps(o).joinToString("\n") {
            "- ${it.tool} ${it.args.take(120)}: " + if (it.done) "done (${it.result.take(120)})" else "started, outcome unknown"
        }
    }

    fun resume(c: Context): String {
        val report = interrupted(c) ?: return "There is no interrupted task."
        guard = steps(read(c, "interrupted"))
        return "$report\nContinue only what is still missing."
    }

    fun discard(c: Context) = prefs(c).edit().remove("interrupted").apply()
}
