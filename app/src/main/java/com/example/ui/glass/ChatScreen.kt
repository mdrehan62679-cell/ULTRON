package com.example.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.AttachmentStore
import com.example.agent.ChatAttachment
import com.example.data.ai.WebResearchEngine
import com.example.data.local.ConversationMessageEntity
import com.example.ui.components.PendingAttachmentsStrip
import com.example.ui.components.SentAttachments
import com.example.v6.CoreState
import com.example.v6.VoiceController
import com.example.v6.VoiceState

class ChatActions(
    val onSpeak: (String) -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onAction: (String, String) -> Unit,
    val onOpenAttachment: (ChatAttachment) -> Unit,
    val onRemoveAttachment: (String) -> Unit,
    val onPhotosToPdf: () -> Unit,
    val onPickPhoto: () -> Unit,
    val onTakePhoto: () -> Unit,
    val onPickFile: () -> Unit,
    val onDocuments: () -> Unit
)

/**
 * The one window where everything is said and shown. While the chat is empty the globe fills the
 * screen; once voice or typing starts it shrinks into an island and the captions take the space.
 */
@Composable
fun ChatScreen(
    messages: List<ConversationMessageEntity>,
    voice: VoiceController,
    thinking: Boolean,
    streaming: String,
    online: Boolean,
    text: String,
    mode: String,
    attachments: List<ChatAttachment>,
    actions: ChatActions,
    onText: (String) -> Unit,
    onSend: () -> Unit,
    onTalk: () -> Unit,
    onClearMode: () -> Unit
) {
    val empty = messages.isEmpty() && !voice.active && !thinking && streaming.isBlank()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (empty) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val globe = minOf(maxWidth, maxHeight - 60.dp, 360.dp).coerceAtLeast(80.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(globe).testTag("neural_core").clickable(
                            interactionSource = remember { MutableInteractionSource() }, indication = null,
                            onClickLabel = "Talk to ULTRON", onClick = onTalk
                        )
                    ) { com.example.v6.mask.VoiceMask(CoreState.IDLE, 0f, Modifier.fillMaxSize()) }
                    Text("How can I help you today?", color = Ink, fontSize = 20.sp)
                    if (!online) Text("Offline", color = InkSoft, fontSize = 12.sp)
                }
            }
        } else {
            if (voice.active) VoiceIsland(voice)
            Captions(messages, voice, thinking, streaming, actions, Modifier.weight(1f))
            if (!voice.active && thinking) WorkingCard()
        }
        if (mode.isNotBlank()) {
            Text(
                "$mode mode  ✕", color = Lavender, fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 8.dp).glass(RoundedCornerShape(14.dp)).clickable(onClick = onClearMode)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        PendingAttachmentsStrip(attachments, actions.onRemoveAttachment, actions.onOpenAttachment, actions.onPhotosToPdf)
        AttachableAskBar(text, onText, onSend, onTalk, actions, attachments.isNotEmpty())
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AttachableAskBar(
    text: String, onText: (String) -> Unit, onSend: () -> Unit, onTalk: () -> Unit, actions: ChatActions, hasFiles: Boolean
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        AskBar(text, "Ask anything...", onText, onSend, onTalk, canSend = text.isNotBlank() || hasFiles, onSparkle = { menu = true })
        DropdownMenu(menu, { menu = false }) {
            listOf(
                "Photo" to actions.onPickPhoto, "Camera" to actions.onTakePhoto,
                "File (PDF / Word / PPT)" to actions.onPickFile, "My documents" to actions.onDocuments
            ).forEach { (label, run) -> DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; run() }) }
        }
    }
}

