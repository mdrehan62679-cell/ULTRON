package com.example.jarvis

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.agent.AiProviders
import com.example.agent.PhoneActions
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Free tools ULTRON uses (no paid APIs): Open-Meteo weather, Google News RSS, Gmail (IMAP),
 * LanguageTool grammar, Obsidian-style markdown vault, n8n webhooks, OpenJarvis-style skills,
 * morning digest, and launchers for free web AI tools.
 */
object FreeTools {

    private fun get(url: String): String {
        val r = Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 ULTRON").build()
        AiProviders.http.newCall(r).execute().use { return it.body?.string().orEmpty() }
    }

    // ---------------- weather (open-meteo, no key) ----------------

    private fun wmo(code: Int) = when (code) {
        0 -> "saaf aasman"; 1, 2 -> "halke baadal"; 3 -> "badal chhaye"; 45, 48 -> "kohra"
        in 51..57 -> "bauchhar"; in 61..67 -> "baarish"; in 71..77 -> "barf"; in 80..82 -> "tez baarish ki phuhaar"
        in 95..99 -> "toofan aur bijli"; else -> "mausam badalta hua"
    }

    fun weather(city: String): String {
        val g = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=1&name=${Uri.encode(city)}"))
        val r = g.optJSONArray("results")?.optJSONObject(0) ?: return "'$city' shahar nahi mila."
        val lat = r.getDouble("latitude"); val lon = r.getDouble("longitude")
        val w = JSONObject(
            get(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
                    "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=2"
            )
        )
        val c = w.getJSONObject("current")
        val d = w.getJSONObject("daily")
        return "${r.optString("name", city)}: abhi ${c.getDouble("temperature_2m").toInt()}°C (feels ${c.getDouble("apparent_temperature").toInt()}°C), " +
            "${wmo(c.optInt("weather_code"))}, humidity ${c.optInt("relative_humidity_2m")}%, hawa ${c.optDouble("wind_speed_10m").toInt()} km/h. " +
            "Aaj max ${d.getJSONArray("temperature_2m_max").getDouble(0).toInt()}°C, min ${d.getJSONArray("temperature_2m_min").getDouble(0).toInt()}°C, " +
            "baarish ka chance ${d.getJSONArray("precipitation_probability_max").optInt(0)}%."
    }

    // ---------------- news (Google News RSS, no key) ----------------

    fun news(topic: String, limit: Int = 6): String {
        val q = Uri.encode(topic.ifBlank { "India" })
        val xml = get("https://news.google.com/rss/search?q=$q&hl=en-IN&gl=IN&ceid=IN:en")
        val titles = Regex("<item>.*?<title>(?:<!\\[CDATA\\[)?(.*?)(?:\\]\\]>)?</title>", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml).map {
                it.groupValues[1].replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()
            }.take(limit).toList()
        return if (titles.isEmpty()) "'$topic' par abhi koi khabar nahi mili."
        else titles.mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n")
    }

    // ---------------- Gmail via IMAP (free, app password) ----------------

    fun gmail(context: Context, unreadOnly: Boolean, limit: Int, query: String): String {
        val p = JarvisPrefs(context)
        if (p.gmailAddress.isBlank() || p.gmailAppPassword.isBlank())
            return "Boss, Gmail connect nahi hai. ULTRON → Hub mein Gmail address aur App Password daaliye."
        val mails = ImapClient().session(p.gmailAddress, p.gmailAppPassword) { latest(limit.coerceIn(1, 15), unreadOnly, query) }
        if (mails.isEmpty()) return if (unreadOnly) "Koi unread email nahi hai." else "Koi email nahi mila."
        return mails.mapIndexed { i, m ->
            "${i + 1}. ${if (m.unread) "[unread] " else ""}From: ${m.from.take(60)} | Subject: ${m.subject.take(100)} | ${m.snippet.take(160)}"
        }.joinToString("\n")
    }

    // ---------------- LanguageTool grammar (free public API) ----------------

    fun grammar(text: String): String {
        val body = FormBody.Builder().add("text", text.take(8000)).add("language", "auto").build()
        val req = Request.Builder().url("https://api.languagetool.org/v2/check").post(body).build()
        val raw = AiProviders.http.newCall(req).execute().use { it.body?.string().orEmpty() }
        val matches = JSONObject(raw).optJSONArray("matches") ?: JSONArray()
        if (matches.length() == 0) return "Koi grammar ya spelling galti nahi mili.\nText: $text"
        val edits = (0 until matches.length()).mapNotNull {
            val m = matches.getJSONObject(it)
            val rep = m.optJSONArray("replacements")?.optJSONObject(0)?.optString("value")
            if (rep == null) null else Triple(m.getInt("offset"), m.getInt("length"), rep)
        }.sortedByDescending { it.first }
        val sb = StringBuilder(text.take(8000))
        var last = Int.MAX_VALUE
        for ((o, l, r) in edits) { if (o + l <= last && o + l <= sb.length) { sb.replace(o, o + l, r); last = o } }
        return "${matches.length()} galtiyan mili. Sahi text:\n$sb"
    }

