package com.example.jarvis

import android.app.Notification
import android.content.Context
import android.os.Bundle
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * WhatsApp group/chat reader. WhatsApp has no public API, so ULTRON reads the messages WhatsApp shows
 * in notifications (needs Notification Access) and keeps its own log of them — up to 3000 messages.
 */
object WhatsAppStore {
    data class Msg(val chat: String, val sender: String, val text: String, val time: Long, val group: Boolean)

    private val items = ArrayList<Msg>()
    private var file: File? = null
    private const val MAX = 3000

    @Synchronized
    private fun init(c: Context) {
        if (file != null) return
        file = File(c.filesDir, "ultron_memory/whatsapp.json").also { f ->
            f.parentFile?.mkdirs()
            runCatching {
                val a = JSONArray(f.readText())
                for (i in 0 until a.length()) a.getJSONObject(i).let {
                    items += Msg(it.getString("c"), it.getString("s"), it.getString("x"), it.getLong("t"), it.optBoolean("g"))
                }
            }
        }
    }

    @Synchronized
    private fun save() {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("c", it.chat).put("s", it.sender).put("x", it.text).put("t", it.time).put("g", it.group)) }
        runCatching { file?.writeText(a.toString()) }
    }

    /** Called by the notification listener for every posted notification. */
    @Suppress("DEPRECATION")
    fun capture(c: Context, sbn: StatusBarNotification) {
        if (sbn.packageName != "com.whatsapp" && sbn.packageName != "com.whatsapp.w4b") return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        init(c)
        val ex = sbn.notification.extras ?: return
        val title = ex.getCharSequence("android.title")?.toString().orEmpty().trim()
        val conv = ex.getCharSequence("android.conversationTitle")?.toString()?.trim().orEmpty()
        val chat = conv.ifBlank { title }
        if (chat.isBlank() || chat == "WhatsApp") return
        val found = mutableListOf<Msg>()
        val arr = ex.getParcelableArray("android.messages")
        if (arr != null && arr.isNotEmpty()) {
            for (p in arr) {
                val b = p as? Bundle ?: continue
                val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
                if (text.isEmpty()) continue
                val sender = b.getCharSequence("sender")?.toString()
                    ?: b.getBundle("sender_person")?.getCharSequence("name")?.toString() ?: chat
                found += Msg(chat, sender.trim(), text, b.getLong("time", sbn.postTime), conv.isNotBlank())
            }
        } else {
            val text = (ex.getCharSequence("android.bigText") ?: ex.getCharSequence("android.text"))?.toString()?.trim().orEmpty()
            if (text.isEmpty() || Regex("^\\d+ (new )?messages?").containsMatchIn(text)) return
            val m = Regex("^([^:\\n]{1,40}): (.+)$", RegexOption.DOT_MATCHES_ALL).find(text)
            found += if (m != null && conv.isBlank()) Msg(chat, m.groupValues[1], m.groupValues[2], sbn.postTime, true)
            else Msg(chat, if (conv.isNotBlank()) "?" else chat, text, sbn.postTime, conv.isNotBlank())
        }
        var changed = false
        synchronized(this) {
            for (m in found) {
                if (items.any { it.chat == m.chat && it.sender == m.sender && it.text == m.text && Math.abs(it.time - m.time) < 120_000 }) continue
                items += m; changed = true
            }
            if (changed) {
                items.sortBy { it.time }
                while (items.size > MAX) items.removeAt(0)
                save()
            }
        }
    }

    @Synchronized
    fun groupsSummary(c: Context, sinceMs: Long): String {
        init(c)
        val by = items.filter { it.time >= sinceMs }.groupBy { it.chat }
        if (by.isEmpty()) return "Is samay mein koi WhatsApp message ULTRON ne capture nahi kiya. (Notification Access ON hona chahiye aur group mute nahi hona chahiye.)"
        return by.entries.sortedByDescending { it.value.size }.take(15).joinToString("\n") { (chat, l) ->
            "• $chat (${if (l.any { it.group }) "group" else "chat"}): ${l.size} messages, last ${l.last().sender}: ${l.last().text.take(80)}"
        }
    }

    @Synchronized
    fun transcript(c: Context, chatQuery: String, sinceMs: Long, limit: Int): String {
        init(c)
        val q = chatQuery.trim().lowercase()
        val sel = items.filter { it.time >= sinceMs && it.chat.lowercase().contains(q) }
        if (sel.isEmpty()) return ""
        val fmt = SimpleDateFormat("d MMM HH:mm", Locale.ENGLISH)
        val chats = sel.map { it.chat }.distinct()
        return sel.takeLast(limit).joinToString("\n") { "[${fmt.format(Date(it.time))}] ${if (chats.size > 1) it.chat + " | " else ""}${it.sender}: ${it.text}" }
    }
}
