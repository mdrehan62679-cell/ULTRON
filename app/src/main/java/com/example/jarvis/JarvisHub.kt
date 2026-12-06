package com.example.jarvis

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.Holo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** ULTRON Hub: settings for the free tools (Gmail, weather city, news, n8n, morning briefing, voice). */
@Composable
fun JarvisHubScreen(onClose: () -> Unit, onVoice: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { JarvisPrefs(context) }
    val scope = rememberCoroutineScope()
    var city by remember { mutableStateOf(prefs.city) }
    var topics by remember { mutableStateOf(prefs.newsTopics) }
    var mail by remember { mutableStateOf(prefs.gmailAddress) }
    var pw by remember { mutableStateOf(prefs.gmailAppPassword) }
    var n8n by remember { mutableStateOf(prefs.n8nUrl) }
    var digestOn by remember { mutableStateOf(prefs.digestEnabled) }
    var time by remember { mutableStateOf("%02d:%02d".format(prefs.digestHour, prefs.digestMinute)) }
    var out by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun save() {
        prefs.city = city.trim(); prefs.newsTopics = topics.trim(); prefs.gmailAddress = mail; prefs.gmailAppPassword = pw
        prefs.n8nUrl = n8n
        val m = Regex("(\\d{1,2})[:.](\\d{2})").find(time)
        if (m != null) { prefs.digestHour = m.groupValues[1].toInt().coerceIn(0, 23); prefs.digestMinute = m.groupValues[2].toInt().coerceIn(0, 59) }
        prefs.digestEnabled = digestOn
        DigestScheduler.schedule(context)
    }

    Column(
        Modifier.fillMaxSize().background(Holo.Void).statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("ULTRON HUB • FREE TOOLS", color = Holo.Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text("Sab free: Gemini, Nano Banana, LanguageTool, Obsidian notes, n8n, Open-Meteo weather, Google News.", color = Holo.Ice, fontSize = 12.sp)

        Field("City (weather)", city) { city = it }
        Field("News topics (comma separated)", topics) { topics = it }
        Field("Gmail address", mail) { mail = it }
        Field("Gmail App Password (16 letters)", pw, secret = true) { pw = it }
        Text("App Password: Google Account → Security → 2-Step Verification → App passwords", color = Holo.Ice.copy(alpha = 0.6f), fontSize = 11.sp)
        Field("n8n webhook URL (optional)", n8n) { n8n = it }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Roz subah ki spoken briefing", color = Color.White, modifier = Modifier.weight(1f))
            Switch(checked = digestOn, onCheckedChange = { digestOn = it })
        }
        Field("Briefing time (HH:MM, 24h)", time) { time = it }

        Btn("Save settings") { save(); out = "Save ho gaya Boss." }
        Btn(if (busy) "Bana raha hoon…" else "Abhi briefing suno / dekho") {
            if (busy) return@Btn
            save(); busy = true; out = ""
            scope.launch {
                out = withContext(Dispatchers.IO) { runCatching { FreeTools.digest(context) }.getOrElse { "Error: ${it.message}" } }
                busy = false
            }
        }
        Btn("Gmail test (unread)") {
            if (busy) return@Btn
            save(); busy = true; out = ""
            scope.launch {
                out = withContext(Dispatchers.IO) { runCatching { FreeTools.gmail(context, true, 5, "") }.getOrElse { "Gmail error: ${it.message}" } }
                busy = false
            }
        }
        Btn("Voice Studio (free awaaz)") { onVoice() }
        Btn("Design Studio (Canva jaisa)") { context.startActivity(android.content.Intent(context, com.example.agent.MiniAppActivity::class.java)
            .putExtra(com.example.agent.MiniAppActivity.EXTRA_NAME, com.example.agent.HubPages.open(context, "design_editor.html", "Design_Studio")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Btn("EEE Lab (simulations)") { context.startActivity(android.content.Intent(context, com.example.agent.MiniAppActivity::class.java)
            .putExtra(com.example.agent.MiniAppActivity.EXTRA_NAME, com.example.agent.HubPages.open(context, "eee_lab.html", "EEE_Lab")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }

        if (out.isNotBlank()) Text(out, color = Holo.Pink, fontSize = 14.sp)

        Text("Free AI tools — ek tap mein kholo", color = Holo.Violet, fontWeight = FontWeight.Bold)
        FreeTools.WEB_TOOLS.keys.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { n ->
                    Text(
                        n, color = Color.White, fontSize = 13.sp,
                        modifier = Modifier.weight(1f).border(1.dp, Holo.Cyan.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .clickable { out = FreeTools.openWebTool(context, n) }.padding(vertical = 10.dp, horizontal = 8.dp)
                    )
                }
            }
        }
        Text("Close", color = Holo.Ice, modifier = Modifier.clickable { save(); onClose() }.padding(8.dp))
    }
}

@Composable
private fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    Column {
        Text(label, color = Holo.Ice, fontSize = 12.sp)
        Box(
            Modifier.fillMaxWidth().border(1.dp, Holo.Cyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .background(Color(0xFF061A33), RoundedCornerShape(12.dp)).padding(12.dp)
        ) {
            BasicTextField(
                value, onChange, singleLine = true,
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Holo.Cyan), modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun Btn(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(48.dp)
            .background(Brush.horizontalGradient(listOf(Holo.Cyan, Holo.Violet)), RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontWeight = FontWeight.Bold) }
}
