package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.CallReceptionEntity

object UltronNotificationManager {
    const val CHANNEL_VOICE_SERVICE = "ultron_voice_service"
    const val CHANNEL_CALL_NORMAL = "ultron_call_normal"
    const val CHANNEL_CALL_CRITICAL = "ultron_call_critical"

    const val EXTRA_OPEN_TAB = "ultron_open_tab"
    const val EXTRA_INCOMING_NUMBER = "ultron_incoming_number"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val voiceChannel = NotificationChannel(
            CHANNEL_VOICE_SERVICE,
            "ULTRON Background Voice Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent status notification while ULTRON background voice listening is active."
            setShowBadge(false)
        }

        val normalCallChannel = NotificationChannel(
            CHANNEL_CALL_NORMAL,
            "ULTRON Call Receptionist Summaries",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Hinglish summaries for calls handled by ULTRON Smart Call Receptionist."
        }

        val criticalCallChannel = NotificationChannel(
            CHANNEL_CALL_CRITICAL,
            "ULTRON Critical & Urgent Call Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Immediate high-priority Hinglish notifications for Critical and High Priority calls."
            enableVibration(true)
        }

        nm.createNotificationChannels(listOf(voiceChannel, normalCallChannel, criticalCallChannel))
    }

    fun buildVoiceServiceNotification(
        context: Context,
        wakeWord: String,
        line: String = "Listening ready • Wake phrase: \"$wakeWord\""
    ): Notification {
        ensureChannels(context)
        val openIntent = PendingIntent.getActivity(
            context,
            101,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            context,
            102,
            Intent(context, UltronVoiceForegroundService::class.java).apply {
                action = UltronVoiceForegroundService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_VOICE_SERVICE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ULTRON Voice Core Active")
            .setContentText(line)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun sendIncomingCallReceptionistPrompt(context: Context, callerNumber: String) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openReception = PendingIntent.getActivity(
            context,
            201,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, "RECEPTION")
                putExtra(EXTRA_INCOMING_NUMBER, callerNumber)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_CALL_CRITICAL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ULTRON Call Receptionist (ALWAYS)")
            .setContentText("Incoming call from $callerNumber — Tap to run live AI receptionist handoff.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Incoming call detected ($callerNumber). Android restricts direct cellular uplink voice injection for third-party apps; tap to open ULTRON Live Receptionist greeting & Hinglish summary."
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openReception)
            .build()

        NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % 10000).toInt() + 2000, notification)
    }

    fun sendHinglishCallSummaryNotification(context: Context, entry: CallReceptionEntity, pictureBytes: ByteArray? = null) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val isUrgent = entry.priority == "CRITICAL" || entry.priority == "HIGH"
        val channelId = if (isUrgent) CHANNEL_CALL_CRITICAL else CHANNEL_CALL_NORMAL

        val openIntent = PendingIntent.getActivity(
            context,
            301,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, "RECEPTION")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerLabel = listOf(entry.callerName, entry.callerNumber)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
            .ifBlank { "Unknown Caller" }

        val priorityTag = when (entry.priority) {
            "CRITICAL" -> "CRITICAL ALERT"
            "HIGH" -> "HIGH PRIORITY"
            "LOW_SPAM" -> "LOW / SPAM"
            else -> "NORMAL"
        }

        val fullBody = buildString {
            appendLine("Caller: $callerLabel")
            appendLine("Reason: ${entry.reason}")
            if (entry.importantDetails.isNotBlank()) appendLine("Details: ${entry.importantDetails}")
            appendLine("Priority: $priorityTag")
            appendLine("Callback: ${entry.callbackRecommendation}")
            append("Next Action: ${entry.suggestedAction}")
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ULTRON [$priorityTag]: $callerLabel")
            .setContentText(entry.hinglishSummary.ifBlank { entry.reason })
            .setStyle(NotificationCompat.BigTextStyle().bigText(fullBody))
            .setPriority(if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .apply {
                // Picture status: call ka visual badge (free flux lane se bana hua).
                pictureBytes?.let { bytes ->
                    runCatching {
                        val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            setLargeIcon(bmp)
                            setStyle(
                                NotificationCompat.BigPictureStyle()
                                    .bigText(fullBody)
                                    .bigLargeIcon(bmp)
                            )
                        }
                    }
                }
            }
            .build()

        NotificationManagerCompat.from(context).notify((entry.id % 10000).toInt() + 5000, notification)
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
