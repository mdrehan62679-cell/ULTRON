package com.example.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Forum
import com.example.ui.screens.NeuralHomeScreen
import com.example.ui.screens.WorkspaceScreen
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.AiToolsScreen
import com.example.ui.screens.CallReceptionistScreen
import com.example.ui.screens.ConnectDialog
import com.example.ui.screens.DeviceControlScreen
import com.example.ui.screens.SystemHubScreen
import com.example.ui.screens.UltronHomeScreen
import com.example.ui.theme.HoloBase
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloCyanContainer
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.HoloVoid
import com.example.ui.theme.SteelBlue

private data class NavItemSpec(
    val tab: UltronTab?,
    val label: String,
    val icon: ImageVector,
    val tag: String
)

private val UltronNavItems = listOf(
    NavItemSpec(UltronTab.HOME, "Home", Icons.Filled.Home, "nav_home"),
    NavItemSpec(UltronTab.ULTRON, "Chat", Icons.Filled.Forum, "nav_ultron"),
    // Voice opens its own full screen.
    NavItemSpec(null, "Voice", Icons.Filled.GraphicEq, "nav_voice"),
    NavItemSpec(UltronTab.WORKSPACE, "Workspace", Icons.Filled.Widgets, "nav_workspace"),
    NavItemSpec(UltronTab.SYSTEM, "Settings", Icons.Filled.Tune, "nav_system")
)

/** Screens reached from Workspace or Settings keep that item highlighted. */
private fun parentTab(tab: UltronTab): UltronTab = when (tab) {
    UltronTab.RECEPTION, UltronTab.TOOLS -> UltronTab.WORKSPACE
    UltronTab.CONTROL -> UltronTab.SYSTEM
    else -> tab
}

