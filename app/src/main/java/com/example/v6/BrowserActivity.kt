package com.example.v6

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Shows ULTRON's browser so the Boss can do the personal steps: sign in, solve a CAPTCHA,
 * pay, or pick a file to upload.
 */
class BrowserActivity : ComponentActivity() {
    companion object {
        fun open(c: Context) = c.startActivity(Intent(c, BrowserActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private var waiting: ValueCallback<Array<Uri>>? = null
    private var web: WebView? = null

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        waiting?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
        waiting = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = BrowserAgent.attach(this)
        web = view
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(w: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                waiting?.onReceiveValue(null)
                waiting = callback
                return runCatching { picker.launch(params.createIntent()) }.isSuccess.also { ok -> if (!ok) waiting = null }
            }
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(0xFF06080D.toInt())
        }
        layout.addView(TextView(this).apply {
            text = "You are in control. Tap a file field to upload. Press back to hand over to ULTRON."
            setTextColor(0xFF22E3FF.toInt())
            setPadding(32, 24, 32, 24)
        })
        layout.addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(layout)
    }

    override fun onDestroy() {
        waiting?.onReceiveValue(null)
        web?.let { BrowserAgent.detach(it) }
        super.onDestroy()
    }
}
