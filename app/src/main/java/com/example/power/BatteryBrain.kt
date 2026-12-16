package com.example.power

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the user picked. AUTO follows battery, battery saver and temperature. */
enum class PowerMode(val label: String) {
    AUTO("Auto"),
    ULTRA_ECO("Ultra Eco"),
    BALANCED("Balanced"),
    PERFORMANCE("Performance")
}

/** What is in force right now. */
enum class PowerProfile(val label: String) {
    ULTRA_ECO("Ultra Eco"),
    BALANCED("Balanced"),
    PERFORMANCE("Performance")
}

data class PowerSnapshot(
    val percent: Int,
    val charging: Boolean,
    val batterySaver: Boolean,
    val overheating: Boolean
)

/** Battery intelligence: event driven, no polling and no timers. */
object BatteryBrain {
    private const val PREFS = "ultron_power"
    private const val KEY_MODE = "mode"
    const val LOW_PERCENT = 20

    private val _profile = MutableStateFlow(PowerProfile.BALANCED)
    val profile: StateFlow<PowerProfile> = _profile.asStateFlow()

    fun decide(mode: PowerMode, s: PowerSnapshot): PowerProfile = when {
        s.overheating -> PowerProfile.ULTRA_ECO
        mode == PowerMode.ULTRA_ECO -> PowerProfile.ULTRA_ECO
        mode == PowerMode.BALANCED -> PowerProfile.BALANCED
        mode == PowerMode.PERFORMANCE -> PowerProfile.PERFORMANCE
        !s.charging && (s.batterySaver || s.percent <= LOW_PERCENT) -> PowerProfile.ULTRA_ECO
        else -> PowerProfile.BALANCED
    }

    /** In Ultra Eco the wake-word microphone runs only while the screen is on or the phone is charging. */
    fun wakeMicAllowed(profile: PowerProfile, screenOn: Boolean, charging: Boolean): Boolean =
        profile != PowerProfile.ULTRA_ECO || screenOn || charging

    fun mode(context: Context): PowerMode {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODE, null)
        return PowerMode.entries.firstOrNull { it.name == name } ?: PowerMode.AUTO
    }

    fun setMode(context: Context, mode: PowerMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODE, mode.name).apply()
        refresh(context)
    }

    fun snapshot(context: Context): PowerSnapshot {
        val app = context.applicationContext
        // Sticky broadcast: reading it registers nothing.
        val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val hot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        return PowerSnapshot(
            percent = if (level >= 0 && scale > 0) level * 100 / scale else 100,
            charging = plugged,
            batterySaver = power.isPowerSaveMode,
            overheating = hot
        )
    }

    fun refresh(context: Context): PowerProfile =
        decide(mode(context), snapshot(context)).also { _profile.value = it }

    fun wakeMicAllowed(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return wakeMicAllowed(refresh(context), power.isInteractive, snapshot(context).charging)
    }

    /** System events that can change the decision. */
    fun events() = IntentFilter().apply {
        addAction(Intent.ACTION_BATTERY_CHANGED)
        addAction(Intent.ACTION_POWER_CONNECTED)
        addAction(Intent.ACTION_POWER_DISCONNECTED)
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_SCREEN_OFF)
        addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
    }
}

/** True when animations should stand still to save power. */
@Composable
fun rememberEcoVisuals(): Boolean {
    val context = LocalContext.current
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                BatteryBrain.refresh(c)
            }
        }
        ContextCompat.registerReceiver(context, receiver, BatteryBrain.events(), ContextCompat.RECEIVER_NOT_EXPORTED)
        BatteryBrain.refresh(context)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val profile by BatteryBrain.profile.collectAsStateWithLifecycle()
    return profile == PowerProfile.ULTRA_ECO
}
