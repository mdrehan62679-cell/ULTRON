package com.example.ui.screens

import com.example.ui.glass.GlassFold
import com.example.ui.glass.GlassSwitch
import com.example.v6.holoBackground
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.example.power.BatteryBrain
import com.example.power.PowerMode
import com.example.power.rememberEcoVisuals
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.MemoryEntity
import com.example.data.local.SpeechLanguageMode
import com.example.data.local.UltronSettings
import com.example.ui.PermissionSnapshot
import com.example.ui.UltronUiState
import com.example.ui.theme.HoloBase
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloCyanContainer
import com.example.ui.theme.HoloOutline
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.HoloVoid
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import com.example.ui.theme.SteelBlue
import com.example.ui.theme.SignalViolet

private enum class SystemSubTab(val label: String) {
    MEMORY("Memory"),
    AI_VOICE("Voice & AI"),
    PRIVACY("Privacy & Perms")
}

@Composable
fun SystemHubScreen(
    uiState: UltronUiState,
    settings: UltronSettings,
    memories: List<MemoryEntity>,
    isBgServiceActive: Boolean,
    onSearchMemory: (String) -> Unit,
    onAddMemory: (String, String, String, String) -> Unit,
    onEditMemory: (MemoryEntity, String, String, String, String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onRequestClearMemories: () -> Unit,
    onTestVoice: () -> Unit,
    onSetAutoSpeak: (Boolean) -> Unit,
    onSetContinuousListening: (Boolean) -> Unit,
    onSetSpeechLanguage: (SpeechLanguageMode) -> Unit,
    onSetWakeWord: (String) -> Unit,
    onSetPreferDeepSeek: (Boolean) -> Unit,
    onSetEnableWebSearch: (Boolean) -> Unit,
    onSetAutoLearn: (Boolean) -> Unit,
    onToggleBackgroundService: (Boolean) -> Unit,
    onRequestRuntimePermission: (String) -> Unit,
    onOpenSettings: (String) -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onOpenConnect: () -> Unit = {},
    initialPage: String = "MEMORY"
) {
    var activeSubTab by remember { mutableStateOf(SystemSubTab.valueOf(initialPage)) }
    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<MemoryEntity?>(null) }
    var wakeWordDraft by remember(settings.wakeWord) { mutableStateOf(settings.wakeWord) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .holoBackground()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = "Details",
                style = MaterialTheme.typography.headlineSmall,
                color = HoloCyan
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SystemSubTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeSubTab == tab,
                        onClick = { activeSubTab = tab },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HoloCyanContainer,
                            selectedLabelColor = HoloCyan
                        )
                    )
                }
            }
        }

        when (activeSubTab) {
            SystemSubTab.MEMORY -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
 GlassFold("Saved memories") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Memory, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("LOCAL VECTOR MEMORY (${memories.size})", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                    }
                                    Button(
                                        onClick = { showAddMemoryDialog = true },
                                        colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = HoloVoid),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("add_memory_button")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Add", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = uiState.memorySearchQuery,
                                    onValueChange = onSearchMemory,
                                    placeholder = { Text("Semantic vector search (Hindi/Hinglish/English)…", style = MaterialTheme.typography.bodySmall) },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = HoloCyan, unfocusedBorderColor = HoloOutline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("memory_search_input")
                                )
                                if (memories.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = onRequestClearMemories,
                                        border = BorderStroke(1.dp, SignalCritical.copy(alpha = 0.6f))
                                    ) {
                                        Text("Clear All Memories", color = SignalCritical, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
}

                    val displayed = if (uiState.memorySearchQuery.isNotBlank()) {
                        uiState.memorySearchResults.map { it.memory to (it.similarity * 100).toInt() }
                    } else {
                        memories.map { it to null }
                    }

                    if (displayed.isEmpty()) {
                        item {
                            Text(
                                text = "No memories stored yet. Tell ULTRON \"Yaad rakhna...\" or tap Add above to store preferences, instructions, and ongoing tasks locally.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(displayed, key = { it.first.id }) { (mem, scorePct) ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = HoloSurface),
                                border = BorderStroke(1.dp, HoloOutline),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${mem.category.uppercase()}" + if (scorePct != null) " • $scorePct% MATCH" else " • 256-D VECTOR",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (scorePct != null) SignalEmerald else HoloCyan
                                        )
                                        Row {
                                            IconButton(
                                                onClick = { editingMemory = mem },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Filled.Edit, contentDescription = "Edit memory", tint = HoloCyan, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(
                                                onClick = { onDeleteMemory(mem.id) },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete memory", tint = SignalCritical, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    Text(mem.title, style = MaterialTheme.typography.titleSmall)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(mem.content, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            SystemSubTab.AI_VOICE -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // AI Brains info
                    item {
 GlassFold("AI keys") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("AI BRAINS & VOICE", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                    Text(
                                        "Free brain active — no API keys, no subscription",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SignalEmerald
                                    )
                                }
                                FilledTonalButton(onClick = onOpenConnect) {
                                    Text("Brains", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
}

                    // Multi-AI Provider Routing Card
                    item {
 GlassFold("AI providers") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("MULTI-AI ROUTER & PROVIDERS", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                ProviderStatusRow(
                                    "Built-in Free Brain",
                                    "ACTIVE • Chat, planning & tools — no key needed",
                                    SignalEmerald
                                )
                                ProviderStatusRow(
                                    "Deep Research (DeepSeek-style)",
                                    "ACTIVE • Technical research on verified web sources",
                                    SignalViolet
                                )
                                ProviderStatusRow("Live Web Search Engine", "ACTIVE • Real Source Verification", HoloCyan)

                                SettingToggleRow("Route Research to DeepSeek", settings.preferDeepSeekForResearch, onSetPreferDeepSeek)
                                SettingToggleRow("Live Web Research & Citations", settings.enableWebSearch, onSetEnableWebSearch)
                                SettingToggleRow("Auto-Learn Personal Memories", settings.autoLearnMemories, onSetAutoLearn)
                            }
                        }
                    }
}

                    // LIVE device card: real-time battery/thermal for the Boss's phone
                    item {
 GlassFold("Device Live") {
                        val appContext = androidx.compose.ui.platform.LocalContext.current
                        val live = androidx.compose.runtime.produceState(
                            initialValue = com.example.power.MotoTuning.live(appContext),
                            producer = {
                                while (true) {
                                    value = com.example.power.MotoTuning.live(appContext)
                                    kotlinx.coroutines.delay(5000)
                                }
                            }
                        )
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("DEVICE LIVE • " + com.example.power.MotoTuning.deviceLabel(), style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                val snap = live.value
                                Text(
                                    "${snap.batteryPercent}%  ${if (snap.charging) "• charging" else "• battery"}  •  ${snap.tempC}°C",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SignalEmerald
                                )
                                Text(
                                    "Thermal: ${snap.thermalHint} • Profile: ${snap.profile.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SteelBlue
                                )
                                Text(
                                    "Live updates har 5 second mein refresh hote hain — ULTRON apne battery/voice profiles isi data se tune karta hai.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SteelBlue
                                )
                            }
                        }
                    }
}

                    // Voice card
                    item {
 GlassFold("Voice") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("ULTRON VOICE", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                    FilledTonalButton(onClick = onTestVoice) {
                                        Icon(Icons.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Test", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                ProviderStatusRow("${com.example.data.voice.UltronVoiceEngine.VOICE_NAME} (permanent)", "ACTIVE • on this phone, no internet", SignalEmerald)

                                Text("Speech Recognition Language", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(SpeechLanguageMode.entries) { mode ->
                                        FilterChip(
                                            selected = settings.speechLanguage == mode,
                                            onClick = { onSetSpeechLanguage(mode) },
                                            label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                }

                                SettingToggleRow("Auto-Speak Responses", settings.autoSpeakReplies, onSetAutoSpeak)
                                SettingToggleRow("Continuous Listening (While Active)", settings.continuousListening, onSetContinuousListening)

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = wakeWordDraft,
                                        onValueChange = { wakeWordDraft = it },
                                        label = { Text("Wake Word Phrase") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    FilledTonalButton(onClick = { onSetWakeWord(wakeWordDraft) }) {
                                        Text("Save")
                                    }
                                }
                            }
                        }
                    }
}

                    // Android Background Operation & Battery Guidance
                    item {
 GlassFold("Background assistant") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("BACKGROUND VOICE SERVICE", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                PowerModePicker()
                                SettingToggleRow(
                                    label = "Foreground Microphone Service (${if (isBgServiceActive) "RUNNING" else "STOPPED"})",
                                    checked = isBgServiceActive,
                                    onCheckedChange = onToggleBackgroundService
                                )
                                Text(
                                    text = "Android OS enforces battery optimization and background microphone limits. Keep ULTRON set to Unrestricted battery on Motorola Edge 70 Fusion for best background responsiveness. Uninterrupted always-on screen-off hotword capture is subject to Android OS policies.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(onClick = { onOpenSettings("battery") }) {
                                    Text("Open Battery Optimization Settings", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
}
                }
            }

            SystemSubTab.PRIVACY -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Explicit Strict Zero-Gallery Privacy Shield
                    item {
 GlassFold("Gallery privacy") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SignalEmeraldContainer),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Block, contentDescription = null, tint = SignalEmerald)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("GALLERY ACCESS: PERMANENTLY BLOCKED", style = MaterialTheme.typography.labelLarge, color = SignalEmerald)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "ULTRON declares ZERO photo or video permissions (no READ_MEDIA_IMAGES, no READ_MEDIA_VIDEO, no READ_MEDIA_VISUAL_USER_SELECTED, no camera roll access). Personal photos are never scanned, read, or uploaded.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
}

                    // Permission Matrix
                    item {
 GlassFold("Permissions") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Security, contentDescription = null, tint = HoloCyan)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("PERMISSION MANAGEMENT", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                }
                                PermissionStatusRow(
                                    title = "Microphone (RECORD_AUDIO)",
                                    granted = uiState.permissions.micGranted,
                                    onAction = { onRequestRuntimePermission(android.Manifest.permission.RECORD_AUDIO) }
                                )
                                PermissionStatusRow(
                                    title = "Notifications (POST_NOTIFICATIONS)",
                                    granted = uiState.permissions.notificationsGranted,
                                    onAction = {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                            onRequestRuntimePermission(android.Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            onOpenSettings("app")
                                        }
                                    }
                                )
                                PermissionStatusRow(
                                    title = "Contacts (READ_CONTACTS)",
                                    granted = uiState.permissions.contactsGranted,
                                    onAction = { onRequestRuntimePermission(android.Manifest.permission.READ_CONTACTS) }
                                )
                                PermissionStatusRow(
                                    title = "Phone State (READ_PHONE_STATE)",
                                    granted = uiState.permissions.phoneStateGranted,
                                    onAction = { onRequestRuntimePermission(android.Manifest.permission.READ_PHONE_STATE) }
                                )
                                PermissionStatusRow(
                                    title = "Notification Reader Access",
                                    granted = uiState.permissions.notificationListenerGranted,
                                    onAction = { onOpenSettings("notification") }
                                )
                                PermissionStatusRow(
                                    title = "Android Call Screening Role",
                                    granted = uiState.permissions.callScreeningRoleGranted,
                                    onAction = onRequestCallScreeningRole
                                )
                            }
                        }
                    }
}
                }
            }
        }
    }

    if (showAddMemoryDialog) {
        MemoryEditorDialog(
            initial = null,
            onDismiss = { showAddMemoryDialog = false },
            onSave = { title, content, category, tags ->
                onAddMemory(title, content, category, tags)
                showAddMemoryDialog = false
            }
        )
    }

    editingMemory?.let { current ->
        MemoryEditorDialog(
            initial = current,
            onDismiss = { editingMemory = null },
            onSave = { title, content, category, tags ->
                onEditMemory(current, title, content, category, tags)
                editingMemory = null
            }
        )
    }
}

