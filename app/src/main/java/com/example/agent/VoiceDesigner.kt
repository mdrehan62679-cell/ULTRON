package com.example.agent

import android.content.Context
import android.media.MediaPlayer
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ApiKeys
import com.example.data.local.UltronPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Designs a brand-new, original voice for ULTRON with ElevenLabs Voice Design
 * (from a text description — never a copy of a real person's voice).
 */
object VoiceDesigner {
    data class Preview(val generatedId: String, val audio: ByteArray)

    const val DEFAULT_DESCRIPTION =
        "A deep, booming, authoritative middle-aged Indian male voice with rich bass. Speaks Hindi and Hinglish " +
            "with a slow, dramatic, commanding announcer delivery, like the all-knowing host of a reality show. " +
            "Calm, powerful, studio-quality, cinematic."

    private const val SAMPLE_TEXT =
        "Namaste Boss. Main ULTRON hoon, aapka personal AI assistant. Aapka har hukum mere liye sabse zaroori hai. " +
            "Bataiye, aaj main aapke liye kya kar sakta hoon? Call, research, presentation ya koi naya app, sab kuch turant."

    fun design(description: String): List<Preview> {
        val (code, raw) = AiProviders.post(
            "https://api.elevenlabs.io/v1/text-to-voice/design?output_format=mp3_44100_128",
            mapOf("xi-api-key" to ApiKeys.elevenLabs),
            JSONObject().put("voice_description", description).put("text", SAMPLE_TEXT)
        )
        if (code !in 200..299) throw IllegalStateException("ElevenLabs HTTP $code: " + raw.take(200))
        val arr = JSONObject(raw).optJSONArray("previews") ?: return emptyList()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Preview(o.getString("generated_voice_id"), Base64.decode(o.getString("audio_base_64"), Base64.DEFAULT))
        }
    }

    fun create(name: String, description: String, generatedId: String): String {
        val (code, raw) = AiProviders.post(
            "https://api.elevenlabs.io/v1/text-to-voice",
            mapOf("xi-api-key" to ApiKeys.elevenLabs),
            JSONObject().put("voice_name", name).put("voice_description", description).put("generated_voice_id", generatedId)
        )
        if (code !in 200..299) throw IllegalStateException("ElevenLabs HTTP $code: " + raw.take(200))
        return JSONObject(raw).getString("voice_id")
    }
}

@Composable
fun VoiceDesignerScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var description by remember { mutableStateOf(VoiceDesigner.DEFAULT_DESCRIPTION) }
    var previews by remember { mutableStateOf<List<VoiceDesigner.Preview>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(Unit) { onDispose { runCatching { player[0]?.release() } } }

    fun play(ctx: Context, bytes: ByteArray) {
        runCatching {
            player[0]?.release()
            val f = File(ctx.cacheDir, "voice_preview.mp3").apply { writeBytes(bytes) }
            player[0] = MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() }
        }.onFailure { message = "Play nahi ho paya: ${it.message}" }
    }

    Column(
        Modifier.fillMaxSize().background(Holo.Void).statusBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("DESIGN ULTRON'S VOICE", color = Holo.Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(
            "Awaaz ka description likhiye — ElevenLabs ek bilkul nayi, original awaaz banayega. 3 samples sunkar ek chuniye.",
            color = Holo.Ice, fontSize = 13.sp
        )
        Box(
            Modifier.fillMaxWidth().border(1.dp, Holo.Cyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .background(Color(0xFF061A33), RoundedCornerShape(14.dp)).padding(14.dp)
        ) {
            BasicTextField(
                description, { description = it },
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Holo.Cyan), modifier = Modifier.fillMaxWidth()
            )
        }
        HoloAction(if (busy) "Bana raha hoon…" else "Generate 3 voices") {
            if (busy) return@HoloAction
            if (!ApiKeys.isUsable(ApiKeys.elevenLabs)) { message = "Pehle Connect mein ElevenLabs key daaliye."; return@HoloAction }
            busy = true; message = ""
            scope.launch {
                runCatching { withContext(Dispatchers.IO) { VoiceDesigner.design(description) } }
                    .onSuccess { previews = it; if (it.isEmpty()) message = "Koi sample nahi aaya, dobara try kariye." }
                    .onFailure { message = it.message ?: "Error" }
                busy = false
            }
        }
        if (busy) CircularProgressIndicator(color = Holo.Cyan, modifier = Modifier.align(Alignment.CenterHorizontally))
        previews.forEachIndexed { i, p ->
            Row(
                Modifier.fillMaxWidth().border(1.dp, Holo.Violet.copy(alpha = 0.6f), RoundedCornerShape(14.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Voice ${i + 1}", color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text("▶ Suno", color = Holo.Cyan, modifier = Modifier.clickable { play(context, p.audio) }.padding(6.dp))
                Text("✓ Chuno", color = Holo.Pink, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                    if (busy) return@clickable
                    busy = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) { VoiceDesigner.create("ULTRON Voice ${System.currentTimeMillis() % 10000}", description, p.generatedId) }
                        }.onSuccess { id ->
                            UltronPreferencesRepository(context).setVoiceId(id)
                            message = "Ho gaya Boss! ULTRON ab is nayi awaaz mein bolega. (Voice ID: $id)"
                        }.onFailure { message = it.message ?: "Error" }
                        busy = false
                    }
                }.padding(6.dp))
            }
        }
        if (message.isNotBlank()) Text(message, color = Holo.Pink, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        HoloAction("Close", onClick = onClose)
    }
}

@Composable
private fun HoloAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(50.dp)
            .background(Brush.horizontalGradient(listOf(Holo.Cyan, Holo.Violet)), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontWeight = FontWeight.Bold) }
}
