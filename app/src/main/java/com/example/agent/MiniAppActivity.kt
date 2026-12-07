package com.example.agent

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/** Apps ULTRON wrote for the Boss, stored as single HTML files. */
object MiniAppStore {
    private fun dir(context: Context) = File(context.filesDir, "mini_apps").apply { mkdirs() }
    fun save(context: Context, name: String, html: String) = File(dir(context), "$name.html").writeText(html)
    fun list(context: Context): List<String> =
        dir(context).listFiles()?.sortedByDescending { it.lastModified() }?.map { it.nameWithoutExtension } ?: emptyList()
    fun file(context: Context, name: String) = File(dir(context), "$name.html")
    fun delete(context: Context, name: String) = file(context, name).delete()
}

/** Lets in-app pages (Design Studio, generated apps) save files to the phone. */
class UltronJsBridge(private val activity: android.app.Activity) {
    @android.webkit.JavascriptInterface
    fun savePng(dataUrl: String, name: String): String = runCatching {
        val bytes = android.util.Base64.decode(dataUrl.substringAfter(","), android.util.Base64.DEFAULT)
        PhoneActions(activity).saveFile(bytes, "$name.png", "image/png", pictures = true)
        activity.runOnUiThread { android.widget.Toast.makeText(activity, "Saved: Pictures/ULTRON/$name.png", android.widget.Toast.LENGTH_LONG).show() }
        "ok"
    }.getOrElse { activity.runOnUiThread { android.widget.Toast.makeText(activity, "Save failed: ${it.message}", android.widget.Toast.LENGTH_LONG).show() }; "error" }

    @android.webkit.JavascriptInterface
    fun saveText(text: String, name: String): String = runCatching {
        PhoneActions(activity).saveFile(text.toByteArray(), name, "application/octet-stream")
        activity.runOnUiThread { android.widget.Toast.makeText(activity, "Saved: Downloads/ULTRON/$name", android.widget.Toast.LENGTH_LONG).show() }
        "ok"
    }.getOrDefault("error")
}

class MiniAppActivity : ComponentActivity() {
    companion object { const val EXTRA_NAME = "mini_app_name" }

    private var chooserCb: android.webkit.ValueCallback<Array<android.net.Uri>>? = null
    private val picker = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        chooserCb?.onReceiveValue(uri?.let { arrayOf(it) }); chooserCb = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = intent.getStringExtra(EXTRA_NAME)
        setContent {
            var current by remember { mutableStateOf(start) }
            var apps by remember { mutableStateOf(MiniAppStore.list(this)) }
            val open = current
            if (open != null) {
                BackHandler { if (start != null) finish() else current = null }
                AndroidView(
                    modifier = Modifier.fillMaxSize().statusBarsPadding(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(v: WebView?, url: String?) { android.util.Log.i("UltronWeb", "loaded $url") }
                                override fun onReceivedError(v: WebView?, r: android.webkit.WebResourceRequest?, e: android.webkit.WebResourceError?) {
                                    android.util.Log.i("UltronWeb", "ERROR ${e?.description} ${r?.url}")
                                }
                            }
                            addJavascriptInterface(UltronJsBridge(this@MiniAppActivity), "ULTRON")
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                                    android.util.Log.i("UltronWeb", "${m.messageLevel()} ${m.message()} @${m.sourceId().takeLast(30)}:${m.lineNumber()}")
                                    return true
                                }
                                override fun onShowFileChooser(
                                    w: WebView?, cb: android.webkit.ValueCallback<Array<android.net.Uri>>?,
                                    p: FileChooserParams?
                                ): Boolean {
                                    chooserCb?.onReceiveValue(null); chooserCb = cb
                                    picker.launch("image/*"); return true
                                }
                            }
                            loadUrl("file://" + MiniAppStore.file(ctx, open).absolutePath)
                        }
                    }
                )
            } else {
                Column(
                    Modifier.fillMaxSize().background(Color(0xFF020B18)).statusBarsPadding().padding(16.dp)
                ) {
                    Text("MY APPS", color = Color(0xFF00E5FF), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Apps ULTRON ne aapke liye banaye", color = Color(0xFF9FB7D0), fontSize = 13.sp)
                    if (apps.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Abhi koi app nahi. Boliye: \"Ultron, mere liye calculator app banao\"", color = Color.White)
                        }
                    }
                    LazyColumn(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(apps) { name ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .border(1.dp, Color(0x5500E5FF), RoundedCornerShape(14.dp))
                                    .background(Color(0xFF0A2A4A), RoundedCornerShape(14.dp))
                                    .clickable { current = name }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(name.replace('_', ' '), color = Color.White, modifier = Modifier.weight(1f))
                                Text("Delete", color = Color(0xFFFF5370), modifier = Modifier.clickable {
                                    MiniAppStore.delete(this@MiniAppActivity, name); apps = MiniAppStore.list(this@MiniAppActivity)
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}
