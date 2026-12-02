package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.data.ai.configureAppCheck
import com.example.service.UltronNotificationManager
import com.example.ui.UltronApp
import com.example.ui.UltronViewModel
import com.example.ui.theme.UltronTheme

class MainActivity : ComponentActivity() {

    private val viewModel: UltronViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1 (MANDATORY): Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        handleLaunchIntent(intent)

        setContent {
            UltronTheme {
                UltronApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    private fun handleLaunchIntent(launchIntent: Intent?) {
        val openTab = launchIntent?.getStringExtra(UltronNotificationManager.EXTRA_OPEN_TAB)
        val incomingNumber = launchIntent?.getStringExtra(UltronNotificationManager.EXTRA_INCOMING_NUMBER)
        if (!openTab.isNullOrBlank()) {
            viewModel.handleDeepLink(openTab, incomingNumber)
        }
    }
}
