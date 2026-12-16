package com.example.v6

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.UltronDatabase
import com.example.power.BatteryBrain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Line(text: String, color: Color = Color(0xFFCFE4FF)) = Text(text, color = color, fontSize = 13.sp)

/** Every listed model with its abilities and what happened when it was last tried. */
@Composable
fun ModelBrowser() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("all") }
    var version by remember { mutableStateOf(0) }
    var found by remember { mutableStateOf(0 to emptyList<ModelHub.Model>()) }
    LaunchedEffect(text, tag, version) { found = withContext(Dispatchers.IO) { ModelHub.search(c, text, tag) } }

    Line("MODEL LIST: ${found.first} match, ${ModelHub.testedOk(c)} have answered a real request", Color(0xFF22E3FF))
    OutlinedTextField(text, { text = it }, label = { Text("Search models") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("all", "chat", "coding", "reasoning", "math", "vision", "tools", "translation", "speech-to-text", "text-to-speech", "embeddings", "ocr")
            .forEach { FilterChip(selected = tag == it, onClick = { tag = it }, label = { Text(it) }) }
    }
    found.second.forEach { m ->
        val usable = m.free && ModelHub.configured(c, m.provider) && ModelHub.freePlan(c, m.provider)
        val tested = ModelHub.result(c, m)
        Line(
            "${m.provider.label} • ${m.id}\n${m.tags.joinToString()}" + (if (m.context > 0) " • ${m.context / 1000}k context" else "") +
                "\n" + (if (!m.free) "paid: never used" else if (!usable) "needs key / free-plan switch" else tested.ifBlank { "not tested yet" })
        )
        if (usable && "chat" in m.tags) Row {
            TextButton(onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { ModelHub.chat(c, m, "Reply with the single word: ready") } }
                    version++
                }
            }) { Text("Test") }
            TextButton(onClick = { ModelHub.prefer(c, m.provider); version++ }) { Text("Prefer ${m.provider.label}") }
        }
    }
    val order = ModelHub.priority(c)
    if (order.isNotEmpty()) {
        Line("Tried first: ${order.joinToString()}")
        TextButton(onClick = { ModelHub.clearPriority(c); version++ }) { Text("Reset order") }
    }
}

@Composable
fun OfflineAiSection() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember {
        mutableStateOf(if (LocalAi.installed(c)) "Model on phone: ${LocalAi.sizeMb(c)} MB" else "No offline model on this phone yet.")
    }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true; message = "Copying, this can take a few minutes…"
            message = LocalAi.import(c, uri)
            busy = false
        }
    }
    Line("OFFLINE AI (on the phone, no internet)", Color(0xFF22E3FF))
    Line("Download a .litertlm model (about 0.5–3 GB; search \"litert-community\" on huggingface.co), then choose it here. Small models answer simply and need free RAM.")
    Line(message)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) { Text("Choose model") }
        Button(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                message = runCatching { "It replied: " + LocalAi.ask(c, "Say hello in one short line.").take(200) }
                    .getOrElse { "Test failed: ${it.message?.take(120)}" }
                busy = false
            }
        }) { Text("Test") }
        TextButton(enabled = !busy, onClick = { scope.launch { LocalAi.remove(c); message = "Removed." } }) { Text("Remove") }
    }
}

@Composable
fun VaultSection() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf(Knowledge.all(c)) }
    var query by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    Line("KNOWLEDGE VAULT AND BOOKMARKS", Color(0xFF22E3FF))
    OutlinedTextField(title, { title = it }, label = { Text("New note title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(text, { text = it }, label = { Text("Note") }, modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            message = Knowledge.add(c, "note", title, text); title = ""; text = ""; entries = Knowledge.all(c)
        }) { Text("Save note") }
        Button(onClick = { scope.launch { message = Knowledge.bookmark(c, ""); entries = Knowledge.all(c) } }) { Text("Bookmark last chat") }
    }
    OutlinedTextField(query, { query = it }, label = { Text("Search by meaning") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    TextButton(onClick = { scope.launch { message = withContext(Dispatchers.IO) { Knowledge.search(c, query) } } }) { Text("Search") }
    if (message.isNotBlank()) Line(message)
    entries.take(30).forEach { e ->
        Line(Knowledge.describe(e).take(300))
        TextButton(onClick = { Knowledge.delete(c, e.id); entries = Knowledge.all(c) }) { Text("Delete") }
    }
}

@Composable
fun TasksTab() {
    val c = LocalContext.current
    var interrupted by remember { mutableStateOf(TaskJournal.interrupted(c)) }
    var recent by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(Unit) {
        recent = withContext(Dispatchers.IO) {
            UltronDatabase.getInstance(c).taskHistoryDao().recent(25).map { "${it.status}: ${it.title}" }
        }
    }
    interrupted?.let {
        Line(it, Color(0xFFFFC46B))
        Line("Say \"continue my task\" to finish it. Finished steps will not be repeated.")
        TextButton(onClick = { TaskJournal.discard(c); interrupted = null }) { Text("Forget it") }
    } ?: Line("No interrupted task.")
    PromptBuilder.last?.let { (said, built) -> Line("LAST PROMPT\nYou said: $said\nULTRON made: $built") }
    Line("RECENT TASKS", Color(0xFF22E3FF))
    if (recent.isEmpty()) Line("Nothing yet.")
    recent.forEach { Line(it) }
}

@Composable
fun AlertsTab() {
    val c = LocalContext.current
    var app by remember { mutableStateOf("") }
    var muted by remember { mutableStateOf(MutedApps.all(c)) }
    Line(NotificationDigest.summary(c))
    Line("MUTED APPS", Color(0xFF22E3FF))
    OutlinedTextField(app, { app = it }, label = { Text("App to mute, e.g. instagram") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    TextButton(onClick = { MutedApps.set(c, app, true); app = ""; muted = MutedApps.all(c) }) { Text("Mute") }
    muted.forEach { name ->
        TextButton(onClick = { MutedApps.set(c, name, false); muted = MutedApps.all(c) }) { Text("Unmute $name") }
    }
}

/** Lets the Boss measure real battery use instead of guessing. */
@Composable
fun BatteryTest() {
    val c = LocalContext.current
    val prefs = remember { c.getSharedPreferences("ultron_v6_battery", Context.MODE_PRIVATE) }
    var start by remember { mutableStateOf(prefs.getLong("at", 0L)) }
    var message by remember { mutableStateOf(prefs.getString("last", "").orEmpty()) }

    Line("BATTERY TEST", Color(0xFF22E3FF))
    Line("Unplug, press Start, use the phone as you want to test (for example wake word on, screen off), come back after an hour and press Stop.")
    if (start == 0L) Button(onClick = {
        val now = BatteryBrain.snapshot(c)
        start = System.currentTimeMillis()
        prefs.edit().putLong("at", start).putInt("percent", now.percent).putBoolean("charged", now.charging).apply()
        message = "Started at ${now.percent}%."
    }) { Text("Start") }
    else Button(onClick = {
        val now = BatteryBrain.snapshot(c)
        val charged = prefs.getBoolean("charged", false) || now.charging || now.percent > prefs.getInt("percent", 0)
        message = BatteryMath.report(prefs.getInt("percent", now.percent), now.percent, System.currentTimeMillis() - start, charged)
        start = 0L
        prefs.edit().remove("at").putString("last", message).apply()
    }) { Text("Stop and report") }
    if (message.isNotBlank()) Line(message)
}
