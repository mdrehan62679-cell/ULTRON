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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull

/** Saved settings of ULTRON's free on-device Voice Studio (replaces paid ElevenLabs). */
object VoiceStudioPrefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("voice_studio", Context.MODE_PRIVATE)
    fun voiceName(c: Context): String = sp(c).getString("voice", "") ?: ""
    fun pitch(c: Context): Float = sp(c).getFloat("pitch", 0.5f)
    fun rate(c: Context): Float = sp(c).getFloat("rate", 0.85f)
    fun elevenKey(c: Context): String = sp(c).getString("el_key", "") ?: ""
    fun voiceId(c: Context): String = sp(c).getString("el_voice", "") ?: ""
    fun saveVoiceId(c: Context, key: String, id: String) {
        sp(c).edit().putString("el_key", key.trim()).putString("el_voice", id.trim()).apply()
        com.example.data.local.ApiKeys.studioEleven = key.trim()
    }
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
    var elKey by remember { mutableStateOf(VoiceStudioPrefs.elevenKey(context)) }
    var elVoice by remember { mutableStateOf(VoiceStudioPrefs.voiceId(context)) }
    var testing by remember { mutableStateOf(false) }
    var fvBase by remember { mutableStateOf(com.example.data.voice.FreeVoiceAiPrefs.baseUrl(context)) }
    var fvKey by remember { mutableStateOf(com.example.data.voice.FreeVoiceAiPrefs.apiKey(context)) }
    var fvVoice by remember { mutableStateOf(com.example.data.voice.FreeVoiceAiPrefs.voiceId(context)) }
    var fvTesting by remember { mutableStateOf(false) }
    var fvNote by remember { mutableStateOf("") }
    var vxUrl by remember { mutableStateOf(com.example.data.voice.VoxaPrefs.serverUrl(context)) }
    var vxKey by remember { mutableStateOf(com.example.data.voice.VoxaPrefs.apiKey(context)) }
    var vxVoice by remember { mutableStateOf(com.example.data.voice.VoxaPrefs.voiceId(context)) }
    var vxTesting by remember { mutableStateOf(false) }
    var vxNote by remember { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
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
            t.speak("Assalamualaikum Boss. Main ULTRON hoon. Bataiye, aaj main aapke liye kya karun?", TextToSpeech.QUEUE_FLUSH, null, "preview")
        }
    }

    Column(
        Modifier.fillMaxSize().background(Holo.Void).statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ULTRON VOICE STUDIO", color = Holo.Cyan, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text("Bilkul free, phone ke andar. Awaaz, gehraai (pitch) aur raftaar (speed) chuniye.", color = Holo.Ice, fontSize = 13.sp)

        com.example.data.voice.offline.OfflineVoiceSection()

        // ── Voxa (first choice when server URL + voice ID are saved) ──
        Text("Voxa Voice Studio (aapka apna app)", color = Holo.Violet, fontWeight = FontWeight.Bold)
        Text(
            "Voxa server ka address daaliye, awaaz chuniye, Test karke Save kijiye. API key tabhi chahiye jab server maange. URL khaali karke Save karenge to Voxa band.",
            color = Holo.Ice, fontSize = 12.sp
        )
        IdField("Voxa server URL (https://...)", vxUrl) { vxUrl = it }
        IdField("Voxa API key (optional)", vxKey, secret = true) { vxKey = it }
        IdField("Voice ID", vxVoice) { vxVoice = it }
        com.example.data.voice.VoxaClient.VOICES.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (id, label) ->
                    val sel = id == vxVoice.trim()
                    Text(
                        label + if (sel) "  ✓" else "", color = Color.White, fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                            .border(1.dp, if (sel) Holo.Pink else Holo.Cyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .clickable { vxVoice = id }.padding(8.dp)
                    )
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (vxTesting) "Test ho raha hai…" else "▶ Test Voxa", color = Holo.Pink, fontSize = 12.sp,
                modifier = Modifier.border(1.dp, Holo.Pink, RoundedCornerShape(12.dp)).clickable {
                    if (vxTesting) return@clickable
                    vxTesting = true; vxNote = ""
                    scope.launch {
                        vxNote = withContext(Dispatchers.IO) { testVoxa(context, vxUrl, vxKey, vxVoice) }
                        vxTesting = false
                    }
                }.padding(10.dp)
            )
            Text(
                "Save Voxa", color = Holo.Cyan, fontSize = 12.sp,
                modifier = Modifier.border(1.dp, Holo.Cyan, RoundedCornerShape(12.dp)).clickable {
                    com.example.data.voice.VoxaPrefs.save(context, vxUrl, vxKey, vxVoice)
                    vxNote = if (com.example.data.voice.VoxaPrefs.isConfigured(context)) "Save ho gaya Boss! ULTRON ab Voxa ki awaaz mein bolega."
                    else "Save ho gaya. Server URL aur Voice ID dono hone par hi Voxa chalega."
                }.padding(10.dp)
            )
        }
        if (vxNote.isNotBlank()) Text(vxNote, color = Holo.Pink, fontSize = 12.sp)

        // ── FreeVoice AI (used when Voxa is not set up or fails) ──
        Text("FreeVoice AI (Hindi + English, free)", color = Holo.Violet, fontWeight = FontWeight.Bold)
        Text(
            "FreeVoice AI website se free API key lijiye aur neeche se awaaz chuniye. Voxa set na ho to ULTRON isi awaaz mein bolega; na chale to ElevenLabs / phone voice.",
            color = Holo.Ice, fontSize = 12.sp
        )
        IdField("Website / API URL", fvBase) { fvBase = it }
        IdField("FreeVoice AI API key", fvKey, secret = true) { fvKey = it }
        IdField("Voice ID", fvVoice) { fvVoice = it }
        com.example.data.voice.FreeVoiceAiClient.VOICES.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { v ->
                    val sel = v.id == fvVoice.trim()
                    Column(
                        Modifier.weight(1f)
                            .border(1.dp, if (sel) Holo.Pink else Holo.Cyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .clickable { fvVoice = v.id }.padding(8.dp)
                    ) {
                        Text(v.name + if (sel) "  ✓" else "", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(v.note, color = Holo.Ice, fontSize = 10.sp)
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (fvTesting) "Test ho raha hai…" else "▶ Test FreeVoice AI", color = Holo.Pink, fontSize = 12.sp,
                modifier = Modifier.border(1.dp, Holo.Pink, RoundedCornerShape(12.dp)).clickable {
                    if (fvTesting) return@clickable
                    fvTesting = true; fvNote = ""
                    scope.launch {
                        fvNote = withContext(Dispatchers.IO) { testFreeVoiceAi(context, fvBase, fvKey.trim(), fvVoice.trim()) }
                        fvTesting = false
                    }
                }.padding(10.dp)
            )
            Text(
                "Save FreeVoice AI", color = Holo.Cyan, fontSize = 12.sp,
                modifier = Modifier.border(1.dp, Holo.Cyan, RoundedCornerShape(12.dp)).clickable {
                    com.example.data.voice.FreeVoiceAiPrefs.save(context, fvBase, fvKey, fvVoice)
                    fvNote = if (fvKey.isNotBlank() && fvVoice.isNotBlank())
                        "Save ho gaya Boss! ULTRON ab ${com.example.data.voice.FreeVoiceAiClient.nameOf(fvVoice.trim())} ki awaaz mein bolega."
                    else "Save ho gaya. Key aur Voice ID dono daalne par hi FreeVoice AI chalega."
                }.padding(10.dp)
            )
        }
        if (fvNote.isNotBlank()) Text(fvNote, color = Holo.Pink, fontSize = 12.sp)

        val active = com.example.data.local.ApiKeys.elevenLabs.isNotBlank() || elKey.isNotBlank()
        Text(
            if (!active) "Abhi: PHONE VOICE (Android jaisi). ElevenLabs key nahi hai." else "ElevenLabs key mili. Neeche Test Voice ID dabakar check kijiye.",
            color = if (active) Holo.Cyan else Holo.Pink, fontWeight = FontWeight.Bold, fontSize = 13.sp
        )
        Text("Voice ID connect (optional)", color = Holo.Violet, fontWeight = FontWeight.Bold)
        Text(
            "ElevenLabs ke free account se apni pasand ki awaaz ka Voice ID yahan jodiye. Khaali chhodenge to free phone voice chalegi.",
            color = Holo.Ice, fontSize = 12.sp
        )
        IdField("ElevenLabs API key", elKey, secret = true) { elKey = it }
        IdField("Voice ID", elVoice) { elVoice = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Adam (deep) daalo", color = Holo.Cyan, fontSize = 12.sp,
                modifier = Modifier.border(1.dp, Holo.Cyan, RoundedCornerShape(12.dp)).clickable { elVoice = "pNInz6obpgDQGcFmaJgB" }.padding(10.dp)
            )
            Text(
                if (testing) "Test ho raha hai…" else "▶ Test Voice ID", color = Holo.Pink, fontSize = 12.sp,
                modifier = Modifier.border(1.dp, Holo.Pink, RoundedCornerShape(12.dp)).clickable {
                    if (testing) return@clickable
                    testing = true; note = ""
                    scope.launch {
                        note = withContext(Dispatchers.IO) { testVoiceId(context, elKey.trim(), elVoice.trim()) }
                        testing = false
                    }
                }.padding(10.dp)
            )
        }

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
                    VoiceStudioPrefs.saveVoiceId(context, elKey, elVoice)
                    note = if (elKey.isNotBlank() && elVoice.isNotBlank()) "Save ho gaya Boss! ULTRON ab is Voice ID se bolega (agar ID na chali to phone voice)."
                    else "Save ho gaya Boss! ULTRON ab isi awaaz mein bolega."
                },
            contentAlignment = Alignment.Center
        ) { Text("Save voice", color = Color.White, fontWeight = FontWeight.Bold) }
        if (note.isNotBlank()) Text(note, color = Holo.Pink)
        Text("Close", color = Holo.Ice, modifier = Modifier.clickable(onClick = onClose).padding(8.dp))
    }
}

