package com.example.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/**
 * Only used to press the system's screenshot button. It reads no screen content and listens to no
 * events; the picture is saved by Android, and ULTRON never opens it.
 */
class ScreenshotService : AccessibilityService() {
    override fun onServiceConnected() { running = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { running = null; super.onDestroy() }

    companion object {
        private var running: ScreenshotService? = null

        fun take(c: Context) {
            if (Build.VERSION.SDK_INT < 28) {
                Toast.makeText(c, "Screenshot needs Android 9 or newer.", Toast.LENGTH_LONG).show()
                return
            }
            val service = running
            if (service == null) {
                Toast.makeText(c, "Turn on \"ULTRON screenshot\" once, then try again.", Toast.LENGTH_LONG).show()
                c.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                // Wait for the Quick Actions panel to slide away.
                Handler(Looper.getMainLooper()).postDelayed({ service.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 600)
            }
        }
    }
}
