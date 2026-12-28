package com.example.v6

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import com.example.ui.glass.glass
import com.example.ui.glass.GlassSwitch
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.power.BatteryBrain
import com.example.power.PowerMode
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.UltronTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One screen for the V6 settings and status. */
class V6HubActivity : ComponentActivity() {
    companion object {
        const val EXTRA_TAB = "tab"
        fun open(c: android.content.Context, tab: String) = c.startActivity(
            android.content.Intent(c, V6HubActivity::class.java).putExtra(EXTRA_TAB, tab)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val first = intent.getStringExtra(EXTRA_TAB) ?: "Models"
        setContent { UltronTheme { Hub(first) } }
    }

    @Composable
    private fun Hub(first: String) {
        var tab by remember { mutableStateOf(first) }
        var list by remember { mutableStateOf(false) }
        Column(
            Modifier.fillMaxSize().holoBackground().statusBarsPadding().navigationBarsPadding()
                .imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            androidx.activity.compose.BackHandler(enabled = !list) { list = true }
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.example.ui.glass.GlassIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back") { if (list) finish() else list = true }
                Text(if (list) "Tools" else tab, color = com.example.ui.glass.Ink, fontSize = 19.sp, modifier = Modifier.padding(start = 8.dp))
            }
            if (list) Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).glass().padding(vertical = 6.dp)) {
                listOf("Voice", "Models", "Health", "Routines", "Laptop", "Memory", "Tasks", "Alerts", "Security").forEach {
                    Row(
                        Modifier.fillMaxWidth().clickable { tab = it; list = false }.padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(it, color = com.example.ui.glass.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = com.example.ui.glass.InkSoft)
                    }
                }
            } else
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (tab) {
                    "Voice" -> Voice()
                    "Security" -> Security()
                    "Health" -> { Health(); BatteryTest() }
                    "Routines" -> RoutineList()
                    "Laptop" -> Laptop()
                    "Memory" -> { Memory(); VaultSection() }
                    "Tasks" -> TasksTab()
                    "Alerts" -> AlertsTab()
                    else -> { Models(); OfflineAiSection(); ModelBrowser() }
                }
            }
        }
    }

    @Composable
    private fun Note(text: String) = Text(text, color = Color(0xFFE7E3FF), fontSize = 13.sp)

    @Composable
    private fun Field(value: String, label: String, secret: Boolean = false, onChange: (String) -> Unit) = OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth()
    )

    @Composable
    private fun Models() {
        val scope = rememberCoroutineScope()
        var status by remember { mutableStateOf(ModelHub.status(this)) }
        var busy by remember { mutableStateOf(false) }
        var ollama by remember { mutableStateOf(ModelHub.ollamaUrl(this)) }
        fun work(block: () -> String) {
            busy = true
            scope.launch {
                val out = withContext(Dispatchers.IO) { runCatching(block).getOrElse { it.message.orEmpty() } }
                status = out
                busy = false
            }
        }
        Note(if (busy) "Working…" else status)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = { work { ModelHub.refresh(this@V6HubActivity).joinToString("\n") } }) { Text("Refresh lists") }
            Button(enabled = !busy, onClick = { work { ModelHub.benchmark(this@V6HubActivity) } }) { Text("Speed test") }
        }
        ModelHub.Provider.entries.filter { it.needsKey }.forEach { p ->
            com.example.ui.glass.GlassFold(p.label) {
            var key by remember { mutableStateOf("") }
            var free by remember { mutableStateOf(ModelHub.freePlan(this, p)) }
            var saved by remember { mutableStateOf(ModelHub.configured(this, p)) }
            Field(key, "${p.label} API key${if (saved) " (saved)" else ""}", secret = true) { key = it }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    ModelHub.setApiKey(this@V6HubActivity, p, key); saved = key.isNotBlank(); key = ""
                    status = ModelHub.status(this@V6HubActivity)
                }) { Text(if (key.isBlank() && saved) "Remove key" else "Save key") }
                if (!p.priceKnown) {
                    GlassSwitch(checked = free, onCheckedChange = { free = it; ModelHub.setFreePlan(this@V6HubActivity, p, it) })
                    Note("This key is on a free plan")
                }
            }
        }
        }
        var account by remember { mutableStateOf(ModelHub.cloudflareAccount(this)) }
        Field(account, "Cloudflare account ID (only for Workers AI)") { account = it; ModelHub.setCloudflareAccount(this@V6HubActivity, it) }
        Field(ollama, "Ollama on laptop, e.g. http://192.168.1.5:11434") { ollama = it }
        TextButton(onClick = {
            status = if (ModelHub.setOllamaUrl(this@V6HubActivity, ollama)) "Saved. Press Refresh lists."
            else "Only home network addresses are allowed."
        }) { Text("Save Ollama address") }
    }

    @Composable
    private fun Toggle(label: String, initial: Boolean, onChange: (Boolean) -> Unit) {
        var on by remember { mutableStateOf(initial) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassSwitch(checked = on, onCheckedChange = { on = it; onChange(it) })
            Note(label)
        }
    }

    @Composable
    private fun <T> Choice(label: String, options: List<Pair<String, T>>, initial: T, onChange: (T) -> Unit) {
        var selected by remember { mutableStateOf(initial) }
        Note(label)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (name, value) ->
                FilterChip(selected = selected == value, onClick = { selected = value; onChange(value) }, label = { Text(name) })
            }
        }
    }

    @Composable
    private fun Voice() {
        val c = this
        Button(onClick = { VoiceMode.open(c) }) { Text("Start voice mode") }
        Choice("Voice speed", listOf("Slow" to 0.85f, "Normal" to 1f, "Fast" to 1.2f), UiPrefs.speechRate(c)) { UiPrefs.setSpeechRate(c, it) }
        Choice("Voice volume", listOf("Low" to 0.4f, "Medium" to 0.7f, "Full" to 1f), UiPrefs.volume(c)) { UiPrefs.setVolume(c, it) }
        Toggle("Interrupt by talking (needs echo cancellation on the phone)", UiPrefs.bargeIn(c)) { UiPrefs.setBargeIn(c, it) }
        Choice("Interrupt sensitivity", listOf("Low" to 0, "Medium" to 1, "High" to 2), UiPrefs.sensitivity(c)) { UiPrefs.setSensitivity(c, it) }
        Choice("Pause after silence", listOf("15 s" to 15, "30 s" to 30, "1 min" to 60, "3 min" to 180), UiPrefs.silenceSeconds(c)) { UiPrefs.setSilenceSeconds(c, it) }
        Toggle("Offline speech recognition (Android 12+, needs the phone's offline voice pack)", UiPrefs.offlineSpeech(c)) { UiPrefs.setOfflineSpeech(c, it) }
        Toggle("Smart prompt: turn short Hindi requests into a detailed task first (one extra quick AI call)", UiPrefs.smartPrompt(c)) { UiPrefs.setSmartPrompt(c, it) }
        Toggle("Reduced motion", UiPrefs.reducedMotion(c)) { UiPrefs.setReducedMotion(c, it) }
        Choice("Battery profile", PowerMode.entries.map { it.label to it }, BatteryBrain.mode(c)) { BatteryBrain.setMode(c, it) }
    }

    @Composable
    private fun Security() {
        val c = this
        val secure = getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
        if (secure) Toggle("Ask for phone PIN / fingerprint when ULTRON opens", UiPrefs.appLock(c)) { UiPrefs.setAppLock(c, it) }
        else Note("Set a screen lock on the phone to use app lock.")
        Toggle("Read private notification text aloud", UiPrefs.speakPrivate(c)) { UiPrefs.setSpeakPrivate(c, it) }
        Note("New keys and the laptop token are encrypted with Android Keystore. ULTRON has no Gallery permission. Laptop commands run only after you say or type the approval words. A voice is not proof of identity.")
    }

    @Composable
    private fun Health() {
        var checks by remember { mutableStateOf(Diagnostics.run(this)) }
        checks.forEach {
            Text("${if (it.ok) "✓" else "✗"} ${it.name}: ${it.detail}", color = if (it.ok) Color(0xFF7CFFB2) else Color(0xFFFFC46B), fontSize = 14.sp)
        }
        Button(onClick = { checks = Diagnostics.run(this@V6HubActivity) }) { Text("Check again") }
    }

    @Composable
    private fun RoutineList() {
        var custom by remember { mutableStateOf(Routines.custom(this)) }
        Note("Say \"study mode\", \"interview mode\", \"research mode\", \"good morning\" or \"battery saver\". To make your own: \"Ultron, jab main 'office mode' bolu to …\"")
        custom.forEach { (name, steps) ->
            Note("$name: $steps")
            TextButton(onClick = { Routines.delete(this@V6HubActivity, name); custom = Routines.custom(this@V6HubActivity) }) { Text("Delete $name") }
        }
        Note("Reminders:\n" + Reminders.list(this))
    }

    @Composable
    private fun Laptop() {
        var url by remember { mutableStateOf(LaptopLink.url(this)) }
        var token by remember { mutableStateOf("") }
        var message by remember { mutableStateOf(if (LaptopLink.configured(this)) "Set up." else "Not set up.") }
        Button(onClick = { BrowserActivity.open(this@V6HubActivity) }) { Text("Open ULTRON's browser") }
        Note("1. On the laptop run:  python ultron_agent.py  (file is in the laptop-agent folder of your repo).\n2. Enter the address and token it prints. Phone and laptop must be on the same Wi-Fi.\n3. Every command waits until you say \"approve laptop\".")
        Field(url, "Address, e.g. http://192.168.1.5:8765") { url = it }
        Field(token, "Token", secret = true) { token = it }
        Button(onClick = {
            message = if (LaptopLink.save(this@V6HubActivity, url, token)) "Saved. Try: \"laptop par 'dir' chalao\"" else "Only home network addresses are allowed."
            token = ""
        }) { Text("Save") }
        Note(message)
    }

    @Composable
    private fun Memory() {
        val scope = rememberCoroutineScope()
        var private by remember { mutableStateOf(PrivateMode.isOn(this)) }
        var saved by remember { mutableStateOf(Capsules.list(this)) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassSwitch(checked = private, onCheckedChange = {
                private = it
                scope.launch { V6Tools.privateMode(this@V6HubActivity, it) }
            })
            Note("Private mode: this chat is not remembered, and is erased when you switch it off.")
        }
        if (saved.isEmpty()) Note("No saved work yet. Say \"save this for later\".")
        saved.forEach { entry ->
            Note(entry)
            val project = entry.substringAfter("Project: ").substringBefore(" (saved")
            TextButton(onClick = { Capsules.delete(this@V6HubActivity, project); saved = Capsules.list(this@V6HubActivity) }) { Text("Delete") }
        }
    }
}
