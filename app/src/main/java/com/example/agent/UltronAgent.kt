package com.example.agent

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.local.ApiKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TAG = "UltronAgent"
private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models"

data class AgentResult(val reply: String, val actions: List<String>)

/**
 * ULTRON's brain: Gemini with function calling. Gemini decides which tools to
 * run (open apps, call, PPT, image, research, build an app…), ULTRON runs them on
 * the phone and Gemini writes the final spoken answer for the Boss.
 */
class UltronAgent(private val context: Context) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(150, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val phone = PhoneActions(context)
    private val history = mutableListOf<JSONObject>()

    private fun models(): List<String> =
        listOf(ApiKeys.geminiModel, "gemini-flash-latest", "gemini-2.5-flash", "gemini-2.0-flash")
            .filter { it.isNotBlank() }.distinct()

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH).format(Date())
        return """
            You are ULTRON, a brilliant, loyal personal AI assistant living on the user's Android phone,
            with the composed, witty, polite style of a high-end British AI butler.
            ALWAYS address the user as "Boss". Reply in the language the Boss uses (Hindi, Hinglish or English);
            for Hindi use natural Hinglish in Latin script. Keep spoken replies short (1-3 sentences) unless
            the Boss asks for detail — your words are read aloud.
            Current time: $now.
            You can act on the phone using the provided tools. Always prefer DOING the task with a tool over
            explaining how. Chain several tools if needed (e.g. research then create_presentation).
            For presentations, call create_presentation once with a rich topic description; it researches and
            designs the slides itself. For pictures call generate_image. For "make me an app/game/tool" call build_app.
            Never invent results: report exactly what the tools returned. If something truly cannot be done on
            Android (e.g. sending an email with no tap), do the closest thing (prepare the draft) and say so briefly.
        """.trimIndent()
    }

    // ---------------- tool declarations ----------------

    private fun fn(name: String, desc: String, vararg params: Triple<String, String, String>, required: List<String> = params.map { it.first }): JSONObject {
        val props = JSONObject()
        params.forEach { (n, type, d) -> props.put(n, JSONObject().put("type", type).put("description", d)) }
        return JSONObject().put("name", name).put("description", desc)
            .put("parameters", JSONObject().put("type", "OBJECT").put("properties", props).put("required", JSONArray(required)))
    }

    private fun s(n: String, d: String) = Triple(n, "STRING", d)
    private fun i(n: String, d: String) = Triple(n, "INTEGER", d)
    private fun b(n: String, d: String) = Triple(n, "BOOLEAN", d)

    private val tools: JSONArray by lazy {
        JSONArray().put(
            JSONObject().put(
                "functionDeclarations", JSONArray()
                    .put(fn("open_app", "Open any installed app by its name.", s("name", "App name, e.g. Instagram")))
                    .put(fn("make_call", "Phone call a contact name or number.", s("target", "Contact name or phone number")))
                    .put(fn("send_sms", "Prepare an SMS.", s("target", "Contact name or number"), s("message", "Text")))
                    .put(fn("send_whatsapp", "Open WhatsApp chat with a prepared message.", s("target", "Contact name or number (may be empty)"), s("message", "Text")))
                    .put(fn("compose_email", "Prepare an email in Gmail.", s("to", "Email address(es)"), s("subject", "Subject"), s("body", "Full email body written for the Boss")))
                    .put(fn("play_youtube", "Search/play a video on YouTube.", s("query", "What to play")))
                    .put(fn("play_music", "Play a song/artist/playlist on Spotify.", s("query", "Song, artist or playlist")))
                    .put(fn("media_control", "Control music playing now.", s("command", "play | pause | next | previous")))
                    .put(fn("navigate", "Start Google Maps navigation.", s("place", "Destination")))
                    .put(fn("open_website", "Open a website or URL.", s("url", "URL or domain")))
                    .put(fn("google_search", "Open Google search results in the browser.", s("query", "Search text")))
                    .put(fn("set_alarm", "Set an alarm.", i("hour", "0-23"), i("minute", "0-59"), s("label", "Label")))
                    .put(fn("set_timer", "Start a countdown timer.", i("seconds", "Duration in seconds"), s("label", "Label")))
                    .put(fn("flashlight", "Turn torch on/off.", b("on", "true = on")))
                    .put(fn("volume", "Change volume.", s("direction", "up | down | mute | max")))
                    .put(fn("open_settings", "Open a phone settings page.", s("target", "wifi, bluetooth, display, sound, battery…")))
                    .put(fn("research", "Deep research on the live web (Google Search grounded). Returns a summary with sources.", s("question", "What to research")))
                    .put(fn("create_presentation", "Create a designed PowerPoint (.pptx) with animations and open it.",
                        s("topic", "Topic and any details/audience"), i("slides", "Number of content slides, default 8"),
                        s("style", "futuristic | corporate | vibrant | nature | minimal"), b("cover_image", "Generate an AI cover image"),
                        required = listOf("topic")))
                    .put(fn("generate_image", "Generate an AI image from a description and save it to the gallery.", s("prompt", "Detailed image description")))
                    .put(fn("build_app", "Write a complete working mini app/game/tool (HTML+JS) and launch it on the phone.", s("idea", "What the app should do")))
            )
        )
    }

    // ---------------- main loop ----------------

    suspend fun run(userText: String, onStatus: (String) -> Unit = {}): AgentResult = withContext(Dispatchers.IO) {
        if (!ApiKeys.isUsable(ApiKeys.gemini)) {
            return@withContext AgentResult(
                "Boss, mera brain abhi connected nahi hai. Settings mein jaakar Gemini API key daal dijiye — aistudio.google.com se free milti hai.",
                emptyList()
            )
        }
        val actions = mutableListOf<String>()
        history += JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userText)))
        trimHistory()

        repeat(6) {
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
                .put("contents", JSONArray(history))
                .put("tools", tools)
            val resp = generate(body)
            val content = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                ?: return@withContext AgentResult("Boss, jawab nahi mila — ek baar phir boliye.", actions)
            if (!content.has("role")) content.put("role", "model")
            history += content
            val parts = content.optJSONArray("parts") ?: JSONArray()
            val calls = (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optJSONObject("functionCall") }
            if (calls.isEmpty()) {
                val text = (0 until parts.length()).joinToString("") { idx ->
                    val p = parts.optJSONObject(idx)
                    if (p?.optBoolean("thought") == true) "" else p?.optString("text").orEmpty()
                }.trim()
                return@withContext AgentResult(text.ifBlank { "Ho gaya, Boss." }, actions)
            }
            val responses = JSONArray()
            for (call in calls) {
                val name = call.optString("name")
                val args = call.optJSONObject("args") ?: JSONObject()
                onStatus(statusFor(name))
                val result = try {
                    execute(name, args)
                } catch (e: Exception) {
                    Log.e(TAG, "tool $name failed", e)
                    "ERROR: ${e.message}"
                }
                actions += "$name → ${result.take(120)}"
                responses.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject().put("name", name).put("response", JSONObject().put("result", result))
                    )
                )
            }
            history += JSONObject().put("role", "user").put("parts", responses)
            onStatus("Soch raha hoon…")
        }
        AgentResult("Boss, kaam ho gaya.", actions)
    }

    fun reset() = history.clear()

    private fun trimHistory() {
        // Keep the last ~20 turns, always starting on a plain user text turn.
        while (history.size > 20) history.removeAt(0)
        while (history.isNotEmpty()) {
            val first = history[0]
            val p0 = first.optJSONArray("parts")?.optJSONObject(0)
            if (first.optString("role") == "user" && p0?.has("text") == true) break
            history.removeAt(0)
        }
    }

    private fun statusFor(tool: String) = when (tool) {
        "create_presentation" -> "Presentation design kar raha hoon…"
        "generate_image" -> "Image bana raha hoon…"
        "research" -> "Web par research kar raha hoon…"
        "build_app" -> "App code kar raha hoon…"
        else -> "Kaam kar raha hoon…"
    }

    private suspend fun execute(name: String, a: JSONObject): String = when (name) {
        "open_app" -> phone.openApp(a.optString("name"))
        "make_call" -> phone.call(a.optString("target"))
        "send_sms" -> phone.sms(a.optString("target"), a.optString("message"))
        "send_whatsapp" -> phone.whatsapp(a.optString("target"), a.optString("message"))
        "compose_email" -> phone.email(a.optString("to"), a.optString("subject"), a.optString("body"))
        "play_youtube" -> phone.youtube(a.optString("query"))
        "play_music" -> phone.spotify(a.optString("query"))
        "media_control" -> phone.media(a.optString("command"))
        "navigate" -> phone.navigate(a.optString("place"))
        "open_website" -> phone.openUrl(a.optString("url"))
        "google_search" -> phone.googleSearch(a.optString("query"))
        "set_alarm" -> phone.setAlarm(a.optInt("hour"), a.optInt("minute"), a.optString("label", "ULTRON"))
        "set_timer" -> phone.setTimer(a.optInt("seconds", 60), a.optString("label", "ULTRON"))
        "flashlight" -> phone.flashlight(a.optBoolean("on", true))
        "volume" -> phone.volume(a.optString("direction", "up"))
        "open_settings" -> phone.settings(a.optString("target"))
        "research" -> research(a.optString("question"))
        "create_presentation" -> createPresentation(
            a.optString("topic"), a.optInt("slides", 8).coerceIn(3, 15),
            a.optString("style", "futuristic"), a.optBoolean("cover_image", true)
        )
        "generate_image" -> generateImage(a.optString("prompt"))
        "build_app" -> buildApp(a.optString("idea"))
        else -> "Unknown tool $name"
    }

    // ---------------- Gemini HTTP ----------------

    private fun post(model: String, body: JSONObject): Pair<Int, String> {
        val req = Request.Builder()
            .url("$BASE/$model:generateContent")
            .addHeader("x-goog-api-key", ApiKeys.gemini)
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { r -> return r.code to (r.body?.string().orEmpty()) }
    }

    /** Calls generateContent, falling back across model names when one is unavailable. */
    private fun generate(body: JSONObject, modelList: List<String> = models()): JSONObject {
        var lastError = "no model"
        for (m in modelList) {
            val (code, raw) = post(m, body)
            if (code in 200..299) return JSONObject(raw)
            lastError = "HTTP $code: " + runCatching {
                JSONObject(raw).optJSONObject("error")?.optString("message")
            }.getOrNull().orEmpty().take(200)
            Log.w(TAG, "model $m failed: $lastError")
            if (code == 400 && !raw.contains("not found", true) && !raw.contains("not supported", true)) break
            if (code == 401 || code == 403) break
        }
        throw IllegalStateException("Gemini error — $lastError")
    }

    private fun textOf(resp: JSONObject): String {
        val parts = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        return (0 until parts.length()).joinToString("") {
            val p = parts.optJSONObject(it)
            if (p?.optBoolean("thought") == true) "" else p?.optString("text").orEmpty()
        }
    }

    private fun simple(prompt: String, json: Boolean = false, search: Boolean = false): String {
        val body = JSONObject().put("contents", JSONArray().put(
            JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))
        ))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val resp = generate(body)
        var text = textOf(resp)
        if (search) {
            val chunks = resp.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
            if (chunks != null && chunks.length() > 0) {
                val src = (0 until minOf(5, chunks.length())).mapNotNull {
                    chunks.optJSONObject(it)?.optJSONObject("web")?.optString("title")
                }.filter { it.isNotBlank() }
                if (src.isNotEmpty()) text += "\nSources: " + src.joinToString(", ")
            }
        }
        return text
    }

    // ---------------- tools that use Gemini ----------------

    private fun research(question: String): String =
        simple("Research this thoroughly using up-to-date web information and give a clear, factual summary with key numbers and dates:\n$question", search = true)
            .ifBlank { "No research result." }

    private fun createPresentation(topic: String, count: Int, style: String, coverImage: Boolean): String {
        val facts = runCatching { research("Key facts, latest data and examples for a presentation about: $topic") }.getOrDefault("")
        val prompt = """
            Design a professional presentation about: $topic
            Use these researched facts where useful:
            $facts

            Return ONLY JSON: {"title": string, "subtitle": string,
             "slides": [{"title": string, "bullets": [string, ...]}]}
            Exactly $count content slides. 3-5 bullets each, each bullet max 14 words, punchy and specific
            (numbers, examples). Use the language the topic is written in (English by default).
        """.trimIndent()
        val json = JSONObject(cleanJson(simple(prompt, json = true)))
        val arr = json.optJSONArray("slides") ?: JSONArray()
        val slides = (0 until arr.length()).map { idx ->
            val o = arr.getJSONObject(idx)
            val bl = o.optJSONArray("bullets") ?: JSONArray()
            SlideSpec(o.optString("title"), (0 until bl.length()).map { bl.getString(it) })
        }
        if (slides.isEmpty()) return "ERROR: could not design slides"
        val title = json.optString("title", topic)
        val cover = if (coverImage) runCatching {
            imageBytes("Cinematic, high-quality cover artwork for a presentation titled '$title'. No text, no letters. $style style, dramatic lighting.")
        }.getOrNull() else null
        val bytes = PptxBuilder.build(
            DeckSpec(title, json.optString("subtitle"), slides, style, cover?.first, cover?.second?.contains("png") ?: true)
        )
        val fileName = safeName(title) + ".pptx"
        val mime = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        val uri = phone.saveFile(bytes, fileName, mime)
        val opened = phone.openFile(uri, mime)
        return "Saved ${slides.size + 2} slides as Downloads/ULTRON/$fileName" +
            (if (cover != null) " with AI cover image" else "") +
            (if (opened) ", opened it." else ". No PPT viewer installed — install PowerPoint or Google Slides to open it.")
    }

    /** Returns image bytes and mime type. */
    private fun imageBytes(prompt: String): Pair<ByteArray, String> {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
        val resp = generate(body, listOf("gemini-2.5-flash-image", "gemini-2.5-flash-image-preview", "gemini-2.0-flash-preview-image-generation"))
        val parts = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw IllegalStateException("no image returned")
        for (k in 0 until parts.length()) {
            val p = parts.optJSONObject(k) ?: continue
            val inline = p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data") ?: continue
            val data = inline.optString("data")
            if (data.isNotBlank()) {
                val mime = inline.optString("mimeType", inline.optString("mime_type", "image/png"))
                return Base64.decode(data, Base64.DEFAULT) to mime
            }
        }
        throw IllegalStateException("model returned no image (image generation may need a paid Gemini key)")
    }

    private fun generateImage(prompt: String): String {
        val (bytes, mime) = imageBytes(prompt)
        val ext = if (mime.contains("png")) "png" else "jpg"
        val name = "ULTRON_${System.currentTimeMillis()}.$ext"
        val uri = phone.saveFile(bytes, name, mime, pictures = true)
        phone.openFile(uri, mime)
        return "Image saved to Pictures/ULTRON/$name and opened."
    }

    private fun buildApp(idea: String): String {
        val prompt = """
            You are an expert developer. Build this as ONE complete, self-contained HTML file with inline CSS and
            JavaScript (no external libraries, no network): $idea
            Requirements: mobile-first, touch friendly, beautiful modern dark UI, fully working logic,
            save data in localStorage if useful. Output ONLY the HTML code, starting with <!DOCTYPE html>.
        """.trimIndent()
        var html = simple(prompt).trim()
        html = html.removePrefix("```html").removePrefix("```").removeSuffix("```").trim()
        if (!html.contains("<html", true)) return "ERROR: app code generation failed"
        val name = safeName(idea.take(40))
        MiniAppStore.save(context, name, html)
        val i = android.content.Intent(context, MiniAppActivity::class.java)
            .putExtra(MiniAppActivity.EXTRA_NAME, name)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
        phone.saveFile(html.toByteArray(), "$name.html", "text/html")
        return "Built and launched app '$name'. Also saved as Downloads/ULTRON/$name.html. It stays in ULTRON > My Apps."
    }

    private fun cleanJson(raw: String): String {
        val t = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = t.indexOf('{'); val end = t.lastIndexOf('}')
        return if (start >= 0 && end > start) t.substring(start, end + 1) else t
    }

    private fun safeName(s: String): String =
        s.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(Regex("\\s+"), "_").take(50).ifBlank { "ULTRON_${System.currentTimeMillis()}" }
}