@Composable
private fun IdField(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
    Column {
        Text(label, color = Holo.Ice, fontSize = 12.sp)
        Box(
            Modifier.fillMaxWidth().border(1.dp, Holo.Cyan.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .background(Color(0xFF061A33), RoundedCornerShape(12.dp)).padding(12.dp)
        ) {
            androidx.compose.foundation.text.BasicTextField(
                value, onChange, singleLine = true,
                visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation()
                else androidx.compose.ui.text.input.VisualTransformation.None,
                textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(Holo.Cyan), modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Speaks a short line through the Voxa server and reports what happened. */
private fun testVoxa(context: Context, url: String, key: String, id: String): String {
    val bytes = com.example.data.voice.VoxaClient().synthesize("Hello Boss. Main ULTRON hoon.", url, key, id)
        ?: return "Test fail: ${com.example.data.voice.VoxaClient.lastError}"
    return try {
        val f = java.io.File(context.cacheDir, "voxa_test.mp3").apply { writeBytes(bytes) }
        android.media.MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() }
        "Voxa chal gaya Boss! Ab Save Voxa dabaiye."
    } catch (e: Exception) { "Audio mila par chal nahi paya: ${e.message?.take(80)}" }
}

/** Speaks a short line through FreeVoice AI with the typed key + voice ID and reports what happened. */
private fun testFreeVoiceAi(context: Context, base: String, key: String, id: String): String {
    if (key.isBlank() || id.isBlank()) return "FreeVoice AI key aur Voice ID dono daaliye."
    val line = if (id.startsWith("hi_")) "नमस्ते बॉस। मैं अल्ट्रॉन हूँ। ये मेरी नई आवाज़ है।"
    else "Hello Boss. I am ULTRON. This is my new voice."
    val bytes = com.example.data.voice.FreeVoiceAiClient(context).synthesize(line, key, id, base)
        ?: return "Test fail: ${com.example.data.voice.FreeVoiceAiClient.lastError}"
    return try {
        val f = java.io.File(context.cacheDir, "freevoice_ai_test.mp3").apply { writeBytes(bytes) }
        android.media.MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() }
        "FreeVoice AI chal gaya Boss! Ab Save FreeVoice AI dabaiye."
    } catch (e: Exception) { "Audio mila par chal nahi paya: ${e.message?.take(80)}" }
}

/** Speaks a short line with the given ElevenLabs voice ID and reports what happened. */
private fun testVoiceId(context: Context, key: String, id: String): String {
    if (key.isBlank() || id.isBlank()) return "API key aur Voice ID dono daaliye."
    val body = org.json.JSONObject()
        .put("text", "Assalamualaikum Boss. Main ULTRON hoon. Ye meri nayi gehri aur shaant awaaz hai.")
        .put("model_id", "eleven_multilingual_v2")
    val req = okhttp3.Request.Builder()
        .url("https://api.elevenlabs.io/v1/text-to-speech/$id?output_format=mp3_44100_128")
        .addHeader("xi-api-key", key).addHeader("Accept", "audio/mpeg")
        .post(okhttp3.RequestBody.create("application/json".toMediaTypeOrNull(), body.toString())).build()
    return try {
        com.example.agent.AiProviders.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) when (r.code) {
                401 -> "API key galat hai (HTTP 401)."
                402, 403 -> "Ye voice aapke free plan mein allowed nahi (HTTP ${r.code}). Library se koi free/default voice ka ID lijiye."
                404 -> "Ye Voice ID nahi mila (HTTP 404). ID dobara check kijiye."
                else -> "Voice test fail (HTTP ${r.code})."
            } else {
                val f = java.io.File(context.cacheDir, "voice_id_test.mp3").apply { writeBytes(r.body!!.bytes()) }
                android.media.MediaPlayer().apply { setDataSource(f.absolutePath); prepare(); start() }
                "Voice ID chal gaya Boss! Ab Save voice dabaiye."
            }
        }
    } catch (e: Exception) { "Test fail: ${e.message?.take(100)}" }
}
