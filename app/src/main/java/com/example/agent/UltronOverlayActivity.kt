package com.example.agent

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Floating ULTRON: a single holographic circle in the middle of the screen with the
 * live transcript/answer under it, and a typing bar at the bottom.
 */
class UltronOverlayActivity : ComponentActivity() {
    companion object {
        @Volatile var isVisible = false
        const val EXTRA_DEMO = "demo"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        if (intent.getBooleanExtra(EXTRA_DEMO, false)) {
            AssistantBus.set(
                AssistantState(
                    phase = AssistantPhase.SPEAKING,
                    heard = "Ultron, YouTube pe Arijit Singh ke gaane chalao",
                    reply = "Ho gaya Boss, YouTube par Arijit Singh chal raha hai.",
                    actions = listOf("YouTube → done"), micLevel = 0.6f
                )
            )
        }
        setContent {
            val state by AssistantBus.state.collectAsState()
            LaunchedEffect(state.phase) { if (state.phase == AssistantPhase.HIDDEN) finish() }
            HoloOverlay(
                state = state,
                onDismiss = { AssistantBus.send(OverlayEvent.Dismiss); finish() },
                onMic = { AssistantBus.send(OverlayEvent.ListenAgain) },
                onTyped = { AssistantBus.send(OverlayEvent.Typed(it)) }
            )
        }
    }

    override fun onStart() { super.onStart(); isVisible = true }
    override fun onStop() { super.onStop(); isVisible = false }
    override fun onDestroy() { isVisible = false; super.onDestroy() }
}

@Composable
private fun HoloOverlay(state: AssistantState, onDismiss: () -> Unit, onMic: () -> Unit, onTyped: (String) -> Unit) {
    // Back must end the voice session too, or conversation mode would keep listening unseen.
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val energy by animateFloatAsState(
        when (state.phase) {
            AssistantPhase.LISTENING -> state.micLevel
            else -> 0f
        }, label = "energy"
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xF2021428), Color(0xFA01060F))))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(0.6f))
            val appear by animateFloatAsState(if (shown) 1f else 0.6f, tween(420), label = "appear")
            HologramOrb(
                Modifier.size(250.dp).graphicsLayer { scaleX = appear; scaleY = appear },
                energy = energy,
                thinking = state.phase == AssistantPhase.THINKING || state.phase == AssistantPhase.SPEAKING,
                listening = state.phase == AssistantPhase.LISTENING
            )
            Spacer(Modifier.height(10.dp))
            Text(
                when (state.phase) {
                    AssistantPhase.LISTENING -> "L I S T E N I N G"
                    AssistantPhase.THINKING -> "P R O C E S S I N G"
                    AssistantPhase.SPEAKING -> "R E S P O N D I N G"
                    else -> "U L T R O N"
                },
                color = if (state.phase == AssistantPhase.SPEAKING) Color(0xFFFF2B3D) else Holo.Cyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (state.heard.isNotBlank()) {
                    Text("“${state.heard}”", color = Holo.Ice.copy(alpha = 0.75f), fontSize = 14.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                }
                val main = state.reply.ifBlank { state.status }
                if (main.isNotBlank()) {
                    Text(main, color = Color.White, fontSize = 18.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
                }
            }
            Spacer(Modifier.weight(1f))
            HoloInput(onMic, onTyped)
        }
    }
}

@Composable
private fun HoloInput(onMic: () -> Unit, onTyped: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, null) {}
            .clip(RoundedCornerShape(28.dp))
            .border(1.dp, Brush.horizontalGradient(listOf(Holo.Cyan, Holo.Violet, Holo.Pink)), RoundedCornerShape(28.dp))
            .background(Color(0xB3061A33))
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text("Type to ULTRON…", color = Holo.Ice.copy(alpha = 0.45f), fontSize = 15.sp)
            BasicTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Holo.Cyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onTyped(text); text = "" } }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        val send = text.isNotBlank()
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Holo.Cyan, Holo.Violet)))
                .clickable { if (send) { onTyped(text); text = "" } else onMic() },
            contentAlignment = Alignment.Center
        ) {
            Icon(if (send) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic, null, tint = Color.White)
        }
    }
}
