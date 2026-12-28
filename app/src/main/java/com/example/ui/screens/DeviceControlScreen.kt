package com.example.ui.screens

import com.example.ui.glass.GlassFold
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
import androidx.compose.material.icons.filled.AccessAlarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.device.DeviceContactInfo
import com.example.data.device.InstalledAppInfo
import com.example.data.local.TaskHistoryEntity
import com.example.service.CapturedDeviceNotification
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ControlSubTab(val label: String) {
    CONTROLS("Device Controls"),
    NOTIFICATIONS("Notifications"),
    HISTORY("Task History")
}

@Composable
fun DeviceControlScreen(
    uiState: UltronUiState,
    notifications: List<CapturedDeviceNotification>,
    taskHistory: List<TaskHistoryEntity>,
    onMediaVolumeChange: (Float) -> Unit,
    onRingVolumeChange: (Float) -> Unit,
    onOpenSettings: (String) -> Unit,
    onLaunchApp: (InstalledAppInfo) -> Unit,
    onSetAlarm: (Int, Int, String) -> Unit,
    onSearchContacts: (String) -> Unit,
    onRequestContactsPermission: () -> Unit,
    onCallContact: (String, String) -> Unit,
    onSmsContact: (String, String, String) -> Unit,
    onPickDocumentSaf: () -> Unit,
    onSummarizeNotifications: () -> Unit,
    onClearTaskHistory: () -> Unit
) {
    var activeSubTab by remember { mutableStateOf(ControlSubTab.CONTROLS) }
    var appFilter by remember { mutableStateOf("") }
    var contactFilter by remember { mutableStateOf("") }
    var smsDraft by remember { mutableStateOf("") }
    var alarmHour by remember { mutableStateOf("07") }
    var alarmMin by remember { mutableStateOf("00") }
    var alarmLabel by remember { mutableStateOf("ULTRON Reminder") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .holoBackground()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                text = "ANDROID DEVICE CONTROL",
                style = MaterialTheme.typography.headlineSmall,
                color = HoloCyan
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ControlSubTab.entries.forEach { tab ->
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
            ControlSubTab.CONTROLS -> {
                val filteredApps = remember(uiState.installedApps, appFilter) {
                    if (appFilter.isBlank()) uiState.installedApps.take(16)
                    else uiState.installedApps.filter { it.label.contains(appFilter, ignoreCase = true) }.take(20)
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Volume Control Card
                    item {
 GlassFold("Volume") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("AUDIO & VOLUME CONTROL", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Media Volume: ${(uiState.mediaVolume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                                Slider(
                                    value = uiState.mediaVolume,
                                    onValueChange = onMediaVolumeChange,
                                    colors = SliderDefaults.colors(thumbColor = HoloCyan, activeTrackColor = HoloCyan)
                                )
                                Text("Ringtone Volume: ${(uiState.ringVolume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                                Slider(
                                    value = uiState.ringVolume,
                                    onValueChange = onRingVolumeChange,
                                    colors = SliderDefaults.colors(thumbColor = HoloCyan, activeTrackColor = HoloCyan)
                                )
                            }
                        }
                    }
}

                    // Quick System Settings Panel (Wi-Fi, Bluetooth, Brightness, Battery, Sound, Main)
                    item {
 GlassFold("System settings") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("SYSTEM SETTINGS & CONNECTIVITY", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    QuickSettingButton("Wi-Fi", Icons.Filled.Wifi, { onOpenSettings("wifi") }, Modifier.weight(1f))
                                    QuickSettingButton("Bluetooth", Icons.Filled.Bluetooth, { onOpenSettings("bluetooth") }, Modifier.weight(1f))
                                    QuickSettingButton("Display", Icons.Filled.BrightnessHigh, { onOpenSettings("brightness") }, Modifier.weight(1f))
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    QuickSettingButton("Battery", Icons.Filled.BatteryChargingFull, { onOpenSettings("battery") }, Modifier.weight(1f))
                                    QuickSettingButton("Sound", Icons.Filled.VolumeUp, { onOpenSettings("sound") }, Modifier.weight(1f))
                                    QuickSettingButton("Settings", Icons.Filled.Settings, { onOpenSettings("main") }, Modifier.weight(1f))
                                }
                            }
                        }
                    }
}

                    // Set Alarm Card
                    item {
 GlassFold("Alarms and reminders") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.AccessAlarm, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("ALARMS & REMINDERS", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = alarmHour,
                                        onValueChange = { alarmHour = it.filter(Char::isDigit).take(2) },
                                        label = { Text("Hour") },
                                        singleLine = true,
                                        modifier = Modifier.width(76.dp)
                                    )
                                    OutlinedTextField(
                                        value = alarmMin,
                                        onValueChange = { alarmMin = it.filter(Char::isDigit).take(2) },
                                        label = { Text("Min") },
                                        singleLine = true,
                                        modifier = Modifier.width(76.dp)
                                    )
                                    OutlinedTextField(
                                        value = alarmLabel,
                                        onValueChange = { alarmLabel = it },
                                        label = { Text("Label") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        onSetAlarm(
                                            alarmHour.toIntOrNull() ?: 7,
                                            alarmMin.toIntOrNull() ?: 0,
                                            alarmLabel
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = HoloVoid),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("set_alarm_button")
                                ) {
                                    Text("Set Android Alarm")
                                }
                            }
                        }
                    }
}

                    // Open Installed Applications
                    item {
 GlassFold("Installed apps") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Apps, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("OPEN INSTALLED APPS (${uiState.installedApps.size})", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = appFilter,
                                    onValueChange = { appFilter = it },
                                    placeholder = { Text("Search installed apps…") },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = HoloCyan, unfocusedBorderColor = HoloOutline),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(filteredApps, key = { it.packageName }) { app ->
                                        AssistChip(
                                            onClick = { onLaunchApp(app) },
                                            label = { Text(app.label, style = MaterialTheme.typography.bodySmall) }
                                        )
                                    }
                                }
                            }
                        }
                    }
}

                    // Contacts Quick Call & Confirmed SMS
                    item {
 GlassFold("Contacts") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("CONTACTS • CALL & CONFIRMED SMS", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                Spacer(modifier = Modifier.height(8.dp))
                                if (!uiState.permissions.contactsGranted) {
                                    Text(
                                        text = "Contacts permission is optional. Grant access to search contacts directly for confirmed calls and SMS.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    FilledTonalButton(onClick = onRequestContactsPermission) {
                                        Text("Authorize Contacts Access")
                                    }
                                } else {
                                    OutlinedTextField(
                                        value = contactFilter,
                                        onValueChange = {
                                            contactFilter = it
                                            onSearchContacts(it)
                                        },
                                        placeholder = { Text("Search contacts by name…") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    OutlinedTextField(
                                        value = smsDraft,
                                        onValueChange = { smsDraft = it },
                                        placeholder = { Text("Optional SMS message text (requires confirmation)…") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    uiState.searchedContacts.take(6).forEach { contact ->
                                        ContactActionRow(
                                            contact = contact,
                                            onCall = { onCallContact(contact.name, contact.phoneNumber) },
                                            onSms = { onSmsContact(contact.name, contact.phoneNumber, smsDraft) }
                                        )
                                    }
                                }
                            }
                        }
                    }
}

                    // User-Selected Documents via SAF (Zero Gallery Access)
                    item {
 GlassFold("Documents and files") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Description, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("DOCUMENTS & FILES (SAF • NO GALLERY)", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Safely access only the specific PDF or text document you select. Photo gallery and camera roll are permanently excluded.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FilledTonalButton(
                                    onClick = onPickDocumentSaf,
                                    modifier = Modifier.testTag("pick_document_saf_button")
                                ) {
                                    Text("Select Document (PDF / TXT)")
                                }
                                uiState.selectedDocument?.let { doc ->
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        color = HoloBase,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, HoloOutline)
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Text(doc.fileName, style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(doc.previewSnippet, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
}
                }
            }

            ControlSubTab.NOTIFICATIONS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
 GlassFold("Notifications") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                            border = null,
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.NotificationsActive,
                                        contentDescription = null,
                                        tint = if (uiState.permissions.notificationListenerGranted) SignalEmerald else SignalAmber
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (uiState.permissions.notificationListenerGranted) {
                                            "Notification Reader Authorized"
                                        } else {
                                            "Notification Access Required"
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "ULTRON reads notifications only after you grant Android Notification Access.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = { onOpenSettings("notification") }) {
                                        Text("Notification Access Settings")
                                    }
                                    if (notifications.isNotEmpty()) {
                                        Button(
                                            onClick = onSummarizeNotifications,
                                            colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = HoloVoid)
                                        ) {
                                            Text("Ask ULTRON")
                                        }
                                    }
                                }
                            }
                        }
                    }
}

                    if (notifications.isEmpty()) {
                        item {
                            Text(
                                text = "No notifications captured yet in this session.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(notifications, key = { it.id }) { item ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = HoloSurface),
                                border = BorderStroke(1.dp, HoloOutline),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                                    if (item.text.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(item.text, style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(
                                        text = item.appPackage,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            ControlSubTab.HISTORY -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("TASK & EXECUTION LOG (${taskHistory.size})", style = MaterialTheme.typography.labelLarge, color = HoloCyan)
                            if (taskHistory.isNotEmpty()) {
                                OutlinedButton(onClick = onClearTaskHistory) {
                                    Text("Clear Log", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    if (taskHistory.isEmpty()) {
                        item {
                            Text(
                                text = "Executed voice commands, research sessions, call screenings, and device actions will appear here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(taskHistory, key = { it.id }) { entry ->
                            val statusColor = when (entry.status) {
                                "FAILED" -> SignalCritical
                                "CONFIRM_REQUIRED" -> SignalAmber
                                else -> SignalEmerald
                            }
                            val timeStr = remember(entry.timestamp) {
                                SimpleDateFormat("dd MMM, h:mm a", Locale.US).format(Date(entry.timestamp))
                            }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = HoloSurface),
                                border = BorderStroke(1.dp, HoloOutline),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("${entry.category} • ${entry.provider}", style = MaterialTheme.typography.labelSmall, color = HoloCyan)
                                        Text(entry.status, style = MaterialTheme.typography.labelSmall, color = statusColor)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(entry.title, style = MaterialTheme.typography.titleSmall)
                                    Text(entry.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(timeStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSettingButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = label, tint = HoloCyan, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun ContactActionRow(
    contact: DeviceContactInfo,
    onCall: () -> Unit,
    onSms: () -> Unit
) {
    Surface(
        color = HoloBase,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, HoloOutline),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(contact.name, style = MaterialTheme.typography.titleSmall)
                Text(contact.phoneNumber, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onCall) {
                Icon(Icons.Filled.Call, contentDescription = "Call ${contact.name}", tint = SignalEmerald)
            }
            IconButton(onClick = onSms) {
                Icon(Icons.Filled.Sms, contentDescription = "SMS ${contact.name}", tint = HoloCyan)
            }
        }
    }
}
