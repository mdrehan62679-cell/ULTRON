package com.example.v6

import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Runs JavaScript on the phone inside a throw-away web worker: no network, no files,
 * no phone access, and stopped after five seconds.
 */
object Sandbox {
    private const val PAGE = "<!doctype html><meta http-equiv=\"Content-Security-Policy\" " +
        "content=\"default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' blob:; worker-src blob:\">"

    private suspend fun WebView.eval(script: String): String {
        val answer = CompletableDeferred<String>()
        evaluateJavascript(script) { raw -> answer.complete(runCatching { JSONTokener(raw).nextValue() as String }.getOrDefault("")) }
        return withTimeoutOrNull(2000) { answer.await() }.orEmpty()
    }

    suspend fun run(c: Context, code: String): String = withContext(Dispatchers.Main) {
        if (code.isBlank()) return@withContext "No code given."
        val web = WebView(c.applicationContext)
        try {
            web.settings.javaScriptEnabled = true
            web.settings.blockNetworkLoads = true
            web.settings.allowFileAccess = false
            web.settings.allowContentAccess = false
            val loaded = CompletableDeferred<Unit>()
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    loaded.complete(Unit)
                }
            }
            web.loadDataWithBaseURL("https://sandbox.invalid/", PAGE, "text/html", "utf-8", null)
            withTimeoutOrNull(5000) { loaded.await() }
            val worker = "var out=[];console.log=console.error=console.warn=function(){out.push(Array.prototype.map.call(arguments," +
                "function(x){return typeof x==='object'?JSON.stringify(x):String(x)}).join(' '))};" +
                "try{var r=(0,eval)(" + JSONObject.quote(code) + ");if(r!==undefined)out.push('=> '+(typeof r==='object'?JSON.stringify(r):r));}" +
                "catch(e){out.push('ERROR: '+e)}postMessage(out.join('\\n')||'(no output)');"
            web.eval(
                "(function(){window.__r=null;var u=URL.createObjectURL(new Blob([" + JSONObject.quote(worker) + "]));" +
                    "var w=new Worker(u);w.onmessage=function(e){window.__r=String(e.data);w.terminate()};" +
                    "w.onerror=function(e){window.__r='ERROR: '+e.message;w.terminate()};" +
                    "setTimeout(function(){if(window.__r===null){w.terminate();window.__r='ERROR: stopped after 5 seconds'}},5000);return 'ok'})()"
            )
            var result = ""
            repeat(30) {
                if (result.isEmpty()) {
                    delay(200)
                    result = web.eval("window.__r===null?'':window.__r")
                }
            }
            result.ifEmpty { "ERROR: the sandbox did not answer." }.take(6000)
        } finally {
            web.destroy()
        }
    }
}
