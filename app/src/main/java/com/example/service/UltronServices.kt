package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.core.content.ContextCompat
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
 * Android-compliant Foreground Service for persistent background voice readiness.
 * Declares FOREGROUND_SERVICE_TYPE_MICROPHONE and honors OS lifecycle & battery policies.
 */
class UltronVoiceForegroundService : Service() {
    companion object {
        const val ACTION_START = "com.example.action.START_VOICE_SERVICE"
        const val ACTION_STOP = "com.example.action.STOP_VOICE_SERVICE"
        const val EXTRA_WAKE_WORD = "extra_wake_word"
        private const val NOTIFICATION_ID = 4100

        fun start(context: Context, wakeWord: String) {
            val intent = Intent(context, UltronVoiceForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_WAKE_WORD, wakeWord)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, UltronVoiceForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                UltronServiceBus.setForegroundVoiceActive(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val wakeWord = intent?.getStringExtra(EXTRA_WAKE_WORD).orEmpty().ifBlank { "Hey ULTRON" }
                val notification = UltronNotificationManager.buildVoiceServiceNotification(this, wakeWord)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                UltronServiceBus.setForegroundVoiceActive(true)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        UltronServiceBus.setForegroundVoiceActive(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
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
