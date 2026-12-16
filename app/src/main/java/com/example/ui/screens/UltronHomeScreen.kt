package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.agent.AttachmentStore
import com.example.agent.ChatAttachment
import com.example.data.ai.WebResearchEngine
import com.example.data.ai.WebSource
import com.example.data.local.ConversationMessageEntity
import com.example.data.local.UltronSettings
import com.example.data.voice.SpeechEngineKind
import com.example.data.voice.VoiceInputState
import com.example.data.voice.VoiceOutputState
import com.example.ui.CorePhase
import com.example.ui.UltronUiState
import com.example.ui.components.HolographicVoiceOrb
import com.example.ui.components.PendingAttachmentsStrip
import com.example.ui.components.SentAttachments
import com.example.ui.theme.ArcBlue
import com.example.ui.theme.HoloBase
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloCyanContainer
import com.example.ui.theme.HoloOutline
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.HoloSurfaceHigh
import com.example.ui.theme.HoloVoid
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalViolet

private val QuickVoicePrompts = listOf(
    "Research latest Snapdragon chips in Hinglish",
    "WhatsApp kholo",
    "Subah 7 baje ka alarm lagao",
    "Wi-Fi settings kholo",
    "Yaad rakhna mujhe crisp Hinglish answers pasand hain",
    "Notifications padho"
)

