package com.example.agent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After reboot the island comes back automatically (if the Boss left it on). */
class IslandBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && DynamicIslandService.enabled(context)) {
            DynamicIslandService.start(context)
        }
    }
}