    // ---------------- Obsidian-style notes vault ----------------

    private fun vault(c: Context) = File(c.filesDir, "vault").apply { mkdirs() }
    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(Regex("\\s+"), " ").take(60).ifBlank { "Note" }

    fun saveNote(c: Context, title: String, content: String, tags: String = ""): String {
        val name = safe(title)
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH).format(Date())
        val tagList = tags.split(',', ' ').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.joinToString(", ")
        val md = "---\ntags: [$tagList]\ncreated: $date\n---\n\n# $title\n\n$content\n"
        File(vault(c), "$name.md").writeText(md)
        runCatching { PhoneActions(c).saveFile(md.toByteArray(), "$name.md", "application/octet-stream") }
        return "Note '$name' save ho gaya (Obsidian format). Copy: Downloads/ULTRON/$name.md — Obsidian app mein vault ke andar daal sakte hain."
    }

    fun searchNotes(c: Context, query: String): String {
        val files = vault(c).listFiles { f -> f.extension == "md" }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (files.isEmpty()) return "Abhi koi note save nahi hai."
        val q = query.trim()
        val hits = files.filter { q.isBlank() || it.nameWithoutExtension.contains(q, true) || it.readText().contains(q, true) }.take(6)
        if (hits.isEmpty()) return "'$q' wala koi note nahi mila."
        return hits.joinToString("\n---\n") { "# ${it.nameWithoutExtension}\n" + it.readText().substringAfter("---", "").substringAfter("---", it.readText()).trim().take(500) }
    }

    // ---------------- n8n webhook ----------------

    fun n8n(c: Context, payload: String): String {
        val url = JarvisPrefs(c).n8nUrl
        if (url.isBlank()) return "Boss, n8n webhook URL set nahi hai. Hub mein daaliye."
        val body = (runCatching { JSONObject(payload) }.getOrNull() ?: JSONObject().put("message", payload)).toString()
        val req = Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType())).build()
        AiProviders.http.newCall(req).execute().use { return "n8n workflow chala diya (HTTP ${it.code}). " + it.body?.string().orEmpty().take(300) }
    }

    // ---------------- free web AI tools (launchers) ----------------

    val WEB_TOOLS = linkedMapOf(
        "Gemini" to ("https://gemini.google.com" to "com.google.android.apps.bard"),
        "Hedra" to ("https://www.hedra.com" to ""),
        "Hailuo" to ("https://hailuoai.video" to ""),
        "MiniMax" to ("https://www.minimax.io" to ""),
        "Vista" to ("https://create.vista.com" to ""),
        "Ideogram" to ("https://ideogram.ai" to ""),
        "Open Code" to ("https://opencode.ai" to ""),
        "Cline" to ("https://cline.bot" to ""),
        "Obsidian" to ("https://obsidian.md" to "md.obsidian"),
        "Google Meet" to ("https://meet.google.com" to "com.google.android.apps.tachyon"),
        "n8n" to ("https://n8n.io" to ""),
        "LanguageTool" to ("https://languagetool.org" to ""),
        "ComfyUI" to ("https://github.com/Comfy-Org/ComfyUI" to ""),
        "Codex CLI" to ("https://github.com/openai/codex" to ""),
        "VoiceStudio PC" to ("https://github.com/debpalash/VoiceStudio" to ""),
        "Zed" to ("https://github.com/zed-industries/zed" to ""),
        "Voicebox" to ("https://github.com/jamiepine/voicebox" to ""),
        "goose" to ("https://github.com/aaif-goose/goose" to ""),
        "Aider" to ("https://github.com/Aider-AI/aider" to ""),
        "Slidev" to ("https://github.com/slidevjs/slidev" to ""),
        "Presenton" to ("https://github.com/presenton/presenton" to ""),
        "Tabby" to ("https://github.com/TabbyML/tabby" to "")
    )

    /** What to use for which job, and what ULTRON does itself when a tool only runs on a PC/server. */
    const val GUIDE = "ULTRON ke free tools — kaam ke hisaab se:\n" +
        "• Coding agent (OpenCode, Cline, Aider, goose, Codex CLI, Zed): laptop tools hain. Phone par ULTRON ka code_agent yahi kaam karta hai (code likhkar file mein save). Laptop ke liye link khul jata hai.\n" +
        "• Presentation (Presenton, Slidev): ULTRON khud animated .pptx banata hai (create_presentation).\n" +
        "• Meeting notes: meeting_notes tool, notes Obsidian format mein.\n" +
        "• Read aloud / voice: Voice Studio + ElevenLabs voice ID, ya phone ki free awaaz.\n" +
        "• Image: Nano Banana (generate_image). Video/ComfyUI/Hedra/Hailuo: web par kholte hain, ULTRON prompt likh deta hai.\n" +
        "• Grammar: LanguageTool. Notes: Obsidian. Automation: n8n.\n" +
        "• Tabby, HomeGlow: server tools hain, phone mein nahi chalte."

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Opens a free AI tool; if [prompt] is given, ULTRON copies it to the clipboard so Boss can paste it there. */
    fun openWebTool(c: Context, name: String, prompt: String = ""): String {
        val key = WEB_TOOLS.keys.firstOrNull { norm(it) == norm(name) } ?: WEB_TOOLS.keys.firstOrNull { norm(name).contains(norm(it)) }
            ?: return "'$name' meri free tools list mein nahi hai. Options: ${WEB_TOOLS.keys.joinToString()}"
        val (url, pkg) = WEB_TOOLS.getValue(key)
        if (prompt.isNotBlank()) runCatching {
            (c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ULTRON prompt", prompt))
        }
        val launch = if (pkg.isNotEmpty()) c.packageManager.getLaunchIntentForPackage(pkg) else null
        val i = (launch ?: Intent(Intent.ACTION_VIEW, Uri.parse(url))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { c.startActivity(i); "$key khol diya." + if (prompt.isNotBlank()) " Prompt clipboard mein copy hai — wahan paste kar dijiye." else "" }
            .getOrDefault("$key open nahi ho paya.")
    }

    // ---------------- OpenJarvis-style skills (all free, run on Gemini) ----------------

    val SKILLS = linkedMapOf(
        "web-summarize" to "Summarize the given web page text or topic into 5 key bullet points.",
        "topic-research" to "Research the topic thoroughly and synthesize findings with key facts and dates.",
        "email-draft" to "Draft a professional, concise email from the given context and intent. Include a subject line.",
        "meeting-notes" to "Turn the raw notes or transcript into structured meeting notes: summary, decisions, action items with owners.",
        "todo-from-notes" to "Extract actionable to-do items from the notes as a checklist with priorities.",
        "daily-digest" to "Create a daily digest: highlights, completed, pending, upcoming deadlines.",
        "calendar-prep" to "Prepare a briefing for the described upcoming event: agenda, questions, talking points.",
        "pdf-summarize" to "Produce a structured summary of the document text: purpose, sections, key numbers, conclusions.",
        "compare-docs" to "Compare the two texts and summarize their differences and similarities in a table-like list.",
        "translate-doc" to "Translate the text into the requested language, preserving formatting and tone.",
        "knowledge-extract" to "Extract structured knowledge (entities, facts, definitions) from the text.",
        "data-analyze" to "Analyze the pasted data: statistics, trends, outliers, insights, recommended next steps.",
        "code-lint" to "Review the code for quality issues, bugs and style; list findings with fixes.",
        "code-test-gen" to "Write unit tests for the given code, covering edge cases.",
        "security-scan" to "Scan the code for security vulnerabilities and explain each with a fix.",
        "dependency-audit" to "Audit the dependency list for outdated or risky packages and suggest upgrades.",
        "file-organizer" to "Propose a clean folder structure and naming plan for the described files.",
        "file-deduplicator" to "Explain a safe method to find and remove duplicate files for the described situation.",
        "backup-files" to "Create a clear backup plan with schedule and folders for the described files.",
        "search-and-index" to "Produce an index (topics, keywords, one-line summaries) for the given documents."
    )

    fun runSkill(name: String, input: String): String {
        val key = SKILLS.keys.firstOrNull { it.equals(name.trim(), true) }
            ?: return "Skill '$name' nahi mili. Skills: ${SKILLS.keys.joinToString()}"
        val (who, out) = AiProviders.expert("${SKILLS.getValue(key)}\n\nINPUT:\n$input", if (key == "topic-research") "research" else "general", "You are ULTRON's '$key' skill. Be precise and well structured.")
        return "[$who] $out"
    }

    fun meetingNotes(c: Context, transcript: String): String {
        val (_, out) = AiProviders.expert(
            "Turn this meeting transcript/notes into structured notes: Summary, Decisions, Action items (owner, deadline). Plain text, no markdown tables.\n\n$transcript",
            "writing", "You write crisp meeting minutes."
        )
        saveNote(c, "Meeting " + SimpleDateFormat("d MMM HH-mm", Locale.ENGLISH).format(Date()), out, "meeting")
        return out + "\n(Obsidian note mein save kar diya.)"
    }

    // ---------------- morning digest (OpenJarvis morning_digest) ----------------

    fun digest(c: Context): String {
        val p = JarvisPrefs(c)
        val src = StringBuilder()
        runCatching { src.append("WEATHER: ").append(weather(p.city)).append('\n') }
        runCatching { src.append("NEWS:\n").append(news(p.newsTopics.split(',').firstOrNull()?.trim().orEmpty(), 5)).append('\n') }
        if (p.gmailAddress.isNotBlank()) runCatching { src.append("UNREAD EMAILS:\n").append(gmail(c, true, 5, "")).append('\n') }
        val (_, text) = AiProviders.expert(
            "Write Boss's spoken morning briefing in natural grammatical Hinglish (Latin script). Start with 'Good morning Boss'. " +
                "5-7 short sentences: weather, 2-3 top news, unread emails. No markdown, no lists, no emojis.\n\n$src",
            "writing", "You are ULTRON, a calm British-butler style assistant."
        )
        p.lastDigest = text
        return text
    }
}
