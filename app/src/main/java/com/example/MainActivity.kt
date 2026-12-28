package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.data.ai.configureAppCheck
import com.example.service.UltronNotificationManager
import com.example.ui.UltronApp
import com.example.ui.UltronViewModel
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.ui.theme.UltronTheme

class MainActivity : ComponentActivity() {
    companion object { private var unlockedThisRun = false }


    private val viewModel: UltronViewModel by viewModels()
    private val voice by lazy { com.example.v6.VoiceController(this) }

    override fun onStop() {
        super.onStop()
        if (voice.active) voice.background()
    }

    override fun onDestroy() {
        voice.release()
        if (isFinishing) com.example.agent.ChatSession.newChat(applicationContext)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1 (MANDATORY): Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        handleLaunchIntent(intent)

        com.example.agent.AiProviders.appContext = applicationContext
        com.example.v6.GlassTheme.load(applicationContext)
        runCatching { com.example.v6.ModelRefreshJob.schedule(this) }
        requireDeviceUnlock()
        lifecycleScope.launch {
            runCatching { com.example.data.local.UltronPreferencesRepository(applicationContext).sealStoredKeys() }
        }

        // Test hooks exist only in the emulator build. Other apps can start this activity,
        // so phone builds must never act on these extras.
        if (BuildConfig.TEST_HOOKS) runTestHooks()
        com.example.data.voice.offline.OfflineVoiceModel.autoDownload(applicationContext)
        setContent {
            UltronTheme {
                var unlocked by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(com.example.license.License.isUnlocked(this))
                }
                if (unlocked) {
                    UltronApp(
                        viewModel = viewModel,
                        voice = voice,
                        startScreen = if (BuildConfig.TEST_HOOKS) intent?.getStringExtra("ultron_screen") else null
                    )
                } else {
                    com.example.license.PaywallScreen(onUnlocked = { unlocked = true })
                }
            }
        }
    }

    /** Used by the automated emulator run; see the workflow file. */
    private fun runTestHooks() {
        // Test hooks used by the automated emulator run (owner code is required, so no bypass).
        intent?.getStringExtra("ultron_test_code")?.let { com.example.license.License.redeem(this, it) }
        intent?.getStringExtra("ultron_test_command")?.let { cmd ->
            com.example.agent.AssistantBus.set(
                com.example.agent.AssistantState(phase = com.example.agent.AssistantPhase.THINKING, heard = cmd, status = "Soch raha hoon…")
            )
            lifecycleScope.launch {
                kotlinx.coroutines.delay(2500)
                startActivity(android.content.Intent(this@MainActivity, com.example.agent.UltronOverlayActivity::class.java))
                val r = com.example.agent.UltronAgent.get(this@MainActivity).run(cmd)
                android.util.Log.i("UltronTest", "COMMAND=" + cmd + " | BRAIN=" + r.brain + " | REPLY=" + r.reply + " | ACTIONS=" + r.actions)
                com.example.agent.AssistantBus.update {
                    it.copy(phase = com.example.agent.AssistantPhase.DONE, reply = r.reply, actions = r.actions, status = "")
                }
            }
        }
        if (intent?.getBooleanExtra("ultron_test_free", false) == true) {
            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val ft = com.example.jarvis.FreeTools
                fun t(n: String, f: () -> String) = android.util.Log.i("UltronTest", "FREE $n = " + runCatching(f).getOrElse { "FAIL " + it }.take(240).replace("\n", " / "))
                t("weather") { ft.weather("Bengaluru") }
                t("news") { ft.news("India", 3) }
                t("grammar") { ft.grammar("He go to school yesterday and buyed a apple.") }
                t("note_save") { ft.saveNote(this@MainActivity, "Test Note", "Hello from ULTRON", "test") }
                t("note_search") { ft.searchNotes(this@MainActivity, "ULTRON") }
                t("gmail_unconfigured") { ft.gmail(this@MainActivity, true, 3, "") }
                ft.WEB_TOOLS.forEach { (n, v) ->
                    t("site $n") {
                        val r = okhttp3.Request.Builder().url(v.first).header("User-Agent", "Mozilla/5.0 ULTRON").build()
                        com.example.agent.AiProviders.http.newCall(r).execute().use { "HTTP " + it.code }
                    }
                }
                t("guide") { ft.GUIDE.length.toString() + " chars" }
                t("skills") { "count=" + ft.SKILLS.size + " tools=" + ft.WEB_TOOLS.size }
            }
        }
        intent?.getStringExtra("ultron_demo_mask")?.let { name ->
            window.decorView.postDelayed({ com.example.v6.mask.MaskPreviewActivity.open(this, name) }, 2500)
        }
        if (intent?.getStringExtra("ultron_screen") == "chat") {
            lifecycleScope.launch {
                kotlinx.coroutines.delay(3000)
                val repo = com.example.data.local.UltronRepository(com.example.data.local.UltronDatabase.getInstance(applicationContext))
                repo.addMessage(role = "user", content = "Find best laptops under 50k")
                repo.addMessage(role = "ultron", content = "Boss, 50 hazaar ke andar teen achhe options hain. Pehle batayiye: aapko coding ke liye chahiye ya gaming ke liye?")
                voice.demo("LISTENING")
            }
        }
        if (intent?.getBooleanExtra("ultron_voice_test", false) == true) {
            com.example.data.voice.offline.VoiceSelfTest.run(applicationContext)
        }
        if (intent?.getBooleanExtra("ultron_research_test", false) == true) {
            // Build's emulator test: are real pages reached and read from a phone?
            Thread {
                val found = runCatching { com.example.agent.GroundedResearch.gather("population of India 2025") }.getOrDefault(emptyList())
                found.forEach { android.util.Log.i("UltronTest", "RESEARCHTEST SOURCE ${it.text.length} chars ${it.url.take(90)} | ${it.text.take(160).replace('\n', ' ')}") }
                android.util.Log.i("UltronTest", "RESEARCHTEST DONE sources=${found.size}")
            }.start()
        }
        if (intent?.getBooleanExtra("ultron_demo_overlay", false) == true) {
            window.decorView.postDelayed({ startActivity(
                android.content.Intent(this, com.example.agent.UltronOverlayActivity::class.java)
                    .putExtra(com.example.agent.UltronOverlayActivity.EXTRA_DEMO, true)
            ) }, 2500)
        }
        intent?.getStringExtra("ultron_open_hub")?.let { tab ->
            window.decorView.postDelayed({ com.example.v6.V6HubActivity.open(this, tab) }, 2500)
        }
        intent?.getStringExtra("ultron_demo_voice")?.let { demo -> window.decorView.postDelayed({ voice.demo(demo) }, 2500) }
        if (intent?.getStringExtra("ultron_screen") == "history") {
            lifecycleScope.launch {
                val repo = com.example.data.local.UltronRepository(com.example.data.local.UltronDatabase.getInstance(applicationContext))
                repo.addMessage(role = "user", content = "Find best laptops under 50k")
            }
        }
        if (intent?.getBooleanExtra("ultron_open_voice", false) == true) {
            window.decorView.postDelayed({ com.example.v6.VoiceMode.requested.value = true }, 2500)
        }
    }

    private val unlockRequest = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) unlockedThisRun = true else finishAffinity()
    }

    /** Optional app lock using the phone's own PIN or fingerprint. */
    private fun requireDeviceUnlock() {
        if (unlockedThisRun || !com.example.v6.UiPrefs.appLock(this)) return
        val keyguard = getSystemService(android.app.KeyguardManager::class.java)
        @Suppress("DEPRECATION")
        val request = keyguard.createConfirmDeviceCredentialIntent("ULTRON", "Unlock to continue") ?: return
        unlockRequest.launch(request)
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