@Composable
fun UltronHomeScreen(
    uiState: UltronUiState,
    settings: UltronSettings,
    messages: List<ConversationMessageEntity>,
    voiceInput: VoiceInputState,
    voiceOutput: VoiceOutputState,
    isBgServiceActive: Boolean,
    onOrbTap: () -> Unit,
    onInterruptVoice: () -> Unit,
    onSendCommand: (String) -> Unit,
    onToggleContinuous: (Boolean) -> Unit,
    onClearChat: () -> Unit,
    onSpeakText: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onExecuteAction: (String, String) -> Unit,
    pendingAttachments: List<ChatAttachment> = emptyList(),
    onPickPhoto: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    onPickFile: () -> Unit = {},
    onRemoveAttachment: (String) -> Unit = {},
    onOpenAttachment: (ChatAttachment) -> Unit = {},
    onOpenDocuments: () -> Unit = {},
    onPhotosToPdf: () -> Unit = {}
) {
    var inputText by remember { mutableStateOf("") }
    val orbContext = androidx.compose.ui.platform.LocalContext.current
    var attachMenuOpen by remember { mutableStateOf(false) }
    val canSend = inputText.isNotBlank() || pendingAttachments.isNotEmpty()
    val listState = rememberLazyListState()

    val corePhase = when {
        voiceInput.isListening -> CorePhase.LISTENING
        uiState.isThinking || voiceOutput.isSynthesizing -> CorePhase.THINKING
        voiceOutput.isSpeaking -> CorePhase.SPEAKING
        else -> CorePhase.IDLE
    }

    LaunchedEffect(messages.size, uiState.streamingReply.length) {
        val total = messages.size + if (uiState.streamingReply.isNotBlank()) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF061126), HoloVoid, HoloVoid)
                )
            )
            .imePadding()
    ) {
        // Futuristic JARVIS-style HUD Top Identity Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (isBgServiceActive) SignalEmerald else HoloCyan)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ULTRON",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = HoloCyanContainer,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, HoloCyan.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = settings.speechLanguage.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = HoloCyan,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Router: ${uiState.activeProviderLabel} • ${
                        when (voiceOutput.engineKind) {
                            SpeechEngineKind.ELEVENLABS -> "ElevenLabs"
                            SpeechEngineKind.FREE_ONLINE -> "Free voice"
                            SpeechEngineKind.DEVICE_TTS -> "Device TTS"
                        }
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onOpenDocuments,
                    modifier = Modifier.testTag("open_documents_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = "Open documents (PDF, Word, PowerPoint)",
                        tint = HoloCyan
                    )
                }
                IconButton(
                    onClick = { onToggleContinuous(!settings.continuousListening) },
                    modifier = Modifier.testTag("toggle_continuous_listening")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AllInclusive,
                        contentDescription = "Toggle continuous listening",
                        tint = if (settings.continuousListening) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (messages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Clear conversation",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        com.example.v6.V6Dashboard()

        // Holographic Orb + Live Transcript / Interruption Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            HolographicVoiceOrb(
                phase = corePhase,
                rmsLevel = voiceInput.rmsLevel,
                onTap = {
                    // With conversation mode on, a tap starts the hands-free screen.
                    if (settings.continuousListening && corePhase == CorePhase.IDLE) com.example.v6.VoiceModeActivity.open(orbContext)
                    else onOrbTap()
                },
                size = if (messages.isEmpty()) 176.dp else 132.dp
            )

            Spacer(modifier = Modifier.height(6.dp))

            if (voiceInput.partialText.isNotBlank()) {
                Surface(
                    color = HoloSurfaceHigh,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "\"${voiceInput.partialText}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SignalEmerald,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            } else if (voiceOutput.isSpeaking || voiceOutput.isSynthesizing) {
                FilledTonalButton(
                    onClick = onInterruptVoice,
                    modifier = Modifier.testTag("interrupt_voice_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.StopCircle,
                        contentDescription = "Interrupt speech",
                        tint = SignalCritical,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Interrupt Voice", color = SignalCritical)
                }
            } else {
                Text(
                    text = "Wake word: \"Ultron\" (ULTRON MODE ON) • Tap orb to speak Hindi / Hinglish / English",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Quick Action Prompt Strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(QuickVoicePrompts) { prompt ->
                AssistChip(
                    onClick = { onSendCommand(prompt) },
                    label = {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = HoloCyan,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = HoloSurface,
                        labelColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, HoloOutline)
                )
            }
        }

        // Error or Voice Error Banner
        val activeError = uiState.errorMessage ?: voiceInput.errorText
        if (!activeError.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = activeError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Conversation Stream
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && uiState.streamingReply.isBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = HoloSurface),
                        border = BorderStroke(1.dp, HoloOutline),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "ULTRON Online — Ready, Boss",
                                style = MaterialTheme.typography.titleMedium,
                                color = HoloCyan
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Main Hindi, Hinglish aur English samajhta hun. Phone ke kaam turant (offline bhi), aur baaki ke liye apni AI team khud chunta hun: Gemini + Google Search live info ke liye, Claude coding aur writing ke liye, DeepSeek backup ke liye. Aapki baatein main yaad rakhta hun.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                ConversationBubble(
                    message = msg,
                    onSpeak = { onSpeakText(msg.content) },
                    onOpenUrl = onOpenUrl,
                    onExecuteAction = onExecuteAction,
                    onOpenAttachment = onOpenAttachment
                )
            }

            if (uiState.isThinking || uiState.streamingReply.isNotBlank()) {
                item {
                    StreamingBubble(
                        providerLabel = uiState.activeProviderLabel,
                        text = uiState.streamingReply.ifBlank { "Routing request & synthesizing intelligence…" },
                        sources = uiState.streamingSources,
                        onOpenUrl = onOpenUrl
                    )
                }
            }
        }

        // Text Command Input Backup + Attach + Mic Trigger
        Surface(
            color = HoloBase,
            border = BorderStroke(1.dp, HoloOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
          Column {
            PendingAttachmentsStrip(
                attachments = pendingAttachments,
                onRemove = onRemoveAttachment,
                onOpen = onOpenAttachment,
                onMakePdf = onPhotosToPdf
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    IconButton(
                        onClick = { attachMenuOpen = true },
                        modifier = Modifier.size(44.dp).testTag("attach_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AttachFile,
                            contentDescription = "Attach photo or file",
                            tint = if (pendingAttachments.isNotEmpty()) SignalEmerald else HoloCyan
                        )
                    }
                    DropdownMenu(expanded = attachMenuOpen, onDismissRequest = { attachMenuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Photo (gallery)") },
                            leadingIcon = { Icon(Icons.Filled.PhotoLibrary, null, tint = HoloCyan) },
                            onClick = { attachMenuOpen = false; onPickPhoto() }
                        )
                        DropdownMenuItem(
                            text = { Text("Camera") },
                            leadingIcon = { Icon(Icons.Filled.CameraAlt, null, tint = HoloCyan) },
                            onClick = { attachMenuOpen = false; onTakePhoto() }
                        )
                        DropdownMenuItem(
                            text = { Text("File (PDF / Word / PPT)") },
                            leadingIcon = { Icon(Icons.Filled.Description, null, tint = HoloCyan) },
                            onClick = { attachMenuOpen = false; onPickFile() }
                        )
                        DropdownMenuItem(
                            text = { Text("My documents") },
                            leadingIcon = { Icon(Icons.Filled.FolderOpen, null, tint = HoloCyan) },
                            onClick = { attachMenuOpen = false; onOpenDocuments() }
                        )
                    }
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = "Type command (Hindi / Hinglish / English)…",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HoloCyan,
                        unfocusedBorderColor = HoloOutline,
                        focusedContainerColor = HoloSurface,
                        unfocusedContainerColor = HoloSurface
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (canSend) {
                                onSendCommand(inputText)
                                inputText = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_text_input")
                )

                Spacer(modifier = Modifier.width(8.dp))

                if (canSend) {
                    FilledIconButton(
                        onClick = {
                            onSendCommand(inputText)
                            inputText = ""
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = HoloCyan,
                            contentColor = HoloVoid
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send command"
                        )
                    }
                } else {
                    FilledIconButton(
                        onClick = onOrbTap,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (voiceInput.isListening) SignalEmerald else ArcBlue,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mic_command_button")
                    ) {
                        Icon(
                            imageVector = if (voiceInput.isListening) Icons.Filled.GraphicEq else Icons.Filled.Mic,
                            contentDescription = "Activate voice input"
                        )
                    }
                }
            }
          }
        }
    }
}

@Composable
private fun ConversationBubble(
    message: ConversationMessageEntity,
    onSpeak: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onExecuteAction: (String, String) -> Unit,
    onOpenAttachment: (ChatAttachment) -> Unit
) {
    val isUser = message.role == "user"
    val sources = remember(message.sourcesJson) {
        WebResearchEngine.deserializeSources(message.sourcesJson)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isUser) ArcBlue.copy(alpha = 0.24f) else HoloSurface
            ),
            border = BorderStroke(
                1.dp,
                if (isUser) ArcBlue.copy(alpha = 0.55f) else HoloOutline
            ),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            modifier = Modifier.fillMaxWidth(if (isUser) 0.86f else 0.94f)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (!isUser) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val badgeColor = when {
                            message.providerUsed.contains("DeepSeek", true) -> SignalViolet
                            message.providerUsed.contains("Control", true) -> SignalEmerald
                            else -> HoloCyan
                        }
                        Text(
                            text = "ULTRON • ${message.providerUsed.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor
                        )
                        IconButton(
                            onClick = onSpeak,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VolumeUp,
                                contentDescription = "Replay voice response",
                                tint = HoloCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                if (message.actionType == "ATTACHMENTS") {
                    val attached = remember(message.actionPayload) { AttachmentStore.fromJson(message.actionPayload) }
                    SentAttachments(attached, onOpenAttachment)
                    Spacer(modifier = Modifier.height(6.dp))
                }

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (message.actionType != "NONE" && message.actionLabel.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = { onExecuteAction(message.actionType, message.actionPayload) }
                    ) {
                        Text(message.actionLabel, style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (sources.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    SourcesBlock(sources = sources, onOpenUrl = onOpenUrl)
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(
    providerLabel: String,
    text: String,
    sources: List<WebSource>,
    onOpenUrl: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = HoloSurfaceHigh),
        border = BorderStroke(1.dp, HoloCyan.copy(alpha = 0.6f)),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(0.94f)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "ULTRON • ${providerLabel.uppercase()} (LIVE)",
                style = MaterialTheme.typography.labelSmall,
                color = HoloCyan,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (sources.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                SourcesBlock(sources = sources, onOpenUrl = onOpenUrl)
            }
        }
    }
}

@Composable
private fun SourcesBlock(
    sources: List<WebSource>,
    onOpenUrl: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "VERIFIED WEB SOURCES",
            style = MaterialTheme.typography.labelSmall,
            color = HoloCyan
        )
        sources.forEachIndexed { idx, source ->
            Surface(
                color = HoloBase,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, HoloOutline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenUrl(source.url) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "[${idx + 1}] ${source.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open source link",
                        tint = HoloCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
