package com.example.agent

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

private val Cyan = Color(0xFF00E5FF)
private val Blue = Color(0xFF2979FF)
private val Violet = Color(0xFF8E5CFF)
private val Pink = Color(0xFFFF4D9D)
private val Red = Color(0xFFFF3B3B)
private val Panel = Color(0xF0050D1C)

/**
 * The floating ULTRON panel — pops up over any app when you say "Ultron",
 * Gemini-style: glowing animated edge, live transcript, answer and actions.
 */
class UltronOverlayActivity : ComponentActivity() {
    companion object {
        @Volatile var isVisible = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContent {
            val state by AssistantBus.state.collectAsState()
            LaunchedEffect(state.phase) {
                if (state.phase == AssistantPhase.HIDDEN) finish()
            }
            OverlayScreen(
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
private fun OverlayScreen(
    state: AssistantState,
    onDismiss: () -> Unit,
    onMic: () -> Unit,
    onTyped: (String) -> Unit
) {
    val glow = rememberInfiniteTransition(label = "glow")
    val spin by glow.animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "spin")
    val pulse by glow.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    val wave by glow.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "wave")
    val mic by animateFloatAsState(state.micLevel, label = "mic")
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000814), Color(0xDD000814))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
    ) {
        // Screen-edge glow like Gemini
        Canvas(Modifier.fillMaxSize()) {
            val colors = listOf(Cyan, Blue, Violet, Pink, Cyan)
            val alpha = if (state.phase == AssistantPhase.THINKING) pulse else 0.75f
            drawRect(
                brush = Brush.sweepGradient(colors.map { it.copy(alpha = alpha) }, center = Offset(size.width / 2, size.height)),
                style = Stroke(width = 10.dp.toPx())
            )
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Transparent, Violet.copy(alpha = 0.18f * alpha), Cyan.copy(alpha = 0.35f * alpha)),
                    startY = size.height * 0.55f, endY = size.height
                )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(tween(380)) { it / 2 } + fadeIn(tween(300)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(12.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            ) {
                Box {
                    // animated glowing border
                    Box(
                        Modifier
                            .matchParentSize()
                            .blur(18.dp)
                            .background(
                                Brush.sweepGradient(listOf(Cyan, Violet, Pink, Blue, Cyan)),
                                RoundedCornerShape(28.dp)
                            )
                    )
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .border(
                                1.5.dp,
                                Brush.sweepGradient(listOf(Cyan, Violet, Pink, Blue, Cyan)),
                                RoundedCornerShape(28.dp)
                            )
                            .background(Panel)
                            .padding(18.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ArcReactor(spin, pulse, state.phase)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("U L T R O N", color = Cyan, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                Text(
                                    when (state.phase) {
                                        AssistantPhase.LISTENING -> "LISTENING"
                                        AssistantPhase.THINKING -> "PROCESSING"
                                        AssistantPhase.SPEAKING -> "RESPONDING"
                                        else -> "ONLINE"
                                    },
                                    color = Color(0xFF7FA6C9), fontSize = 10.sp, fontFamily = FontFamily.Monospace
                                )
                            }
                            Icon(
                                Icons.Default.Close, "Close", tint = Color(0xFF7FA6C9),
                                modifier = Modifier.size(28.dp).clip(CircleShape).clickable(onClick = onDismiss).padding(4.dp)
                            )
                        }
                        Spacer(Modifier.height(14.dp))

                        if (state.heard.isNotBlank()) {
                            Text("“${state.heard}”", color = Color(0xFFB8CCE4), fontSize = 15.sp)
                            Spacer(Modifier.height(10.dp))
                        }

                        val scroll = rememberScrollState()
                        Column(Modifier.heightIn(max = 260.dp).verticalScroll(scroll)) {
                            if (state.reply.isNotBlank()) {
                                Text(state.reply, color = Color.White, fontSize = 18.sp, lineHeight = 25.sp)
                            } else if (state.status.isNotBlank()) {
                                Text(state.status, color = Color.White.copy(alpha = pulse), fontSize = 17.sp)
                            }
                            state.actions.forEach {
                                Spacer(Modifier.height(6.dp))
                                Text("▸ $it", color = Cyan.copy(alpha = 0.85f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        // live waveform
                        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
                            val bars = 36
                            val gap = size.width / bars
                            val active = state.phase == AssistantPhase.LISTENING || state.phase == AssistantPhase.SPEAKING
                            for (b in 0 until bars) {
                                val base = if (state.phase == AssistantPhase.LISTENING) 0.15f + mic * 0.85f else 0.5f
                                val amp = if (active) (0.25f + 0.75f * ((sin(wave + b * 0.45f) + 1f) / 2f)) * base else 0.08f
                                val h = size.height * amp.coerceIn(0.06f, 1f)
                                val x = b * gap + gap / 2
                                val t = b / bars.toFloat()
                                val c = if (t < 0.5f) lerpColor(Cyan, Violet, t * 2) else lerpColor(Violet, Pink, (t - 0.5f) * 2)
                                drawLine(c, Offset(x, size.height / 2 - h / 2), Offset(x, size.height / 2 + h / 2), strokeWidth = gap * 0.5f, cap = StrokeCap.Round)
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        InputRow(onMic = onMic, onTyped = onTyped)
                    }
                }
            }
        }
    }
}

@Composable
private fun InputRow(onMic: () -> Unit, onTyped: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF0C1C33))
                .border(1.dp, Color(0x3300E5FF), RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (text.isEmpty()) Text("Ask ULTRON anything…", color = Color(0xFF5F7E9E), fontSize = 15.sp)
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                cursorBrush = SolidColor(Cyan),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank()) { onTyped(text); text = "" } }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        val sendMode = text.isNotBlank()
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Cyan, Violet)))
                .clickable { if (sendMode) { onTyped(text); text = "" } else onMic() },
            contentAlignment = Alignment.Center
        ) {
            Icon(if (sendMode) Icons.AutoMirrored.Filled.Send else Icons.Default.Mic, null, tint = Color.White)
        }
    }
}

@Composable
private fun ArcReactor(spin: Float, pulse: Float, phase: AssistantPhase) {
    val core = if (phase == AssistantPhase.THINKING) Violet else Cyan
    Canvas(Modifier.size(46.dp)) {
        val r = size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(core.copy(alpha = 0.9f * pulse), Color.Transparent)), r)
        rotate(spin) {
            drawArc(Cyan, 0f, 110f, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            drawArc(Pink, 140f, 70f, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            drawArc(Violet, 240f, 90f, false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }
        rotate(-spin * 1.6f) {
            drawArc(Red.copy(alpha = 0.8f), 30f, 60f, false,
                topLeft = Offset(r * 0.35f, r * 0.35f),
                size = androidx.compose.ui.geometry.Size(r * 1.3f, r * 1.3f),
                style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawCircle(Color.White, r * 0.16f)
    }
}

private fun lerpColor(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f
)

