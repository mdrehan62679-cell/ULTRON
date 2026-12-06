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
        intent?.getStringExtra("ultron_test_page")?.let { pg ->
            lifecycleScope.launch {
                kotlinx.coroutines.delay(1500)
                val asset = if (pg == "eee") "eee_lab.html" else "design_editor.html"
                val name = com.example.agent.HubPages.open(this@MainActivity, asset, "TestPage_$pg")
                startActivity(android.content.Intent(this@MainActivity, com.example.agent.MiniAppActivity::class.java).putExtra(com.example.agent.MiniAppActivity.EXTRA_NAME, name))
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
                t("office") {
                    val md = "# Report\nHello **Boss**.\n## Table\n| A | B |\n|---|---|\n| 1 | 2 |\n- point one\n1. step"
                    val blocks = com.example.agent.OfficeBuilder.parseMarkdown(md)
                    val docx = com.example.agent.OfficeBuilder.buildDocx("Report", blocks)
                    val xlsx = com.example.agent.OfficeBuilder.buildXlsx(listOf(com.example.agent.OfficeBuilder.Sheet("S", listOf(listOf("a", "b"), listOf("1", "=A2*2")))))
                    val pdf = com.example.agent.PdfBuilder.build("Report", blocks)
                    val ph = com.example.agent.PhoneActions(this@MainActivity)
                    ph.saveFile(docx, "UltronTest.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                    "docx=${docx.size}B zip=${docx[0].toInt().toChar()}${docx[1].toInt().toChar()} xlsx=${xlsx.size}B pdf=${pdf.size}B header=${String(pdf.copyOf(5))} saved=ok assets=" +
                        assets.open("design_editor.html").use { it.available() } + "/" + assets.open("eee_lab.html").use { it.available() }
                }
                t("skills") { "count=" + ft.SKILLS.size + " tools=" + ft.WEB_TOOLS.size }
            }
        }
        if (intent?.getBooleanExtra("ultron_demo_overlay", false) == true) {
            window.decorView.postDelayed({ startActivity(
                android.content.Intent(this, com.example.agent.UltronOverlayActivity::class.java)
                    .putExtra(com.example.agent.UltronOverlayActivity.EXTRA_DEMO, true)
            ) }, 2500)
        }
        setContent {
            UltronTheme {
                var unlocked by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(com.example.license.License.isUnlocked(this))
                }
                if (unlocked) {
                    UltronApp(viewModel = viewModel)
                } else {
                    com.example.license.PaywallScreen(onUnlocked = { unlocked = true })
                }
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
