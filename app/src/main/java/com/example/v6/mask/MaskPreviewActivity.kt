package com.example.v6.mask

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Shows each hologram state; tap to step through them. */
class MaskPreviewActivity : ComponentActivity() {
    companion object {
        fun open(c: Context, state: String = "LISTENING") = c.startActivity(
            Intent(c, MaskPreviewActivity::class.java).putExtra("state", state).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val first = MaskState.entries.firstOrNull { it.name == intent.getStringExtra("state") } ?: MaskState.LISTENING
        // Confirms on the device that the native voice library can be loaded.
        val library = runCatching { System.loadLibrary("sherpa-onnx-jni") }.isSuccess
        android.util.Log.i("UltronTest", "VOICE native library loaded=$library")
        setContent {
            var state by remember { mutableStateOf(first) }
            Column(
                Modifier.fillMaxSize().background(Color(0xFF03060D))
                    .clickable { state = MaskState.entries[(state.ordinal + 1) % MaskState.entries.size] },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                com.example.v6.neural.NeuralCore(state, if (state == MaskState.SPEAKING || state == MaskState.ALERT) .65f else .1f, Modifier.fillMaxWidth().aspectRatio(1f))
                Text(state.name + " • tap for next", color = Color(0xFF27D8FF))
            }
        }
    }
}