@Composable
private fun ProviderStatusRow(name: String, status: String, tint: androidx.compose.ui.graphics.Color) {
    Surface(
        color = HoloBase,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HoloOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(status, style = MaterialTheme.typography.labelSmall, color = tint)
        }
    }
}

@Composable
private fun SettingToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        GlassSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionStatusRow(title: String, granted: Boolean, onAction: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = Icons.Filled.VerifiedUser,
                contentDescription = null,
                tint = if (granted) SignalEmerald else SignalAmber,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = if (granted) "GRANTED" else "NOT GRANTED",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (granted) SignalEmerald else SignalAmber
                )
            }
        }
        if (!granted) {
            FilledTonalButton(onClick = onAction) {
                Text("Grant", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun MemoryEditorDialog(
    initial: MemoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var content by remember { mutableStateOf(initial?.content.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: "Preference") }
    var tags by remember { mutableStateOf(initial?.tags.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HoloSurface,
        title = { Text(if (initial == null) "Store Personal Memory" else "Edit Personal Memory", color = HoloCyan) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Memory Detail") }, minLines = 3)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("Preference", "Instruction", "Contact", "Task", "Context")) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, content, category, tags) },
                enabled = content.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PowerModePicker() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var mode by remember { mutableStateOf(BatteryBrain.mode(context)) }
    val eco = rememberEcoVisuals()
    Text("Battery Profile (now: ${if (eco) "Ultra Eco" else BatteryBrain.profile.value.label})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    androidx.compose.material3.OutlinedButton(onClick = { com.example.v6.V6HubActivity.open(context, "Models") }) {
        Text("Open V6 Hub (voice, models, laptop, security)", style = MaterialTheme.typography.labelSmall)
    }
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PowerMode.entries.forEach { option ->
            FilterChip(
                selected = mode == option,
                onClick = { mode = option; BatteryBrain.setMode(context, option) },
                label = { Text(option.label, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
    Text(
        "Auto switches to Ultra Eco at ${BatteryBrain.LOW_PERCENT}% or with Battery Saver. Ultra Eco stops animations and listens for \"Ultron\" only while the screen is on or the phone is charging.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
