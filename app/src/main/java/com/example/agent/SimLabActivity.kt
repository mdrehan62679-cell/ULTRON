package com.example.agent

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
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

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val web = WebView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(0xFF020B18.toInt())
            settings.javaScriptEnabled = true
            webViewClient = WebViewClient()
        }
        setContentView(web)
        val id = intent.getStringExtra(EXTRA_SIM).orEmpty()
        web.loadUrl("file:///android_asset/sim/" + if (id == "ev") "ev.html" else "lab.html#$id")
    }
}
