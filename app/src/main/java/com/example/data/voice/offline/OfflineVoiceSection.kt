package com.example.data.voice.offline

import com.example.ui.glass.GlassSwitch
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.Holo
import kotlinx.coroutines.Job

/** Voice Studio controls for the offline neural voice. */
@Composable
fun OfflineVoiceSection() {
    val context = LocalContext.current
    val status by OfflineVoiceModel.status.collectAsState()
    var enabled by remember { mutableStateOf(OfflineVoicePrefs.enabled(context)) }
    var sid by remember { mutableStateOf(OfflineVoicePrefs.speaker(context)) }
    var note by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    val ready = remember(status) { OfflineVoiceModel.isReady(context) }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }

    fun test(text: String, mode: DeliveryMode) {
        note = "Awaaz ban rahi hai…"
        job = OfflineVoiceEngine.speak(context, text, object : OfflineVoiceEngine.Listener {
            override fun onStart() { note = "" }
            override fun onDone() { note = OfflineVoiceEngine.metrics }
            override fun onError(message: String) { note = "Error: $message" }
        }, mode)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Offline Neural Voice (primary)", color = Holo.Cyan, fontWeight = FontWeight.Bold)
        Text("Supertonic 3 • phone ke andar • koi credit limit nahi", color = Holo.Ice, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassSwitch(enabled, { enabled = it; OfflineVoicePrefs.setEnabled(context, it) })
            Text(if (enabled) "Offline voice ON" else "Online voices (Voxa / ElevenLabs / Gemini)", color = Color.White, fontSize = 13.sp)
        }
        if (!ready) {
            Button(onClick = { OfflineVoiceModel.download(context) }, enabled = !status.downloading) {
                Text("Voice model download karein (~123 MB, sirf ek baar)")
            }
            if (status.message.isNotBlank()) Text(status.message, color = Color(0xFFFFC46B), fontSize = 12.sp)
            return@Column
        }
        Text("Voice style (7 sabse deep male hai; 10, 8, 9 bhi male hain):", color = Color.White, fontSize = 13.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until 10) {
                val pick = {
                    sid = i
                    OfflineVoicePrefs.setSpeaker(context, i)
                    test("Assalamualaikum, Boss. ULTRON is online. How can I help you?", DeliveryMode.NORMAL)
                }
                if (i == sid) Button(onClick = pick) { Text("${i + 1}") } else OutlinedButton(onClick = pick) { Text("${i + 1}") }
            }
        }
        Tune("Gehraai (kam = deep)", "depth", OfflineVoicePrefs.depth(context), 0.85f..1.1f)
        Tune("Raftaar", "speed", OfflineVoicePrefs.speed(context), 0.8f..1.25f)
        Tune("Bass", "bass", OfflineVoicePrefs.bass(context), 0f..1f)
        Tune("Metallic texture", "metal", OfflineVoicePrefs.metal(context), 0f..1f)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ test("अस्सलामुअलैकुम बॉस। बताइए, आज मैं आपके लिए क्या करूँ?", DeliveryMode.NORMAL) }) { Text("Hindi") }
            OutlinedButton({ test("All systems are online and ready for your command.", DeliveryMode.COMMAND) }) { Text("English") }
            OutlinedButton({ test("Boss, aapka kaam ho gaya hai, report ready hai.", DeliveryMode.NORMAL) }) { Text("Hinglish") }
            OutlinedButton({ test("Warning, Boss. Battery critical hai, abhi charger lagaiye.", DeliveryMode.ALERT) }) { Text("Alert") }
        }
        OutlinedButton({ com.example.v6.mask.MaskPreviewActivity.open(context) }) { Text("3D hologram dekhein") }
        if (note.isNotBlank()) Text(note, color = Color(0xFFFFC46B), fontSize = 12.sp)
    }
}

@Composable
private fun Tune(label: String, key: String, initial: Float, range: ClosedFloatingPointRange<Float>) {
    val context = LocalContext.current
    var value by remember { mutableStateOf(initial) }
    Text("$label: ${"%.2f".format(value)}", color = Color.White, fontSize = 12.sp)
    Slider(value, { value = it }, valueRange = range, onValueChangeFinished = { OfflineVoicePrefs.set(context, key, value) })
}
