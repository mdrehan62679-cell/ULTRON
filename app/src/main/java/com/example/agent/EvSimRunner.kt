package com.example.agent

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONTokener
import kotlin.coroutines.resume

/** Runs the EV model from assets/sim/ev.html in a hidden WebView so ULTRON can report the numbers itself. */
object EvSimRunner {
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun run(context: Context, vehicle: String, cycle: String, changes: String): String =
        withContext(Dispatchers.Main) {
            val web = WebView(context.applicationContext)
            web.settings.javaScriptEnabled = true
            val args = JSONArray().put(vehicle).put(cycle).put(changes).toString()
            val raw = withTimeoutOrNull(15_000) {
                suspendCancellableCoroutine<String> { cont ->
                    web.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            view.evaluateJavascript("agentRun.apply(null,$args)") {
                                if (cont.isActive) cont.resume(it)
                            }
                        }
                    }
                    web.loadUrl("file:///android_asset/sim/ev.html")
                }
            }
            web.destroy()
            raw?.let { JSONTokener(it).nextValue() as? String }
                ?: "ERROR: simulation did not run"
        }
}
