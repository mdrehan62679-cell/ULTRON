package com.example.agent

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent

/**
 * The AI productivity tools hub (~100 tools in 14 categories).
 *
 * Tools open in a Chrome Custom Tab. A Custom Tab shares the phone's Chrome sign-ins, so
 * "Sign in with Google" works on every site with one tap and Google does not block it
 * (Google blocks sign-in inside app WebViews). ULTRON never sees or stores the password.
 */
data class AiTool(
    val name: String,
    val category: String,
    val url: String,
    val aliases: List<String> = emptyList(),
    /** What ULTRON can already do itself for this job, if anything (shown as a hint). */
    val ultronNative: String? = null
)

object AiToolsCatalog {

    const val CHATBOTS = "AI Chatbots"
    const val PRESENTATION = "AI Presentation"
    const val CODING = "AI Coding Assistant"
    const val EMAIL = "AI Email Assistant"
    const val IMAGE = "AI Image Generation"
    const val SPREADSHEET = "AI Spreadsheet"
    const val WORKFLOW = "AI Workflow Automation"
    const val SCHEDULING = "AI Scheduling"
    const val MEETING = "AI Meeting Notes"
    const val GRAPHIC = "AI Graphic Design"
    const val WRITING = "AI Writing Generation"
    const val VIDEO = "AI Video Gen & Editing"
    const val KNOWLEDGE = "AI Knowledge Management"
    const val DATAVIZ = "AI Data Viz & Diagrams"

    private fun search(q: String) = "https://www.google.com/search?q=" + Uri.encode(q)

