package com.example.service

import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.Call
import android.telecom.CallScreeningService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CapturedDeviceNotification(
    val id: String,
    val appPackage: String,
    val title: String,
    val text: String,
    val timestamp: Long
)

data class IncomingScreenedCall(
    val phoneNumber: String,
    val timestamp: Long = System.currentTimeMillis()
)

object UltronServiceBus {
    private val _isForegroundVoiceActive = MutableStateFlow(false)
    val isForegroundVoiceActive: StateFlow<Boolean> = _isForegroundVoiceActive.asStateFlow()

    private val _recentNotifications = MutableStateFlow<List<CapturedDeviceNotification>>(emptyList())
    val recentNotifications: StateFlow<List<CapturedDeviceNotification>> = _recentNotifications.asStateFlow()

    private val _lastIncomingCall = MutableStateFlow<IncomingScreenedCall?>(null)
    val lastIncomingCall: StateFlow<IncomingScreenedCall?> = _lastIncomingCall.asStateFlow()

    fun setForegroundVoiceActive(active: Boolean) {
        _isForegroundVoiceActive.value = active
    }

    fun pushNotification(item: CapturedDeviceNotification) {
        val updated = (listOf(item) + _recentNotifications.value)
            .distinctBy { it.id }
            .take(25)
        _recentNotifications.value = updated
    }

    fun clearNotifications() {
        _recentNotifications.value = emptyList()
    }

    fun publishIncomingCall(number: String) {
        _lastIncomingCall.value = IncomingScreenedCall(phoneNumber = number)
    }

    fun clearIncomingCallPrompt() {
        _lastIncomingCall.value = null
    }
}

/**
 * Android CallScreeningService for ULTRON Smart Call Receptionist.
 * Detects incoming calls when ULTRON holds ROLE_CALL_SCREENING, never auto-blocks unknown callers
 * as spam, and surfaces immediate ULTRON Receptionist handoff notification.
 */
class UltronCallScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            callDetails.callDirection != Call.Details.DIRECTION_INCOMING
        ) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val callerNumber = callDetails.handle?.schemeSpecificPart.orEmpty().ifBlank { "Unknown Number" }
        UltronServiceBus.publishIncomingCall(callerNumber)
        runCatching { CallAnnouncer.announce(applicationContext, callerNumber) }
        UltronNotificationManager.sendIncomingCallReceptionistPrompt(applicationContext, callerNumber)

        // Allow the call through without auto-blocking unknown callers as spam.
        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(callDetails, response)
    }
}

/**
 * User-authorized NotificationListenerService allowing ULTRON to read recent notifications
 * strictly after explicit Android Notification Access authorization.
 */
class UltronNotificationListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        if (notification.packageName == packageName) return
        val extras = notification.notification?.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString().orEmpty().trim()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty().trim()
        if (title.isBlank() && text.isBlank()) return
        val big = extras.getCharSequence("android.bigText")?.toString().orEmpty().trim()
        com.example.agent.NotificationStore.add(
            applicationContext,
            com.example.agent.NotificationStore.Item(notification.packageName, title, big.ifBlank { text }.take(600), notification.postTime)
        )

        runCatching { com.example.jarvis.WhatsAppStore.capture(applicationContext, notification) }
        UltronServiceBus.pushNotification(
            CapturedDeviceNotification(
                id = "${notification.key}_${notification.postTime}",
                appPackage = notification.packageName,
                title = title.ifBlank { notification.packageName },
                text = text,
                timestamp = notification.postTime
            )
        )
    }
}
