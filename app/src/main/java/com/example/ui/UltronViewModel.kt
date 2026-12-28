package com.example.ui

import android.Manifest
import android.app.Application
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.AttachmentStore
import com.example.agent.ChatAttachment
import com.example.agent.CreatedFile
import com.example.agent.DocMime
import com.example.agent.DocViewerActivity
import com.example.data.ai.DeepSeekClient
import com.example.data.ai.GeminiBrainClient
import com.example.data.ai.RoutePlan
import com.example.data.ai.UltronAiRouter
import com.example.data.ai.WebResearchEngine
import com.example.data.ai.WebSource
import com.example.data.device.AndroidDeviceController
import com.example.data.device.DeviceContactInfo
import com.example.data.device.InstalledAppInfo
import com.example.data.local.ApiKeys
import com.example.data.local.CallReceptionEntity
import com.example.data.local.ConversationMessageEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.ReceptionistMode
import com.example.data.local.ScoredMemory
import com.example.data.local.SpeechLanguageMode
import com.example.data.local.TaskHistoryEntity
import com.example.data.local.UltronDatabase
import com.example.data.local.UltronPreferencesRepository
import com.example.data.local.UltronRepository
import com.example.data.local.UltronSettings
import com.example.data.voice.ElevenLabsVoiceEngine
import com.example.data.voice.VoiceInputState
import com.example.data.voice.VoiceOutputState
import com.example.data.voice.VoiceRecognizerController
import com.example.service.CapturedDeviceNotification
import com.example.service.IncomingScreenedCall
import com.example.service.UltronNotificationManager
import com.example.service.UltronServiceBus
import com.example.service.UltronVoiceForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "UltronViewModel"

enum class UltronTab {
    HOME,
    WORKSPACE,
    ULTRON,
    RECEPTION,
    CONTROL,
    TOOLS,
    SYSTEM
}

enum class CorePhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

data class PendingSensitiveAction(
    val title: String,
    val description: String,
    val actionType: String, // CALL_CONTACT, SEND_SMS, CLEAR_MEMORIES
    val target: String,
    val extra: String = ""
)

data class ReceptionistMessage(
    val speaker: String, // "ULTRON" or "CALLER"
    val text: String
)

data class ReceptionistSessionState(
    val isActive: Boolean = false,
    val isEvaluating: Boolean = false,
    val callerName: String = "",
    val callerNumber: String = "",
    val transcript: List<ReceptionistMessage> = emptyList(),
    val latestPriority: String = "",
    val latestHinglishSummary: String = "",
    val isFinished: Boolean = false,
    val error: String? = null
)

data class SelectedDocumentInfo(
    val fileName: String,
    val previewSnippet: String
)

data class PermissionSnapshot(
    val micGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val phoneStateGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val notificationListenerGranted: Boolean = false,
    val callScreeningRoleGranted: Boolean = false
)

data class ConnectionStatus(
    val testing: Boolean = false,
    val geminiOk: Boolean? = null,
    val geminiMessage: String = "",
    val elevenLabsOk: Boolean? = null,
    val elevenLabsMessage: String = ""
)

data class UltronUiState(
    val selectedTab: UltronTab = UltronTab.HOME,
    val isThinking: Boolean = false,
    val streamingReply: String = "",
    val activeProviderLabel: String = "Google Gemini",
    val streamingSources: List<WebSource> = emptyList(),
    val errorMessage: String? = null,
    val statusBanner: String? = null,
    val pendingConfirmation: PendingSensitiveAction? = null,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val searchedContacts: List<DeviceContactInfo> = emptyList(),
    val mediaVolume: Float = 0.5f,
    val ringVolume: Float = 0.5f,
    val selectedDocument: SelectedDocumentInfo? = null,
    val memorySearchQuery: String = "",
    val memorySearchResults: List<ScoredMemory> = emptyList(),
    val receptionistSession: ReceptionistSessionState = ReceptionistSessionState(),
    val permissions: PermissionSnapshot = PermissionSnapshot()
)

class UltronViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val MAX_ATTACHMENTS = 6
        const val EXACT_RECEPTIONIST_GREETING: String =
            com.example.agent.Conversation.RECEPTIONIST_GREETING

        private var greeted = false
    }

    private val appContext = application.applicationContext
    private val database = UltronDatabase.getInstance(appContext)
    private val repository = UltronRepository(database)
    private val preferences = UltronPreferencesRepository(appContext)

    val deviceController = AndroidDeviceController(appContext)
    val voiceEngine = ElevenLabsVoiceEngine(appContext)
    private val agent = com.example.agent.UltronAgent.get(appContext)
    val recognizer = VoiceRecognizerController(appContext)

    private val geminiClient = GeminiBrainClient()
    val deepSeekClient = DeepSeekClient()
    private val webResearchEngine = WebResearchEngine()
    private val aiRouter = UltronAiRouter(geminiClient, deepSeekClient, webResearchEngine)

    val settings: StateFlow<UltronSettings> = preferences.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        UltronSettings()
    )

    private val _connectionStatus = MutableStateFlow(ConnectionStatus())
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()

    val messages: StateFlow<List<ConversationMessageEntity>> = repository.messages.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val memories: StateFlow<List<MemoryEntity>> = repository.memories.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val callReceptions: StateFlow<List<CallReceptionEntity>> = repository.callReceptions.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val taskHistory: StateFlow<List<TaskHistoryEntity>> = repository.taskHistory.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    val voiceInputState: StateFlow<VoiceInputState> = recognizer.state
    val voiceOutputState: StateFlow<VoiceOutputState> = voiceEngine.outputState
    val isForegroundVoiceActive: StateFlow<Boolean> = UltronServiceBus.isForegroundVoiceActive
    val capturedNotifications: StateFlow<List<CapturedDeviceNotification>> = UltronServiceBus.recentNotifications
    val incomingScreenedCall: StateFlow<IncomingScreenedCall?> = UltronServiceBus.lastIncomingCall

    private val _uiState = MutableStateFlow(UltronUiState())
    val uiState: StateFlow<UltronUiState> = _uiState.asStateFlow()

    private var activeAiJob: Job? = null

    init {
        UltronNotificationManager.ensureChannels(appContext)
        refreshDeviceState()
        // Keep the API clients using whatever keys the user saved in the Connect screen.
        viewModelScope.launch { settings.collect { ApiKeys.apply(it) } }
    }

    /** Saves the keys typed into the Connect screen, then checks that each one works. */
    fun saveAndTestConnections(
        geminiApiKey: String,
        geminiModel: String,
        elevenLabsApiKey: String,
        voiceId: String,
        deepSeekApiKey: String
    ) {
        viewModelScope.launch {
            _connectionStatus.value = ConnectionStatus(testing = true)
            preferences.saveConnections(geminiApiKey, geminiModel, elevenLabsApiKey, voiceId, deepSeekApiKey)
            ApiKeys.userGemini = geminiApiKey
            ApiKeys.userGeminiModel = geminiModel
            ApiKeys.userElevenLabs = elevenLabsApiKey
            ApiKeys.userDeepSeek = deepSeekApiKey

            val geminiError = if (geminiApiKey.isBlank()) "Not set" else geminiClient.testConnection(geminiApiKey, geminiModel)
            val elevenError = if (elevenLabsApiKey.isBlank()) "Not set (phone voice will be used)"
                else voiceEngine.testConnection(elevenLabsApiKey, voiceId.ifBlank { settings.value.selectedVoiceId })

            _connectionStatus.value = ConnectionStatus(
                testing = false,
                geminiOk = geminiError == null,
                geminiMessage = geminiError ?: "Connected",
                elevenLabsOk = elevenError == null,
                elevenLabsMessage = elevenError ?: "Connected"
            )
            if (geminiError == null || elevenError == null) {
                speakMessage(com.example.agent.Conversation.GREETING)
            }
        }
    }

    fun clearConnectionStatus() {
        _connectionStatus.value = ConnectionStatus()
    }

    fun selectTab(tab: UltronTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == UltronTab.CONTROL) {
            refreshDeviceState()
        } else if (tab == UltronTab.SYSTEM || tab == UltronTab.RECEPTION) {
            refreshPermissions()
        }
    }

    fun handleDeepLink(openTab: String?, incomingNumber: String?) {
        if (openTab == "RECEPTION") {
            _uiState.update { it.copy(selectedTab = UltronTab.RECEPTION) }
            if (!incomingNumber.isNullOrBlank()) {
                startLiveReceptionistSession(callerName = "", callerNumber = incomingNumber)
            }
        }
    }

    fun refreshPermissions() {
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            deviceController.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        _uiState.update {
            it.copy(
                permissions = PermissionSnapshot(
                    micGranted = deviceController.hasPermission(Manifest.permission.RECORD_AUDIO),
                    contactsGranted = deviceController.hasPermission(Manifest.permission.READ_CONTACTS),
                    phoneStateGranted = deviceController.hasPermission(Manifest.permission.READ_PHONE_STATE),
                    notificationsGranted = notifGranted,
                    notificationListenerGranted = deviceController.isNotificationListenerEnabled(),
                    callScreeningRoleGranted = deviceController.isCallScreeningRoleHeld()
                )
            )
        }
    }

    fun refreshDeviceState() {
        refreshPermissions()
        viewModelScope.launch {
            val apps = deviceController.listLaunchableApps()
            val contacts = deviceController.searchContacts("", limit = 20)
            _uiState.update {
                it.copy(
                    installedApps = apps,
                    searchedContacts = contacts,
                    mediaVolume = deviceController.getMediaVolumeFraction(),
                    ringVolume = deviceController.getRingVolumeFraction()
                )
            }
        }
    }

    fun showBanner(text: String) {
        _uiState.update { it.copy(statusBanner = text) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null, errorMessage = null) }
    }

    private var followUpJob: kotlinx.coroutines.Job? = null

    /** Speaks the opening greeting once per app process. */
    fun greetOnce() {
        if (greeted) return
        greeted = true
        viewModelScope.launch {
            delay(1500) // give saved settings and the phone's voice engine time to load
            if (_uiState.value.selectedTab == UltronTab.RECEPTION) return@launch
            showBanner(com.example.agent.Conversation.GREETING)
            if (settings.value.autoSpeakReplies) speakMessage(com.example.agent.Conversation.GREETING)
        }
    }

    /** Conversation mode: after a spoken question, open the mic again once the reply has been heard. */
    private fun scheduleFollowUp() {
        if (!settings.value.continuousListening) return
        followUpJob?.cancel()
        followUpJob = viewModelScope.launch {
            kotlinx.coroutines.withTimeoutOrNull(400) {
                while (!voiceOutputState.value.isSpeaking && !voiceOutputState.value.isSynthesizing) delay(20)
            }
            while (voiceOutputState.value.isSpeaking || voiceOutputState.value.isSynthesizing) delay(150)
            delay(700)
            if (com.example.agent.Conversation.canReopenMic(appContext) &&
                !voiceInputState.value.isListening && !_uiState.value.isThinking
            ) toggleVoiceListening(false)
        }
    }

    fun toggleVoiceListening(forReceptionist: Boolean = false) {
        followUpJob?.cancel()
        // Always interrupt speech cleanly before opening microphone
        if (voiceOutputState.value.isSpeaking || voiceOutputState.value.isSynthesizing) {
            voiceEngine.interrupt()
        }

        if (voiceInputState.value.isListening) {
            recognizer.stopListening()
            return
        }

        val currentSettings = settings.value
        val localeTag = if (forReceptionist) "hi-IN" else currentSettings.speechLanguage.localeTag

        recognizer.startListening(
            localeTag = localeTag,
            onResult = { transcript ->
                if (forReceptionist) {
                    submitCallerUtterance(transcript)
                } else {
                    val cleaned = stripWakeWordIfPresent(transcript, currentSettings.wakeWord)
                    if (cleaned.isNotBlank() && !com.example.agent.Conversation.isEndPhrase(cleaned)) {
                        sendUserCommand(cleaned, fromVoice = true)
                    }
                }
            }
        )
    }

    fun interruptSpeech() {
        followUpJob?.cancel()
        voiceEngine.interrupt()
        recognizer.stopListening()
    }

    fun speakMessage(text: String) {
        viewModelScope.launch {
            voiceEngine.speak(
                text = text,
                voiceId = settings.value.selectedVoiceId,
                preferHindiLocale = settings.value.speechLanguage == SpeechLanguageMode.HINDI
            )
        }
    }

    // --- CHAT ATTACHMENTS (photos from gallery, camera shots, PDF / Word / PowerPoint files) ---

    private val _pendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<ChatAttachment>> = _pendingAttachments.asStateFlow()
    private var cameraFile: File? = null

    fun addAttachmentUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val added = uris.mapNotNull { AttachmentStore.fromUri(appContext, it) }
            if (added.size < uris.size) showBanner("Kuch files add nahi ho payin (15 MB se badi ya padhne layak nahi).")
            _pendingAttachments.update { (it + added).takeLast(MAX_ATTACHMENTS) }
        }
    }

    /** A fresh file Uri for the system camera app to write the photo into. */
    fun createCameraUri(): Uri {
        val dir = File(appContext.cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "shot_${System.currentTimeMillis()}.jpg")
        cameraFile = f
        return FileProvider.getUriForFile(appContext, "${appContext.packageName}.files", f)
    }

    fun onCameraResult(success: Boolean) {
        val f = cameraFile
        cameraFile = null
        if (f == null) return
        if (!success) { f.delete(); return }
        viewModelScope.launch(Dispatchers.IO) {
            val att = AttachmentStore.fromCameraFile(appContext, f)
            if (att == null) showBanner("Photo add nahi ho payi.")
            else _pendingAttachments.update { (it + att).takeLast(MAX_ATTACHMENTS) }
        }
    }

    fun removeAttachment(path: String) {
        _pendingAttachments.update { list -> list.filterNot { it.path == path } }
    }

    /** Offline: turns the attached photos into a PDF (one per page) and opens it in ULTRON. */
    fun photosToPdf() {
        val images = _pendingAttachments.value.filter { it.isImage }.map { File(it.path) }.filter { it.exists() }
        if (images.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = runCatching { com.example.agent.PdfBuilder.fromImages(images) }.getOrDefault(ByteArray(0))
            if (bytes.isEmpty()) { showBanner("PDF nahi ban payi."); return@launch }
            val name = "Photos_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date()) + ".pdf"
            val priv = com.example.agent.DocStore.save(appContext, name, bytes)
            runCatching { com.example.agent.PhoneActions(appContext).saveFile(bytes, name, DocMime.PDF) }
            _pendingAttachments.update { list -> list.filterNot { it.isImage } }
            withContext(Dispatchers.Main) {
                DocViewerActivity.open(appContext, CreatedFile(name, DocMime.PDF, priv.absolutePath))
            }
        }
    }

    fun openAttachmentOrDocument(name: String, mime: String, path: String) {
        if (!DocViewerActivity.open(appContext, CreatedFile(name, mime, path))) showBanner("File khul nahi payi.")
    }

    fun sendUserCommand(rawInput: String, fromVoice: Boolean = false) {
        val attachments = _pendingAttachments.value
        val trimmed = rawInput.trim().ifBlank {
            if (attachments.isEmpty()) "" else "Ye attached file/photo dekho aur batao isme kya hai."
        }
        if (trimmed.isBlank()) return
        _pendingAttachments.value = emptyList()

        followUpJob?.cancel()
        voiceEngine.interrupt()
        activeAiJob?.cancel()

        activeAiJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isThinking = true,
                    streamingReply = "",
                    streamingSources = emptyList(),
                    errorMessage = null
                )
            }

            repository.addMessage(
                role = "user", content = trimmed, providerUsed = "User",
                actionType = if (attachments.isEmpty()) "NONE" else "ATTACHMENTS",
                actionPayload = if (attachments.isEmpty()) "" else AttachmentStore.toJson(attachments)
            )

            try {
                val recentHistory = repository.getRecentMessages(10)
                    .filter { it.timestamp >= com.example.agent.ChatSession.start.value }
                val recalled = repository.recallMemories(trimmed, topK = 5)
                val currentSettings = settings.value

                var finalReply = ""
                var finalProvider = "Google Gemini"
                var finalSources = emptyList<WebSource>()
                var finalPlan = RoutePlan()
                var actionType = "NONE"
                var actionLabel = ""
                var actionPayload = ""

                val agentResult = agent.run(trimmed, onStatus = { status ->
                    _uiState.update { it.copy(streamingReply = status, activeProviderLabel = "ULTRON Agent") }
                }, attachments = attachments)
                finalReply = agentResult.reply
                // Documents ULTRON just made get an "Open in ULTRON" button under the reply.
                when (agentResult.files.size) {
                    0 -> Unit
                    1 -> agentResult.files[0].let {
                        actionType = "OPEN_DOC"
                        actionLabel = "Open ${it.name.substringBeforeLast('.').replace('_', ' ').take(28)} in ULTRON"
                        actionPayload = listOf(it.path, it.mime, it.name).joinToString("|")
                    }
                    else -> {
                        actionType = "OPEN_DOC_LIB"
                        actionLabel = "Open ${agentResult.files.size} documents in ULTRON"
                        actionPayload = ""
                    }
                }
                finalProvider = if (agentResult.actions.isEmpty()) "ULTRON • Gemini"
                else "ULTRON • " + agentResult.actions.joinToString(" | ") { it.substringBefore(" →") }

                // Auto-save durable user-approved memories if flagged by planner
                if (finalPlan.shouldSaveMemory && finalPlan.memoryFact.isNotBlank()) {
                    repository.saveMemory(
                        title = finalPlan.memoryTitle.ifBlank { trimmed.take(40) },
                        content = finalPlan.memoryFact,
                        category = finalPlan.memoryCategory,
                        tags = finalPlan.memoryTags
                    )
                    repository.logTask(
                        title = "Saved Personal Memory",
                        category = "Memory",
                        detail = finalPlan.memoryFact,
                        provider = "Local Vector DB"
                    )
                }

                if (finalReply.isBlank()) {
                    finalReply = "Command processed, Boss."
                }

                repository.addMessage(
                    role = "ultron",
                    content = finalReply,
                    providerUsed = finalProvider,
                    sourcesJson = WebResearchEngine.serializeSources(finalSources),
                    actionType = actionType,
                    actionLabel = actionLabel,
                    actionPayload = actionPayload
                )

                repository.logTask(
                    title = trimmed.take(56),
                    category = if (finalPlan.route == "DEVICE_CONTROL") "Device Control"
                    else if (finalSources.isNotEmpty() || finalPlan.route.contains("RESEARCH")) "Research"
                    else "Voice",
                    detail = finalReply.take(160),
                    provider = finalProvider
                )

                _uiState.update {
                    it.copy(
                        isThinking = false,
                        streamingReply = "",
                        streamingSources = emptyList(),
                        activeProviderLabel = finalProvider
                    )
                }

                if (currentSettings.autoSpeakReplies) {
                    voiceEngine.speak(
                        text = finalReply,
                        voiceId = currentSettings.selectedVoiceId,
                        preferHindiLocale = currentSettings.speechLanguage == SpeechLanguageMode.HINDI
                    )
                }
                if (fromVoice) scheduleFollowUp()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Command orchestration failed", e)
                val errMsg = e.localizedMessage ?: "AI execution failed. Check network or Firebase App Check."
                repository.logTask(
                    title = trimmed.take(56),
                    category = "Voice",
                    detail = errMsg,
                    provider = "Error",
                    status = "FAILED"
                )
                _uiState.update {
                    it.copy(
                        isThinking = false,
                        streamingReply = "",
                        errorMessage = errMsg
                    )
                }
            }
        }
    }

    private data class DeviceExecutionOutcome(
        val replyText: String,
        val actionType: String = "NONE",
        val actionLabel: String = "",
        val actionPayload: String = ""
    )

    private suspend fun executePlannedDeviceAction(plan: RoutePlan): DeviceExecutionOutcome {
        return when (plan.deviceAction) {
            "OPEN_APP" -> {
                val res = deviceController.openInstalledApp(plan.deviceTarget)
                repository.logTask(
                    title = "Open App: ${plan.deviceTarget}",
                    category = "Device Control",
                    detail = res.message,
                    provider = "Android Native API",
                    status = if (res.success) "COMPLETED" else "FAILED"
                )
                DeviceExecutionOutcome(res.message)
            }
            "OPEN_SETTINGS" -> {
                val res = deviceController.openSystemSettings(plan.deviceTarget)
                repository.logTask(
                    title = "Open Settings: ${plan.deviceTarget.ifBlank { "System" }}",
                    category = "Device Control",
                    detail = res.message,
                    provider = "Android Settings API",
                    status = if (res.success) "COMPLETED" else "FAILED"
                )
                DeviceExecutionOutcome(res.message)
            }
            "ADJUST_VOLUME" -> {
                val res = deviceController.adjustVolumeCommand(plan.deviceTarget)
                _uiState.update { it.copy(mediaVolume = deviceController.getMediaVolumeFraction()) }
                repository.logTask(
                    title = "Volume Control: ${plan.deviceTarget}",
                    category = "Device Control",
                    detail = res.message,
                    provider = "Android AudioManager"
                )
                DeviceExecutionOutcome(res.message)
            }
            "SET_ALARM" -> {
                val parsed = parseHourMinute(plan.deviceTarget)
                val res = deviceController.setAlarm(parsed.first, parsed.second, plan.deviceExtra.ifBlank { "ULTRON Alarm" })
                repository.logTask(
                    title = "Set Alarm ${String.format("%02d:%02d", parsed.first, parsed.second)}",
                    category = "Device Control",
                    detail = res.message,
                    provider = "Android AlarmClock"
                )
                DeviceExecutionOutcome(res.message)
            }
            "CALL_CONTACT" -> {
                val resolvedNumber = resolveContactPhone(plan.deviceTarget)
                val displayTarget = if (resolvedNumber != plan.deviceTarget) {
                    "${plan.deviceTarget} ($resolvedNumber)"
                } else {
                    plan.deviceTarget
                }
                _uiState.update {
                    it.copy(
                        pendingConfirmation = PendingSensitiveAction(
                            title = "Confirm Phone Call",
                            description = "Open Android dialer for $displayTarget?",
                            actionType = "CALL_CONTACT",
                            target = resolvedNumber
                        )
                    )
                }
                DeviceExecutionOutcome(
                    replyText = "$displayTarget ko call karne ke liye confirmation ready hai. Confirm karte hi dialer open ho jayega.",
                    actionType = "CALL_CONTACT",
                    actionLabel = "Call $displayTarget",
                    actionPayload = resolvedNumber
                )
            }
            "SEND_SMS" -> {
                val resolvedNumber = resolveContactPhone(plan.deviceTarget)
                _uiState.update {
                    it.copy(
                        pendingConfirmation = PendingSensitiveAction(
                            title = "Confirm SMS Message",
                            description = "To: ${plan.deviceTarget} ($resolvedNumber)\nMessage: ${plan.deviceExtra.ifBlank { "(Compose in SMS app)" }}",
                            actionType = "SEND_SMS",
                            target = resolvedNumber,
                            extra = plan.deviceExtra
                        )
                    )
                }
                DeviceExecutionOutcome(
                    replyText = "${plan.deviceTarget} ko SMS bhejne se pehle aapki confirmation chahiye. Confirm karein taaki SMS composer open ho.",
                    actionType = "SEND_SMS",
                    actionLabel = "Confirm SMS",
                    actionPayload = "$resolvedNumber|${plan.deviceExtra}"
                )
            }
            "READ_NOTIFICATIONS" -> {
                if (!deviceController.isNotificationListenerEnabled()) {
                    DeviceExecutionOutcome(
                        replyText = "Notification Reader abhi authorized nahi hai. Control ya System tab se Notification Access enable karein taaki main aapki notifications padh sakun.",
                        actionType = "OPEN_NOTIFICATION_ACCESS",
                        actionLabel = "Enable Notification Access",
                        actionPayload = "notification"
                    )
                } else {
                    val items = capturedNotifications.value.take(5)
                    if (items.isEmpty()) {
                        DeviceExecutionOutcome("Abhi koi recent captured notification nahi hai, Boss.")
                    } else {
                        val summary = items.joinToString("\n") { "• ${it.title}: ${it.text}" }
                        DeviceExecutionOutcome("Aapki recent notifications yeh hain:\n$summary")
                    }
                }
            }
            "PICK_DOCUMENT" -> {
                _uiState.update { it.copy(selectedTab = UltronTab.CONTROL) }
                DeviceExecutionOutcome(
                    "Control tab open kar diya hai. Wahan 'Select Document' par tap karke apni file safely pick karein (gallery bilkul access nahi hogi)."
                )
            }
            else -> DeviceExecutionOutcome("Command received, Boss.")
        }
    }

    fun confirmPendingAction() {
        val pending = _uiState.value.pendingConfirmation ?: return
        _uiState.update { it.copy(pendingConfirmation = null) }
        when (pending.actionType) {
            "CALL_CONTACT" -> {
                val res = deviceController.launchDialer(pending.target)
                logAndBanner("Call Dialer", res.message, res.success)
            }
            "SEND_SMS" -> {
                val res = deviceController.launchSmsComposer(pending.target, pending.extra)
                logAndBanner("SMS Composer", res.message, res.success)
            }
            "CLEAR_MEMORIES" -> {
                viewModelScope.launch {
                    repository.clearAllMemories()
                    _uiState.update { it.copy(statusBanner = "All personal memories cleared.") }
                }
            }
        }
    }

    fun dismissPendingAction() {
        _uiState.update { it.copy(pendingConfirmation = null) }
    }

    fun executeMessageAction(actionType: String, payload: String) {
        when (actionType) {
            "CALL_CONTACT" -> {
                val res = deviceController.launchDialer(payload)
                logAndBanner("Dialer", res.message, res.success)
            }
            "SEND_SMS" -> {
                val parts = payload.split("|", limit = 2)
                val res = deviceController.launchSmsComposer(parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" })
                logAndBanner("SMS", res.message, res.success)
            }
            "OPEN_NOTIFICATION_ACCESS" -> {
                deviceController.openSystemSettings("notification")
            }
            "OPEN_DOC" -> {
                val parts = payload.split("|", limit = 3)
                val path = parts.getOrElse(0) { "" }
                val name = parts.getOrElse(2) { File(path).name }
                if (path.isBlank() || !File(path).exists()) showBanner("Ye document ab available nahi hai.")
                else openAttachmentOrDocument(name, parts.getOrElse(1) { DocMime.mimeFor(name) }, path)
            }
            "OPEN_DOC_LIB" -> DocViewerActivity.openLibrary(appContext)
        }
    }

    fun openExternalUrl(url: String) {
        deviceController.openUrl(url)
    }

    // --- SMART CALL RECEPTIONIST ---

    fun startLiveReceptionistSession(callerName: String, callerNumber: String) {
        UltronServiceBus.clearIncomingCallPrompt()
        voiceEngine.interrupt()

        val initialGreeting = EXACT_RECEPTIONIST_GREETING
        _uiState.update {
            it.copy(
                selectedTab = UltronTab.RECEPTION,
                receptionistSession = ReceptionistSessionState(
                    isActive = true,
                    isEvaluating = false,
                    callerName = callerName.trim(),
                    callerNumber = callerNumber.trim(),
                    transcript = listOf(ReceptionistMessage("ULTRON", initialGreeting)),
                    isFinished = false,
                    error = null
                )
            )
        }

        // Speak exact greeting immediately
        viewModelScope.launch {
            voiceEngine.speak(
                text = initialGreeting,
                voiceId = settings.value.selectedVoiceId,
                preferHindiLocale = true
            )
        }
    }

    fun submitCallerUtterance(utterance: String) {
        val clean = utterance.trim()
        val session = _uiState.value.receptionistSession
        if (clean.isBlank() || !session.isActive || session.isEvaluating) return

        val updatedTranscript = session.transcript + ReceptionistMessage("CALLER", clean)
        _uiState.update {
            it.copy(
                receptionistSession = session.copy(
                    transcript = updatedTranscript,
                    isEvaluating = true,
                    error = null
                )
            )
        }

        viewModelScope.launch {
            try {
                val transcriptText = updatedTranscript.joinToString("\n") { "${it.speaker}: ${it.text}" }
                val judged = geminiClient.evaluateCallReceptionTurn(
                    callerName = session.callerName,
                    callerNumber = session.callerNumber,
                    transcriptSoFar = transcriptText,
                    latestCallerUtterance = clean
                )
                val reply = judged.copy(priority = com.example.v6.CallPriority.atLeast(judged.priority, clean))

                val finalTranscript = updatedTranscript + ReceptionistMessage("ULTRON", reply.spokenHindiReply)

                _uiState.update {
                    it.copy(
                        receptionistSession = it.receptionistSession.copy(
                            transcript = finalTranscript,
                            isEvaluating = false,
                            latestPriority = reply.priority,
                            latestHinglishSummary = reply.hinglishNotification,
                            isFinished = reply.shouldEndCall
                        )
                    )
                }

                // Speak Hindi response to caller
                voiceEngine.speak(
                    text = reply.spokenHindiReply,
                    voiceId = settings.value.selectedVoiceId,
                    preferHindiLocale = true
                )

                if (reply.shouldEndCall || reply.priority == "CRITICAL") {
                    persistAndNotifyReceptionistCall(
                        callerName = session.callerName,
                        callerNumber = session.callerNumber,
                        reason = reply.reasonSummary,
                        details = reply.importantDetails,
                        priority = reply.priority,
                        callbackRec = reply.callbackRecommendation,
                        nextAction = reply.suggestedAction,
                        hinglishSummary = reply.hinglishNotification,
                        transcript = finalTranscript.joinToString("\n") { "${it.speaker}: ${it.text}" }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Receptionist evaluation failed", e)
                _uiState.update {
                    it.copy(
                        receptionistSession = it.receptionistSession.copy(
                            isEvaluating = false,
                            error = e.localizedMessage ?: "Failed to analyze caller response."
                        )
                    )
                }
            }
        }
    }

    fun finalizeCurrentReceptionistSession() {
        val session = _uiState.value.receptionistSession
        if (!session.isActive) return
        val callerLines = session.transcript.filter { it.speaker == "CALLER" }.joinToString(" ") { it.text }
        if (callerLines.isNotBlank() && !session.isFinished) {
            viewModelScope.launch {
                try {
                    val transcriptText = session.transcript.joinToString("\n") { "${it.speaker}: ${it.text}" }
                    val reply = geminiClient.evaluateCallReceptionTurn(
                        callerName = session.callerName,
                        callerNumber = session.callerNumber,
                        transcriptSoFar = transcriptText,
                        latestCallerUtterance = "Caller call ended. Summarize everything collected so far."
                    )
                    persistAndNotifyReceptionistCall(
                        callerName = session.callerName,
                        callerNumber = session.callerNumber,
                        reason = reply.reasonSummary,
                        details = reply.importantDetails,
                        priority = reply.priority,
                        callbackRec = reply.callbackRecommendation,
                        nextAction = reply.suggestedAction,
                        hinglishSummary = reply.hinglishNotification,
                        transcript = transcriptText
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Finalize session failed", e)
                }
            }
        }
        voiceEngine.interrupt()
        _uiState.update { it.copy(receptionistSession = ReceptionistSessionState()) }
    }

    private suspend fun persistAndNotifyReceptionistCall(
        callerName: String,
        callerNumber: String,
        reason: String,
        details: String,
        priority: String,
        callbackRec: String,
        nextAction: String,
        hinglishSummary: String,
        transcript: String
    ) {
        val entry = CallReceptionEntity(
            callerName = callerName.ifBlank { "Unknown Caller" },
            callerNumber = callerNumber.ifBlank { "Private / Manual" },
            reason = reason,
            importantDetails = details,
            priority = priority,
            callbackRecommendation = callbackRec,
            suggestedAction = nextAction,
            hinglishSummary = hinglishSummary,
            transcript = transcript
        )
        val savedId = repository.saveCallReception(entry)
        val saved = entry.copy(id = savedId)
        if (priority == "CRITICAL" || priority == "HIGH") {
            com.example.v6.Reminders.add(
                appContext, "Call back ${saved.callerName} ${saved.callerNumber}", if (priority == "CRITICAL") 5 else 30, -1, 0, false
            )
        }
        UltronNotificationManager.sendHinglishCallSummaryNotification(appContext, saved)
        repository.logTask(
            title = "Call Screened: ${saved.callerName} [$priority]",
            category = "Call Receptionist",
            detail = hinglishSummary,
            provider = "Smart Receptionist"
        )
        _uiState.update {
            it.copy(statusBanner = "Hinglish call summary sent ($priority) & saved to history.")
        }
    }

    fun markCallReviewed(id: Long) {
        viewModelScope.launch { repository.markCallReviewed(id) }
    }

    fun deleteCallRecord(id: Long) {
        viewModelScope.launch { repository.deleteCallReception(id) }
    }

    // --- DEVICE CONTROLS ---

    fun launchApp(app: InstalledAppInfo) {
        viewModelScope.launch {
            val res = deviceController.openInstalledApp(app.label)
            logAndBanner("Launch ${app.label}", res.message, res.success)
        }
    }

    fun openSettingsTarget(target: String) {
        val res = deviceController.openSystemSettings(target)
        logAndBanner("Settings: $target", res.message, res.success)
    }

    fun updateMediaVolume(fraction: Float) {
        deviceController.setMediaVolumeFraction(fraction)
        _uiState.update { it.copy(mediaVolume = fraction) }
    }

    fun updateRingVolume(fraction: Float) {
        deviceController.setRingVolumeFraction(fraction)
        _uiState.update { it.copy(ringVolume = fraction) }
    }

    fun triggerSetAlarm(hour: Int, minute: Int, label: String) {
        val res = deviceController.setAlarm(hour, minute, label)
        logAndBanner("Set Alarm", res.message, res.success)
    }

    fun searchContacts(query: String) {
        viewModelScope.launch {
            val found = deviceController.searchContacts(query, limit = 25)
            _uiState.update { it.copy(searchedContacts = found) }
        }
    }

    fun requestConfirmedCall(name: String, phone: String) {
        _uiState.update {
            it.copy(
                pendingConfirmation = PendingSensitiveAction(
                    title = "Confirm Phone Call",
                    description = "Launch phone dialer for $name ($phone)?",
                    actionType = "CALL_CONTACT",
                    target = phone
                )
            )
        }
    }

    fun requestConfirmedSms(name: String, phone: String, message: String) {
        _uiState.update {
            it.copy(
                pendingConfirmation = PendingSensitiveAction(
                    title = "Confirm SMS Send",
                    description = "To: $name ($phone)\nMessage: $message",
                    actionType = "SEND_SMS",
                    target = phone,
                    extra = message
                )
            )
        }
    }

    fun onDocumentSelected(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            var displayName = "Selected Document"
            runCatching {
                appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            displayName = cursor.getString(0) ?: displayName
                        }
                    }
            }
            val snippet = runCatching {
                appContext.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    val chars = CharArray(500)
                    val read = reader.read(chars)
                    if (read > 0) String(chars, 0, read).trim() else "Binary or non-text document loaded safely."
                }.orEmpty()
            }.getOrDefault("Document URI authorized cleanly via Android SAF.")

            repository.logTask(
                title = "Document Accessed: $displayName",
                category = "Device Control",
                detail = "User-selected via Android SAF (zero gallery access)",
                provider = "Android SAF"
            )
            _uiState.update {
                it.copy(
                    selectedDocument = SelectedDocumentInfo(displayName, snippet),
                    statusBanner = "Loaded document: $displayName"
                )
            }
        }
    }

    // --- MEMORY MANAGEMENT ---

    fun updateMemorySearch(query: String) {
        _uiState.update { it.copy(memorySearchQuery = query) }
        viewModelScope.launch {
            if (query.isBlank()) {
                _uiState.update { it.copy(memorySearchResults = emptyList()) }
            } else {
                val results = repository.recallMemories(query, topK = 15, minScore = 0.08f, markAccessed = false)
                _uiState.update { it.copy(memorySearchResults = results) }
            }
        }
    }

    fun addManualMemory(title: String, content: String, category: String, tags: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.saveMemory(title = title, content = content, category = category, tags = tags)
            repository.logTask(
                title = "Memory Added: ${title.ifBlank { content.take(30) }}",
                category = "Memory",
                detail = content,
                provider = "Local Vector DB"
            )
            _uiState.update { it.copy(statusBanner = "Memory saved to local vector storage.") }
        }
    }

    fun editMemory(entity: MemoryEntity, title: String, content: String, category: String, tags: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.updateMemory(entity, title, content, category, tags)
            _uiState.update { it.copy(statusBanner = "Memory updated.") }
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun requestClearAllMemories() {
        _uiState.update {
            it.copy(
                pendingConfirmation = PendingSensitiveAction(
                    title = "Delete All Personal Memories?",
                    description = "This permanently removes all locally stored memories from ULTRON.",
                    actionType = "CLEAR_MEMORIES",
                    target = "all"
                )
            )
        }
    }

    fun clearConversation() {
        viewModelScope.launch { repository.clearConversation() }
    }

    fun clearTaskHistory() {
        viewModelScope.launch { repository.clearTaskHistory() }
    }

    // --- SETTINGS & BACKGROUND SERVICE ---

    fun setVoiceId(id: String) = viewModelScope.launch { preferences.setVoiceId(id) }
    fun setAutoSpeak(enabled: Boolean) = viewModelScope.launch { preferences.setAutoSpeak(enabled) }
    fun setContinuousListening(enabled: Boolean) = viewModelScope.launch { preferences.setContinuousListening(enabled) }
    fun setWakeWord(word: String) = viewModelScope.launch { preferences.setWakeWord(word) }
    fun setSpeechLanguage(mode: SpeechLanguageMode) = viewModelScope.launch { preferences.setSpeechLanguage(mode) }
    fun setPreferDeepSeek(enabled: Boolean) = viewModelScope.launch { preferences.setPreferDeepSeek(enabled) }
    fun setEnableWebSearch(enabled: Boolean) = viewModelScope.launch { preferences.setEnableWebSearch(enabled) }
    fun setAutoLearn(enabled: Boolean) = viewModelScope.launch { preferences.setAutoLearn(enabled) }
    fun setReceptionistMode(mode: ReceptionistMode) = viewModelScope.launch { preferences.setReceptionistMode(mode) }

    fun toggleBackgroundVoiceService(enable: Boolean) {
        viewModelScope.launch {
            preferences.setBackgroundVoiceEnabled(enable)
            if (enable) {
                if (!deviceController.hasPermission(Manifest.permission.RECORD_AUDIO)) {
                    _uiState.update { it.copy(errorMessage = "Grant Microphone permission first before starting Background Voice Service.") }
                    return@launch
                }
                UltronVoiceForegroundService.start(appContext, settings.value.wakeWord)
                repository.logTask(
                    title = "Background Voice Service Started",
                    category = "Voice",
                    detail = "Foreground microphone service active with wake phrase '${settings.value.wakeWord}'",
                    provider = "Android ForegroundService"
                )
            } else {
                UltronVoiceForegroundService.stop(appContext)
            }
        }
    }

    private suspend fun resolveContactPhone(query: String): String {
        val digitsOnly = query.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 7) return digitsOnly
        val matches = deviceController.searchContacts(query, limit = 1)
        return matches.firstOrNull()?.phoneNumber ?: query
    }

    private fun parseHourMinute(raw: String): Pair<Int, Int> {
        val match = Regex("(\\d{1,2})[:.]?(\\d{2})?").find(raw)
        val hour = match?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = match?.groupValues?.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return hour to minute
    }

    private fun stripWakeWordIfPresent(transcript: String, wakeWord: String): String {
        val lower = transcript.lowercase()
        val lowerWake = wakeWord.lowercase().trim()
        return if (lowerWake.isNotBlank() && lower.startsWith(lowerWake)) {
            transcript.substring(lowerWake.length).trimStart(',', ' ', ':', '-')
        } else {
            transcript
        }
    }

    private fun logAndBanner(title: String, message: String, success: Boolean) {
        viewModelScope.launch {
            repository.logTask(
                title = title,
                category = "Device Control",
                detail = message,
                provider = "Android Native API",
                status = if (success) "COMPLETED" else "FAILED"
            )
            _uiState.update {
                if (success) it.copy(statusBanner = message) else it.copy(errorMessage = message)
            }
        }
    }

    override fun onCleared() {
        voiceEngine.release()
        recognizer.release()
        super.onCleared()
    }
}
