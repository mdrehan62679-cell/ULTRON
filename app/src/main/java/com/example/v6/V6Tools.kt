package com.example.v6

import android.content.Context
import com.example.agent.PhoneActions
import com.example.agent.ToolDef
import com.example.agent.ToolParam
import com.example.data.local.UltronDatabase
import com.example.power.BatteryBrain
import com.example.power.PowerMode
import org.json.JSONObject

/** The V6 abilities, offered to ULTRON's brain as tools. */
object V6Tools {
    private fun s(n: String, d: String, req: Boolean = true) = ToolParam(n, "string", d, req)
    private fun i(n: String, d: String, req: Boolean = true) = ToolParam(n, "integer", d, req)
    private fun tool(name: String, desc: String, vararg params: ToolParam) = ToolDef(name, desc, params.toList())

    val defs: List<ToolDef> = listOf(
        tool("browser_open", "Open a web page (or search words) in ULTRON's background browser and read it.", s("url", "Address or search words")),
        tool("browser_click", "Click element number [n] of the current browser page.", i("n", "Element number")),
        tool("browser_type", "Type into field number [n]. Search fields are submitted.", i("n", "Element number"), s("text", "Text")),
        tool("laptop_run", "Run a shell command on the Boss's own Windows laptop (files, code, builds, tests). Held until the Boss approves.", s("command", "Exact command")),
        tool("save_capsule", "Save where a project or task stands, to resume later.", s("project", "Name"), s("task", "Current task", false),
            s("decisions", "Decisions", false), s("constraints", "Constraints", false), s("done", "Finished", false),
            s("pending", "Unfinished", false), s("next", "Next action", false)),
        tool("load_capsule", "Load saved work ('where did we stop', 'continue my project').", s("project", "Name, empty = latest", false)),
        tool("delete_capsule", "Delete saved work for a project.", s("project", "Name")),
        tool("export_memory", "Export remembered facts and saved work to a file."),
        tool("private_mode", "Turn private mode on or off (nothing remembered while on).", s("state", "on | off")),
        tool("save_routine", "Create or change a custom routine.", s("name", "Routine name"), s("steps", "What to do, in order")),
        tool("run_routine", "Run a routine such as study mode, interview mode, research mode, good morning, battery saver or a custom one.", s("name", "Routine name")),
        tool("delete_routine", "Delete a custom routine.", s("name", "Routine name")),
        tool("set_reminder", "Set a reminder. Give in_minutes, or hour and minute.", s("text", "What to remind"), i("in_minutes", "Minutes from now", false),
            i("hour", "0-23", false), i("minute", "0-59", false), s("repeat", "daily or none", false)),
        tool("list_reminders", "List reminders."),
        tool("delete_reminder", "Delete a reminder by its number.", i("id", "Reminder number")),
        tool("notification_summary", "Summarise notifications, urgent first."),
        tool("self_check", "Check permissions, network, wake word, keys and battery."),
        tool("set_power_mode", "Change the battery profile.", s("mode", "auto | ultra_eco | balanced | performance")),
        tool("free_model", "Ask one of the extra free AI models (second opinion, or when asked for a specific provider's free model).", s("prompt", "Full question")),
        tool("model_status", "Which AI providers and models are set up."),
        tool("test_models", "Time a few free models with a tiny prompt."),
        tool("browser_download", "Download an https file to Downloads/ULTRON when the Boss asks.", s("url", "Direct file address")),
        tool("open_voice_mode", "Open the hands-free continuous voice conversation screen."),
        tool("open_v6_hub", "Open the V6 Hub screen (models, health, routines, laptop, memory)."),
        tool("vault_add", "Save a note or piece of knowledge in the local vault.", s("title", "Short title"), s("text", "Content")),
        tool("vault_add_attached", "Save the text of the attached document in the local vault.", s("title", "Short title")),
        tool("vault_search", "Search the knowledge vault and bookmarks by meaning.", s("query", "What to find, empty = latest")),
        tool("vault_delete", "Delete a vault entry by its # number.", s("id", "Number")),
        tool("bookmark_chat", "Bookmark the recent conversation.", s("label", "Name", false)),
        tool("chat_history", "Look up past conversation ('what did we discuss yesterday').", i("days_ago", "0 today, 1 yesterday, -1 any day"), s("query", "Topic, may be empty", false)),
        tool("resume_task", "Continue a task that was cut off, without repeating finished steps."),
        tool("discard_task", "Forget the cut-off task."),
        tool("run_code", "Run JavaScript in an offline sandbox on the phone to calculate or test logic.", s("code", "JavaScript")),
        tool("paper_search", "Find real research papers with links.", s("query", "Topic")),
        tool("read_image_text", "Read the text in attached pictures on the phone (OCR)."),
        tool("browser_takeover", "Show the browser to the Boss for sign-in, CAPTCHA, payment or choosing a file to upload."),
        tool("edit_reminder", "Change a reminder's text or time.", i("id", "Reminder number"), s("text", "New text", false),
            i("in_minutes", "Minutes from now", false), i("hour", "0-23", false), i("minute", "0-59", false)),
        tool("pause_reminder", "Pause or resume a reminder.", i("id", "Reminder number"), s("state", "pause | resume")),
        tool("daily_briefing", "Schedule a daily briefing notification.", i("hour", "0-23"), i("minute", "0-59", false)),
        tool("mute_app_notifications", "Stop (or start again) reading one app's notifications.", s("app", "App or package word"), s("state", "mute | unmute"))
    )

