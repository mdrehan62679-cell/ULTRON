package com.example.v6

import android.content.Context
import com.example.agent.AiProviders
import com.example.data.local.ApiKeys
import com.example.data.local.UltronDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/** Ranking maths. No Android imports, so it is unit tested. */
object TextSearch {
    private fun grams(text: String): Map<String, Int> {
        val out = HashMap<String, Int>()
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }.forEach { word ->
            out.merge("w:$word", 3, Int::plus)
            val padded = " $word "
            for (i in 0..padded.length - 3) out.merge(padded.substring(i, i + 3), 1, Int::plus)
        }
        return out
    }

    /** 0..1 overlap of words and letter triples; works offline and tolerates spelling slips. */
    fun similarity(query: String, text: String): Double {
        val q = grams(query)
        val t = grams(text)
        if (q.isEmpty() || t.isEmpty()) return 0.0
        var found = 0.0
        var total = 0.0
        q.forEach { (g, n) ->
            total += n
            if (g in t) found += n
        }
        return found / total
    }

    fun cosine(a: List<Double>, b: List<Double>): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]
        }
        return if (na == 0.0 || nb == 0.0) 0.0 else dot / (sqrt(na) * sqrt(nb))
    }
}

/** The local knowledge vault: notes, documents and conversation bookmarks. */
object Knowledge {
    data class Entry(val id: Long, val kind: String, val title: String, val text: String, val at: Long, val vector: List<Double>)

    private const val MODEL = "gemini-embedding-001"

    private fun file(c: Context) = File(c.filesDir, "ultron_memory/vault.json").also { it.parentFile?.mkdirs() }

    @Synchronized fun all(c: Context): List<Entry> = runCatching {
        val a = JSONArray(file(c).readText())
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            val v = o.optJSONArray("v") ?: JSONArray()
            Entry(o.getLong("id"), o.getString("kind"), o.getString("title"), o.getString("text"), o.getLong("at"),
                List(v.length()) { i -> v.getDouble(i) })
        }
    }.getOrDefault(emptyList())

    @Synchronized private fun write(c: Context, entries: List<Entry>) {
        val a = JSONArray()
        entries.forEach {
            a.put(JSONObject().put("id", it.id).put("kind", it.kind).put("title", it.title).put("text", it.text)
                .put("at", it.at).put("v", JSONArray(it.vector)))
        }
        file(c).writeText(a.toString())
    }

    @Synchronized fun add(c: Context, kind: String, title: String, text: String): String {
        if (PrivateMode.isOn(c)) return "Private mode is on, so nothing was saved."
        val body = text.trim()
        if (body.isEmpty()) return "There is nothing to save."
        if (Secrets.looksSensitive(body) || Secrets.looksSensitive(title)) return "Not saved: it looks like it contains a password, key or card number."
        val now = System.currentTimeMillis()
        val entry = Entry(now, kind, title.trim().ifBlank { body.take(40) }, body.take(20_000), now, emptyList())
        write(c, listOf(entry) + all(c).take(499))
        return "Saved to your vault as \"${entry.title}\"."
    }

    @Synchronized fun delete(c: Context, id: Long): String {
        val items = all(c)
        val kept = items.filterNot { it.id == id }
        write(c, kept)
        return if (kept.size < items.size) "Deleted." else "No vault entry with that number."
    }

    private fun embed(text: String): List<Double> {
        val body = JSONObject().put("model", "models/$MODEL")
            .put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text.take(6000)))))
            .put("outputDimensionality", 256)
        val (code, raw) = AiProviders.post(
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:embedContent",
            mapOf("x-goog-api-key" to ApiKeys.gemini), body
        )
        check(code in 200..299) { "HTTP $code" }
        val values = JSONObject(raw).getJSONObject("embedding").getJSONArray("values")
        return List(values.length()) { values.getDouble(it) }
    }

    /** Meaning search with Gemini embeddings when possible, otherwise word matching on the phone. */
    fun search(c: Context, query: String, limit: Int = 5): String {
        var items = all(c)
        if (items.isEmpty()) return "The vault is empty."
        if (query.isBlank()) return items.take(limit).joinToString("\n\n", transform = ::describe)
        var method = "word match"
        var scored: List<Pair<Entry, Double>> = emptyList()
        if (!ApiKeys.offline && !PrivateMode.isOn(c) && ApiKeys.isUsable(ApiKeys.gemini)) {
            runCatching {
                val q = embed(query)
                var budget = 40
                items = items.map { e ->
                    if (e.vector.isEmpty() && budget-- > 0) e.copy(vector = embed(e.title + "\n" + e.text)) else e
                }
                write(c, items)
                scored = items.filter { it.vector.isNotEmpty() }.map { it to TextSearch.cosine(q, it.vector) }.filter { it.second > 0.45 }
                method = "meaning search"
            }
        }
        if (method == "word match") {
            scored = items.map { it to TextSearch.similarity(query, it.title + " " + it.text) }.filter { it.second > 0.2 }
        }
        val best = scored.sortedByDescending { it.second }.take(limit)
        if (best.isEmpty()) return "Nothing in the vault matches ($method)."
        return "Vault results ($method):\n" + best.joinToString("\n\n") { describe(it.first) }
    }

    private fun date(at: Long) = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(at))

    fun describe(e: Entry) = "#${e.id} [${e.kind}] ${e.title} (${date(e.at)})\n${e.text.take(700)}"

    suspend fun bookmark(c: Context, label: String): String {
        val recent = UltronDatabase.getInstance(c).conversationDao().getRecent(6).reversed()
        if (recent.isEmpty()) return "There is no conversation to bookmark yet."
        val text = recent.joinToString("\n") { (if (it.role == "user") "Boss: " else "ULTRON: ") + it.content.take(600) }
        return add(c, "bookmark", label.ifBlank { "Bookmark" }, text)
    }

    /** "What did we discuss yesterday?" [daysAgo] 0 is today; -1 searches everything. */
    suspend fun history(c: Context, daysAgo: Int, query: String): String {
        val day = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val from: Long
        val to: Long
        if (daysAgo < 0) {
            from = 0L; to = Long.MAX_VALUE
        } else {
            day.add(Calendar.DAY_OF_YEAR, -daysAgo)
            from = day.timeInMillis
            day.add(Calendar.DAY_OF_YEAR, 1)
            to = day.timeInMillis
        }
        var messages = UltronDatabase.getInstance(c).conversationDao().between(from, to)
        if (query.isNotBlank()) {
            messages = messages.map { it to TextSearch.similarity(query, it.content) }.filter { it.second > 0.3 }
                .sortedByDescending { it.second }.take(12).map { it.first }.sortedBy { it.timestamp }
        } else messages = messages.takeLast(30)
        if (messages.isEmpty()) return "No saved conversation found for that."
        return messages.joinToString("\n") { "${date(it.timestamp)} ${if (it.role == "user") "Boss" else "ULTRON"}: ${it.content.take(300)}" }
    }
}

/** The attachment note without the "not readable" line, for storing documents. */
fun readableOrEmpty(note: String): String = note.substringBefore("\n\n(Attached but not readable").trim()
