package com.example.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * ULTRON's long-term memory: one continuous conversation (shared by the app and the
 * floating assistant) plus durable facts about the Boss, both saved on the phone.
 */
class MemoryStore(context: Context) {
    private val dir = File(context.filesDir, "ultron_memory").apply { mkdirs() }
    private val historyFile = File(dir, "conversation.json")
    private val factsFile = File(dir, "facts.json")
    private val lock = Any()

    /** Plain-text turns: role = "user" | "assistant". */
    fun loadTurns(): MutableList<Pair<String, String>> = synchronized(lock) {
        runCatching {
            val arr = JSONArray(historyFile.readText())
            (0 until arr.length()).map { arr.getJSONObject(it).let { o -> o.getString("r") to o.getString("t") } }.toMutableList()
        }.getOrDefault(mutableListOf())
    }

    fun saveTurns(turns: List<Pair<String, String>>) = synchronized(lock) {
        val arr = JSONArray()
        turns.takeLast(60).forEach { (r, t) -> arr.put(JSONObject().put("r", r).put("t", t.take(4000))) }
        runCatching { historyFile.writeText(arr.toString()) }
    }

    fun facts(): List<String> = synchronized(lock) {
        runCatching {
            val arr = JSONArray(factsFile.readText())
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
    }

    fun addFact(fact: String): String = synchronized(lock) {
        val f = fact.trim()
        if (f.isEmpty()) return "nothing to remember"
        if (com.example.v6.Secrets.looksSensitive(f)) return "not saved: passwords, keys and card numbers are never remembered"
        val current = facts().toMutableList()
        if (current.any { it.equals(f, ignoreCase = true) }) return "already remembered"
        current += f
        val arr = JSONArray(); current.takeLast(200).forEach { arr.put(it) }
        runCatching { factsFile.writeText(arr.toString()) }
        "remembered"
    }

    fun forget(keyword: String): String = synchronized(lock) {
        val k = keyword.trim().lowercase()
        val current = facts()
        val kept = current.filterNot { it.lowercase().contains(k) }
        val arr = JSONArray(); kept.forEach { arr.put(it) }
        runCatching { factsFile.writeText(arr.toString()) }
        "forgot ${current.size - kept.size} item(s)"
    }

    fun clearConversation() = synchronized(lock) { historyFile.delete() }
}

/** Recent phone notifications (Gmail, WhatsApp, SMS…) so ULTRON can read them aloud. */
object NotificationStore {
    data class Item(val app: String, val title: String, val text: String, val time: Long)

    private val items = ArrayDeque<Item>()
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "ultron_memory/notifications.json").also { f ->
            f.parentFile?.mkdirs()
            runCatching {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    items.addLast(Item(o.getString("a"), o.getString("ti"), o.getString("tx"), o.getLong("t")))
                }
            }
        }
    }

    @Synchronized
    fun add(context: Context, item: Item) {
        init(context)
        if (items.any { it.app == item.app && it.title == item.title && it.text == item.text }) return
        items.addFirst(item)
        while (items.size > 80) items.removeLast()
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("a", it.app).put("ti", it.title).put("tx", it.text).put("t", it.time)) }
        runCatching { file?.writeText(arr.toString()) }
    }

    @Synchronized
    fun recent(context: Context, app: String, limit: Int = 8): List<Item> {
        init(context)
        val pkg = when (app.lowercase()) {
            "gmail", "mail", "email" -> "com.google.android.gm"
            "whatsapp" -> "com.whatsapp"
            "instagram" -> "com.instagram.android"
            "sms", "messages" -> "messaging"
            else -> ""
        }
        val muted = com.example.v6.MutedApps.all(context)
        return items.filter { item -> (pkg.isEmpty() || item.app.contains(pkg)) && muted.none { item.app.contains(it, true) } }.take(limit)
    }
}
