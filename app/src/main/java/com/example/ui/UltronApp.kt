package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import com.example.power.BatteryBrain
import com.example.power.PowerMode
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import com.example.ui.glass.*
import com.example.ui.theme.HoloSurface
import com.example.ui.theme.HoloSurfaceHigh
import com.example.v6.holoBackground
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import com.example.ui.screens.WorkspaceScreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.AiToolsScreen
import com.example.ui.screens.CallReceptionistScreen
import com.example.ui.screens.ConnectDialog
import com.example.ui.screens.DeviceControlScreen
import com.example.ui.screens.SystemHubScreen
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloVoid

@Composable
fun UltronApp(viewModel: UltronViewModel, voice: com.example.v6.VoiceController, startScreen: String? = null) {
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
    var connectAutoShown by remember { mutableStateOf(startScreen != null) }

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

    // Voice runs in this same window; it only needs the microphone first.
    val startVoice: () -> Unit = {
        viewModel.interruptSpeech()
        voice.begin()
    }
    val voicePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) startVoice()
    }
    val openVoice: () -> Unit = {
        viewModel.selectTab(UltronTab.HOME)
        if (viewModel.deviceController.hasPermission(Manifest.permission.RECORD_AUDIO)) startVoice()
        else voicePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    var drawerOpen by remember { mutableStateOf(startScreen == "menu") }
    var quickOpen by remember { mutableStateOf(startScreen == "quick") }
    var showHistory by rememberSaveable { mutableStateOf(startScreen == "history") }
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    var showLanguage by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var reduceMotion by remember { mutableStateOf(com.example.v6.UiPrefs.reducedMotion(appContext)) }
    var homeText by rememberSaveable { mutableStateOf("") }
    var homeMode by rememberSaveable { mutableStateOf("") }
    val online = remember(uiState.selectedTab) { isOnline(appContext) }

    fun go(tab: UltronTab) {
        showHistory = false
        settingsPage = null
        viewModel.selectTab(tab)
    }
    fun ask(command: String) {
        go(UltronTab.HOME)
        viewModel.sendUserCommand(command)
    }
    val sessionStart by com.example.agent.ChatSession.start.collectAsStateWithLifecycle()
    val chat = remember(messages, sessionStart) { messages.filter { it.timestamp >= sessionStart } }
    val voiceRequested by com.example.v6.VoiceMode.requested.collectAsStateWithLifecycle()
    LaunchedEffect(voiceRequested) {
        if (voiceRequested) {
            com.example.v6.VoiceMode.requested.value = false
            showHistory = false
            openVoice()
        }
    }
    var showTheme by remember { mutableStateOf(false) }
    var eco by remember { mutableStateOf(BatteryBrain.mode(appContext) == PowerMode.ULTRA_ECO) }
    fun hub(page: String) = com.example.v6.V6HubActivity.open(appContext, page)
    val history = { showHistory = true }
    LaunchedEffect(Unit) { if (startScreen == "settings") viewModel.selectTab(UltronTab.SYSTEM) }

    BackHandler(enabled = voice.active && uiState.selectedTab == UltronTab.HOME && !showHistory) { voice.end() }
    BackHandler(enabled = showHistory) { showHistory = false }
    BackHandler(enabled = !showHistory && settingsPage != null && uiState.selectedTab == UltronTab.SYSTEM) { settingsPage = null }

    Box(modifier = Modifier.fillMaxSize().holoBackground()) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            Column(modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
                val ownHeader = showHistory || (uiState.selectedTab == UltronTab.SYSTEM && settingsPage == null)
                if (!ownHeader) GlassTopBar(online) { drawerOpen = true }
                Box(modifier = Modifier.weight(1f)) {
                    if (showHistory) GlassHistory(
                        messages = messages,
                        onBack = { showHistory = false },
                        onContinue = { go(UltronTab.ULTRON) },
                        onClear = { viewModel.clearConversation() }
                    ) else when (uiState.selectedTab) {
                        UltronTab.HOME, UltronTab.ULTRON -> ChatScreen(
                            messages = chat,
                            voice = voice,
                            thinking = uiState.isThinking,
                            streaming = uiState.streamingReply,
                            online = online,
                            text = homeText,
                            mode = homeMode,
                            attachments = pendingAttachments,
                            actions = ChatActions(
                                onSpeak = { viewModel.speakMessage(it) },
                                onOpenUrl = { viewModel.openExternalUrl(it) },
                                onAction = { type, payload -> viewModel.executeMessageAction(type, payload) },
                                onOpenAttachment = { viewModel.openAttachmentOrDocument(it.name, it.mime, it.path) },
                                onRemoveAttachment = { viewModel.removeAttachment(it) },
                                onPhotosToPdf = { viewModel.photosToPdf() },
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
                                onDocuments = { com.example.agent.DocViewerActivity.openLibrary(appContext) }
                            ),
                            onText = { homeText = it },
                            onSend = {
                                if (homeText.isNotBlank() || pendingAttachments.isNotEmpty()) {
                                    if (voice.active && voice.state != com.example.v6.VoiceState.PAUSED) voice.togglePause()
                                    val typed = homeText.trim()
                                    ask(if (homeMode.isBlank()) typed else "$homeMode: $typed")
                                    homeText = ""
                                    homeMode = ""
                                }
                            },
                            onTalk = openVoice,
                            onClearMode = { homeMode = "" }
                        )

                        UltronTab.WORKSPACE -> WorkspaceScreen(
                            listOf(
                                "Research" to { go(UltronTab.HOME); homeMode = "Research" },
                                "Coding" to { go(UltronTab.HOME); homeMode = "Coding" },
                                "Calls" to { viewModel.selectTab(UltronTab.RECEPTION) },
                                "AI tools" to { viewModel.selectTab(UltronTab.TOOLS) },
                                "Documents and files" to { com.example.agent.DocViewerActivity.openLibrary(appContext) },
                                "Tasks" to { hub("Tasks") },
                                "Automations" to { hub("Routines") },
                                "Computer" to { hub("Laptop") },
                                "Phone controls" to { viewModel.selectTab(UltronTab.CONTROL) },
                                "Memory" to { hub("Memory") },
                                "Models" to { hub("Models") }
                            )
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

                        UltronTab.SYSTEM -> if (settingsPage == null) GlassSettings(
                            main = listOf(
                                SettingsRow(
                                    "Voice Preferences", Icons.Filled.GraphicEq,
                                    com.example.data.voice.ElevenLabsVoiceEngine.AVAILABLE_VOICES
                                        .firstOrNull { it.id == settings.selectedVoiceId }?.displayName?.substringBefore(" (").orEmpty()
                                ) { settingsPage = "AI_VOICE" },
                                SettingsRow("Theme", Icons.Outlined.LightMode, com.example.v6.GlassTheme.name) { showTheme = true },
                                SettingsRow("Language", Icons.Outlined.Language, settings.speechLanguage.label) { showLanguage = true },
                                SettingsRow("Battery Optimization", Icons.Outlined.Eco, checked = eco) {
                                    eco = !eco
                                    BatteryBrain.setMode(appContext, if (eco) PowerMode.ULTRA_ECO else PowerMode.AUTO)
                                }
                            ),
                            more = listOf(
                                SettingsRow("Reduce Motion", Icons.Outlined.Animation, checked = reduceMotion) {
                                    reduceMotion = !reduceMotion
                                    com.example.v6.UiPrefs.setReducedMotion(appContext, reduceMotion)
                                },
                                SettingsRow("Android Battery Settings", Icons.Outlined.BatterySaver) { viewModel.openSettingsTarget("battery") },
                                SettingsRow("Voice Engine", Icons.Outlined.RecordVoiceOver) { hub("Voice") },
                                SettingsRow("AI Model Selection", Icons.Outlined.AutoAwesome) { hub("Models") },
                                SettingsRow("Connect API Keys", Icons.Outlined.Key) { showConnect = true },
                                SettingsRow("Background Assistant", Icons.Outlined.Hearing, checked = isBgServiceActive) {
                                    if (!isBgServiceActive && !viewModel.deviceController.hasPermission(Manifest.permission.RECORD_AUDIO)) {
                                        genericPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    } else viewModel.toggleBackgroundVoiceService(!isBgServiceActive)
                                },
                                SettingsRow("Permissions and Privacy", Icons.Outlined.Lock) { settingsPage = "PRIVACY" },
                                SettingsRow("Memory", Icons.Outlined.Memory) { settingsPage = "MEMORY" },
                                SettingsRow("Phone Controls", Icons.Outlined.PhoneAndroid) { viewModel.selectTab(UltronTab.CONTROL) },
                                SettingsRow("Advanced", Icons.Outlined.Tune) { hub("Security") }
                            ),
                            onBack = { go(UltronTab.HOME) }
                        ) else                         SystemHubScreen(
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
                            onOpenConnect = { showConnect = true },
                            initialPage = settingsPage!!
                        )
                    }
                }
            }
        }

        GlassDrawer(
            visible = drawerOpen,
            items = listOf(
                MenuItem("Home", Icons.Outlined.Home, !showHistory && uiState.selectedTab == UltronTab.HOME) { go(UltronTab.HOME) },
                MenuItem("New Chat", Icons.Outlined.AddComment) { voice.end(); com.example.agent.ChatSession.newChat(appContext); go(UltronTab.HOME) },
                MenuItem("History", Icons.Outlined.History, showHistory, history),
                MenuItem("Quick Actions", Icons.Outlined.Bolt) { quickOpen = true },
                MenuItem("Settings", Icons.Outlined.Settings, !showHistory && uiState.selectedTab == UltronTab.SYSTEM) { go(UltronTab.SYSTEM) },
                MenuItem("About", Icons.Outlined.Info) { showAbout = true },
                MenuItem("Exit", Icons.Outlined.PowerSettingsNew) { (appContext as? android.app.Activity)?.finish() }
            ),
            onDismiss = { drawerOpen = false }
        )

        QuickActionsPanel(
            visible = quickOpen,
            actions = listOf(
                QuickAction("Open Browser", Icons.Outlined.Language) { com.example.v6.BrowserActivity.open(appContext) },
                QuickAction("Take Screenshot", Icons.Outlined.PhotoCamera) { com.example.service.ScreenshotService.take(appContext) },
                QuickAction("Set Reminder", Icons.Outlined.Notifications) { hub("Routines") },
                QuickAction("Play Music", Icons.Outlined.MusicNote) { ask("play music") },
                QuickAction("Check Weather", Icons.Outlined.WbSunny) { ask("Aaj ka weather batao") },
                QuickAction("More Apps", Icons.Filled.Apps) { go(UltronTab.WORKSPACE) }
            ),
            onDismiss = { quickOpen = false }
        )
    }

    if (showLanguage) LanguageDialog(settings.speechLanguage, { viewModel.setSpeechLanguage(it) }) { showLanguage = false }

    if (showTheme) AlertDialog(
        onDismissRequest = { showTheme = false },
        containerColor = HoloSurfaceHigh,
        title = { Text("Theme") },
        text = {
            Column {
                com.example.v6.GlassTheme.names.forEach { name ->
                    Text(
                        (if (name == com.example.v6.GlassTheme.name) "●  " else "○  ") + name,
                        Modifier.fillMaxWidth().clickable { com.example.v6.GlassTheme.choose(appContext, name); showTheme = false }
                            .padding(vertical = 12.dp)
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { showTheme = false }) { Text("Close") } }
    )

    if (showAbout) AlertDialog(
        onDismissRequest = { showAbout = false },
        containerColor = HoloSurfaceHigh,
        title = { Text("ULTRON") },
        text = { Text("Version ${com.example.BuildConfig.VERSION_NAME}") },
        confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Close") } }
    )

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

private fun isOnline(context: android.content.Context): Boolean {
    val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
    val caps = manager.getNetworkCapabilities(manager.activeNetwork)
    return caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}
