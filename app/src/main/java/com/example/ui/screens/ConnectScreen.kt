package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.UltronSettings
import com.example.ui.ConnectionStatus
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloOutline
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.HoloVoid
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SteelBlue

/**
 * Full-screen "Connect" page: the user pastes their own API keys after installing.
 * Keys are stored only on the phone.
 */
@Composable
fun ConnectDialog(
    settings: UltronSettings,
    status: ConnectionStatus,
    onSaveAndTest: (gemini: String, model: String, eleven: String, voiceId: String, deepSeek: String) -> Unit,
    onDismiss: () -> Unit
) {
    var gemini by remember { mutableStateOf(settings.geminiApiKey) }
    var model by remember { mutableStateOf(settings.geminiModel) }
    var eleven by remember { mutableStateOf(settings.elevenLabsApiKey) }
    var voiceId by remember { mutableStateOf(settings.selectedVoiceId) }
    var deepSeek by remember { mutableStateOf(settings.deepSeekApiKey) }
    var claude by remember { mutableStateOf(settings.claudeApiKey) }
    var offline by remember { mutableStateOf(settings.offlineMode) }
    val prefScope = androidx.compose.runtime.rememberCoroutineScope()
    var showKeys by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun open(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(HoloVoid)
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "CONNECT ULTRON",
                    style = MaterialTheme.typography.headlineSmall,
                    color = HoloCyan,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showKeys = !showKeys }) {
                    Icon(
                        if (showKeys) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (showKeys) "Hide keys" else "Show keys",
                        tint = SteelBlue
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = SteelBlue)
                }
            }
            Text(
                "Paste your keys once. They are saved only on this phone and sent only to Google and ElevenLabs.",
                style = MaterialTheme.typography.bodySmall,
                color = SteelBlue
            )

            SectionCard("GOOGLE GEMINI (required)") {
                KeyField("Gemini API key", gemini, showKeys, secret = true) { gemini = it }
                KeyField("Model (optional)", model, true, secret = false, hint = "Leave empty for default") { model = it }
                StatusLine(status.geminiOk, status.geminiMessage)
                TextButton(onClick = { open("https://aistudio.google.com/app/apikey") }) {
                    Text("Get a free Gemini key", color = HoloCyan)
                }
            }

            SectionCard("ELEVENLABS VOICE") {
                KeyField("ElevenLabs API key", eleven, showKeys, secret = true) { eleven = it }
                KeyField("Voice ID", voiceId, true, secret = false) { voiceId = it }
                StatusLine(status.elevenLabsOk, status.elevenLabsMessage)
                TextButton(onClick = { open("https://elevenlabs.io/app/voice-library") }) {
                    Text("Find voice IDs on ElevenLabs", color = HoloCyan)
                }
            }

            SectionCard("DEEPSEEK (optional, for deep research)") {
                KeyField("DeepSeek API key", deepSeek, showKeys, secret = true) { deepSeek = it }
            }

            SectionCard("ANTHROPIC CLAUDE (optional — coding, app building, writing)") {
                KeyField("Claude API key", claude, showKeys, secret = true) { claude = it }
                Text(
                    "ULTRON khud chunega: coding/apps → Claude, web research → Gemini, backup → DeepSeek.",
                    style = MaterialTheme.typography.bodySmall, color = SteelBlue
                )
                TextButton(onClick = { open("https://console.anthropic.com/settings/keys") }) {
                    Text("Get a Claude key", color = HoloCyan)
                }
            }

            SectionCard("OFFLINE MODE") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Sirf phone ke kaam, bina internet (call, apps, alarm, torch, music)",
                        style = MaterialTheme.typography.bodySmall, color = SteelBlue,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.Switch(checked = offline, onCheckedChange = { offline = it })
                }
            }

            Button(
                onClick = {
                    val repo = com.example.data.local.UltronPreferencesRepository(context)
                    com.example.data.local.ApiKeys.userClaude = claude.trim()
                    com.example.data.local.ApiKeys.offline = offline
                    prefScope.launch { repo.setClaudeKey(claude); repo.setOfflineMode(offline) }
                    onSaveAndTest(gemini.trim(), model.trim(), eleven.trim(), voiceId.trim(), deepSeek.trim())
                },
                enabled = !status.testing,
                colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = HoloVoid),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (status.testing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = HoloVoid, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Testing...")
                } else {
                    Text("SAVE & TEST")
                }
            }

            if (status.geminiOk == true) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = HoloVoid),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("DONE - START USING ULTRON") }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = HoloSurface),
        border = BorderStroke(1.dp, HoloOutline),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = HoloCyan)
            content()
        }
    }
}

@Composable
private fun KeyField(
    label: String,
    value: String,
    visible: Boolean,
    secret: Boolean,
    hint: String? = null,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.trim()) },
        label = { Text(label) },
        placeholder = hint?.let { { Text(it) } },
        singleLine = true,
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun StatusLine(ok: Boolean?, message: String) {
    if (ok == null || message.isBlank()) return
    val notSet = message.startsWith("Not set")
    val color = when {
        ok -> SignalEmerald
        notSet -> SignalAmber
        else -> SignalCritical
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(message, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
