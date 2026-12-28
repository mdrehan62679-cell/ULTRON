package com.example.ui.screens

import com.example.ui.glass.GlassFold
import com.example.v6.holoBackground
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CallReceptionEntity
import com.example.data.local.ReceptionistMode
import com.example.data.local.UltronSettings
import com.example.data.voice.VoiceInputState
import com.example.service.IncomingScreenedCall
import com.example.ui.PermissionSnapshot
import com.example.ui.ReceptionistSessionState
import com.example.ui.UltronViewModel
import com.example.ui.theme.ArcBlue
import com.example.ui.theme.HoloBase
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloCyanContainer
import com.example.ui.theme.HoloOutline
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.HoloSurfaceHigh
import com.example.ui.theme.HoloVoid
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalAmberContainer
import com.example.ui.theme.SignalCritical
import com.example.ui.theme.SignalCriticalContainer
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalEmeraldContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CallReceptionistScreen(
    settings: UltronSettings,
    permissions: PermissionSnapshot,
    session: ReceptionistSessionState,
    incomingCall: IncomingScreenedCall?,
    voiceInput: VoiceInputState,
    callHistory: List<CallReceptionEntity>,
    onChangeMode: (ReceptionistMode) -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onStartLiveSession: (name: String, number: String) -> Unit,
    onSubmitCallerReply: (String) -> Unit,
    onMicForCaller: () -> Unit,
    onEndSession: () -> Unit,
    onCallbackNumber: (name: String, number: String) -> Unit,
    onMarkReviewed: (Long) -> Unit,
    onDeleteCall: (Long) -> Unit
) {
    var callerNameInput by remember(incomingCall) { mutableStateOf("") }
    var callerNumberInput by remember(incomingCall) {
        mutableStateOf(incomingCall?.phoneNumber.orEmpty())
    }
    var callerUtteranceInput by remember { mutableStateOf("") }
    var selectedPriorityFilter by remember { mutableStateOf("ALL") }

    val filteredHistory = remember(callHistory, selectedPriorityFilter) {
        if (selectedPriorityFilter == "ALL") callHistory
        else callHistory.filter { it.priority == selectedPriorityFilter }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .holoBackground(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "SMART CALL RECEPTIONIST",
                        style = MaterialTheme.typography.headlineSmall,
                        color = HoloCyan
                    )
                    Text(
                        text = "Preferred Mode: ${settings.receptionistMode.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalEmerald
                    )
                }
                Surface(
                    color = SignalEmeraldContainer,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "AI DISCLOSED",
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalEmerald,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Incoming Call Detected Banner (from Android CallScreeningService)
        if (incomingCall != null && !session.isActive) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SignalCriticalContainer),
                    border = BorderStroke(1.dp, SignalCritical),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "INCOMING CALL DETECTED",
                            style = MaterialTheme.typography.labelMedium,
                            color = SignalCritical
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Number: ${incomingCall.phoneNumber}",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onStartLiveSession("", incomingCall.phoneNumber) },
                            colors = ButtonDefaults.buttonColors(containerColor = SignalCritical)
                        ) {
                            Icon(Icons.Filled.PhoneInTalk, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Handle with ULTRON Now")
                        }
                    }
                }
            }
        }

        // Preferred Mode Selector (Defaults to ALWAYS)
        item {
 GlassFold("Receptionist mode") {
            Card(
                colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                border = null,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "RECEPTIONIST MODE",
                        style = MaterialTheme.typography.labelMedium,
                        color = HoloCyan
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReceptionistMode.entries) { mode ->
                            FilterChip(
                                selected = settings.receptionistMode == mode,
                                onClick = { onChangeMode(mode) },
                                label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = HoloCyanContainer,
                                    selectedLabelColor = HoloCyan
                                )
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = HoloBase,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, HoloOutline)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "EXACT HINDI GREETING",
                                style = MaterialTheme.typography.labelSmall,
                                color = HoloCyan
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "\"${UltronViewModel.EXACT_RECEPTIONIST_GREETING}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (permissions.callScreeningRoleGranted) Icons.Filled.VerifiedUser else Icons.Filled.Info,
                                contentDescription = null,
                                tint = if (permissions.callScreeningRoleGranted) SignalEmerald else SignalAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (permissions.callScreeningRoleGranted) {
                                    "Android Call Screening Role Active. Unknown callers are never auto-blocked."
                                } else {
                                    "Android blocks direct cellular audio injection for third-party apps. Enable Call Screening Role for instant incoming-call handoff + live speakerphone receptionist."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!permissions.callScreeningRoleGranted) {
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = onRequestCallScreeningRole,
                                modifier = Modifier.testTag("enable_call_screening_role")
                            ) {
                                Text("Enable", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
}

        // Live Interactive Call Receptionist Console
        item {
 GlassFold("Test a call") {
            Card(
                colors = CardDefaults.cardColors(containerColor = HoloSurfaceHigh),
                border = BorderStroke(
                    1.dp,
                    if (session.isActive) SignalEmerald else HoloCyan.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (session.isActive) "LIVE RECEPTIONIST ACTIVE" else "LAUNCH LIVE CALL HANDLER",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (session.isActive) SignalEmerald else HoloCyan
                        )
                        if (session.isActive) {
                            OutlinedButton(
                                onClick = onEndSession,
                                border = BorderStroke(1.dp, SignalCritical),
                                modifier = Modifier.testTag("end_reception_session")
                            ) {
                                Icon(Icons.Filled.CallEnd, contentDescription = null, tint = SignalCritical, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("End & Notify", color = SignalCritical, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    if (!session.isActive) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = callerNameInput,
                                onValueChange = { callerNameInput = it },
                                label = { Text("Caller Name (optional)", style = MaterialTheme.typography.bodySmall) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = HoloCyan,
                                    unfocusedBorderColor = HoloOutline
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = callerNumberInput,
                                onValueChange = { callerNumberInput = it },
                                label = { Text("Phone Number", style = MaterialTheme.typography.bodySmall) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = HoloCyan,
                                    unfocusedBorderColor = HoloOutline
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { onStartLiveSession(callerNameInput, callerNumberInput) },
                            colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = HoloVoid),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("start_live_receptionist_button")
                        ) {
                            Icon(Icons.Filled.PhoneInTalk, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Start Greeting & Screen Caller", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        // Active Transcript & Caller Response Input
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            session.transcript.forEach { line ->
                                val isUltron = line.speaker == "ULTRON"
                                Surface(
                                    color = if (isUltron) HoloCyanContainer else HoloBase,
                                    shape = RoundedCornerShape(10.dp),
                                    border = null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = if (isUltron) "ULTRON (AI RECEPTIONIST)" else "CALLER",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isUltron) HoloCyan else SignalAmber
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = line.text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        if (session.isEvaluating) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = HoloCyan)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Analyzing urgency, preparing Hindi reply & Hinglish alert…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HoloCyan
                                )
                            }
                        }

                        if (session.latestHinglishSummary.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = SignalEmeraldContainer,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.6f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "HINGLISH ALERT DISPATCHED • ${session.latestPriority}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SignalEmerald
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = session.latestHinglishSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        if (!session.error.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(session.error, style = MaterialTheme.typography.bodySmall, color = SignalCritical)
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = callerUtteranceInput,
                                onValueChange = { callerUtteranceInput = it },
                                placeholder = { Text("Caller says (Hindi/Hinglish/English)…", style = MaterialTheme.typography.bodySmall) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = HoloCyan,
                                    unfocusedBorderColor = HoloOutline
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("caller_utterance_input")
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            FilledIconButton(
                                onClick = onMicForCaller,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = if (voiceInput.isListening) SignalEmerald else ArcBlue
                                ),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (voiceInput.isListening) Icons.Filled.GraphicEq else Icons.Filled.Mic,
                                    contentDescription = "Listen to caller in Hindi"
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            FilledIconButton(
                                onClick = {
                                    if (callerUtteranceInput.isNotBlank()) {
                                        onSubmitCallerReply(callerUtteranceInput)
                                        callerUtteranceInput = ""
                                    }
                                },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = HoloCyan,
                                    contentColor = HoloVoid
                                ),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("send_caller_utterance_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Submit caller speech")
                            }
                        }
                    }
                }
            }
        }
}

        // Call Summaries & History Header + Filters
        item {
            Column {
                Text(
                    text = "CALL SUMMARIES & HISTORY (${callHistory.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = HoloCyan
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val filters = listOf("ALL" to "All", "CRITICAL" to "Critical", "HIGH" to "High", "NORMAL" to "Normal", "LOW_SPAM" to "Low/Spam")
                    items(filters) { (key, label) ->
                        FilterChip(
                            selected = selectedPriorityFilter == key,
                            onClick = { selectedPriorityFilter = key },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        if (filteredHistory.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = HoloSurface),
                    border = BorderStroke(1.dp, HoloOutline),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No call summaries recorded yet. Start a live receptionist session above or screen an incoming call to receive automatic Hinglish summaries.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(filteredHistory, key = { it.id }) { record ->
                CallSummaryCard(
                    record = record,
                    onCallback = { onCallbackNumber(record.callerName, record.callerNumber) },
                    onMarkReviewed = { onMarkReviewed(record.id) },
                    onDelete = { onDeleteCall(record.id) }
                )
            }
        }
    }
}

@Composable
private fun CallSummaryCard(
    record: CallReceptionEntity,
    onCallback: () -> Unit,
    onMarkReviewed: () -> Unit,
    onDelete: () -> Unit
) {
    val (badgeColor, badgeBg) = when (record.priority) {
        "CRITICAL" -> SignalCritical to SignalCriticalContainer
        "HIGH" -> SignalAmber to SignalAmberContainer
        "LOW_SPAM" -> MaterialTheme.colorScheme.onSurfaceVariant to HoloBase
        else -> HoloCyan to HoloCyanContainer
    }
    val timeStr = remember(record.timestamp) {
        SimpleDateFormat("dd MMM, h:mm a", Locale.US).format(Date(record.timestamp))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = HoloSurface),
        border = BorderStroke(1.dp, if (record.priority == "CRITICAL") SignalCritical else HoloOutline),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = record.callerName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${record.callerNumber} • $timeStr",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = record.priority,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = record.hinglishSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Callback: ${record.callbackRecommendation} • Next: ${record.suggestedAction}",
                style = MaterialTheme.typography.bodySmall,
                color = HoloCyan
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (record.callerNumber.any { it.isDigit() }) {
                    FilledTonalButton(onClick = onCallback) {
                        Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Call Back", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (!record.isReviewed) {
                    OutlinedButton(onClick = onMarkReviewed) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = SignalEmerald, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reviewed", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete call record",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
