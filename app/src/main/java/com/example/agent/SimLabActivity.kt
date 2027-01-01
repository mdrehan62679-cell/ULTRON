package com.example.agent

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity

/** Offline physics and electronics simulations bundled with the app (assets/sim/lab.html). */
class SimLabActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_SIM = "sim_id"
        val SIMS = listOf("projectile", "pendulum", "circuit", "rc", "logic", "wave", "orbit", "ev")

        /** Opens one simulation; a blank or unknown id opens the menu. */
        fun open(context: Context, sim: String = ""): String {
            val id = sim.trim().lowercase().takeIf { it in SIMS }.orEmpty()
            context.startActivity(
                Intent(context, SimLabActivity::class.java)
                    .putExtra(EXTRA_SIM, id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return if (id.isEmpty()) "Boss, Simulation Lab khol diya." else "Boss, $id simulation khol diya."
        }
    }

    /**
     * The simulation pages call Android.saveImage(dataUrl) to save their canvas as a real
     * PNG in Pictures/ULTRON — virtual simulation screenshots, keyless and offline.
     */
    private class SimBridge(private val activity: SimLabActivity) {
        @JavascriptInterface
        fun saveImage(dataUrl: String) {
            runCatching {
                val b64 = dataUrl.substringAfter("base64,", "")
                if (b64.isBlank()) throw IllegalStateException("not a base64 data url")
                val png = Base64.decode(b64, Base64.DEFAULT)
                val name = "ULTRON_Sim_${System.currentTimeMillis()}.png"
                val uri = PhoneActions(activity).saveFile(png, name, "image/png", pictures = true)
                activity.runOnUiThread {
                    Toast.makeText(activity, "Screenshot saved: $name", Toast.LENGTH_SHORT).show()
                }
                SimulatorJournal.record(activity, name, uri.toString())
            }.onFailure { e ->
                activity.runOnUiThread {
                    Toast.makeText(activity, "Screenshot fail: ${e.message?.take(60)}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = WebView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(0xFF020B18.toInt())
            settings.javaScriptEnabled = true
            webViewClient = WebViewClient()
        }
        setContentView(web)
        web.addJavascriptInterface(SimBridge(this), "Android")
        val id = intent.getStringExtra(EXTRA_SIM).orEmpty()
        web.loadUrl("file:///android_asset/sim/" + if (id == "ev") "ev.html" else "lab.html#$id")
    }
}
