package com.example.data.device

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.service.UltronNotificationListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class DeviceContactInfo(
    val name: String,
    val phoneNumber: String
)

data class DeviceActionResult(
    val success: Boolean,
    val message: String,
    val requiresConfirmation: Boolean = false
)

/**
 * Real Android native device controller.
 * Strictly zero gallery/media permissions. Never fabricates unsupported controls.
 */
class AndroidDeviceController(private val context: Context) {

    private val audioManager: AudioManager
        get() = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun isNotificationListenerEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val cn = ComponentName(context, UltronNotificationListenerService::class.java)
        return enabled.contains(cn.flattenToString()) || enabled.contains(cn.flattenToShortString())
    }

    fun isCallScreeningRoleHeld(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val rm = context.getSystemService(RoleManager::class.java) ?: return false
        return rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
    }

    fun createCallScreeningRoleIntent(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val rm = context.getSystemService(RoleManager::class.java) ?: return null
        return if (rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
        } else {
            null
        }
    }

    suspend fun listLaunchableApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val resolved = context.packageManager.queryIntentActivities(intent, 0)
        resolved.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = info.loadLabel(context.packageManager)?.toString()?.trim().orEmpty()
            if (label.isBlank()) null else InstalledAppInfo(label = label, packageName = pkg)
        }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    suspend fun openInstalledApp(appNameQuery: String): DeviceActionResult {
        val query = appNameQuery.trim().lowercase()
        if (query.isBlank()) {
            return DeviceActionResult(false, "App name specify karein jise open karna hai.")
        }
        val apps = listLaunchableApps()
        val match = apps.firstOrNull { it.label.lowercase() == query }
            ?: apps.firstOrNull { it.label.lowercase().contains(query) }
            ?: apps.firstOrNull { it.packageName.lowercase().contains(query) }

        if (match == null) {
            return DeviceActionResult(
                false,
                "App '$appNameQuery' installed launcher apps mein nahi mila."
            )
        }
        val launchIntent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return DeviceActionResult(false, "'${match.label}' ka launch intent available nahi hai.")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            DeviceActionResult(true, "${match.label} open kar diya gaya hai.")
        }.getOrElse {
            DeviceActionResult(false, "${match.label} open karne mein error aaya: ${it.localizedMessage}")
        }
    }

    fun openSystemSettings(target: String): DeviceActionResult {
        val normalized = target.lowercase().trim()
        val intent = when {
            normalized.contains("wifi") || normalized.contains("wi-fi") || normalized.contains("internet") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }
            }
            normalized.contains("bluetooth") -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            normalized.contains("bright") || normalized.contains("display") -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            normalized.contains("sound") || normalized.contains("volume") -> Intent(Settings.ACTION_SOUND_SETTINGS)
            normalized.contains("battery") -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            normalized.contains("notification") -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            normalized.contains("app") -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            else -> Intent(Settings.ACTION_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        return runCatching {
            context.startActivity(intent)
            DeviceActionResult(true, "Android ${target.ifBlank { "System" }} settings open kar di gayi hain.")
        }.getOrElse {
            // Fallback to main Settings if a panel isn't supported on a specific OEM ROM
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                DeviceActionResult(true, "Phone Settings open kar di gayi hain.")
            }.getOrElse { fallbackErr ->
                DeviceActionResult(false, "Settings open nahi ho saki: ${fallbackErr.localizedMessage}")
            }
        }
    }

    fun getMediaVolumeFraction(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    fun setMediaVolumeFraction(fraction: Float) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (fraction.coerceIn(0f, 1f) * max).toInt()
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
    }

    fun getRingVolumeFraction(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_RING)
        return (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    }

    fun setRingVolumeFraction(fraction: Float) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
        val target = (fraction.coerceIn(0f, 1f) * max).toInt()
        audioManager.setStreamVolume(AudioManager.STREAM_RING, target, AudioManager.FLAG_SHOW_UI)
    }

    fun adjustVolumeCommand(direction: String): DeviceActionResult {
        val lower = direction.lowercase()
        return runCatching {
            when {
                lower.contains("mute") || lower.contains("silent") || lower.contains("zero") -> {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                    DeviceActionResult(true, "Media volume mute kar diya gaya hai.")
                }
                lower.contains("max") || lower.contains("full") -> {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
                    DeviceActionResult(true, "Media volume full kar diya gaya hai.")
                }
                lower.contains("down") || lower.contains("kam") || lower.contains("low") -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Volume kam kar diya gaya hai.")
                }
                else -> {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI
                    )
                    DeviceActionResult(true, "Volume badha diya gaya hai.")
                }
            }
        }.getOrElse {
            DeviceActionResult(false, "Volume adjust nahi ho saka: ${it.localizedMessage}")
        }
    }

    fun setAlarm(hour: Int, minute: Int, label: String = "ULTRON Alarm"): DeviceActionResult {
        val safeHour = hour.coerceIn(0, 23)
        val safeMin = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "ULTRON Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            DeviceActionResult(
                true,
                String.format("%02d:%02d ka alarm Clock app mein open kar diya gaya hai.", safeHour, safeMin)
            )
        }.getOrElse {
            DeviceActionResult(false, "Alarm app available nahi hai: ${it.localizedMessage}")
        }
    }

    suspend fun searchContacts(query: String, limit: Int = 15): List<DeviceContactInfo> =
        withContext(Dispatchers.IO) {
            if (!hasPermission(Manifest.permission.READ_CONTACTS)) return@withContext emptyList()
            val results = mutableListOf<DeviceContactInfo>()
            val selection = if (query.isBlank()) null else "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            val selectionArgs = if (query.isBlank()) null else arrayOf("%${query.trim()}%")

            runCatching {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                    ),
                    selection,
                    selectionArgs,
                    "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
                )?.use { cursor ->
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (cursor.moveToNext() && results.size < limit) {
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                        val num = if (numIdx >= 0) cursor.getString(numIdx).orEmpty() else ""
                        if (name.isNotBlank() && num.isNotBlank()) {
                            results.add(DeviceContactInfo(name = name, phoneNumber = num))
                        }
                    }
                }
            }
            results.distinctBy { "${it.name}:${it.phoneNumber.filter { c -> c.isDigit() }}" }
        }

    fun launchDialer(phoneNumber: String): DeviceActionResult {
        val clean = phoneNumber.trim()
        if (clean.isBlank()) return DeviceActionResult(false, "Valid phone number provide karein.")
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            DeviceActionResult(true, "$clean ke liye phone dialer ready kar diya gaya hai.")
        }.getOrElse {
            DeviceActionResult(false, "Dialer open nahi ho saka: ${it.localizedMessage}")
        }
    }

    fun launchSmsComposer(phoneNumber: String, body: String): DeviceActionResult {
        val clean = phoneNumber.trim()
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(clean)}")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            DeviceActionResult(true, "SMS composer confirmation ke liye open kar diya gaya hai.")
        }.getOrElse {
            DeviceActionResult(false, "SMS app open nahi ho saka: ${it.localizedMessage}")
        }
    }

    fun openUrl(url: String): DeviceActionResult {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return DeviceActionResult(false, "Invalid web URL.")
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            DeviceActionResult(true, "Source browser mein open kar diya gaya hai.")
        }.getOrElse {
            DeviceActionResult(false, "Browser open nahi ho saka: ${it.localizedMessage}")
        }
    }
}
