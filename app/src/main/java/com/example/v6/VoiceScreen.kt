package com.example.v6

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ui.glass.GlassDrawer
import com.example.ui.glass.GlassIcon
import com.example.ui.glass.MenuItem
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.power.rememberEcoVisuals
import com.example.ui.glass.Ice
import com.example.ui.glass.Ink
import com.example.ui.glass.InkSoft
import com.example.ui.glass.Lavender
import com.example.ui.glass.Online
import com.example.ui.glass.glass

/** Listening, Speaking and Working states of the hands-free screen. */
@Composable
fun VoiceScreen(
    state: VoiceState,
    core: CoreState,
    level: Float,
    online: Boolean,
    heard: String,
    understood: String,
    reply: String,
    note: String,
    onCore: () -> Unit,
    onPauseResume: () -> Unit,
    onEnd: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val sound = state == VoiceState.LISTENING || state == VoiceState.SPEAKING
    val still = rememberEcoVisuals() || UiPrefs.reducedMotion(LocalContext.current)
    Column(
        Modifier.fillMaxSize().holoBackground().safeDrawingPadding().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            GlassIcon(Icons.Filled.Menu, "Voice menu", Modifier.align(Alignment.CenterStart)) { menu = true }
            Text("ULTRON", color = Ink, fontSize = 20.sp, letterSpacing = 1.5.sp)
            Canvas(Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(10.dp)) { drawCircle(if (online) Online else Color(0xFFF5A524)) }
        }
        Crossfade(state, Modifier.padding(top = 14.dp), label = "status") { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (s == VoiceState.THINKING) Icon(Icons.Filled.Settings, null, tint = Ice, modifier = Modifier.size(22.dp))
                else if (s == VoiceState.LISTENING || s == VoiceState.SPEAKING) Icon(Icons.Filled.GraphicEq, null, tint = Ice, modifier = Modifier.size(24.dp))
                Text(
                    when (s) {
                        VoiceState.LISTENING -> "Listening..."
                        VoiceState.THINKING -> "Working..."
                        VoiceState.SPEAKING -> "Speaking..."
                        VoiceState.PAUSED -> "Paused"
                        else -> "Voice mode"
                    },
                    color = Ink, fontSize = 17.sp, modifier = Modifier.padding(start = 10.dp)
                )
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            // Composed only while there is sound, so nothing keeps animating when idle.
            if (sound) SoundRings(level, if (state == VoiceState.SPEAKING) Color(0xFFE8B49A) else Lavender, still, Modifier.size(side))
            com.example.v6.mask.VoiceMask(
                core, level,
                Modifier.size(side * .74f).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onCore
                )
            )
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state == VoiceState.LISTENING && heard.isBlank()) Text("Speak now...", color = InkSoft, fontSize = 15.sp)
            if (state == VoiceState.PAUSED) Text("Tap the globe to resume", color = InkSoft, fontSize = 15.sp)
            if (state == VoiceState.THINKING) Text("Processing your request...", color = InkSoft, fontSize = 15.sp)
            if (heard.isNotBlank()) Text("“$heard”", color = InkSoft, fontSize = 15.sp, textAlign = TextAlign.Center)
            if (understood.isNotBlank()) Text(understood, color = Lavender, fontSize = 12.sp, textAlign = TextAlign.Center)
            if (reply.isNotBlank()) Text(reply, color = Ink, fontSize = 17.sp, textAlign = TextAlign.Center)
            if (note.isNotBlank()) Text(note, color = Color(0xFFFFC46B), fontSize = 13.sp, textAlign = TextAlign.Center)
        }
        Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.Center) {
            if (state == VoiceState.THINKING) LinearProgressIndicator(Modifier.fillMaxWidth(.6f), color = Ice)
        }
    }
    GlassDrawer(
        visible = menu,
        items = listOf(
            MenuItem(if (state == VoiceState.PAUSED) "Resume" else "Pause", if (state == VoiceState.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause, open = onPauseResume),
            MenuItem("Home", Icons.Filled.Home, open = onEnd)
        ),
        onDismiss = { menu = false }
    )
}

@Composable
private fun SoundRings(level: Float, color: Color, still: Boolean, modifier: Modifier) {
    // No running animation in eco or reduced-motion mode: the arcs are drawn once.
    val phase = if (still) 0f else rememberInfiniteTransition(label = "rings").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart), label = "phase"
    ).value
    Canvas(modifier) {
        for (i in 0..2) {
            val t = (phase + i / 3f) % 1f
            val r = size.minDimension * (.28f + .19f * t + .02f * level)
            val alpha = (1f - t * .8f) * (.45f + .5f * level)
            val corner = Offset(center.x - r, center.y - r)
            for (start in listOf(-40f, 140f)) drawArc(
                color.copy(alpha = alpha), start, 80f, false, corner, Size(r * 2, r * 2),
                style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