    val tools: List<AiTool> = listOf(
        // Chatbots
        AiTool("ChatGPT", CHATBOTS, "https://chatgpt.com", listOf("chat gpt", "openai")),
        AiTool("Claude", CHATBOTS, "https://claude.ai", listOf("cloud ai", "anthropic"), "Connect mein Claude key daalo, ULTRON khud use karega"),
        AiTool("DeepSeek", CHATBOTS, "https://chat.deepseek.com", listOf("deep seek"), "Connect mein DeepSeek key daalo"),
        AiTool("Gemini", CHATBOTS, "https://gemini.google.com", listOf("google gemini"), "ULTRON ka main brain"),
        AiTool("Grok", CHATBOTS, "https://grok.com", listOf("grock", "x ai")),
        AiTool("Meta AI", CHATBOTS, "https://www.meta.ai", listOf("meta")),
        AiTool("MS Copilot", CHATBOTS, "https://copilot.microsoft.com", listOf("copilot", "microsoft copilot", "bing")),
        AiTool("Perplexity", CHATBOTS, "https://www.perplexity.ai", listOf("perplexity ai"), "Bolo: 'research karo …'"),

        // Presentation
        AiTool("Beautiful.ai", PRESENTATION, "https://www.beautiful.ai", listOf("beautiful ai")),
        AiTool("Gamma", PRESENTATION, "https://gamma.app", listOf("gamma app", "gama"), "Bolo: 'PPT banao …'"),
        AiTool("Pitch", PRESENTATION, "https://pitch.com"),
        AiTool("Plus", PRESENTATION, "https://www.plusdocs.com", listOf("plus ai", "plus docs")),
        AiTool("PopAi", PRESENTATION, "https://www.popai.pro", listOf("pop ai")),
        AiTool("Presentations.ai", PRESENTATION, "https://www.presentations.ai", listOf("presentations ai")),
        AiTool("Prezi AI", PRESENTATION, "https://prezi.com", listOf("prezi")),
        AiTool("Slidesgo", PRESENTATION, "https://slidesgo.com", listOf("slides go")),

        // Coding
        AiTool("Claude Code", CODING, "https://claude.ai/code", listOf("cloud code"), "Bolo: 'code likho …'"),
        AiTool("Cursor", CODING, "https://cursor.com", listOf("cursor ai")),
        AiTool("GitHub Copilot", CODING, "https://github.com/copilot", listOf("github copilot")),
        AiTool("OpenAI Codex", CODING, "https://chatgpt.com/codex", listOf("codex")),
        AiTool("Qodo", CODING, "https://www.qodo.ai", listOf("codium")),
        AiTool("Replit", CODING, "https://replit.com", listOf("repl it")),
        AiTool("Tabnine", CODING, "https://www.tabnine.com", listOf("tab nine")),

        // Email
        AiTool("Clippit AI", EMAIL, search("Clippit AI email assistant"), listOf("clippit")),
        AiTool("Friday", EMAIL, search("Friday AI email assistant"), listOf("friday ai")),
        AiTool("MailMaestro", EMAIL, "https://www.maestrolabs.com", listOf("mail maestro")),
        AiTool("Shortwave", EMAIL, "https://www.shortwave.com", listOf("short wave")),
        AiTool("Superhuman", EMAIL, "https://superhuman.com", listOf("super human"), "Bolo: 'mere emails padho'"),

        // Image generation
        AiTool("Adobe Firefly", IMAGE, "https://firefly.adobe.com", listOf("firefly")),
        AiTool("FLUX", IMAGE, "https://bfl.ai", listOf("flux ai", "black forest")),
        AiTool("Ideogram", IMAGE, "https://ideogram.ai", listOf("ideogram ai")),
        AiTool("Leonardo.Ai", IMAGE, "https://app.leonardo.ai", listOf("leonardo", "leonardo ai")),
        AiTool("Midjourney", IMAGE, "https://www.midjourney.com", listOf("mid journey")),
        AiTool("Recraft", IMAGE, "https://www.recraft.ai", listOf("recraft ai")),
        AiTool("StableDiffusion", IMAGE, "https://stability.ai", listOf("stable diffusion", "stability")),

        // Spreadsheet
        AiTool("Autosheet", SPREADSHEET, search("Autosheet AI spreadsheet"), listOf("auto sheet")),
        AiTool("Bricks", SPREADSHEET, "https://www.thebricks.com", listOf("bricks ai")),
        AiTool("Formula Bot", SPREADSHEET, "https://www.formulabot.com", listOf("formulabot")),
        AiTool("Gigasheet", SPREADSHEET, "https://www.gigasheet.com", listOf("giga sheet")),
        AiTool("SheetAI", SPREADSHEET, "https://www.sheetai.app", listOf("sheet ai")),

        // Workflow automation
        AiTool("Integrately", WORKFLOW, "https://integrately.com"),
        AiTool("Make", WORKFLOW, "https://www.make.com", listOf("make com", "integromat")),
        AiTool("Monday.com", WORKFLOW, "https://monday.com", listOf("monday")),
        AiTool("n8n", WORKFLOW, "https://n8n.io", listOf("n 8 n", "naten"), "Bolo: 'n8n trigger karo …'"),
        AiTool("Power Automate", WORKFLOW, "https://make.powerautomate.com", listOf("power automate")),
        AiTool("Zapier", WORKFLOW, "https://zapier.com", listOf("zapper")),

        // Scheduling
        AiTool("Calendly", SCHEDULING, "https://calendly.com"),
        AiTool("Motion", SCHEDULING, "https://www.usemotion.com", listOf("motion ai")),
        AiTool("Reclaim AI", SCHEDULING, "https://reclaim.ai", listOf("reclaim")),
        AiTool("SkedPal", SCHEDULING, "https://www.skedpal.com", listOf("sked pal")),
        AiTool("Taskade", SCHEDULING, "https://www.taskade.com"),
        AiTool("Trevor AI", SCHEDULING, "https://www.trevorai.com", listOf("trevor")),

        // Meeting notes
        AiTool("Avoma", MEETING, "https://www.avoma.com"),
        AiTool("Granola", MEETING, "https://www.granola.ai"),
        AiTool("Fathom", MEETING, "https://fathom.video"),
        AiTool("Fellow.app", MEETING, "https://fellow.app", listOf("fellow")),
        AiTool("Fireflies", MEETING, "https://fireflies.ai", listOf("fireflies ai")),
        AiTool("Krisp", MEETING, "https://krisp.ai"),
        AiTool("Otter", MEETING, "https://otter.ai", listOf("otter ai"), "Bolo: 'meeting notes banao …'"),

        // Graphic design
        AiTool("Canva", GRAPHIC, "https://www.canva.com"),
        AiTool("Design.com", GRAPHIC, "https://www.design.com", listOf("design com")),
        AiTool("Figma AI", GRAPHIC, "https://www.figma.com", listOf("figma")),
        AiTool("Framer", GRAPHIC, "https://www.framer.com"),
        AiTool("Microsoft Designer", GRAPHIC, "https://designer.microsoft.com", listOf("ms designer")),
        AiTool("Uizard", GRAPHIC, "https://uizard.io", listOf("wizard ui"), "Bolo: 'UI design karo …'"),

        // Writing
        AiTool("Copy.ai", WRITING, "https://www.copy.ai", listOf("copy ai")),
        AiTool("Grammarly", WRITING, "https://www.grammarly.com", emptyList(), "Bolo: 'grammar check karo …'"),
        AiTool("Jasper", WRITING, "https://www.jasper.ai"),
        AiTool("JotBot", WRITING, "https://myjotbot.com", listOf("jot bot")),
        AiTool("Quarkle", WRITING, "https://www.quarkle.ai"),
        AiTool("Quillbot", WRITING, "https://quillbot.com", listOf("quill bot")),
        AiTool("Rytr", WRITING, "https://rytr.me", listOf("writer")),
        AiTool("Sudowrite", WRITING, "https://www.sudowrite.com", listOf("sudo write")),
        AiTool("Writesonic", WRITING, "https://writesonic.com", listOf("write sonic")),

        // Video
        AiTool("Descript", VIDEO, "https://www.descript.com"),
        AiTool("Google Flow", VIDEO, "https://labs.google/flow", listOf("flow", "veo")),
        AiTool("HeyGen", VIDEO, "https://www.heygen.com", listOf("hey gen")),
        AiTool("Invideo AI", VIDEO, "https://invideo.io", listOf("invideo", "in video")),
        AiTool("Kling", VIDEO, "https://klingai.com", listOf("kling ai")),
        AiTool("Krea AI", VIDEO, "https://www.krea.ai", listOf("krea")),
        AiTool("LTX Studio", VIDEO, "https://ltx.studio", listOf("ltx")),
        AiTool("Luma AI", VIDEO, "https://lumalabs.ai", listOf("luma", "dream machine")),
        AiTool("Runway", VIDEO, "https://runwayml.com", listOf("runway ml")),
        AiTool("Synthesia", VIDEO, "https://www.synthesia.io"),

        // Knowledge management
        AiTool("Gemini Notebook", KNOWLEDGE, "https://notebooklm.google.com", listOf("notebooklm", "notebook lm")),
        AiTool("Mem", KNOWLEDGE, "https://mem.ai", listOf("mem ai")),
        AiTool("Notion", KNOWLEDGE, "https://www.notion.so", emptyList(), "Bolo: 'note save karo …'"),
        AiTool("Tettra", KNOWLEDGE, "https://tettra.com"),

        // Data viz
        AiTool("Flourish", DATAVIZ, "https://flourish.studio"),
        AiTool("Julius", DATAVIZ, "https://julius.ai", listOf("julius ai")),
        AiTool("Napkin AI", DATAVIZ, "https://www.napkin.ai", listOf("napkin")),
        AiTool("Visme", DATAVIZ, "https://www.visme.co"),
        AiTool("Zing Data", DATAVIZ, "https://www.getzingdata.com", listOf("zing"))
    )

