package com.example.data.ai

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "WebResearchEngine"

data class WebSource(
    val title: String,
    val url: String,
    val snippet: String
)

class WebResearchEngine {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    /**
     * Collects real live web sources from DuckDuckGo HTML and Wikipedia OpenSearch.
     * Never fabricates URLs or results.
     */
    suspend fun searchLiveWeb(query: String, maxResults: Int = 5): List<WebSource> =
        withContext(Dispatchers.IO) {
            val cleanQuery = query.trim()
            if (cleanQuery.isBlank()) return@withContext emptyList()

            val collected = mutableListOf<WebSource>()
            collected.addAll(searchDuckDuckGoHtml(cleanQuery, maxResults))

            if (collected.size < 3) {
                collected.addAll(searchWikipedia(cleanQuery, maxResults - collected.size))
            }

            collected
                .distinctBy { it.url }
                .take(maxResults)
        }

    private fun searchDuckDuckGoHtml(query: String, limit: Int): List<WebSource> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://html.duckduckgo.com/html/?q=$encoded")
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Motorola Edge) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36"
                )
                .header("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8")
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return emptyList()
                val html = res.body?.string().orEmpty()
                if (html.isBlank()) return emptyList()

                val titleLinkRegex = Regex(
                    """<a[^>]*class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                )
                val snippetRegex = Regex(
                    """<a[^>]*class="result__snippet"[^>]*>(.*?)</a>|<div[^>]*class="result__snippet"[^>]*>(.*?)</div>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                )

                val linkMatches = titleLinkRegex.findAll(html).toList()
                val snippetMatches = snippetRegex.findAll(html).toList()

                linkMatches.take(limit).mapIndexedNotNull { idx, match ->
                    val rawHref = match.groupValues[1]
                    val resolvedUrl = resolveDuckDuckGoUrl(rawHref)
                    val title = stripHtml(match.groupValues[2])
                    val rawSnippet = snippetMatches.getOrNull(idx)?.let { m ->
                        m.groupValues[1].ifBlank { m.groupValues[2] }
                    }.orEmpty()
                    val snippet = stripHtml(rawSnippet)
                    if (resolvedUrl.startsWith("http") && title.isNotBlank()) {
                        WebSource(title = title, url = resolvedUrl, snippet = snippet)
                    } else {
                        null
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "DuckDuckGo live search failed: ${e.localizedMessage}")
            emptyList()
        }
    }

    private fun searchWikipedia(query: String, limit: Int): List<WebSource> {
        if (limit <= 0) return emptyList()
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=$limit&namespace=0&format=json")
                .header("User-Agent", "UltronPersonalAssistant/1.0")
                .build()

            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return emptyList()
                val body = res.body?.string().orEmpty()
                val root = JSONArray(body)
                if (root.length() < 4) return emptyList()
                val titles = root.getJSONArray(1)
                val snippets = root.getJSONArray(2)
                val urls = root.getJSONArray(3)
                buildList {
                    for (i in 0 until titles.length()) {
                        val t = titles.optString(i)
                        val s = snippets.optString(i)
                        val u = urls.optString(i)
                        if (t.isNotBlank() && u.startsWith("http")) {
                            add(WebSource(title = t, url = u, snippet = s))
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Wikipedia search fallback failed: ${e.localizedMessage}")
            emptyList()
        }
    }

    private fun resolveDuckDuckGoUrl(href: String): String {
        val cleaned = href.replace("&amp;", "&")
        val uddgMatch = Regex("[?&]uddg=([^&]+)").find(cleaned)
        if (uddgMatch != null) {
            return runCatching { URLDecoder.decode(uddgMatch.groupValues[1], "UTF-8") }
                .getOrDefault(cleaned)
        }
        return if (cleaned.startsWith("//")) "https:$cleaned" else cleaned
    }

    private fun stripHtml(raw: String): String {
        return raw
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    companion object {
        fun serializeSources(sources: List<WebSource>): String {
            if (sources.isEmpty()) return ""
            val arr = JSONArray()
            sources.forEach { s ->
                arr.put(
                    JSONObject().apply {
                        put("title", s.title)
                        put("url", s.url)
                        put("snippet", s.snippet)
                    }
                )
            }
            return arr.toString()
        }

        fun deserializeSources(json: String): List<WebSource> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                (0 until arr.length()).mapNotNull { i ->
                    val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                    val url = obj.optString("url")
                    if (url.isBlank()) null else WebSource(
                        title = obj.optString("title", url),
                        url = url,
                        snippet = obj.optString("snippet", "")
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}