@Composable
fun UltronApp(viewModel: UltronViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val callReceptions by viewModel.callReceptions.collectAsStateWithLifecycle()
    val taskHistory by viewModel.taskHistory.collectAsStateWithLifecycle()
    val voiceInput by viewModel.voiceInputState.collectAsStateWithLifecycle()
    val voiceOutput by viewModel.voiceOutputState.collectAsStateWithLifecycle()
    val isBgServiceActive by viewModel.isForegroundVoiceActive.collectAsStateWithLifecycle()
    val notifications by viewModel.capturedNotifications.collectAsStateWithLifecycle()
    val incomingCall by viewModel.incomingScreenedCall.collectAsStateWithLifecycle()
    val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
    val appContext = LocalContext.current

    val snackbarHostState = remember { SnackbarHostState() }
    val connectionStatus by viewModel.connectionStatus.collectAsStateWithLifecycle()
    var showConnect by remember { mutableStateOf(false) }
    var connectAutoShown by remember { mutableStateOf(false) }

    // First launch (or keys removed): open the Connect screen automatically.
    LaunchedEffect(settings.loaded, settings.hasGemini) {
        if (settings.loaded && !settings.hasGemini && !connectAutoShown) {
            connectAutoShown = true
            showConnect = true
        }
    }
    LaunchedEffect(Unit) { viewModel.greetOnce() }
    var pendingMicForReceptionist by remember { mutableStateOf(false) }

    // Runtime permission launchers (Strictly ZERO gallery/media permissions)
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) {
            viewModel.toggleVoiceListening(forReceptionist = pendingMicForReceptionist)
        }
    }

    val genericPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshDeviceState()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshPermissions()
    }

    val callScreeningRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        viewModel.refreshPermissions()
    }

    // Zero-gallery SAF Document Picker (strictly documents/text/PDF only)
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onDocumentSelected(uri)
        }
    }

    // Chat attachments. The system photo picker and the camera app need no storage/camera permission.
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(5)
    ) { uris -> viewModel.addAttachmentUris(uris) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { saved -> viewModel.onCameraResult(saved) }

    val attachFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> viewModel.addAttachmentUris(uris) }

    // Request Android 13+ notification permission cleanly on first launch for Hinglish call alerts
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiState.permissions.notificationsGranted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(uiState.statusBanner) {
        val banner = uiState.statusBanner
        if (!banner.isNullOrBlank()) {
            snackbarHostState.showSnackbar(banner)
            viewModel.clearBanner()
        }
    }

    // Back button returns from secondary tabs to ULTRON home screen
    BackHandler(enabled = uiState.selectedTab != UltronTab.HOME) {
        viewModel.selectTab(UltronTab.HOME)
    }

    val triggerMicSafely: (Boolean) -> Unit = { forReceptionist ->
        pendingMicForReceptionist = forReceptionist
        if (viewModel.deviceController.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            viewModel.toggleVoiceListening(forReceptionist = forReceptionist)
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val requestCallScreeningRole: () -> Unit = {
        val intent = viewModel.deviceController.createCallScreeningRoleIntent()
        if (intent != null) {
            callScreeningRoleLauncher.launch(intent)
        } else {
            viewModel.openSettingsTarget("app")
        }
    }

    // The voice screen needs the microphone, so ask for it first.
    val voicePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) com.example.v6.VoiceModeActivity.open(appContext)
    }
    val openVoice: () -> Unit = {
        if (viewModel.deviceController.hasPermission(Manifest.permission.RECORD_AUDIO)) {
            com.example.v6.VoiceModeActivity.open(appContext)
        } else {
            voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = HoloVoid,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = HoloBase,
                        tonalElevation = 0.dp
                    ) {
                        UltronNavItems.forEach { item ->
                            NavigationBarItem(
                                selected = parentTab(uiState.selectedTab) == item.tab,
                                onClick = { item.tab?.let { viewModel.selectTab(it) } ?: openVoice() },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = HoloCyan,
                                    selectedTextColor = HoloCyan,
                                    indicatorColor = HoloCyanContainer,
                                    unselectedIconColor = SteelBlue,
                                    unselectedTextColor = SteelBlue
                                ),
                                modifier = Modifier.testTag(item.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = HoloBase,
                        modifier = Modifier.statusBarsPadding()
                    ) {
                        UltronNavItems.forEach { item ->
                            NavigationRailItem(
                                selected = parentTab(uiState.selectedTab) == item.tab,
                                onClick = { item.tab?.let { viewModel.selectTab(it) } ?: openVoice() },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = HoloCyan,
                                    selectedTextColor = HoloCyan,
                                    indicatorColor = HoloCyanContainer,
                                    unselectedIconColor = SteelBlue,
                                    unselectedTextColor = SteelBlue
                                ),
                                modifier = Modifier.testTag(item.tag)
                            )
                        }
                    }
                }

                androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                if (uiState.selectedTab != UltronTab.HOME) com.example.agent.UltronModeBar(
                    active = isBgServiceActive,
                    onToggle = { enable -> viewModel.toggleBackgroundVoiceService(enable) }
                )
                Box(modifier = Modifier.weight(1f)) {
                    when (uiState.selectedTab) {
                        UltronTab.HOME -> NeuralHomeScreen(
                            onTalk = openVoice,
                            onSend = {
                                viewModel.selectTab(UltronTab.ULTRON)
                                viewModel.sendUserCommand(it)
                            },
                            onDocuments = { com.example.agent.DocViewerActivity.openLibrary(appContext) }
                        )

                        UltronTab.WORKSPACE -> WorkspaceScreen(
                            listOf(
                                "Calls" to { viewModel.selectTab(UltronTab.RECEPTION) },
                                "AI tools" to { viewModel.selectTab(UltronTab.TOOLS) },
                                "Documents and files" to { com.example.agent.DocViewerActivity.openLibrary(appContext) },
                                "Tasks" to { com.example.v6.V6HubActivity.open(appContext, "Tasks") },
                                "Automations" to { com.example.v6.V6HubActivity.open(appContext, "Routines") },
                                "Computer" to { com.example.v6.V6HubActivity.open(appContext, "Laptop") },
                                "Phone controls" to { viewModel.selectTab(UltronTab.CONTROL) },
                                "Memory" to { com.example.v6.V6HubActivity.open(appContext, "Memory") },
                                "Models" to { com.example.v6.V6HubActivity.open(appContext, "Models") }
                            )
                        )

                        UltronTab.ULTRON -> UltronHomeScreen(
                            uiState = uiState,
                            settings = settings,
                            messages = messages,
                            voiceInput = voiceInput,
                            voiceOutput = voiceOutput,
                            isBgServiceActive = isBgServiceActive,
                            onOrbTap = { triggerMicSafely(false) },
                            onInterruptVoice = { viewModel.interruptSpeech() },
                            onSendCommand = { viewModel.sendUserCommand(it) },
                            onToggleContinuous = { viewModel.setContinuousListening(it) },
                            onClearChat = { viewModel.clearConversation() },
                            onSpeakText = { viewModel.speakMessage(it) },
                            onOpenUrl = { viewModel.openExternalUrl(it) },
                            onExecuteAction = { type, payload -> viewModel.executeMessageAction(type, payload) },
                            pendingAttachments = pendingAttachments,
                            onPickPhoto = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onTakePhoto = { cameraLauncher.launch(viewModel.createCameraUri()) },
                            onPickFile = {
                                attachFileLauncher.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                        "text/plain",
                                        "image/*"
                                    )
                                )
                            },
                            onRemoveAttachment = { viewModel.removeAttachment(it) },
                            onOpenAttachment = { viewModel.openAttachmentOrDocument(it.name, it.mime, it.path) },
                            onOpenDocuments = { com.example.agent.DocViewerActivity.openLibrary(appContext) },
                            onPhotosToPdf = { viewModel.photosToPdf() }
                        )

                        UltronTab.RECEPTION -> CallReceptionistScreen(
                            settings = settings,
                            permissions = uiState.permissions,
                            session = uiState.receptionistSession,
                            incomingCall = incomingCall,
                            voiceInput = voiceInput,
                            callHistory = callReceptions,
                            onChangeMode = { viewModel.setReceptionistMode(it) },
                            onRequestCallScreeningRole = requestCallScreeningRole,
                            onStartLiveSession = { name, num -> viewModel.startLiveReceptionistSession(name, num) },
                            onSubmitCallerReply = { viewModel.submitCallerUtterance(it) },
                            onMicForCaller = { triggerMicSafely(true) },
                            onEndSession = { viewModel.finalizeCurrentReceptionistSession() },
                            onCallbackNumber = { name, num -> viewModel.requestConfirmedCall(name, num) },
                            onMarkReviewed = { viewModel.markCallReviewed(it) },
                            onDeleteCall = { viewModel.deleteCallRecord(it) }
                        )

                        UltronTab.CONTROL -> DeviceControlScreen(
                            uiState = uiState,
                            notifications = notifications,
                            taskHistory = taskHistory,
                            onMediaVolumeChange = { viewModel.updateMediaVolume(it) },
                            onRingVolumeChange = { viewModel.updateRingVolume(it) },
                            onOpenSettings = { viewModel.openSettingsTarget(it) },
                            onLaunchApp = { viewModel.launchApp(it) },
                            onSetAlarm = { h, m, lbl -> viewModel.triggerSetAlarm(h, m, lbl) },
                            onSearchContacts = { viewModel.searchContacts(it) },
                            onRequestContactsPermission = {
                                genericPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onCallContact = { name, phone -> viewModel.requestConfirmedCall(name, phone) },
                            onSmsContact = { name, phone, body -> viewModel.requestConfirmedSms(name, phone, body) },
                            onPickDocumentSaf = {
                                documentPickerLauncher.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "text/plain",
                                        "text/markdown",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    )
                                )
                            },
                            onSummarizeNotifications = {
                                viewModel.selectTab(UltronTab.ULTRON)
                                viewModel.sendUserCommand("Meri recent notifications summarize karo")
                            },
                            onClearTaskHistory = { viewModel.clearTaskHistory() }
                        )

                        UltronTab.TOOLS -> AiToolsScreen(onResult = { viewModel.showBanner(it) })

                        UltronTab.SYSTEM -> SystemHubScreen(
                            uiState = uiState,
                            settings = settings,
                            memories = memories,
                            isElevenLabsConfigured = viewModel.voiceEngine.isElevenLabsConfigured,
                            isDeepSeekConfigured = viewModel.deepSeekClient.isConfigured,
                            isBgServiceActive = isBgServiceActive,
                            onSearchMemory = { viewModel.updateMemorySearch(it) },
                            onAddMemory = { t, c, cat, tags -> viewModel.addManualMemory(t, c, cat, tags) },
                            onEditMemory = { e, t, c, cat, tags -> viewModel.editMemory(e, t, c, cat, tags) },
                            onDeleteMemory = { viewModel.deleteMemory(it) },
                            onRequestClearMemories = { viewModel.requestClearAllMemories() },
                            onSetVoiceId = { viewModel.setVoiceId(it) },
                            onTestVoice = {
                                viewModel.speakMessage("Assalamualaikum Boss, ULTRON voice core online hai aur commands ke liye ready hai.")
                            },
                            onSetAutoSpeak = { viewModel.setAutoSpeak(it) },
                            onSetContinuousListening = { viewModel.setContinuousListening(it) },
                            onSetSpeechLanguage = { viewModel.setSpeechLanguage(it) },
                            onSetWakeWord = { viewModel.setWakeWord(it) },
                            onSetPreferDeepSeek = { viewModel.setPreferDeepSeek(it) },
                            onSetEnableWebSearch = { viewModel.setEnableWebSearch(it) },
                            onSetAutoLearn = { viewModel.setAutoLearn(it) },
                            onToggleBackgroundService = { enable ->
                                if (enable && !viewModel.deviceController.hasPermission(Manifest.permission.RECORD_AUDIO)) {
                                    genericPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    viewModel.toggleBackgroundVoiceService(enable)
                                }
                            },
                            onRequestRuntimePermission = { perm -> genericPermissionLauncher.launch(perm) },
                            onOpenSettings = { viewModel.openSettingsTarget(it) },
                            onRequestCallScreeningRole = requestCallScreeningRole,
                            onOpenConnect = { showConnect = true }
                        )
                    }
                }
                }
            }
        }
    }

    if (showConnect) {
        ConnectDialog(
            settings = settings,
            status = connectionStatus,
            onSaveAndTest = { g, m, e, v, d -> viewModel.saveAndTestConnections(g, m, e, v, d) },
            onDismiss = {
                showConnect = false
                viewModel.clearConnectionStatus()
            }
        )
    }

    // Explicit Confirmation Dialog for Sensitive Operations (Calls, SMS, Clearing Memories)
    uiState.pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissPendingAction() },
            containerColor = HoloSurface,
            title = { Text(pending.title, color = HoloCyan) },
            text = { Text(pending.description, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmPendingAction() },
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = HoloVoid),
                    modifier = Modifier.testTag("confirm_sensitive_action_button")
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissPendingAction() }) {
                    Text("Cancel")
                }
            }
        )
    }
}