    suspend fun execute(c: Context, phone: PhoneActions, facts: () -> List<String>, name: String, a: JSONObject): String? = when (name) {
        "browser_open" -> BrowserAgent.open(c, a.optString("url"))
        "browser_click" -> BrowserAgent.click(a.optInt("n", -1))
        "browser_type" -> BrowserAgent.type(a.optInt("n", -1), a.optString("text"))
        "laptop_run" -> LaptopLink.queue(c, a.optString("command"))
        "save_capsule" -> Capsules.save(c, a)
        "load_capsule" -> Capsules.load(c, a.optString("project"))
        "delete_capsule" -> Capsules.delete(c, a.optString("project"))
        "export_memory" -> {
            phone.saveFile(Capsules.export(c, facts()), "ultron_memory_export.json", "application/json")
            "Exported to Downloads/ULTRON/ultron_memory_export.json"
        }
        "private_mode" -> privateMode(c, a.optString("state").equals("on", true))
        "save_routine" -> Routines.save(c, a.optString("name"), a.optString("steps"))
        "run_routine" -> Routines.run(c, a.optString("name"))
        "delete_routine" -> Routines.delete(c, a.optString("name"))
        "set_reminder" -> Reminders.add(c, a.optString("text"), a.optInt("in_minutes", 0), a.optInt("hour", -1),
            a.optInt("minute", 0), a.optString("repeat").equals("daily", true))
        "list_reminders" -> Reminders.list(c)
        "delete_reminder" -> Reminders.delete(c, a.optInt("id", -1))
        "notification_summary" -> NotificationDigest.summary(c)
        "self_check" -> Diagnostics.report(c)
        "set_power_mode" -> PowerMode.entries.firstOrNull { it.name.equals(a.optString("mode"), true) }
            ?.let { BatteryBrain.setMode(c, it); "Battery profile set to ${it.label}." } ?: "Unknown battery mode."
        "free_model" -> ModelHub.ask(c, a.optString("prompt")).let { (who, answer) -> "[$who] $answer" }
        "model_status" -> ModelHub.status(c)
        "test_models" -> ModelHub.benchmark(c)
        "browser_download" -> Downloads.start(c, a.optString("url"))
        "open_voice_mode" -> {
            VoiceModeActivity.open(c)
            "Voice mode opened."
        }
        "open_v6_hub" -> {
            V6HubActivity.open(c, "Models")
            "V6 Hub opened."
        }
        "vault_add" -> Knowledge.add(c, "note", a.optString("title"), a.optString("text"))
        "vault_search" -> Knowledge.search(c, a.optString("query"))
        "vault_delete" -> a.optString("id").trim().removePrefix("#").toLongOrNull()?.let { Knowledge.delete(c, it) } ?: "Which number?"
        "bookmark_chat" -> Knowledge.bookmark(c, a.optString("label"))
        "chat_history" -> Knowledge.history(c, a.optInt("days_ago", -1), a.optString("query"))
        "resume_task" -> TaskJournal.resume(c)
        "discard_task" -> { TaskJournal.discard(c); "Forgotten." }
        "run_code" -> Sandbox.run(c, a.optString("code"))
        "paper_search" -> Research.papers(a.optString("query"))
        "browser_takeover" -> { BrowserActivity.open(c); "Browser opened for the Boss. Wait until he is done." }
        "edit_reminder" -> Reminders.edit(c, a.optInt("id", -1), a.optString("text"), a.optInt("in_minutes", 0),
            a.optInt("hour", -1), a.optInt("minute", 0))
        "pause_reminder" -> Reminders.pause(c, a.optInt("id", -1), !a.optString("state").equals("resume", true))
        "daily_briefing" -> Reminders.add(c, Reminders.BRIEFING, 0, a.optInt("hour", 8), a.optInt("minute", 0), true)
        "mute_app_notifications" -> MutedApps.set(c, a.optString("app"), !a.optString("state").equals("unmute", true))
        else -> null
    }

    suspend fun privateMode(c: Context, on: Boolean): String {
        if (on) {
            PrivateMode.start(c)
            return "Private mode on. I will not remember this chat."
        }
        val since = PrivateMode.since(c)
        if (since == 0L) return "Private mode was already off."
        UltronDatabase.getInstance(c).conversationDao().deleteSince(since)
        UltronDatabase.getInstance(c).taskHistoryDao().deleteSince(since)
        PrivateMode.end(c)
        return "Private mode off. The chat from that period is erased."
    }
}
