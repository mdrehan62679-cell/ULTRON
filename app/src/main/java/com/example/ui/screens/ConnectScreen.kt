package com.example.ui.screens

import com.example.ui.glass.GlassSwitch
import com.example.v6.holoBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import com.example.data.local.UltronPreferencesRepository
import com.example.data.local.UltronSettings
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloVoid
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SteelBlue

/**
 * "AI Brains" — ULTRON is 100% free: there are NO API keys, NO subscriptions and NO key entry.
 * The built-in keyless brain handles chat, deep research, the ClaudeCore agent and web research.
 * The only switch here is offline mode (phone-only commands, no internet calls).
 */
@Composable
fun BrainsDialog(
    settings: UltronSettings,
    onDismiss: () -> Unit
) {
    var offline by remember { mutableStateOf(settings.offlineMode) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .holoBackground()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "AI Brains",
                    style = MaterialTheme.typography.headlineSmall,
                    color = HoloCyan,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                "ULTRON 100% FREE hai — koi API key nahi, koi subscription nahi, kuch bhi paste karne ki zaroorat nahi. Sab kuch built-in chalta hai.",
                style = MaterialTheme.typography.bodySmall,
                color = SteelBlue
            )

            BrainCard("Built-in Free Brain", "ACTIVE • Chat, planning, tools — bina kisi key ke")
            BrainCard("Deep Research", "ACTIVE • DeepSeek-style analysis, verified web sources ke saath")
            BrainCard("ClaudeCore Agent", "ACTIVE • Claude-Code-style multi-step agent (deep_agent)")
            BrainCard("Live Web Research", "ACTIVE • Real sources, kabhi fake citation nahi")
            BrainCard("On-device Model (optional)", "V6 Hub > Models se apna .litertlm model import kar sakte hain — ye poori tarah phone par chalta hai")

            SectionCard("Offline mode") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Sirf phone ke kaam, bina internet (call, apps, alarm, torch, music)",
                        style = MaterialTheme.typography.bodySmall, color = SteelBlue,
                        modifier = Modifier.weight(1f)
                    )
                    GlassSwitch(checked = offline, onCheckedChange = {
                        offline = it
                        com.example.data.local.BrainMode.offline = it
                        scope.launch { UltronPreferencesRepository(context).setOfflineMode(it) }
                    })
                }
            }

            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = SignalEmerald, contentColor = HoloVoid),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) { Text("Done") }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun BrainCard(title: String, detail: String) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF16202B))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SignalEmerald, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = HoloCyan)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(detail, style = MaterialTheme.typography.bodySmall, color = SteelBlue)
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    com.example.ui.glass.GlassFold(title, open = true) { content() }
}