/** The globe, folded into a small glass island above the captions. */
@Composable
private fun VoiceIsland(voice: VoiceController) {
    val core = when (voice.state) {
        VoiceState.THINKING -> CoreState.THINKING
        VoiceState.SPEAKING -> CoreState.SPEAKING
        VoiceState.LISTENING -> CoreState.LISTENING
        else -> CoreState.IDLE
    }
    Row(
        Modifier.padding(vertical = 6.dp).fillMaxWidth().glass(RoundedCornerShape(36.dp)).padding(8.dp).testTag("voice_island"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.example.v6.mask.VoiceMask(
            core, voice.micLevel,
            Modifier.size(60.dp).clickable(onClickLabel = "Interrupt or resume") { voice.toggleCore() }
        )
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(
                when (voice.state) {
                    VoiceState.LISTENING -> "Listening..."
                    VoiceState.THINKING -> "Working..."
                    VoiceState.SPEAKING -> "Speaking..."
                    VoiceState.PAUSED -> "Paused"
                    else -> "Starting..."
                },
                color = Ink, fontSize = 15.sp
            )
            Text(
                voice.note.ifBlank {
                    when (voice.state) {
                        VoiceState.LISTENING -> "Speak now..."
                        VoiceState.THINKING -> "Please wait a moment"
                        VoiceState.SPEAKING -> "Tap the globe to interrupt"
                        VoiceState.PAUSED -> "Tap the globe to resume"
                        else -> ""
                    }
                },
                color = InkSoft, fontSize = 12.sp, maxLines = 2
            )
        }
        if (voice.state == VoiceState.THINKING) CircularProgressIndicator(Modifier.size(20.dp), color = Ice, strokeWidth = 2.dp)
        GlassIcon(
            if (voice.state == VoiceState.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
            if (voice.state == VoiceState.PAUSED) "Resume" else "Pause", size = 40.dp
        ) { voice.togglePause() }
        GlassIcon(Icons.Filled.Close, "Turn voice off", Modifier.testTag("voice_off"), size = 40.dp, ringed = true) { voice.end() }
    }
}

@Composable
private fun Captions(
    messages: List<ConversationMessageEntity>, voice: VoiceController, thinking: Boolean, streaming: String,
    actions: ChatActions, modifier: Modifier
) {
    val list = rememberLazyListState()
    // Words still being heard or spoken, shown until they are saved as messages.
    val last = messages.lastOrNull()
    val hearing = voice.heard.takeIf { voice.active && voice.state == VoiceState.LISTENING && it.isNotBlank() }
    val saying = when {
        voice.active && (voice.state == VoiceState.THINKING || voice.state == VoiceState.SPEAKING) && last?.role != "ultron" -> voice.reply
        !voice.active && thinking -> streaming
        else -> ""
    }
    val count = messages.size + (if (hearing != null) 1 else 0) + (if (saying.isNotBlank()) 1 else 0)
    LaunchedEffect(count, saying.length, hearing?.length) {
        if (count > 0) list.animateScrollToItem(count - 1, 100_000)
    }
    LazyColumn(
        state = list, modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(messages, key = { it.id }) { Caption(it, actions) }
        if (hearing != null) item { UserLine(hearing) }
        if (saying.isNotBlank()) item { Text(saying, color = Ink, fontSize = 16.sp, lineHeight = 24.sp) }
    }
}

@Composable
private fun UserLine(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Text(
            text, color = Ink, fontSize = 16.sp,
            modifier = Modifier.padding(start = 48.dp).glass(RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun Caption(m: ConversationMessageEntity, actions: ChatActions) {
    val attached = remember(m.id) { if (m.actionType == "ATTACHMENTS") AttachmentStore.fromJson(m.actionPayload) else emptyList() }
    val sources = remember(m.sourcesJson) { WebResearchEngine.deserializeSources(m.sourcesJson) }
    if (m.role == "user") {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
            if (attached.isNotEmpty()) SentAttachments(attached, actions.onOpenAttachment)
            UserLine(m.content)
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.foundation.text.selection.SelectionContainer {
            Text(m.content, color = Ink, fontSize = 16.sp, lineHeight = 24.sp)
        }
        if (m.actionType != "NONE" && m.actionLabel.isNotBlank()) Chip(m.actionLabel) { actions.onAction(m.actionType, m.actionPayload) }
        sources.forEachIndexed { i, s -> Chip("[${i + 1}] ${s.title}") { actions.onOpenUrl(s.url) } }
        Icon(
            Icons.Outlined.VolumeUp, "Read aloud", tint = InkSoft,
            modifier = Modifier.clip(CircleShape).clickable { actions.onSpeak(m.content) }.padding(6.dp).size(18.dp)
        )
    }
}

@Composable
private fun Chip(label: String, onClick: () -> Unit) {
    Text(
        label, color = Lavender, fontSize = 13.sp, maxLines = 2,
        modifier = Modifier.glass(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
    )
}