    val categories: List<String> = tools.map { it.category }.distinct()

    private fun key(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    /** Finds a tool by its name or a spoken alias ("leonardo kholo", "notebook lm open karo"). */
    fun find(name: String): AiTool? {
        val k = key(name)
        if (k.length < 3) return null
        tools.firstOrNull { key(it.name) == k || it.aliases.any { a -> key(a) == k } }?.let { return it }
        // Loose match: "leonardo ai app" -> Leonardo.Ai. Longest names first so "Claude Code" beats "Claude".
        return tools.sortedByDescending { it.name.length }.firstOrNull { t ->
            val names = listOf(key(t.name)) + t.aliases.map(::key)
            names.any { n -> n.length >= 4 && (k.startsWith(n) || (k.length >= 5 && n.startsWith(k))) }
        }
    }

    /** One line per category for the AI brain's tool description. */
    fun promptSummary(): String = categories.joinToString("; ") { c ->
        "$c: " + tools.filter { it.category == c }.joinToString(", ") { it.name }
    }

    /** Opens [tool] in a Chrome Custom Tab (shares Google sign-in). Copies [prompt] to the clipboard if given. */
    fun open(context: Context, tool: AiTool, prompt: String? = null): String {
        val copied = !prompt.isNullOrBlank() && runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ULTRON prompt", prompt))
        }.isSuccess
        val uri = Uri.parse(tool.url)
        val opened = runCatching {
            val tab = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setDefaultColorSchemeParams(
                    CustomTabColorSchemeParams.Builder().setToolbarColor(0xFF05080F.toInt()).build()
                )
                .build()
            tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            tab.launchUrl(context, uri)
        }.recoverCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!opened) return "Boss, ${tool.name} open nahi ho paya. Chrome install hai na?"
        val tail = if (copied) " Prompt clipboard mein copy hai — bas paste kar dijiye." else ""
        return "${tool.name} khol diya, Boss. Pehli baar 'Continue with Google' dabaiye.$tail"
    }
}
