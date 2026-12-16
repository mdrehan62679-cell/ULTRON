package com.example.v6

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.agent.NotificationStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun store(c: Context) = c.getSharedPreferences("ultron_v6_personal", Context.MODE_PRIVATE)

private fun read(c: Context, key: String): MutableList<JSONObject> = runCatching {
    val a = JSONArray(store(c).getString(key, "[]"))
    MutableList(a.length()) { a.getJSONObject(it) }
}.getOrDefault(mutableListOf())

private fun write(c: Context, key: String, items: List<JSONObject>) {
    store(c).edit().putString(key, JSONArray(items).toString()).apply()
}

/** While on, nothing new goes into memory; the chat written meanwhile is erased when it ends. */
object PrivateMode {
    fun since(c: Context): Long = store(c).getLong("private_since", 0L)
    fun isOn(c: Context) = since(c) > 0
    fun start(c: Context) {
        if (!isOn(c)) store(c).edit().putLong("private_since", System.currentTimeMillis()).apply()
    }
    fun end(c: Context) = store(c).edit().remove("private_since").apply()
}

/** A saved snapshot of a piece of work, so it can be resumed later. */
object Capsules {
    private const val KEY = "capsules"
    private val fields = listOf("task", "decisions", "constraints", "done", "pending", "next")

    @Synchronized fun save(c: Context, values: JSONObject): String {
        if (PrivateMode.isOn(c)) return "Private mode is on, so nothing was saved."
        val project = values.optString("project").trim().ifBlank { "general" }
        if (Secrets.looksSensitive(values.toString())) return "Not saved: it looks like it contains a password, key or card number."
        val items = read(c, KEY)
        val old = items.firstOrNull { it.optString("project").equals(project, true) }
        val entry = JSONObject().put("project", project).put("at", System.currentTimeMillis())
        fields.forEach { f -> entry.put(f, values.optString(f).ifBlank { old?.optString(f).orEmpty() }) }
        items.remove(old)
        items.add(0, entry)
        write(c, KEY, items.take(50))
        return "Saved where we are on '$project'."
    }

    private fun describe(o: JSONObject): String {
        val date = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(o.optLong("at")))
        return "Project: ${o.optString("project")} (saved $date)\n" +
            fields.filter { o.optString(it).isNotBlank() }.joinToString("\n") { "$it: ${o.optString(it)}" }
    }

    fun load(c: Context, project: String): String {
        val items = read(c, KEY)
        val hit = if (project.isBlank()) items.firstOrNull()
        else items.firstOrNull { it.optString("project").contains(project.trim(), true) }
        return hit?.let(::describe) ?: "No saved work found."
    }

    fun list(c: Context): List<String> = read(c, KEY).map(::describe)

    fun delete(c: Context, project: String): String {
        val items = read(c, KEY)
        val kept = items.filterNot { it.optString("project").equals(project.trim(), true) }
        write(c, KEY, kept)
        return "Deleted ${items.size - kept.size} saved item(s)."
    }

    /** One line for the system prompt. */
    fun headline(c: Context): String = read(c, KEY).firstOrNull()
        ?.let { "Last saved work: ${it.optString("project")}; next step: ${it.optString("next").ifBlank { "not noted" }}." }
        .orEmpty()

    fun export(c: Context, facts: List<String>): ByteArray =
        JSONObject().put("facts", JSONArray(facts)).put("saved_work", JSONArray(read(c, KEY)))
            .toString(2).toByteArray()
}

/** Named routines: built-in ones plus the Boss's own. */
object Routines {
    private const val KEY = "routines"

    val builtIn = linkedMapOf(
        "study mode" to "Use search_notes to load study notes. Then quiz the Boss one question at a time and correct each answer. Offer open_settings target=sound to reduce distractions.",
        "interview mode" to "Use search_notes for interview material. Ask one interview question at a time, wait for the answer, score it out of 10 and correct it.",
        "research mode" to "Ask for the topic if missing. Use research, compare sources, mark what is fact and what is estimate, then offer create_pdf.",
        "good morning" to "Call morning_digest, then list_reminders, and give one short briefing.",
        "battery saver" to "Call set_power_mode mode=ultra_eco.",
        "coding mode" to "Act as a coding partner: load_capsule for the project, write and review code, and use laptop_run to build and test it.",
        "engineering mode" to "Act as an electrical, electronics and EV engineering mentor. Use research and the simulation tools, state assumptions and units.",
        "daily mode" to "Call list_reminders and notification_summary, then ask what the Boss wants to get done."
    )

