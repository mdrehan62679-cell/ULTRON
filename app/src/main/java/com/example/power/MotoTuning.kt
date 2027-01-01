package com.example.power

import android.content.Context
import android.os.BatteryManager
import kotlin.math.roundToInt

/**
 * Motorola Edge 70 Fusion tuning + live device telemetry for ULTRON.
 * Detects the Boss's exact phone model and applies tuned battery/voice thresholds, then
 * exposes a live snapshot (battery %, temp, charging, thermal hint) that the UI polls
 * every few seconds — "live updates" on the Device screen.
 */
object MotoTuning {

    const val MODEL = "motorola edge 70 fusion"

    fun isTargetDevice(): Boolean =
        android.os.Build.MODEL.lowercase().contains("edge 70") ||
            android.os.Build.MODEL.lowercase().contains("edge70") ||
            android.os.Build.MANUFACTURER.lowercase() == "motorola"

    fun deviceLabel(): String = if (isTargetDevice()) "Motorola Edge 70 Fusion" else
        "${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}"

    /** Edge 70 Fusion's big battery tolerates deeper eco cuts; conservative on other phones. */
    fun ecoThresholdPercent(): Int = if (isTargetDevice()) 15 else 20

    /** Voice wake stays cheap on the Edge 70 Fusion's efficient SoC. */
    fun wakeMicFloorPercent(): Int = if (isTargetDevice()) 12 else 18

    data class Live(
        val batteryPercent: Int,
        val charging: Boolean,
        val tempC: Int,
        val thermalHint: String,
        val profile: PowerProfile
    )

    /** Reads the real battery/temperature right now (poll every ~5 s in the UI). */
    fun live(context: Context): Live {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        val status = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempRaw = runCatching {
            context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        }.getOrDefault(0)
        val temp = (tempRaw / 10f).roundToInt()
        val thermalHint = when {
            temp >= 43 -> "Garam ho raha hai — heavy kaam thodi der baad"
            temp >= 39 -> "Normal se thoda upar, theek hai"
            else -> "Thanda-shanda 👌"
        }
        val snapshot = PowerSnapshot(percent = pct, charging = charging, batterySaver = false, overheating = temp >= 43)
        return Live(pct, charging, temp, thermalHint, BatteryBrain.decide(PowerMode.AUTO, snapshot))
    }
}
