package com.example.ui.glass

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ConversationMessageEntity
import com.example.data.local.SpeechLanguageMode
import com.example.v6.CoreState
import java.text.DateFormat
import java.util.Date

private val Sheet = Color(0xFF1B1A2B)

@Composable
fun GlassTopBar(online: Boolean, onMenu: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        GlassIcon(Icons.Filled.Menu, "Open menu", Modifier.align(Alignment.CenterStart).testTag("menu_button"), onClick = onMenu)
        Text("ULTRON", Modifier.align(Alignment.Center), color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.5.sp)
        Box(
            Modifier.align(Alignment.CenterEnd).padding(end = 18.dp).size(10.dp).clip(CircleShape)
                .background(if (online) Online else Color(0xFFF5A524))
        )
    }
}

@Composable
fun GlassHome(
    text: String,
    mode: String,
    online: Boolean,
    onText: (String) -> Unit,
    onSend: () -> Unit,
    onTalk: () -> Unit,
    onClearMode: () -> Unit,
    onQuickActions: () -> Unit,
    onHistory: () -> Unit,
    onModels: () -> Unit,
    onSettings: () -> Unit
) {
    var dock by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // The globe shrinks on short screens and when the keyboard is open.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val globe = minOf(maxWidth, maxHeight - 60.dp, 360.dp).coerceAtLeast(80.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(globe).testTag("neural_core").clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null,
                        onClickLabel = "Talk to ULTRON", onClick = onTalk
                    )
                ) { com.example.v6.mask.VoiceMask(CoreState.IDLE, 0f, Modifier.fillMaxSize()) }
                Text("How can I help you today?", color = Ink, fontSize = 20.sp, textAlign = TextAlign.Center)
                if (!online) Text("Offline", color = InkSoft, fontSize = 12.sp)
            }
        }
        if (mode.isNotBlank()) {
            Text(
                "$mode mode  ✕", color = Lavender, fontSize = 13.sp,
                modifier = Modifier.padding(bottom = 8.dp).glass(RoundedCornerShape(14.dp)).clickable(onClick = onClearMode)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        if (dock) GlassIcon(Icons.Filled.KeyboardArrowDown, "Hide shortcuts", tint = InkSoft) { dock = false }
        AskBar(text, "Ask anything...", onText, onSend, onTalk, onSparkle = { dock = !dock })
        AnimatedVisibility(dock, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(
                Modifier.padding(top = 10.dp).fillMaxWidth().glass(RoundedCornerShape(30.dp)).padding(6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIcon(Icons.Filled.Apps, "Quick Actions", onClick = onQuickActions)
                GlassIcon(Icons.Outlined.History, "History", onClick = onHistory)
                GlassIcon(Icons.Outlined.Mic, "Talk", size = 60.dp, ringed = true, onClick = onTalk)
                GlassIcon(Icons.Outlined.WorkspacePremium, "AI models", onClick = onModels)
                GlassIcon(Icons.Outlined.Settings, "Settings", onClick = onSettings)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

data class MenuItem(val label: String, val icon: ImageVector, val active: Boolean = false, val open: () -> Unit)

/** Narrow floating glass drawer. */
@Composable
fun GlassDrawer(visible: Boolean, items: List<MenuItem>, onDismiss: () -> Unit) {
    BackHandler(enabled = visible, onBack = onDismiss)
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(Color(0x99000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
        )
    }
    AnimatedVisibility(visible, enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut()) {
        Column(
            Modifier.safeDrawingPadding().padding(12.dp).width(230.dp).glass(strong = true)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState()).padding(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.example.v6.mask.VoiceMask(CoreState.IDLE, 0f, Modifier.size(48.dp))
                Text("ULTRON", color = Ink, fontSize = 16.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(start = 10.dp))
            }
            Spacer(Modifier.height(8.dp))
            items.forEach { item ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (item.active) Color(0x26FFFFFF) else Color.Transparent)
                        .clickable { onDismiss(); item.open() }
                        .testTag("menu_${item.label}")
                        .padding(horizontal = 12.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(item.icon, contentDescription = null, tint = Ink, modifier = Modifier.size(20.dp))
                    Text(item.label, color = Ink, fontSize = 15.sp, modifier = Modifier.padding(start = 14.dp))
                }
            }
        }
    }
}

data class QuickAction(val label: String, val icon: ImageVector, val run: () -> Unit)

@Composable
fun QuickActionsPanel(visible: Boolean, actions: List<QuickAction>, onDismiss: () -> Unit) {
    BackHandler(enabled = visible, onBack = onDismiss)
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(Color(0x99000000))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            Column(
                Modifier.safeDrawingPadding().padding(12.dp).fillMaxWidth().heightIn(max = 460.dp).glass(strong = true)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Bolt, contentDescription = null, tint = Ink)
                    Text("Quick Actions", color = Ink, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(start = 10.dp))
                    GlassIcon(Icons.Filled.Close, "Close", onClick = onDismiss)
                }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    actions.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { action ->
                                Column(
                                    Modifier.weight(1f).glass(RoundedCornerShape(18.dp))
                                        .clickable { onDismiss(); action.run() }.padding(vertical = 14.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(action.icon, contentDescription = null, tint = Ink, modifier = Modifier.size(28.dp))
                                    Text(action.label, color = Ink, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** Messages less than 30 minutes apart belong to one conversation. Newest conversation first. */
private fun conversations(messages: List<ConversationMessageEntity>): List<List<ConversationMessageEntity>> {
    val out = mutableListOf<MutableList<ConversationMessageEntity>>()
    for (m in messages) {
        val last = out.lastOrNull()?.last()
        if (last == null || m.timestamp - last.timestamp > 30 * 60_000L) out.add(mutableListOf(m)) else out.last().add(m)
    }
    return out.reversed()
}

@Composable
private fun ScreenHeader(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIcon(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
        Text(title, color = Ink, fontSize = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp))
        trailing()
    }
}

@Composable
fun GlassHistory(messages: List<ConversationMessageEntity>, onBack: () -> Unit, onContinue: () -> Unit, onClear: () -> Unit) {
    val groups = remember(messages) { conversations(messages) }
    var openId by rememberSaveable { mutableStateOf(-1L) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val open = groups.firstOrNull { it.first().id == openId }
    BackHandler(enabled = open != null) { openId = -1L }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (open == null) "Conversation History" else "Conversation", { if (open == null) onBack() else openId = -1L }) {
            if (groups.isNotEmpty()) GlassIcon(Icons.Outlined.Delete, "Clear history") { confirm = true }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (open != null) {
                items(open, key = { it.id }) { m ->
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(14.dp)) {
                        Text(if (m.role == "user") "You" else "ULTRON", color = Lavender, fontSize = 12.sp)
                        Text(m.content, color = Ink, fontSize = 15.sp)
                    }
                }
                item {
                    Text(
                        "Continue in Chat", color = Ink, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).clickable(onClick = onContinue).padding(14.dp)
                    )
                }
            } else if (groups.isEmpty()) {
                item { Text("No conversations yet.", color = InkSoft) }
            } else {
                item {
                    Column(Modifier.fillMaxWidth().glass()) {
                        groups.forEachIndexed { i, group ->
                            val title = (group.firstOrNull { it.role == "user" } ?: group.first()).content
                            val at = Date(group.last().timestamp)
                            val today = android.text.format.DateUtils.isToday(at.time)
                            Row(
                                Modifier.fillMaxWidth().clickable { openId = group.first().id }.padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(40.dp).glass(CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, tint = Ink, modifier = Modifier.size(20.dp))
                                }
                                Text(title, color = Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                                Text(
                                    (if (today) DateFormat.getTimeInstance(DateFormat.SHORT) else DateFormat.getDateInstance(DateFormat.SHORT)).format(at),
                                    color = InkSoft, fontSize = 12.sp
                                )
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = InkSoft)
                            }
                            if (i < groups.lastIndex) Box(Modifier.padding(start = 64.dp).fillMaxWidth().height(1.dp).background(Color(0x1AFFFFFF)))
                        }
                    }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = Sheet,
            title = { Text("Clear history?") },
            text = { Text("All conversations on this phone will be deleted. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { confirm = false; openId = -1L; onClear() }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}

data class SettingsRow(
    val label: String,
    val icon: ImageVector,
    val value: String = "",
    val checked: Boolean? = null,
    val onClick: () -> Unit
)

@Composable
fun GlassSettings(main: List<SettingsRow>, more: List<SettingsRow>, onBack: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val rows = main + SettingsRow("More Settings", Icons.Outlined.MoreHoriz) { expanded = !expanded } + if (expanded) more else emptyList()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Settings", onBack) {
            Icon(Icons.Outlined.LightMode, contentDescription = null, tint = Ink, modifier = Modifier.padding(end = 14.dp))
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp).fillMaxWidth().glass().padding(vertical = 6.dp)) {
            rows.forEachIndexed { i, row ->
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = row.onClick).testTag("setting_${row.label}")
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(row.icon, contentDescription = null, tint = Ink, modifier = Modifier.size(22.dp))
                    Text(row.label, color = Ink, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
                    if (row.checked != null) Switch(checked = row.checked, onCheckedChange = { row.onClick() })
                    else {
                        Text(row.value, color = InkSoft, fontSize = 13.sp, maxLines = 1)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = InkSoft)
                    }
                }
                if (i < rows.lastIndex) Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(Color(0x1AFFFFFF)))
            }
        }
    }
}

@Composable
fun LanguageDialog(current: SpeechLanguageMode, onPick: (SpeechLanguageMode) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sheet,
        title = { Text("Language") },
        text = {
            Column {
                SpeechLanguageMode.entries.forEach { mode ->
                    Text(
                        (if (mode == current) "●  " else "○  ") + mode.label,
                        Modifier.fillMaxWidth().clickable { onPick(mode); onDismiss() }.padding(vertical = 12.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun WorkingCard() {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().glass().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.example.v6.mask.VoiceMask(CoreState.THINKING, 0f, Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("Working...", color = Ink, fontSize = 15.sp)
            Text("Please wait a moment", color = InkSoft, fontSize = 12.sp)
        }
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), color = Ice, strokeWidth = 2.dp)
    }
}