    fun custom(c: Context): Map<String, String> = read(c, KEY).associate { it.optString("name") to it.optString("steps") }

    fun save(c: Context, name: String, steps: String): String {
        val n = name.trim().lowercase()
        if (n.isBlank() || steps.isBlank()) return "A routine needs a name and steps."
        if (Secrets.looksSensitive(steps)) return "Not saved: it looks like it contains a password or key."
        val items = read(c, KEY).filterNot { it.optString("name") == n }
        write(c, KEY, items + JSONObject().put("name", n).put("steps", steps.trim()))
        return "Routine '$n' saved."
    }

    fun delete(c: Context, name: String): String {
        val items = read(c, KEY)
        val kept = items.filterNot { it.optString("name") == name.trim().lowercase() }
        write(c, KEY, kept)
        return if (kept.size < items.size) "Routine deleted." else "No custom routine by that name."
    }

    fun run(c: Context, name: String): String {
        val n = name.trim().lowercase()
        val steps = custom(c)[n] ?: builtIn[n] ?: builtIn[("$n mode")]
            ?: return "No routine '$n'. Available: " + (builtIn.keys + custom(c).keys).joinToString()
        return "Carry out this routine now with your tools, in order: $steps"
    }
}

/** Reminders that survive restarts. Android may deliver them a few minutes late to save battery. */
object Reminders {
    private const val KEY = "reminders"
    const val ACTION = "com.example.v6.REMINDER"
    const val BRIEFING = "Daily briefing"
    private const val DAY = 24 * 60 * 60_000L

