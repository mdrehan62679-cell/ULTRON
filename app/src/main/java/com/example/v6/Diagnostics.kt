package com.example.v6

import android.Manifest
import android.app.NotificationManager
import android.app.role.RoleManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.data.local.ApiKeys
import com.example.power.BatteryBrain
import com.example.service.UltronServiceBus

data class Check(val name: String, val ok: Boolean, val detail: String)

object Diagnostics {
    fun run(c: Context): List<Check> {
        fun granted(p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED
        fun check(name: String, ok: Boolean, good: String, bad: String) = Check(name, ok, if (ok) good else bad)

        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val online = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val power = c.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeModel = runCatching { c.assets.list("model-en-in")?.isNotEmpty() == true }.getOrDefault(false)
        val snapshot = BatteryBrain.snapshot(c)
        val list = mutableListOf(
            check("Microphone", granted(Manifest.permission.RECORD_AUDIO), "allowed", "permission missing"),
            check("Speech recognizer", SpeechRecognizer.isRecognitionAvailable(c), "available", "not installed on this phone"),
            check("Offline wake model", wakeModel, "bundled", "missing from this build"),
            check("Wake service", UltronServiceBus.isForegroundVoiceActive.value, "running", "stopped"),
            check("Notifications", NotificationManagerCompat.from(c).areNotificationsEnabled(), "allowed", "blocked"),
            check("Notification reader", NotificationManagerCompat.getEnabledListenerPackages(c).contains(c.packageName), "on", "off"),
            check("Overlay", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c), "allowed", "not allowed"),
            check("Battery optimisation", power.isIgnoringBatteryOptimizations(c.packageName), "unrestricted", "Android may stop ULTRON in the background"),
            check("Internet", online, "connected", "offline"),
            check("Gemini key", ApiKeys.isUsable(ApiKeys.gemini), "set", "not set"),
            check("Extra free models", ModelHub.hasAny(c), "${ModelHub.usable(c).size} usable", "none set up"),
            check("Laptop link", LaptopLink.configured(c), "set up (not contacted by this check)", "not set up"),
            Check("Battery", true, "${snapshot.percent}%${if (snapshot.charging) ", charging" else ""}, profile ${BatteryBrain.refresh(c).label}")
        )
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = c.getSystemService(RoleManager::class.java)
            list += check("Call screening role", roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING), "held", "not held")
        }
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = c.getSystemService(NotificationManager::class.java)
            list += Check("Do Not Disturb", true, if (nm.currentInterruptionFilter > 1) "on" else "off")
        }
        return list
    }

    fun report(c: Context): String = run(c).joinToString("\n") { "${if (it.ok) "OK" else "FIX"} ${it.name}: ${it.detail}" }
}
