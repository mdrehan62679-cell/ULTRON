package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloOutlineSubtle
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.HoloVoid
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SteelBlue
import com.example.v6.CoreState
import com.example.v6.V6HubActivity
import java.util.Calendar

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning, Boss."
    in 12..16 -> "Good afternoon, Boss."
    in 17..20 -> "Good evening, Boss."
    else -> "Working late, Boss?"
}

private fun isOnline(context: android.content.Context): Boolean {
    val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
    val caps = manager.getNetworkCapabilities(manager.activeNetwork)
    return caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

/** The simple home screen: brand, status, core, one voice control, text input and four shortcuts. */
@Composable
fun NeuralHomeScreen(onTalk: () -> Unit, onSend: (String) -> Unit, onDocuments: () -> Unit) {
    val context = LocalContext.current
    val online = remember { isOnline(context) }
    var text by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf("") }

    fun send() {
        if (text.isBlank()) return
        onSend(if (mode.isBlank()) text.trim() else "$mode: ${text.trim()}")
        text = ""
        mode = ""
    }

    Column(
        modifier = Modifier.fillMaxSize().background(HoloVoid).imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("U L T R O N", style = MaterialTheme.typography.titleMedium, color = HoloCyan, modifier = Modifier.weight(1f))
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (online) SignalEmerald else SignalAmber))
            Text(if (online) "  Online" else "  Offline", style = MaterialTheme.typography.labelSmall, color = SteelBlue)
        }
        Box(
            Modifier.padding(top = 12.dp).size(280.dp).testTag("neural_core")
                .clickable(onClickLabel = "Talk to ULTRON", onClick = onTalk),
            contentAlignment = Alignment.Center
        ) {
            com.example.v6.mask.VoiceMask(CoreState.IDLE, 0f, Modifier.size(280.dp))
        }
        Text(greeting(), fontSize = 22.sp, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        FilledIconButton(onClick = onTalk, modifier = Modifier.size(72.dp).testTag("home_talk_button")) {
            Icon(Icons.Filled.Mic, contentDescription = "Talk to ULTRON", modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth().testTag("home_input"),
            shape = RoundedCornerShape(24.dp),
            singleLine = true,
            placeholder = { Text(if (mode.isBlank()) "Ask ULTRON" else "$mode: type your request") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            trailingIcon = {
                IconButton(onClick = { send() }) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send") }
            }
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Shortcut("Research", mode == "Research", Modifier.weight(1f)) { mode = if (mode == "Research") "" else "Research" }
            Shortcut("Coding", mode == "Coding", Modifier.weight(1f)) { mode = if (mode == "Coding") "" else "Coding" }
            Shortcut("Documents", false, Modifier.weight(1f), onDocuments)
            Shortcut("Computer", false, Modifier.weight(1f)) { V6HubActivity.open(context, "Laptop") }
        }
    }
}

@Composable
private fun Shortcut(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        color = HoloSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (selected) HoloCyan else HoloOutlineSubtle)
    ) {
        Text(
            label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
            color = if (selected) HoloCyan else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 14.dp), maxLines = 1
        )
    }
}

/** Everything that is not needed every day, one tap away. */
@Composable
fun WorkspaceScreen(items: List<Pair<String, () -> Unit>>) {
    Column(
        Modifier.fillMaxSize().background(HoloVoid).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Workspace", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        items.forEach { (label, open) ->
            Surface(
                onClick = open,
                modifier = Modifier.fillMaxWidth().testTag("workspace_$label"),
                color = HoloSurface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, HoloOutlineSubtle)
            ) {
                Text(label, Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
