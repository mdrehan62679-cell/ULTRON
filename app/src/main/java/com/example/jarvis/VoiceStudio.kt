package com.example.jarvis

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.Holo
import java.util.Locale

/** Saved settings of ULTRON's free on-device Voice Studio (replaces paid ElevenLabs). */
object VoiceStudioPrefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("voice_studio", Context.MODE_PRIVATE)
    fun voiceName(c: Context): String = sp(c).getString("voice", "") ?: ""
    fun pitch(c: Context): Float = sp(c).getFloat("pitch", 0.8f)
    fun rate(c: Context): Float = sp(c).getFloat("rate", 1.0f)
    fun save(c: Context, voice: String, pitch: Float, rate: Float) {
        sp(c).edit().putString("voice", voice).putFloat("pitch", pitch).putFloat("rate", rate).apply()
    }

    /** Applies the saved voice, pitch and speed to a TextToSpeech engine. */
    fun apply(c: Context, tts: TextToSpeech) {
        runCatching {
            tts.setPitch(pitch(c)); tts.setSpeechRate(rate(c))
            val name = voiceName(c)
            if (name.isNotBlank()) tts.voices?.firstOrNull { it.name == name }?.let { tts.voice = it }
        }
    }
}

@Composable
fun VoiceStudioScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    var pitch by remember { mutableStateOf(VoiceStudioPrefs.pitch(context)) }
    var rate by remember { mutableStateOf(VoiceStudioPrefs.rate(context)) }
    var chosen by remember { mutableStateOf(VoiceStudioPrefs.voiceName(context)) }
    var voices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    val engine = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        engine[0] = TextToSpeech(context.applicationContext) { st ->
            if (st == TextToSpeech.SUCCESS) {
                voices = runCatching {
                    engine[0]?.voices.orEmpty()
                        .filter { it.locale.language in setOf("en", "hi") }
                        .sortedWith(compareBy({ it.locale.language != "hi" && it.locale.country != "IN" }, { it.locale.toString() }, { it.name }))
                }.getOrDefault(emptyList())
            }
        }
        onDispose { runCatching { engine[0]?.stop(); engine[0]?.shutdown() } }
    }

    fun preview() {
        val t = engine[0] ?: return
        runCatching {
            t.language = Locale("en", "IN")
            t.setPitch(pitch); t.setSpeechRate(rate)
            if (chosen.isNotBlank()) t.voices?.firstOrNull { it.name == chosen }?.let { t.voice = it }
            t.speak("Namaste Boss. Main ULTRON hoon. Bataiye, aaj main aapke liye kya karun?", TextToSpeech.QUEUE_FLUSH, null, "preview")
        }
    }

    Column(
        Modifier.fillMaxSize().background(Holo.Void).statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ULTRON VOICE STUDIO", color = Holo.Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text("Bilkul free, phone ke andar. Awaaz, gehraai (pitch) aur raftaar (speed) chuniye.", color = Holo.Ice, fontSize = 13.sp)

        Text("Presets", color = Holo.Violet, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Deep Calm" to (0.5f to 0.85f), "Jarvis" to (0.85f to 1.0f), "Deep" to (0.6f to 0.9f), "Calm" to (0.75f to 0.92f), "Fast" to (0.95f to 1.25f)).forEach { (n, v) ->
                Text(
                    n, color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.border(1.dp, Holo.Cyan, RoundedCornerShape(12.dp))
                        .clickable { pitch = v.first; rate = v.second; preview() }.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
        Text("Pitch: ${"%.2f".format(pitch)}", color = Holo.Ice)
        Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.4f..1.5f)
        Text("Speed: ${"%.2f".format(rate)}", color = Holo.Ice)
        Slider(value = rate, onValueChange = { rate = it }, valueRange = 0.6f..1.6f)

        Text("Awaazein (phone par installed)", color = Holo.Violet, fontWeight = FontWeight.Bold)
        if (voices.isEmpty()) Text("Voices load ho rahi hain… (Phone Settings → Text-to-speech mein aur voices download kar sakte hain)", color = Holo.Ice, fontSize = 12.sp)
        voices.take(40).forEach { v ->
            val sel = v.name == chosen
            Row(
                Modifier.fillMaxWidth()
                    .border(1.dp, if (sel) Holo.Pink else Holo.Violet.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .clickable { chosen = v.name; preview() }.padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(v.name.take(34), color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(v.locale.toString() + if (sel) "  ✓" else "", color = Holo.Cyan, fontSize = 12.sp)
            }
        }
        Text("▶ Suno", color = Holo.Cyan, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { preview() }.padding(6.dp))
        Box(
            Modifier.fillMaxWidth().height(50.dp)
                .background(Brush.horizontalGradient(listOf(Holo.Cyan, Holo.Violet)), RoundedCornerShape(16.dp))
                .clickable {
                    VoiceStudioPrefs.save(context, chosen, pitch, rate)
                    note = "Save ho gaya Boss! ULTRON ab isi awaaz mein bolega."
                },
            contentAlignment = Alignment.Center
        ) { Text("Save voice", color = Color.White, fontWeight = FontWeight.Bold) }
        if (note.isNotBlank()) Text(note, color = Holo.Pink)
        Text("Close", color = Holo.Ice, modifier = Modifier.clickable(onClick = onClose).padding(8.dp))
    }
}
