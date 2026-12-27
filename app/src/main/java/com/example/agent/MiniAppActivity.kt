package com.example.agent

import com.example.v6.holoBackground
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

class MiniAppActivity : ComponentActivity() {
    companion object { const val EXTRA_NAME = "mini_app_name" }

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
                            webViewClient = WebViewClient()
                            webChromeClient = WebChromeClient()
                            loadUrl("file://" + MiniAppStore.file(ctx, open).absolutePath)
                        }
                    }
                )
            } else {
                Column(
                    Modifier.fillMaxSize().holoBackground().statusBarsPadding().padding(16.dp)
                ) {
                    Text("MY APPS", color = Color(0xFFBDB4FF), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Apps ULTRON ne aapke liye banaye", color = Color(0xFFA9A6BC), fontSize = 13.sp)
                    if (apps.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Abhi koi app nahi. Boliye: \"Ultron, mere liye calculator app banao\"", color = Color.White)
                        }
                    }
                    LazyColumn(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(apps) { name ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .border(1.dp, Color(0x55BDB4FF), RoundedCornerShape(14.dp))
                                    .background(Color(0xFF262438), RoundedCornerShape(14.dp))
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
