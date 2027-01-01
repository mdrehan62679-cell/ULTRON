package com.example.v6

import com.example.agent.AiProviders
import com.example.data.local.BrainMode
import okhttp3.Request
import org.json.JSONObject

/** Research-paper lookup from the Crossref index: real records only, no key needed. */
object Research {
    fun papers(query: String): String {
        if (query.isBlank()) return "What topic?"
        if (BrainMode.offline) return "Offline mode is on."
        val url = "https://api.crossref.org/works?rows=6&select=title,author,issued,DOI,container-title&query=" +
            java.net.URLEncoder.encode(query, "UTF-8")
        return runCatching {
            AiProviders.http.newCall(Request.Builder().url(url).header("User-Agent", "ULTRON-assistant/6.2").build()).execute().use { r ->
                check(r.isSuccessful) { "HTTP ${r.code}" }
                val items = JSONObject(r.body?.string().orEmpty()).getJSONObject("message").getJSONArray("items")
                if (items.length() == 0) return@use "No papers found."
                "Records from Crossref (titles only were checked, not the content):\n" + (0 until items.length()).joinToString("\n") { i ->
                    val p = items.getJSONObject(i)
                    val author = p.optJSONArray("author")?.optJSONObject(0)?.optString("family").orEmpty()
                    val year = p.optJSONObject("issued")?.optJSONArray("date-parts")?.optJSONArray(0)?.optInt(0) ?: 0
                    "${i + 1}. ${p.optJSONArray("title")?.optString(0).orEmpty()} - $author" +
                        (if (year > 0) " ($year)" else "") + " ${p.optJSONArray("container-title")?.optString(0).orEmpty()}" +
                        " https://doi.org/${p.optString("DOI")}"
                }
            }
        }.getOrElse { "Paper search failed: ${it.message?.take(80)}" }
    }
}