    private fun pending(c: Context, id: Int) = PendingIntent.getBroadcast(
        c, id, Intent(c, ReminderReceiver::class.java).setAction(ACTION).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun schedule(c: Context, o: JSONObject) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, o.getLong("at"), pending(c, o.getInt("id")))
    }

    private fun time(at: Long) = SimpleDateFormat("EEE d MMM, h:mm a", Locale.ENGLISH).format(Date(at))

    @Synchronized fun add(c: Context, text: String, inMinutes: Int, hour: Int, minute: Int, daily: Boolean): String {
        if (text.isBlank()) return "What should I remind you about?"
        val at = if (inMinutes > 0) System.currentTimeMillis() + inMinutes * 60_000L
        else if (hour in 0..23 && minute in 0..59) Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        else return "I need either minutes from now or a time."
        val items = read(c, KEY)
        if (items.any { it.optString("text").equals(text.trim(), true) && kotlin.math.abs(it.optLong("at") - at) < 60_000 }) {
            return "That reminder already exists."
        }
        val o = JSONObject().put("id", (items.maxOfOrNull { it.optInt("id") } ?: 5000) + 1)
            .put("text", text.trim()).put("at", at).put("daily", daily)
        write(c, KEY, items + o)
        schedule(c, o)
        return "Reminder set for ${time(at)}${if (daily) ", every day" else ""}."
    }

    @Synchronized fun edit(c: Context, id: Int, text: String, inMinutes: Int, hour: Int, minute: Int): String {
        val items = read(c, KEY)
        val o = items.firstOrNull { it.optInt("id") == id } ?: return "No reminder with that number."
        if (text.isNotBlank()) o.put("text", text.trim())
        if (inMinutes > 0) o.put("at", System.currentTimeMillis() + inMinutes * 60_000L)
        else if (hour in 0..23 && minute in 0..59) o.put("at", Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis)
        write(c, KEY, items)
        if (!o.optBoolean("paused")) schedule(c, o)
        return "Reminder updated."
    }

    @Synchronized fun pause(c: Context, id: Int, paused: Boolean): String {
        val items = read(c, KEY)
        val o = items.firstOrNull { it.optInt("id") == id } ?: return "No reminder with that number."
        o.put("paused", paused)
        if (paused) (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, id))
        else {
            var at = o.optLong("at")
            if (o.optBoolean("daily")) while (at <= System.currentTimeMillis()) at += DAY
            o.put("at", at)
            schedule(c, o)
        }
        write(c, KEY, items)
        return if (paused) "Reminder paused." else "Reminder resumed."
    }

    fun list(c: Context): String = read(c, KEY).sortedBy { it.optLong("at") }.joinToString("\n") {
        "#${it.optInt("id")}${if (it.optBoolean("paused")) " (paused)" else ""} ${time(it.optLong("at"))}${if (it.optBoolean("daily")) " (daily)" else ""}: ${it.optString("text")}"
    }.ifBlank { "No reminders." }

    @Synchronized fun delete(c: Context, id: Int): String {
        val items = read(c, KEY)
        val kept = items.filterNot { it.optInt("id") == id }
        write(c, KEY, kept)
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, id))
        return if (kept.size < items.size) "Reminder deleted." else "No reminder with that number."
    }

    /** After a reboot: alarms are gone, so set them again. Overdue ones fire right away, once. */
    fun restore(c: Context) = read(c, KEY).filterNot { it.optBoolean("paused") }.forEach { schedule(c, it) }

    @Synchronized fun fire(c: Context, id: Int) {
        val items = read(c, KEY)
        val o = items.firstOrNull { it.optInt("id") == id } ?: return
        if (o.optBoolean("paused")) return
        val text = o.optString("text")
        notify(c, id, if (text != BRIEFING) text else "Reminders:\n" + list(c) + "\n\n" + NotificationDigest.summary(c).take(1500))
        if (o.optBoolean("daily")) {
            var next = o.optLong("at")
            while (next <= System.currentTimeMillis()) next += DAY
            o.put("at", next)
            write(c, KEY, items)
            schedule(c, o)
        } else write(c, KEY, items - o)
    }

    private fun notify(c: Context, id: Int, text: String) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("ultron_reminders", "ULTRON Reminders", NotificationManager.IMPORTANCE_HIGH))
        }
        runCatching {
            nm.notify(
                id, NotificationCompat.Builder(c, "ultron_reminders").setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle("ULTRON reminder").setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).build()
            )
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                Reminders.restore(app)
                val pending = goAsync()
                Thread {
                    val wanted = runCatching {
                        kotlinx.coroutines.runBlocking {
                            com.example.data.local.UltronPreferencesRepository(app).settingsFlow.first().backgroundVoiceEnabled
                        }
                    }.getOrDefault(false)
                    if (wanted) BootNotice.show(app)
                    pending.finish()
                }.start()
            }
            Reminders.ACTION -> Reminders.fire(app, intent.getIntExtra("id", -1))
        }
    }
}

/** Apps whose notifications ULTRON leaves alone. */
object MutedApps {
    fun all(c: Context): Set<String> = store(c).getStringSet("muted_apps", emptySet()).orEmpty()

    fun set(c: Context, app: String, muted: Boolean): String {
        val name = app.trim().lowercase()
        if (name.length < 3) return "Which app?"
        val next = if (muted) all(c) + name else all(c) - name
        store(c).edit().putStringSet("muted_apps", next).apply()
        return if (muted) "I will ignore notifications from $name." else "I will read $name again."
    }
}

object NotificationDigest {
    /** Urgent first, then grouped by app. One-time codes are hidden. */
    fun summary(c: Context): String {
        val items = NotificationStore.recent(c, "all", 40)
        if (items.isEmpty()) return "No captured notifications. (Notification access must be on for ULTRON.)"
        fun line(i: NotificationStore.Item) = NotificationRules.mask("${i.title}: ${i.text}".take(160))
        val (urgent, rest) = items.partition { NotificationRules.isUrgent(it.title + " " + it.text) }
        val out = StringBuilder()
        if (urgent.isNotEmpty()) out.append("URGENT\n").append(urgent.take(6).joinToString("\n") { "- " + line(it) }).append('\n')
        rest.groupBy { it.app.substringAfterLast('.') }.forEach { (app, list) ->
            out.append("$app (${list.size}): ").append(list.take(3).joinToString("; ") { line(it) }).append('\n')
        }
        return out.toString().trim()
    }
}
